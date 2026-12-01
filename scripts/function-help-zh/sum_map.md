# sum_map

将多行 MAP 中相同键对应的数值求和，返回包含所有不同键和累计值的 MAP。返回 MAP 的键和值类型与输入相同。

## 语法与参数

```sql
sum_map(map_expr)
```

`map_expr` 的值类型必须为数值类型：TINYINT、SMALLINT、INT、BIGINT、LARGEINT、FLOAT 或 DOUBLE。

## NULL 处理

- 跳过整个值为 NULL 的 MAP，空 MAP 不贡献任何条目。
- 忽略值为 NULL 的条目，即使键也为 NULL。
- 保留键为 NULL 且值非 NULL 的条目，并将它们归入同一个 NULL 键求和。

## 示例

```sql
SELECT sum_map(counters) FROM (
    VALUES (map{1:10, 2:20}), (map{1:5, 3:15}), (NULL)
) AS t(counters);
-- {1:15, 2:20, 3:15}
```
