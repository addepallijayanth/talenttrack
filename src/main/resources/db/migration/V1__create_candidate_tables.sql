-- Candidates. Email is stored lower-cased by the application, so a plain unique index enforces
-- case-insensitive uniqueness.
CREATE TABLE candidate (
    id                  UUID                     NOT NULL PRIMARY KEY,
    first_name          VARCHAR(100)             NOT NULL,
    last_name           VARCHAR(100)             NOT NULL,
    email               VARCHAR(254)             NOT NULL,
    phone               VARCHAR(30),
    location            VARCHAR(100),
    current_title       VARCHAR(150),
    current_company     VARCHAR(150),
    years_of_experience INTEGER                  NOT NULL,
    status              VARCHAR(20)              NOT NULL,
    created_at          TIMESTAMP WITH TIME ZONE NOT NULL,
    updated_at          TIMESTAMP WITH TIME ZONE NOT NULL,
    version             BIGINT                   NOT NULL,
    CONSTRAINT uk_candidate_email UNIQUE (email),
    CONSTRAINT ck_candidate_experience CHECK (years_of_experience BETWEEN 0 AND 60)
);

-- Indexes for the filters and the default sort order.
CREATE INDEX idx_candidate_status     ON candidate (status);
CREATE INDEX idx_candidate_location   ON candidate (location);
CREATE INDEX idx_candidate_experience ON candidate (years_of_experience);
CREATE INDEX idx_candidate_created_at ON candidate (created_at);
CREATE INDEX idx_candidate_name       ON candidate (last_name, first_name);

-- Skills are a separate table (one row per candidate + skill) so "has skill X" is an indexed lookup
-- instead of a text search inside a comma-separated column.
CREATE TABLE candidate_skill (
    candidate_id UUID        NOT NULL,
    skill        VARCHAR(50) NOT NULL,
    CONSTRAINT pk_candidate_skill PRIMARY KEY (candidate_id, skill),
    CONSTRAINT fk_candidate_skill_candidate FOREIGN KEY (candidate_id) REFERENCES candidate (id) ON DELETE CASCADE
);

CREATE INDEX idx_candidate_skill_skill ON candidate_skill (skill);
