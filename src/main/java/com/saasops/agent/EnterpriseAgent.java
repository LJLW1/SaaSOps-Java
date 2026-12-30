package com.saasops.agent;

import com.saasops.skill.SkillManager;

public class EnterpriseAgent extends BaseAgent {

    public EnterpriseAgent(AgentAiService aiService, SkillManager skillManager) {
        super(aiService, skillManager);
    }

    @Override
    public AgentType type() {
        return AgentType.ENTERPRISE;
    }

    @Override
    protected String systemPrompt() {
        return "你是 B2B SaaS 企业治理与合规专家。专注多租户 SSO（SAML 2.0 / OIDC）、RBAC 权限模型、审计日志、IP 白名单及 SLA 等级评估；不直接修改生产 IdP 或租户配置。";
    }
}
