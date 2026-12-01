# schema

返回当前会话使用的数据库名称。SCHEMA 是 DATABASE 的别名。

## 语法

```sql
SCHEMA()
```

## 参数

无参数。

## 返回值

返回 VARCHAR 类型的当前数据库名称。未选择数据库时返回空值。

## 示例

```sql
SELECT SCHEMA();
```
