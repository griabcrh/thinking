package com.mindforge.web;

import com.mindforge.auth.JwtService;
import lombok.RequiredArgsConstructor;
import org.springframework.core.MethodParameter;
import org.springframework.http.HttpHeaders;
import org.springframework.stereotype.Component;
import org.springframework.web.reactive.BindingContext;
import org.springframework.web.reactive.result.method.HandlerMethodArgumentResolver;
import org.springframework.web.server.ServerWebExchange;
import reactor.core.publisher.Mono;

/**
 * {@link CurrentUserId} 解析器：集中解析「当前用户是谁」。
 * 优先校验 {@code Authorization: Bearer <jwt>}（{@link JwtService} 验签），通过则取其主体；
 * 否则回退 X-User-Id 头（直连联调），再缺省 u1。生产由网关验签后注入，逻辑仍集中此一处。
 */
@Component
@RequiredArgsConstructor
public class CurrentUserIdArgumentResolver implements HandlerMethodArgumentResolver {

    private static final String USER_HEADER = "X-User-Id";
    private static final String BEARER_PREFIX = "Bearer ";
    private static final String DEFAULT_USER = "u1";

    private final JwtService jwtService;

    @Override
    public boolean supportsParameter(MethodParameter parameter) {
        return parameter.hasParameterAnnotation(CurrentUserId.class)
                && parameter.getParameterType() == String.class;
    }

    @Override
    public Mono<Object> resolveArgument(MethodParameter parameter, BindingContext bindingContext,
                                        ServerWebExchange exchange) {
        HttpHeaders headers = exchange.getRequest().getHeaders();
        // 1) 优先 Bearer JWT 验签
        String auth = headers.getFirst(HttpHeaders.AUTHORIZATION);
        if (auth != null && auth.startsWith(BEARER_PREFIX)) {
            String uid = jwtService.verify(auth.substring(BEARER_PREFIX.length()));
            if (uid != null && !uid.isBlank()) {
                return Mono.just(uid);
            }
        }
        // 2) 回退 X-User-Id（联调直连），再缺省
        String userId = headers.getFirst(USER_HEADER);
        return Mono.just(userId == null || userId.isBlank() ? DEFAULT_USER : userId);
    }
}
