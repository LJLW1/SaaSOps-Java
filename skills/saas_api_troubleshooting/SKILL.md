---
name: saas-api-troubleshooting
description: B2B SaaS API 429 rate-limit, Webhook signature, and SDK integration troubleshooting SOP.
triggers: [429, 限流, rate limit, webhook, sdk, /v1/, /api/]
roles: [technical]
---
# B2B SaaS API 排障与 429 限流处理 SOP

1. 先核对已知实体（`tenant_id`、`endpoint`、`error_code`、`plan_tier`），不要要求客户发送完整 API Key 或私钥。
2. 遇到 `429 Too Many Requests` 时，调用 `lookup_error_code(error_code="429")`：
   - 指导客户读取 `Retry-After` 与 `X-RateLimit-Remaining` 响应头；
   - 建议客户端实现指数退避 + 随机抖动（Exponential Backoff + Jitter）与批量合并；
   - 结合当前套餐配额说明是否需升配至 Pro / Enterprise。
3. 遇到 Webhook 验签或 5xx 错误时，请客户记录 `request_id` 与发生时间，按最小复现请求定位，不得宣称已查询生产服务端日志。
