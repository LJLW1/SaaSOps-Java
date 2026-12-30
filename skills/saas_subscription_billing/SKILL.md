---
name: saas-subscription-billing
description: B2B SaaS subscription upgrades, seat add-ons, and proration billing guidance SOP.
triggers: [升级企业版, 套餐, 订阅, 增购席位, 差价, enterprise, pro]
roles: [billing]
---
# B2B SaaS 订阅升级与席位计费 SOP

1. 明确区分 Free / Pro / Enterprise 套餐配额差异，先核对租户 ID、当前套餐、目标席位数和计费周期（月付/年付）。
2. 如客户给出两笔账单金额，使用 `compare_amounts` 计算差值，同时声明仅作算术参考、不替代正式账单核验。
3. 套餐即时升级按剩余计费周期折算差价（Proration）；涉及大额企业合同、开票作废或真实退款，必须明确交由人工财务/客户经理复核。
