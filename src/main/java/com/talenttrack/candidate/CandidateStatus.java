package com.talenttrack.candidate;

/** Where a candidate is in the hiring pipeline. Stored by name, so new values can be added safely. */
public enum CandidateStatus {
    NEW,
    SCREENING,
    INTERVIEWING,
    OFFERED,
    HIRED,
    REJECTED
}
