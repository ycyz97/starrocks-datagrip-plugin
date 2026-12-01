# json_pretty

将 JSON 文档格式化为便于阅读的字符串，使用换行和空格缩进，输出中的对象键按字母顺序排列。

## 语法与参数

```sql
json_pretty(json_object_expr)
```

`json_object_expr` 可以是 JSON 列、有效 JSON 字符串或 PARSE_JSON 等函数生成的 JSON 对象。支持对象、数组、字符串、数字、布尔值和 JSON null。输入为 SQL NULL 时返回 NULL。

## 示例

```sql
SELECT json_pretty('{"b": 2, "a": 1}');
```
