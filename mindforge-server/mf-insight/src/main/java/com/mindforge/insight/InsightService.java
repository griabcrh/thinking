package com.mindforge.insight;

import com.mindforge.common.stream.StreamEvent;
import com.mindforge.llm.LlmProvider;
import com.mindforge.llm.LlmRequest;
import com.mindforge.llm.PromptTemplate;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import reactor.core.publisher.Flux;
import reactor.core.publisher.Mono;

import java.util.Map;
import java.util.concurrent.atomic.AtomicLong;

/**
 * 穿透分析（§3.5，P1）。对当前议题产出结构化洞察（核心分析→关键发现→压缩结论→可行建议）。
 * 高成本、受配额限制（配额校验由调用方在 mf-llm 令牌桶完成）。M1 桩。
 */
@Service
@RequiredArgsConstructor
public class InsightService {

    private final LlmProvider llm;

    public Flux<StreamEvent> stream(String sessionContext) {
        AtomicLong seq = new AtomicLong();
        LlmRequest req = LlmRequest.builder()
                .template(PromptTemplate.INSIGHT)
                .var("context", sessionContext == null ? "" : sessionContext)
                .build();
        Flux<StreamEvent> tokens = llm.streamTokens(req)
                .map(t -> StreamEvent.token(seq.getAndIncrement(), t));
        Mono<StreamEvent> done = Mono.fromSupplier(
                () -> StreamEvent.of(seq.getAndIncrement(), StreamEvent.DONE, Map.of()));
        return Flux.concat(tokens, done.flux());
    }
}
