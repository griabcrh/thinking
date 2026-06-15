package com.mindforge.llm;

import lombok.Builder;
import lombok.Data;
import lombok.Singular;

import java.util.Map;

/**
 * LLM 调用请求。vars 承载模板入参（场景、原始想法、历史、本轮回答、锚点等）。
 */
@Data
@Builder
public class LlmRequest {

    private PromptTemplate template;

    @Singular("var")
    private Map<String, Object> vars;

    /** 覆盖模板默认温度；为 null 时用 template.defaultTemperature。 */
    private Double temperature;

    /** 幂等键（§18.2），用于流式断点续传去重。 */
    private String idempotencyKey;

    public double effectiveTemperature() {
        return temperature != null ? temperature : template.getDefaultTemperature();
    }

    public Object var(String key) {
        return vars == null ? null : vars.get(key);
    }

    public String varStr(String key) {
        Object v = var(key);
        return v == null ? "" : String.valueOf(v);
    }
}
