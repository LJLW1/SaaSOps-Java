---
name: saas-enterprise-governance
description: Enterprise B2B SaaS tenant SSO (SAML 2.0/OIDC), RBAC, audit logs, and SLA tier governance SOP.
triggers: [sso, saml, oidc, rbac, okta, sla, 审计日志, ip白名单]
roles: [enterprise]
---
# B2B SaaS 企业治理（SSO / RBAC / SLA）SOP

1. 先调用 `check_enterprise_governance` 确认租户 ID、套餐等级和 IdP 类型（Okta / Azure AD / 飞书等）。
2. 明确安全红线：禁止客户在聊天中发送 SAML 私钥、IdP Client Secret 或超级管理员密码；只收集 Metadata URL / Entity ID。
3. 如涉及可用性或故障响应承诺，调用 `evaluate_sla_tier` 给出套餐对应的 SLA 时效边界，不擅自承诺违约赔付或直接修改生产权限。
