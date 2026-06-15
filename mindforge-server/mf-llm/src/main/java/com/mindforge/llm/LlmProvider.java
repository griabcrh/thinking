package com.mindforge.llm;

import reactor.core.publisher.Flux;
import reactor.core.publisher.Mono;

/**
 * LLM 厂商抽象（§15）。M1 由 {@code StubLlmProvider} 实现；
 * 接真实厂商时新增实现并由 Nacos/配置切换，业务层（mf-scoring 等）不感知。
 *
 * <p>架构红线（§3）：除本层外，任何模块不得自行直连 LLM；所有「打分」必须经 mf-scoring。
 */
public interface LlmProvider {

    /** 厂商标识，用于降级路由与成本核算。 */
    String name();

    /** 非流式调用（评分 / 分类 / 结构化等机器消费场景），返回完整文本（通常为 JSON）。 */
    Mono<String> complete(LlmRequest request);

    /** 流式调用（追问 / 大纲 / 反向质疑等），逐 token 下发。 */
    Flux<String> streamTokens(LlmRequest request);
}
