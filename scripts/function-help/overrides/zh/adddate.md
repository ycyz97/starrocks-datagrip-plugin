# adddate

向日期或日期时间添加指定的时间间隔或天数，返回计算后的日期或日期时间。ADDDATE 是 DATE_ADD 的别名。

## 语法

```sql
ADDDATE(date, INTERVAL value unit)
ADDDATE(date, days)
```

## 参数

- `date`：输入的日期或日期时间。
- `value`、`unit`：需要添加的间隔数值和时间单位。
- `days`：需要添加的整数天数。

## 返回值

添加间隔后的日期或日期时间。

## 示例

```sql
SELECT ADDDATE('2024-01-01', INTERVAL 1 MONTH);
SELECT ADDDATE('2024-01-01', 7);
```
