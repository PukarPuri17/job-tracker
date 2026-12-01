-- Per-employer H-1B sponsorship stats (U.S. Department of Labor LCA data, FY2026 Q4),
-- produced by the h1b-sponsor-pipeline project and loaded at startup.
CREATE TABLE h1b_sponsors (
    employer_key        VARCHAR(300) PRIMARY KEY,   -- normalized name, see EmployerNames.key()
    employer_name       VARCHAR(300) NOT NULL,      -- one readable spelling from the filings
    total_filings       INTEGER      NOT NULL,      -- all certified H-1B filings
    entry_tech_filings  INTEGER      NOT NULL,      -- wage Level I, full-time, tech job families
    median_entry_wage   INTEGER,                    -- median yearly wage of those entry-level filings
    main_job_family     VARCHAR(50)
);
