# SaaSOps-Java — B2B SaaS 多 Agent 技术支持与订阅运营运行时（Java 21）

面向 B2B SaaS 企业客户的云端多 Agent 编排运行时（**Java 21 + Spring Boot 3.5 + LangChain4j 1.12 + 官方 MCP Java SDK + Spring Data Redis**），与 Python 版本 [SaaSOps](https://github.com/LJLW1/SaaSOps) 业务架构对齐，打通 **API/429 排障、订阅计费、企业治理（SSO/RBAC/SLA）、并发锁与防重放、双向 MCP 及 HTTP 202 异步评测**全链路。

## 核心架构与工程亮点

1. **三路意图融合与 B2B SaaS 实体抽取（24 类意图）**
   - 融合 **LLM Few-shot** + **在线 `BAAI/bge-m3` Embedding**（超时/故障自动整次切回本地 n-gram 空间，避免向量空间混用）+ **细粒度关键词规则**。
   - 覆盖 24 类业务意图（含 `SAAS_API_INTEGRATION`、`SAAS_RATE_LIMIT`、`SAAS_SUBSCRIPTION_PLAN`、`SAAS_SSO_RBAC`、`SAAS_SLA_INCIDENT` 5 类 B2B SaaS 专属意图），自动抽取 `tenant_id`、`endpoint`、`plan_tier`、`error_code`（含 `429`）等结构化实体。

2. **5 类角色多 Agent 与 Java 21 虚拟线程并行编排**
   - 通过声明式 `AgentProfile`（`profiles.json`）严格隔离 **General / Technical / Billing / Enterprise（SSO/RBAC/SLA）/ Escalation** 5 类角色契约与独立工具白名单（`RegistryToolProvider`）。
   - 对“429 限流 + 升级企业版 + 开通 Okta SSO”等复合诉求，利用 **Java 21 `Executors.newVirtualThreadPerTaskExecutor()`** 主辅多 Agent 并行推理并通过 `ResponseComposer` 统一整合；专业 Agent 失败自动降级 `GeneralAgent`（已触发写工具时禁止自动重做），支持 Markdown SOP Skills 热加载。

3. **Agentic RAG 与官方 MCP Java SDK 双向接入**
   - 基于 LangChain4j `AiServices + ToolProvider` 将知识检索重构为 Agent 自主调用工具（每轮最多 4 次顺序工具调用），结合 **BM25 + 384 维本地 `all-MiniLM-L6-v2` / Chroma 混合召回**、独立句子切片（500 Unicode 码点上限 / 80 重叠）及 `document_id` 幂等覆盖更新。
   - 基于官方 **`io.modelcontextprotocol.sdk:mcp-core:0.16.0`** 双向实现 MCP Client（Streamable HTTP / stdio、角色白名单、分页发现与自动重连）与 `/mcp` Server（暴露 `search_local_knowledge` 与 `saasops://knowledge/stats`）。
   - **生产级工具治理**：JSON Schema 参数校验、带代次的熔断器（`CircuitBreaker`）、脱敏 `tool_traces`（Redis 存 7 天 / 最近 200 条）；写工具默认关闭，执行前将 `tool_outcome_unknown` / `retryable=false` 回执预持久化到 Redis，防止进程崩溃或超时后重放副作用。

4. **高并发会话可靠性与跨租户隔离**
   - 基于 Spring Data Redis 实现 **同会话可续租分布式锁**、**50 秒总预算**、**24 小时幂等防重回执**（同 `client_request_id` 不同消息返回 `HTTP 409 Conflict`）。
   - 后台记忆摘要压缩采用 **锁外生成 + 快照比对 + Redis Lua 原子提交**，不阻塞主聊天链路且保护并发新增消息；`ConversationState` 检测 `tenant_id` 切换后自动清理旧租户实体槽位。

5. **滑动窗口降权熔断、异步评测与可观测性**
   - `PerformanceMonitor` 基于 **300s / 50 次滑动窗口**与 Z-score 监控动态计算 `monitor_penalty`，异常专业 Agent 自动进入冷却降权，冷却结束后通过单请求探测（Probing）安全恢复。
   - 评测中心支持 **HTTP 202 异步作业** + 独立隔离的 `AgentOrchestrator` / 工具注册表（不污染线上状态）+ 4 维度 `LLMJudge`（Few-shot 校准）+ 同 `suite_id` 回归基线检测；集成 **Micrometer + Prometheus** 与 **Bearer Token 角色鉴权**。

## 快速开始

环境要求：**JDK 21+**、**Maven 3.9+**、**Redis 7**（可选 Docker Compose 启动 Chroma / Prometheus / Nginx）。

```bash
# 1. 运行全部 JUnit 5 单元与集成测试（无需外部 API Key）
mvn test

# 2. 启动 Redis 并本地运行服务
cp .env.example .env
docker compose up -d redis

export SPRING_PROFILES_ACTIVE=deepseek   # 或 anthropic
export DEEPSEEK_API_KEY=your_api_key
export REDIS_PORT=6380
export REDIS_PASSWORD=saasops123
mvn spring-boot:run
```

## 项目结构

```text
src/main/java/com/saasops/
├── agent/        # 5 类 AgentProfile、EnterpriseAgent、虚拟线程并行 Orchestrator、ResponseComposer
├── api/          # REST API (/chat, /search, /knowledge, /eval/run, /mcp, Swagger/OpenAPI)
├── chat/         # ChatService（Redis 锁续租、24h 幂等 409、写工具预回执）与 CLI 模式
├── evaluation/   # HTTP 202 异步评测、隔离编排器、4 维 LLMJudge、suite_id 回归基线
├── integration/  # 官方 MCP Java SDK Client（Streamable HTTP / stdio）
├── intent/       # 三路意图融合（24 类含 5 类 B2B SaaS）、BGE-M3 + 本地 n-gram 回退
├── knowledge/    # Unicode 切片、document_id 幂等更新、BM25 + MiniLM/Chroma 混合检索
├── llm/          # LangChain4j Anthropic/DeepSeek 适配、PromptBudget、LlmMetrics
├── memory/       # 三级记忆、Redis Lua 原子压缩、跨租户 ConversationState 隔离
├── monitor/      # 300s/50 次滑动窗口降权、单探针恢复、Z-score 异常告警
├── security/     # Bearer Token 用户/管理员角色鉴权过滤
└── tool/         # ToolRegistry、JSON Schema 校验、带代次熔断、Enterprise/Tech/Billing 角色工具
```
