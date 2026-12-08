# StarRocks SQL syntax coverage

[简体中文](SYNTAX_COVERAGE.zh-CN.md)

The checklist uses StarRocks 4.1 as its baseline. `[x]` marks supported forms, and `[ ]` marks gaps or items awaiting verification. Known editor limitations appear next to the affected syntax.

## Query and expressions

- [x] Core `SELECT` clauses, subqueries, and CTEs, including recursive CTEs.
- [x] JOIN, derived tables, `LATERAL UNNEST`, semi joins, anti joins, and `ASOF JOIN`.
- [x] Bracketed join hints. `[SHUFFLE]` and `[BROADCAST]` pass editor inspections.
- [x] `UNION`, `INTERSECT`, `EXCEPT`, and `MINUS`, including explicit `DISTINCT`.
- [x] Window definitions, analytic functions, frames, `QUALIFY`, `GROUPING SETS`, `ROLLUP`, and `CUBE`.
- [x] `CASE`, `CAST`, `IN`, `BETWEEN`, `LIKE`, `REGEXP`, arrays, and complex types. Aggregate functions support `FILTER (WHERE ...)`.
- [x] `LIMIT n OFFSET m` and `LIMIT m, n`.
- [x] `PIVOT` supports aggregates and input-column resolution in aggregate arguments and single- or multi-column `FOR` lists. Output-column resolution still needs verification.
- [x] `SELECT * EXCLUDE (...)` and `SELECT * EXCEPT (...)`.
- [x] Table-source partition selection, `SAMPLE`, and Iceberg `FOR VERSION AS OF`.
- [x] `FROM FILES(...)` and `DESC FILES(...)` parse. The editor still reports an unknown function for `FROM FILES(...)`.
- [x] `TRANSLATE TRINO` recognizes the statement and its SQL payload. StarRocks performs the translation.

## Tables, indexes, and DML

- [x] CREATE TABLE, CTAS, and CREATE TABLE LIKE. CTAS supports an explicit column-name list.
- [x] OLAP/external engine variants currently listed by the grammar.
- [x] key models, single- and multi-column expression partitions, distribution, buckets, rollups, indexes, generated columns, and properties.
- [x] `DROP TABLE`, `DROP TEMPORARY TABLE`, and `TRUNCATE TABLE`.
- [x] `CREATE INDEX` and `DROP INDEX`, including GIN indexes and inline index options.
- [x] `CAST(... AS DECIMAL256(...))`.
- [x] INSERT, INSERT OVERWRITE, UPDATE, DELETE, and MERGE. INSERT covers labels, properties, temporary partitions, `BY NAME`, `VALUES (DEFAULT)`, and `INSERT INTO FILES`. DELETE covers partitions, `USING`, and CTEs.
- [x] `ALTER TABLE` covers comma-separated actions, rename, comments, partitioning, bucketing, and expression-partition merging. It also covers changes to columns, STRUCT fields, rollups, indexes, and table properties, plus `SWAP`, compaction, and persistent-index removal.
- [x] CANCEL ALTER TABLE.
- [x] REFRESH EXTERNAL TABLE.
- [x] SHOW [FULL] TABLES and SHOW [FULL] COLUMNS/FIELDS, with namespace, LIKE, and WHERE branches.
- [x] SHOW ALTER TABLE and SHOW TEMPORARY TABLES/PARTITIONS.
- [ ] Missing/review — SHOW DELETE, SHOW DYNAMIC PARTITION TABLES, SHOW INDEX, and SHOW TABLET.

## Databases, catalogs, views, and materialized views

- [x] CREATE/ALTER/DROP DATABASE or SCHEMA and USE.
- [x] SHOW CREATE DATABASE.
- [ ] Missing/review — SHOW DATA.
- [x] CREATE/ALTER/DROP CATALOG, SHOW CATALOGS, and SHOW CREATE CATALOG.
- [x] SET CATALOG with identifier, quoted identifier, or string target. Identifier targets expose a catalog reference.
- [x] CREATE/ALTER/DROP VIEW and SHOW CREATE VIEW.
- [x] Create, alter, drop, refresh, and common show commands for materialized views. Includes multi-column partitioning, random distribution, scheduled and incremental refresh, and rename.
- [x] CANCEL REFRESH MATERIALIZED VIEW.
- [x] SHOW ALTER MATERIALIZED VIEW.

## Functions, resources, storage, and dictionaries

- [x] `CREATE FUNCTION` parses Java and SQL UDF definitions. SQL UDF parameter references in `RETURNS` may still be flagged as unresolved.
- [x] DROP FUNCTION.
- [ ] Review — Verify whether a target release exposes SHOW CREATE FUNCTION.
- [x] `SHOW FUNCTIONS` with `FULL`, `BUILTIN`, and `GLOBAL`.
- [x] CREATE/ALTER/DROP RESOURCE and SHOW RESOURCES.
- [x] Resource group creation, alteration, deletion, and inspection, including `SHOW USAGE RESOURCE GROUPS`.
- [x] Storage volume creation, alteration, deletion, inspection, and default volume selection.
- [x] Dictionary creation, deletion, inspection, refresh, and cancellation.

## Accounts and privileges

- [x] User and role creation, alteration, and deletion, plus `SET PASSWORD`, `SET ROLE`, and `SET DEFAULT ROLE`.
- [x] `GRANT`, `REVOKE`, `SHOW GRANTS` (including `FOR`), `SHOW ROLES`, and `SHOW USERS`.
- [ ] Missing — `EXECUTE AS`, `SHOW AUTHENTICATION`, and `SHOW PROPERTY`.

## Loading, unloading, and tasks

- [x] Broker Load and CANCEL LOAD. Broker Load covers column mappings, path columns, filters, negative loading, and partition branches.
- [x] CREATE and ALTER ROUTINE LOAD. Routine Load covers column mappings, filters, partitions, delete conditions, and common lifecycle controls.
- [x] `SUBMIT TASK` supports INSERT, CTAS, `CACHE SELECT`, schedules, and task properties.
- [x] EXPORT and CANCEL EXPORT. EXPORT covers partitions, column lists, and Broker properties.
- [x] SHOW LOAD and SHOW LOAD WARNINGS.
- [ ] Missing/review — ALTER LOAD and SHOW TRANSACTION.
- [x] ALTER TASK and DROP TASK.
- [x] PAUSE, RESUME, and STOP ROUTINE LOAD.
- [x] SHOW ROUTINE LOAD and SHOW ROUTINE LOAD TASK.
- [x] CREATE/ALTER/DROP PIPE.
- [x] SUSPEND/RESUME PIPE, RETRY FILE, and SHOW PIPES.

## Statistics

- [x] `ANALYZE TABLE`, including histogram updates with `WITH ... BUCKETS`.
- [x] SHOW ANALYZE STATUS and SHOW STATS META through SHOW grammar.
- [ ] Missing — `CREATE ANALYZE`, `DROP ANALYZE`, `DROP STATS`, `KILL ANALYZE`, and `SHOW ANALYZE JOB`.

## Backup and restore

- [x] `BACKUP`, `RESTORE`, `RECOVER`, and commands for checking and cancelling backup or restore jobs.
- [x] Repository creation, deletion, and inspection, plus `SHOW SNAPSHOT`.
- [ ] Review — other forms for backup object lists, partitions, and restore timestamps.

## Cluster administration

- [x] Selected `ADMIN SHOW` forms, plus `SHOW PROC`, `SHOW TABLE STATUS`, `SHOW COMPUTE NODES`, `ALTER SYSTEM`, and `CANCEL DECOMMISSION`.
- [ ] Missing — `ADMIN SET CONFIG`, `REFRESH CONNECTIONS`, and commands for managing blacklists, files, plugins, tablets, and replicas.
- [ ] Missing or awaiting verification — `SHOW RUNNING QUERIES` and profile statements.

## Sessions, prepared statements, and transactions

- [x] `SET`, `UNSET`, `SYNC`, `EXPLAIN`, `DESCRIBE`, `SHOW [FULL] PROCESSLIST`, `SHOW VARIABLES` with scopes and filters, and `KILL [QUERY/CONNECTION]`.
- [x] BEGIN/START TRANSACTION, COMMIT, and ROLLBACK.
- [x] `PREPARE`, `EXECUTE`, `DROP PREPARE`, and `DEALLOCATE PREPARE`.
- [ ] Review — transaction modifiers and documented isolation/access modes.

## Verification

DataGrip 2026.3 checks covered bracketed join hints, `PIVOT` aggregates, and `PIVOT` input-column references. Missing input columns and aggregates in `WHERE` still produce errors. [Parser tests](src/test/kotlin/com/github/ycyz/starrocks/datagrip/StarRocksParsingTest.kt) · [SQL fixtures](src/testData/sql) · [StarRocks SQL reference](https://docs.starrocks.io/docs/sql-reference/sql-statements/)
