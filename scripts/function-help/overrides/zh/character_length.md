# character_length

返回字符串的字符数。该函数是 CHAR_LENGTH 的别名。对于 UTF-8 多字节字符，按字符而不是字节计数。

## 语法

```sql
CHARACTER_LENGTH(string)
```

## 参数

`string`：要计算字符数的字符串表达式。

## 返回值

返回字符串的字符数。

## 示例

```sql
SELECT CHARACTER_LENGTH('StarRocks'); -- 9
```
