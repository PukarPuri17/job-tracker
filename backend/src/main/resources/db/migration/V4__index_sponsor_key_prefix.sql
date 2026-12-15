-- Prefix lookups ("AMAZON" -> "AMAZON WEB SERVICES") scanned all 21,116 rows: under a non-C collation the
-- primary-key index cannot serve LIKE 'x%' or byte-wise range comparisons. varchar_pattern_ops can.
CREATE INDEX idx_h1b_sponsors_key_prefix ON h1b_sponsors (employer_key varchar_pattern_ops);
