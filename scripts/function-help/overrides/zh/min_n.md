# min_n

返回表达式中最小的 n 个值，以数组形式返回。自 v4.0 起支持。

## 语法

```sql
MIN_N(expr, n)
```

## 参数

- `expr`：可排序类型的表达式，支持 STRING、BOOLEAN、DATE、DATETIME 和数值类型。
- `n`：大于 0 的 INTEGER 字面量，最大为 10000。

## 返回值

数组元素类型与输入表达式类型相同。忽略 NULL；所有值均为 NULL 时返回空数组。可用值少于 n 个时返回全部值。

## 示例

```sql
SELECT MIN_N(score, 3) FROM scores;
SELECT subject, MIN_N(score, 2) FROM scores GROUP BY subject;
SELECT MIN_N(name, 3) FROM products;
```
