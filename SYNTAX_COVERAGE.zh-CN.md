# StarRocks SQL 语法覆盖

[English](SYNTAX_COVERAGE.md)

以 StarRocks 4.1 为基准。`[x]` 表示列出的写法已有支持，`[ ]` 表示尚未支持或待核对。已知的编辑器限制列在对应条目中。

## 查询与表达式

- [x] `SELECT` 核心子句、子查询和 CTE，包括递归 CTE。
- [x] JOIN、派生表、`LATERAL UNNEST`、`SEMI JOIN`、`ANTI JOIN` 和 `ASOF JOIN`。
- [x] 方括号 JOIN Hint。`[SHUFFLE]`、`[BROADCAST]` 已通过编辑器检查。
- [x] `UNION`、`INTERSECT`、`EXCEPT`、`MINUS`，支持显式 `DISTINCT`。
- [x] 窗口定义、分析函数、窗口帧、`QUALIFY`、`GROUPING SETS`、`ROLLUP` 和 `CUBE`。
- [x] `CASE`、`CAST`、`IN`、`BETWEEN`、`LIKE`、`REGEXP`、数组和复杂类型。聚合函数支持 `FILTER (WHERE ...)`。
- [x] `LIMIT n OFFSET m` 和 `LIMIT m, n`。
- [x] `PIVOT` 支持聚合函数及输入列解析，覆盖聚合参数和单列、多列 `FOR`。输出列引用待核对。
- [x] `SELECT * EXCLUDE (...)` 和 `SELECT * EXCEPT (...)`。
- [x] 查询源表的分区选择、`SAMPLE` 和 Iceberg `FOR VERSION AS OF`。
- [x] `FROM FILES(...)` 和 `DESC FILES(...)` 可解析。编辑器仍会将 `FROM FILES(...)` 报为未知函数。
- [x] `TRANSLATE TRINO` 可识别语句及其中的 SQL 文本，翻译由 StarRocks 执行。

## 表、索引与 DML

- [x] CREATE TABLE、CTAS、CREATE TABLE LIKE。CTAS 支持显式列名列表。
- [x] 当前文法列出的 OLAP 和外表引擎变体。
- [x] Key 模型、单列和多列表达式分区、分布、桶、Rollup、索引、生成列和属性。
- [x] `DROP TABLE`、`DROP TEMPORARY TABLE`、`TRUNCATE TABLE`。
- [x] `CREATE INDEX`、`DROP INDEX`，支持 GIN 索引和内联索引参数。
- [x] `CAST(... AS DECIMAL256(...))`。
- [x] INSERT、INSERT OVERWRITE、UPDATE、DELETE、MERGE。INSERT 支持标签、属性、临时分区、`BY NAME`、`VALUES (DEFAULT)` 和 `INSERT INTO FILES`。DELETE 支持分区、`USING` 和 CTE。
- [x] ALTER TABLE。支持逗号分隔动作、重命名与注释、分区与分桶、表达式分区合并、列与 STRUCT 字段、Rollup、索引、表属性、SWAP、Compaction 和持久化索引删除。
- [x] CANCEL ALTER TABLE。
- [x] REFRESH EXTERNAL TABLE。
- [x] SHOW [FULL] TABLES 和 SHOW [FULL] COLUMNS/FIELDS，支持命名空间、LIKE 和 WHERE 分支。
- [x] SHOW ALTER TABLE、SHOW TEMPORARY TABLES/PARTITIONS。
- [ ] 缺失/待核对 — SHOW DELETE、SHOW DYNAMIC PARTITION TABLES、SHOW INDEX、SHOW TABLET。

## 数据库、Catalog、视图与物化视图

- [x] CREATE/ALTER/DROP DATABASE 或 SCHEMA，以及 USE。
- [x] SHOW CREATE DATABASE。
- [ ] 缺失/待核对 — SHOW DATA。
- [x] CREATE/ALTER/DROP CATALOG、SHOW CATALOGS、SHOW CREATE CATALOG。
- [x] SET CATALOG，支持标识符、反引号标识符和字符串目标。标识符目标保留 Catalog 引用。
- [x] CREATE/ALTER/DROP VIEW、SHOW CREATE VIEW。
- [x] 物化视图的创建、修改、删除、刷新和常用 SHOW 命令。覆盖多列分区、随机分布、定时和增量刷新及重命名。
- [x] CANCEL REFRESH MATERIALIZED VIEW。
- [x] SHOW ALTER MATERIALIZED VIEW。

## 函数、资源、存储卷与字典

- [x] `CREATE FUNCTION` 可解析 Java 和 SQL UDF 定义。SQL UDF 的参数引用在 `RETURNS` 中仍可能被报为无法解析。
- [x] DROP FUNCTION。
- [ ] 待核对 — 目标版本是否提供 SHOW CREATE FUNCTION。
- [x] `SHOW FUNCTIONS` 支持 `FULL`、`BUILTIN` 和 `GLOBAL` 变体。
- [x] CREATE/ALTER/DROP RESOURCE、SHOW RESOURCES。
- [x] Resource Group 的创建、修改、删除和查询，包括 `SHOW USAGE RESOURCE GROUPS`。
- [x] Storage Volume 的创建、修改、删除、查询和设置默认存储卷。
- [x] Dictionary 的创建、删除、查询、刷新和取消刷新。

## 账户与权限

- [x] 用户与角色的创建、修改和删除，`SET PASSWORD`、`SET ROLE` 和 `SET DEFAULT ROLE`。
- [x] `GRANT`、`REVOKE`、`SHOW GRANTS`（含 `FOR`）、`SHOW ROLES` 和 `SHOW USERS`。
- [ ] 缺失 — `EXECUTE AS`、`SHOW AUTHENTICATION`、`SHOW PROPERTY`。

## 导入、导出与任务

- [x] Broker Load、CANCEL LOAD。Broker Load 支持列映射、路径列、过滤、负载模式和分区分支。
- [x] CREATE、ALTER ROUTINE LOAD。Routine Load 支持列映射、过滤、分区、删除条件和常用生命周期控制。
- [x] `SUBMIT TASK` 支持 INSERT、CTAS、`CACHE SELECT`、定时调度和任务属性。
- [x] EXPORT、CANCEL EXPORT。EXPORT 支持分区、列列表和 Broker 属性。
- [x] SHOW LOAD、SHOW LOAD WARNINGS。
- [ ] 缺失/待核对 — ALTER LOAD、SHOW TRANSACTION。
- [x] ALTER TASK、DROP TASK。
- [x] PAUSE、RESUME、STOP ROUTINE LOAD。
- [x] SHOW ROUTINE LOAD、SHOW ROUTINE LOAD TASK。
- [x] CREATE/ALTER/DROP PIPE。
- [x] SUSPEND/RESUME PIPE、RETRY FILE、SHOW PIPES。

## 统计信息

- [x] `ANALYZE TABLE`，包括带 `WITH ... BUCKETS` 的直方图更新。
- [x] 通过 SHOW 文法支持 SHOW ANALYZE STATUS、SHOW STATS META。
- [ ] 缺失 — `CREATE ANALYZE`、`DROP ANALYZE`、`DROP STATS`、`KILL ANALYZE` 和 `SHOW ANALYZE JOB`。

## 备份与恢复

- [x] `BACKUP`、`RESTORE`、`RECOVER`，以及备份和恢复的查询、取消命令。
- [x] Repository 的创建、删除和查询，以及 `SHOW SNAPSHOT`。
- [ ] 待核对 — 备份对象列表、分区和恢复时间戳的其他写法。

## 集群管理

- [x] 部分 `ADMIN SHOW` 命令，以及 `SHOW PROC`、`SHOW TABLE STATUS`、`SHOW COMPUTE NODES`、`ALTER SYSTEM` 和 `CANCEL DECOMMISSION`。
- [ ] 缺失 — `ADMIN SET CONFIG`、`REFRESH CONNECTIONS`，以及黑名单、文件、插件和 Tablet 或 Replica 管理命令。
- [ ] 缺失或待核对 — `SHOW RUNNING QUERIES` 和 Profile 语句。

## 会话、预处理语句与事务

- [x] `SET`、`UNSET`、`SYNC`、`EXPLAIN`、`DESCRIBE`、`SHOW [FULL] PROCESSLIST`、`SHOW VARIABLES`（含作用域和过滤条件）和 `KILL [QUERY/CONNECTION]`。
- [x] BEGIN/START TRANSACTION、COMMIT、ROLLBACK。
- [x] `PREPARE`、`EXECUTE`、`DROP PREPARE`、`DEALLOCATE PREPARE`。
- [ ] 待核对 — 事务修饰符以及官方记录的隔离级别和访问模式。

## 验证

方括号 JOIN Hint、`PIVOT` 聚合及输入列解析已通过 DataGrip 2026.3 实机检查。不存在的输入列和 `WHERE` 中的聚合仍会报错。 [解析测试](src/test/kotlin/com/github/ycyz/starrocks/datagrip/StarRocksParsingTest.kt) · [SQL 测试场景](src/testData/sql) · [StarRocks SQL 文档](https://docs.starrocks.io/docs/sql-reference/sql-statements/)
