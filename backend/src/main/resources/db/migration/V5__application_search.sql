-- Full-text search over a user's applications. A stored generated column keeps the document in sync on every
-- insert/update, so searches never re-parse the text. Company and role weigh most, then location, then notes.
-- No GIN index on purpose: every search is filtered by user_id first (idx_job_applications_user), which leaves a
-- few hundred rows to match; a GIN index would cost on every write and not be used at this size (see DESIGN.md).
ALTER TABLE job_applications ADD COLUMN search_vector tsvector GENERATED ALWAYS AS (
    setweight(to_tsvector('english', coalesce(company, '')), 'A') ||
    setweight(to_tsvector('english', coalesce(role, '')), 'A') ||
    setweight(to_tsvector('english', coalesce(location, '')), 'B') ||
    setweight(to_tsvector('english', coalesce(notes, '')), 'C')
) STORED;
