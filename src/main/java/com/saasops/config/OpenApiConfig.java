package com.saasops.config;

import io.swagger.v3.oas.models.OpenAPI;
import io.swagger.v3.oas.models.info.Info;
import io.swagger.v3.oas.models.info.License;
import io.swagger.v3.oas.models.servers.Server;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

import java.util.List;

@Configuration
public class OpenApiConfig {

    @Bean
    public OpenAPI saasOpsOpenAPI() {
        return new OpenAPI()
                .info(new Info()
                        .title("SaaSOps Java API")
                        .version("0.1.0")
                        .description("SaaSOps Java B2B SaaS 多 Agent 技术支持与订阅运营运行时接口文档，支持 /chat、/search、知识库、MCP、监控与异步评测。")
                        .license(new License().name("MIT")))
                .servers(List.of(
                        new Server().url("http://localhost:8080").description("Local Java App"),
                        new Server().url("http://localhost:8081").description("Local Nginx Proxy")
                ));
    }
}
