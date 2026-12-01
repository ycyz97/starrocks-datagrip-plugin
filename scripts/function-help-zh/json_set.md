# json_set

在指定的一个或多个 JSON 路径插入或更新值，返回修改后的 JSON 文档。路径存在时替换旧值，不存在时插入新值；路径和值按从左到右的顺序处理。

## 语法

```sql
json_set(json_object_expr, json_path, value[, json_path, value] ...)
```

## 参数和注意事项

- `json_object_expr`：JSON 列或 PARSE_JSON 等函数生成的 JSON 对象。
- `json_path`：字符串形式的目标路径。不支持通配符 `*`、`**` 和数组切片（如 `[1:3]`），包含这些语法的路径更新会被忽略。
- `value`：字符串、数字、布尔值、JSON null 或 JSON 对象。

任一参数为 SQL NULL 时返回 NULL。要写入 JSON null，应使用 `parse_json('null')`。数组索引超过数组长度时追加到末尾。仅插入或仅更新可分别使用 `json_insert` 或 `json_replace`。

## 示例

```sql
SELECT json_set('{"a": 1}', '$.a', 10, '$.b', 2);
-- {"a": 10, "b": 2}
SELECT json_set('{"a": 1}', '$.b', parse_json('null'));
```
