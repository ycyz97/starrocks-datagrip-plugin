# column_compressed_size

返回表中指定列压缩后的磁盘大小，单位为字节，用于存储分析和优化。

## 语法

```sql
SELECT column_compressed_size(column_name) FROM table_name [_META_];
```

## 参数

`column_name`：要获取压缩后大小的列名。

## 返回值

返回 BIGINT 类型的大小值，单位为字节。

## 使用说明

必须与 `[_META_]` 提示一起使用，通过 META_SCAN 操作符读取段文件元数据。对于复杂数据类型，递归计算所有子列的大小。

## 示例

```sql
SELECT column_compressed_size(name) AS name_compressed_size FROM products [_META_];
```
