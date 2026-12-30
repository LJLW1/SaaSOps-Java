package com.saasops.saas;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.saasops.agent.*;
import com.saasops.config.SaasOpsProperties;
import com.saasops.intent.IntentCategory;
import com.saasops.intent.IntentEmbedding;
import com.saasops.intent.IntentRecognizer;
import com.saasops.intent.IntentResult;
import com.saasops.knowledge.KnowledgeBaseService;
import com.saasops.knowledge.SemanticKnowledgeIndex;
import com.saasops.llm.LlmGateway;
import com.saasops.memory.ConversationState;
import com.saasops.tool.RoleToolRegistration;
import com.saasops.tool.ToolRegistry;
import com.saasops.trace.RequestTraceStore;
import dev.langchain4j.data.segment.TextSegment;
import dev.langchain4j.store.embedding.EmbeddingStore;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.springframework.beans.factory.support.DefaultListableBeanFactory;
import org.springframework.core.ResolvableType;

import java.nio.file.Path;
import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

class SaasScenarioTest {

    private final ObjectMapper mapper = new ObjectMapper();

    private IntentRecognizer offlineRecognizer() {
        LlmGateway failingLlm = (system, user, temp, maxTokens) -> {
            throw new IllegalStateException("offline_test");
        };
        IntentEmbedding localEmbedding = new IntentEmbedding("local", "", mapper);
        return new IntentRecognizer(failingLlm, mapper, localEmbedding);
    }

    private BaseAgent stubAgent(AgentType type, String reply) {
        BaseAgent agent = mock(BaseAgent.class);
        AgentStats stats = new AgentStats();
        when(agent.type()).thenReturn(type);
        when(agent.stats()).thenReturn(stats);
        when(agent.handle(any())).thenReturn(
                new AgentResponse(type, reply, true, 0.92, 12, false, "", true, false, false, "")
        );
        return agent;
    }

    @Test
    void recognizesSaasIntentsAndExtractsTenantEndpointPlanEntities() {
        IntentRecognizer recognizer = offlineRecognizer();

        IntentResult rateLimit = recognizer.recognize("租户 acme-prod 调用 /v1/chat 一直报 429 限流，触发 Rate Limit 怎么办？", List.of());
        assertEquals(IntentCategory.SAAS_RATE_LIMIT, rateLimit.intent());
        assertEquals("technical", rateLimit.intentGroup());
        assertTrue(rateLimit.entities().get("tenant_id").contains("acme-prod"));
        assertTrue(rateLimit.entities().get("endpoint").contains("/v1/chat"));
        assertTrue(rateLimit.entities().get("error_code").contains("429"));

        IntentResult sso = recognizer.recognize("我们租户 acme-prod 是企业版，想开通 Okta SAML SSO 和 RBAC 审计日志", List.of());
        assertEquals(IntentCategory.SAAS_SSO_RBAC, sso.intent());
        assertEquals("enterprise", sso.intentGroup());
        assertTrue(sso.entities().get("tenant_id").contains("acme-prod"));
        assertFalse(sso.entities().get("plan_tier").isEmpty());

        IntentResult plan = recognizer.recognize("Pro 套餐升级企业版按月差价怎么算？想增购席位", List.of());
        assertEquals(IntentCategory.SAAS_SUBSCRIPTION_PLAN, plan.intent());
        assertEquals("billing", plan.intentGroup());
    }

    @Test
    void enterpriseProfileAndRoleToolsStayScopedToEnterpriseRole() {
        AgentProfiles profiles = AgentProfiles.defaults();
        AgentProfile enterprise = profiles.forType(AgentType.ENTERPRISE);
        assertNotNull(enterprise);
        assertEquals(0.1, enterprise.temperature());
        assertEquals(1200, enterprise.maxOutputTokens());
        assertTrue(enterprise.toolScope().contains("check_enterprise_governance"));
        assertTrue(enterprise.toolScope().contains("evaluate_sla_tier"));

        ToolRegistry registry = new ToolRegistry(mapper);
        new RoleToolRegistration(registry).register();

        AgentRequest req = AgentRequest.of(
                "租户 acme-prod 咨询 Enterprise 套餐 SLA 和 Okta SSO",
                "u1", "c1", "", List.of(),
                new IntentResult(IntentCategory.SAAS_SSO_RBAC, 0.9, com.saasops.intent.UrgencyLevel.MEDIUM, "enterprise",
                        Map.of("tenant_id", List.of("acme-prod"), "plan_tier", List.of("Enterprise")),
                        "", 1, Map.of(), "local-ngram")
        );

        var gov = registry.call("check_enterprise_governance", Map.of("idp_provider", "Okta", "feature", "sso_rbac"), "enterprise", req);
        assertTrue(gov.success());
        assertEquals(false, ((Map<?, ?>) gov.data()).get("idp_mutated"));

        var deniedForBilling = registry.call("check_enterprise_governance", Map.of("idp_provider", "Okta"), "billing", req);
        assertFalse(deniedForBilling.success());

        var sla = registry.call("evaluate_sla_tier", Map.of(), "enterprise", req);
        assertTrue(sla.success());
        assertEquals("99.95%", ((Map<?, ?>) sla.data()).get("uptime_sla"));

        var code429 = registry.call("lookup_error_code", Map.of("error_code", "429"), "technical", req);
        assertTrue(code429.success());
        assertTrue(String.valueOf(((Map<?, ?>) code429.data()).get("meaning")).contains("速率限制"));
    }

    @Test
    void compoundSaasRequestRunsTechnicalBillingAndEnterpriseInParallelViaVirtualThreads() {
        AgentOrchestrator orchestrator = new AgentOrchestrator(
                offlineRecognizer(),
                Map.of(
                        AgentType.GENERAL, List.of(stubAgent(AgentType.GENERAL, "通用答复")),
                        AgentType.TECHNICAL, List.of(stubAgent(AgentType.TECHNICAL, "429 限流排查步骤")),
                        AgentType.BILLING, List.of(stubAgent(AgentType.BILLING, "企业版升级按天折算差价")),
                        AgentType.ENTERPRISE, List.of(stubAgent(AgentType.ENTERPRISE, "Okta SAML SSO 前置清单")),
                        AgentType.ESCALATION, List.of(stubAgent(AgentType.ESCALATION, "P0 升级摘要"))
                ),
                new RequestTraceStore()
        );

        AgentRequest request = AgentRequest.of(
                "租户 acme-prod 的 /v1/chat 报 429 限流，同时想升级企业版并开通 Okta SSO",
                "u-saas", "conv-saas-1", "", List.of()
        );
        OrchestratorResult result = orchestrator.run(request);
        assertEquals("success", result.status());
        assertTrue(result.agentTypes().contains(AgentType.TECHNICAL));
        assertTrue(result.agentTypes().contains(AgentType.BILLING));
        assertTrue(result.agentTypes().contains(AgentType.ENTERPRISE));
        assertEquals(3, result.agentTypes().size());
    }

    @Test
    void switchingTenantClearsStaleCrossTenantEntities() {
        Map<String, Object> turn1 = ConversationState.merge(
                Map.of(),
                Map.of("tenant_id", List.of("acme-prod"), "endpoint", List.of("/v1/chat"), "plan_tier", List.of("Pro")),
                "technical",
                "租户 acme-prod 的 /v1/chat 触发 429 限流",
                "req-1"
        );
        Map<String, Object> turn2 = ConversationState.merge(
                turn1,
                Map.of("tenant_id", List.of("globex-eu")),
                "enterprise",
                "换个租户 globex-eu 咨询 SSO 配置",
                "req-2"
        );
        @SuppressWarnings("unchecked")
        Map<String, List<String>> entities = (Map<String, List<String>>) turn2.get("entities");
        assertEquals(List.of("globex-eu"), entities.get("tenant_id"));
        assertTrue(entities.getOrDefault("endpoint", List.of()).isEmpty());
        assertTrue(entities.getOrDefault("plan_tier", List.of()).isEmpty());
    }

    @Test
    void seedsB2bSaasKnowledgeDocumentsForHybridSearch(@TempDir Path dir) {
        SaasOpsProperties props = new SaasOpsProperties();
        props.getStorage().setKnowledgePath(dir.resolve("kb.json").toString());
        DefaultListableBeanFactory bf = new DefaultListableBeanFactory();
        KnowledgeBaseService kb = new KnowledgeBaseService(
                props,
                new SemanticKnowledgeIndex(
                        bf.getBeanProvider(dev.langchain4j.model.embedding.EmbeddingModel.class),
                        bf.getBeanProvider(ResolvableType.forClassWithGenerics(EmbeddingStore.class, TextSegment.class))
                ),
                mapper
        );
        kb.init();
        assertTrue(kb.docCount() >= 10);
        assertFalse(kb.search("429 限流 Retry-After 指数退避", 3).isEmpty());
        assertFalse(kb.search("Enterprise SAML SSO RBAC", 3).isEmpty());
    }
}
