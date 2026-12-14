// TalentTrack web page: a thin client over the REST API (/api/v1). No framework, no build step.
// All candidate data is written with textContent (never innerHTML), so it cannot inject HTML or scripts.
"use strict";

const API = "/api/v1";
const $ = (id) => document.getElementById(id);

const state = { auth: sessionStorage.getItem("auth"), page: 0, size: 10, editing: null };

// ---------- HTTP ----------

async function api(path, options = {}) {
    const response = await fetch(API + path, {
        ...options,
        headers: {
            "Authorization": "Basic " + state.auth,
            "X-Requested-With": "XMLHttpRequest", // ask the server not to trigger the browser's own login popup
            ...(options.body ? { "Content-Type": "application/json" } : {}),
        },
    });
    if (response.status === 401) {
        logout();
        throw new Error("Your session has expired. Please sign in again.");
    }
    const body = response.status === 204 ? null : await response.json().catch(() => null);
    if (!response.ok) {
        const error = new Error(body?.detail || `Request failed (${response.status})`);
        error.fieldErrors = body?.errors || [];
        error.status = response.status;
        throw error;
    }
    return body;
}

// ---------- Login ----------

$("login-form").addEventListener("submit", async (event) => {
    event.preventDefault();
    const form = new FormData(event.target);
    // btoa only handles Latin-1; encode as UTF-8 first.
    const raw = `${form.get("username")}:${form.get("password")}`;
    state.auth = btoa(String.fromCharCode(...new TextEncoder().encode(raw)));
    $("login-error").textContent = "";
    try {
        await start();
        sessionStorage.setItem("auth", state.auth);
    } catch (e) {
        state.auth = null;
        $("login-error").textContent = "Wrong username or password.";
    }
});

$("logout").addEventListener("click", logout);

function logout() {
    state.auth = null;
    sessionStorage.removeItem("auth");
    $("app-view").hidden = true;
    $("login-view").hidden = false;
    $("logout").hidden = true;
    $("whoami").textContent = "";
}

async function start() {
    const me = await api("/me");
    const canWrite = me.roles.includes("RECRUITER");
    document.body.classList.toggle("read-only", !canWrite);
    $("whoami").textContent = `${me.username} (${canWrite ? "recruiter" : "read only"})`;
    $("logout").hidden = false;
    $("login-view").hidden = true;
    $("app-view").hidden = false;
    await load();
}

// ---------- Search + list ----------

function searchParams() {
    const form = $("search-form");
    const params = new URLSearchParams();
    for (const name of ["q", "status", "skills", "location", "minExperience", "maxExperience", "sort"]) {
        const value = form.elements[name].value.trim();
        if (value) params.set(name, value);
    }
    params.set("page", state.page);
    params.set("size", state.size);
    return params;
}

async function load() {
    $("list-error").textContent = "";
    try {
        const result = await api("/candidates?" + searchParams());
        if (!result.content.length && state.page > 0) {
            // The page became empty (e.g. after deleting its last row): step back one page.
            state.page--;
            return load();
        }
        render(result);
    } catch (e) {
        $("list-error").textContent = e.message;
    }
}

function render(result) {
    const rows = $("rows");
    rows.replaceChildren();
    for (const c of result.content) {
        const tr = document.createElement("tr");
        tr.append(
            cell(`${c.firstName} ${c.lastName}`, c.email),
            cell(c.currentTitle || "-", c.currentCompany),
            cell(c.location || "-"),
            cell(String(c.yearsOfExperience)),
            cell(c.status, null, "status"),
            skillsCell(c.skills),
            actionsCell(c));
        rows.append(tr);
    }
    if (!result.content.length) {
        const tr = document.createElement("tr");
        const td = cell("No candidates match these filters.");
        td.colSpan = 7;
        tr.append(td);
        rows.append(tr);
    }
    $("summary").textContent = `${result.totalElements} candidate(s)`;
    $("page-info").textContent = `Page ${result.totalPages ? result.page + 1 : 0} of ${result.totalPages}`;
    $("prev").disabled = result.page === 0;
    $("next").disabled = result.page + 1 >= result.totalPages;
}

function cell(text, subText, className) {
    const td = document.createElement("td");
    const main = document.createElement("span");
    main.textContent = text;
    if (className) main.className = className;
    td.append(main);
    if (subText) {
        td.append(document.createElement("br"));
        const small = document.createElement("small");
        small.textContent = subText;
        td.append(small);
    }
    return td;
}

function skillsCell(skills) {
    const td = document.createElement("td");
    for (const skill of skills) {
        const tag = document.createElement("span");
        tag.className = "tag";
        tag.textContent = skill;
        td.append(tag);
    }
    return td;
}

function actionsCell(candidate) {
    const td = document.createElement("td");
    td.className = "actions write-only";
    const edit = document.createElement("button");
    edit.textContent = "Edit";
    edit.className = "secondary";
    edit.onclick = () => openEditor(candidate.id);
    const remove = document.createElement("button");
    remove.textContent = "Delete";
    remove.className = "danger";
    remove.onclick = () => removeCandidate(candidate);
    td.append(edit, remove);
    return td;
}

$("search-form").addEventListener("submit", (event) => {
    event.preventDefault();
    state.page = 0;
    load();
});
$("reset").addEventListener("click", () => {
    $("search-form").reset();
    state.page = 0;
    load();
});
$("prev").addEventListener("click", () => { state.page--; load(); });
$("next").addEventListener("click", () => { state.page++; load(); });

// ---------- Create / edit / delete ----------

const form = $("candidate-form");
const fields = ["firstName", "lastName", "email", "phone", "location", "yearsOfExperience",
    "currentTitle", "currentCompany", "status"];

$("add").addEventListener("click", () => openEditor(null));
$("cancel").addEventListener("click", () => $("editor").close());

async function openEditor(id) {
    form.reset();
    $("form-errors").replaceChildren();
    state.editing = null;
    $("editor-title").textContent = "Add candidate";
    if (id) {
        try {
            // Re-read so we edit (and send back) the latest version.
            state.editing = await api(`/candidates/${id}`);
        } catch (e) {
            $("list-error").textContent = e.message;
            return;
        }
        $("editor-title").textContent = `Edit ${state.editing.firstName} ${state.editing.lastName}`;
        for (const name of fields) form.elements[name].value = state.editing[name] ?? "";
        form.elements.skills.value = state.editing.skills.join(", ");
    }
    $("editor").showModal();
}

form.addEventListener("submit", async (event) => {
    event.preventDefault();
    const payload = {};
    for (const name of fields) payload[name] = form.elements[name].value.trim() || null;
    payload.yearsOfExperience = payload.yearsOfExperience === null ? null : Number(payload.yearsOfExperience);
    payload.skills = form.elements.skills.value.split(",").map((s) => s.trim()).filter(Boolean);

    try {
        if (state.editing) {
            payload.version = state.editing.version;
            await api(`/candidates/${state.editing.id}`, { method: "PUT", body: JSON.stringify(payload) });
        } else {
            await api("/candidates", { method: "POST", body: JSON.stringify(payload) });
        }
        $("editor").close();
        await load();
    } catch (e) {
        showFormErrors(e);
    }
});

function showFormErrors(error) {
    const list = $("form-errors");
    list.replaceChildren();
    const messages = error.fieldErrors.length
        ? error.fieldErrors.map((f) => `${f.field}: ${f.message}`)
        : [error.message];
    for (const message of messages) {
        const li = document.createElement("li");
        li.textContent = message;
        list.append(li);
    }
}

async function removeCandidate(candidate) {
    if (!confirm(`Delete ${candidate.firstName} ${candidate.lastName}? This cannot be undone.`)) return;
    try {
        await api(`/candidates/${candidate.id}`, { method: "DELETE" });
        await load();
    } catch (e) {
        $("list-error").textContent = e.message;
    }
}

// ---------- Boot ----------

if (state.auth) {
    start().catch(logout);
}
