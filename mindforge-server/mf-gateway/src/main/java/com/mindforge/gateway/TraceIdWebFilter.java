package com.mindforge.gateway;

import org.springframework.core.Ordered;
import org.springframework.core.annotation.Order;
import org.springframework.stereotype.Component;
import org.springframework.web.server.ServerWebExchange;
import org.springframework.web.server.WebFilter;
import org.springframework.web.server.WebFilterChain;
import reactor.core.publisher.Mono;

import java.util.UUID;

/**
 * 单体内置网关能力（§1 中等并发单体内置）。M1 仅做 traceId 注入；
 * 鉴权/限流/路由后续在此 WebFilter 链补全（生产可拆出 Spring Cloud Gateway）。
 */
@Component
@Order(Ordered.HIGHEST_PRECEDENCE)
public class TraceIdWebFilter implements WebFilter {

    public static final String TRACE_ID = "traceId";

    @Override
    public Mono<Void> filter(ServerWebExchange exchange, WebFilterChain chain) {
        String traceId = UUID.randomUUID().toString().replace("-", "").substring(0, 16);
        exchange.getAttributes().put(TRACE_ID, traceId);
        exchange.getResponse().getHeaders().add("X-Trace-Id", traceId);
        return chain.filter(exchange)
                .contextWrite(ctx -> ctx.put(TRACE_ID, traceId));
    }
}
