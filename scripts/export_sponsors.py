"""Export per-employer H-1B sponsor stats from the h1b-sponsor-pipeline warehouse.

The job tracker ships this file and loads it into its database at startup, so the app
can tell you whether a company you applied to sponsors H-1B visas.

Usage:
    python scripts/export_sponsors.py ../h1b-sponsor-pipeline/data/warehouse/h1b.duckdb

Output: backend/src/main/resources/sponsors/h1b_sponsors_fy2026q4.tsv (tab-separated, UTF-8)
"""
import re
import sys
from pathlib import Path

import duckdb

OUT = Path(__file__).resolve().parent.parent / "backend/src/main/resources/sponsors/h1b_sponsors_fy2026q4.tsv"

QUERY = """
WITH f AS (
    SELECT *,
           (pw_wage_level = 'I' AND is_full_time
            AND job_family NOT IN ('Non-tech', 'Other computer / math')
            AND annual_wage BETWEEN 20000 AND 1000000) AS entry_tech
    FROM fct_h1b_certified
    WHERE employer_key IS NOT NULL AND employer_key <> ''
),
fam AS (   -- most common entry-level tech job family; ties broken alphabetically
    SELECT employer_key, job_family AS main_job_family
    FROM (SELECT employer_key, job_family, count(*) AS n FROM f WHERE entry_tech GROUP BY ALL)
    QUALIFY row_number() OVER (PARTITION BY employer_key ORDER BY n DESC, job_family) = 1
)
SELECT f.employer_key,
       min(f.employer_name)                                     AS employer_name,
       count(*)                                                 AS total_filings,
       count(*) FILTER (f.entry_tech)                           AS entry_tech_filings,
       round(median(f.annual_wage) FILTER (f.entry_tech))::INT  AS median_entry_wage,
       any_value(fam.main_job_family)                           AS main_job_family
FROM f LEFT JOIN fam USING (employer_key)
GROUP BY f.employer_key
ORDER BY total_filings DESC, f.employer_key
"""


def clean(value) -> str:
    """No tabs or line breaks inside a field, so the TSV stays one record per line."""
    return "" if value is None else re.sub(r"\s+", " ", str(value)).strip()


def main(db_path: str) -> int:
    with duckdb.connect(db_path, read_only=True) as con:
        cursor = con.execute(QUERY)
        header = [d[0] for d in cursor.description]
        rows = cursor.fetchall()
    OUT.parent.mkdir(parents=True, exist_ok=True)
    with OUT.open("w", encoding="utf-8", newline="\n") as f:
        f.write("\t".join(header) + "\n")
        for row in rows:
            f.write("\t".join(clean(v) for v in row) + "\n")
    print(f"wrote {len(rows):,} employers to {OUT.name}")
    return 0


if __name__ == "__main__":
    if len(sys.argv) != 2:
        print(__doc__)
        sys.exit(1)
    sys.exit(main(sys.argv[1]))
