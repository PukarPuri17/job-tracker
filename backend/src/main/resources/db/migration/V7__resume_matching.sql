-- Resume-to-job matching. Vectors are 384 numbers from the embedding model, stored as plain REAL[]: a user has at
-- most a few hundred applications, so similarity is computed in the app (under a millisecond) and no vector index
-- or pgvector extension is needed. See DESIGN.md, section 7.

ALTER TABLE job_applications
    ADD COLUMN description           TEXT,      -- the job posting text the user pasted
    ADD COLUMN description_embedding REAL[];    -- set whenever description is set

-- One resume per user; deleted with the user.
CREATE TABLE resumes (
    user_id    BIGINT    PRIMARY KEY REFERENCES users (id) ON DELETE CASCADE,
    content    TEXT      NOT NULL,
    embedding  REAL[]    NOT NULL,
    updated_at TIMESTAMP NOT NULL
);
