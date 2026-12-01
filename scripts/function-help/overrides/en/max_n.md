# max_n

Returns the n largest values from an expression as an array. Supported from v4.0.

## Syntax

```sql
MAX_N(expr, n)
```

## Parameters

- `expr`: An expression of a sortable type: STRING, BOOLEAN, DATE, DATETIME or a numeric type.
- `n`: An INTEGER literal greater than zero, up to 10000.

## Return value

Returns an array with the same element type as the input expression. NULL values are ignored. If all values are NULL, returns an empty array. If fewer than n values are available, returns all available values.

## Examples

```sql
SELECT MAX_N(score, 3) FROM scores;
SELECT subject, MAX_N(score, 2) FROM scores GROUP BY subject;
SELECT MAX_N(name, 3) FROM products;
```
