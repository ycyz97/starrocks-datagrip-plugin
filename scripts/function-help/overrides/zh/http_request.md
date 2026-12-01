# http_request

执行 HTTP 请求，将响应作为 JSON 字符串返回。支持命名参数和位置参数。

## 语法

```sql
http_request(url [, method [, body [, headers [, timeout_ms [, ssl_verify [, username [, password]]]]]]])
```

## 参数

- `url`：VARCHAR，必填，目标地址，仅支持 HTTP 和 HTTPS。
- `method`：VARCHAR，默认为 `GET`，支持 GET、POST、PUT、DELETE、HEAD、OPTIONS。
- `body`：VARCHAR，请求体，默认为空字符串。
- `headers`：VARCHAR，JSON 对象字符串格式的请求头，默认为 `'{}'`。
- `timeout_ms`：INT，超时时间，范围为 1 至 300000 毫秒，默认 30000。
- `ssl_verify`：BOOLEAN，是否验证 SSL 证书，默认 true。
- `username`、`password`：VARCHAR，HTTP Basic 认证用户名和密码，默认均为空字符串。

响应大小上限为 1 MB，重定向次数上限为 20 次。命名参数可以任意顺序传入。

## 返回值

返回 VARCHAR 类型的 JSON 字符串。成功时格式为 `{"status": HTTP状态码, "body": 响应内容}`；错误时格式为 `{"status": -1, "body": null, "error": "错误信息"}`。

## 安全配置

内置 SSRF 防护，包括 DNS 重绑定防护和重定向限制。

- `http_request_security_level`：INT，默认 3。1（TRUSTED）允许所有地址，包括私有 IP；2（PUBLIC）阻止私有 IP，允许公网主机；3（RESTRICTED）要求主机命中白名单；4（PARANOID）阻止所有请求。
- `http_request_host_allowlist_regexp`：VARCHAR，主机名白名单正则表达式，默认为空字符串。
- `http_request_ip_allowlist`：VARCHAR，逗号分隔的 IPv4 白名单，默认为空字符串。
- `http_request_allow_private_in_allowlist`：BOOLEAN，是否允许白名单中的私有 IP，默认 false。
- `http_request_ssl_verification_required`：BOOLEAN，是否强制证书验证，默认 true。启用时，用户传入的 `ssl_verify = false` 不生效。

PUBLIC 级别允许公网地址；RESTRICTED 级别仅允许白名单中的公网地址。两个级别均阻止未列入白名单的私有地址；仅当私有地址列入白名单且 `http_request_allow_private_in_allowlist=true` 时允许访问。

在相应安全级别下拦截的地址范围包括 `127.0.0.0/8`、`10.0.0.0/8`、`172.16.0.0/12`、`192.168.0.0/16`、`169.254.0.0/16`、`0.0.0.0/8`，以及 IPv6 回环地址 `::1`、链路本地地址 `fe80::/10` 和唯一本地地址 `fc00::/7`。

## 示例

```sql
SELECT http_request(url => 'https://example.com', method => 'GET');
```
