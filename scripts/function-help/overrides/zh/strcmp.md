# strcmp

按字典顺序比较两个字符串。相等返回 0，lhs 排在 rhs 前面返回 -1，排在后面返回 1。任一参数为 NULL 时返回 NULL。

## 语法

```sql
INT strcmp(VARCHAR lhs, VARCHAR rhs)
```

## 示例

```sql
SELECT strcmp('test1', 'test1'); -- 0
SELECT strcmp('test1', 'test2'); -- -1
SELECT strcmp('test2', 'test1'); -- 1
```
