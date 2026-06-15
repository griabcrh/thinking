package com.mindforge.llm;

import lombok.Getter;

/**
 * §16 LLM Prompt 模板族（版本化）。固化脚本（分支 A）不使用任何「出题」模板，
 * 只用 {@link #DEPTH_SCORE} 给答案评分。
 */
@Getter
public enum PromptTemplate {

    PROBING("probing.v1", 0.7),            // 分支 B 追问（流式）
    DEPTH_SCORE("depth_score.v1", 0.2),    // D1–D5 评分（低温度保一致性）
    FRAMEWORK_PICK("framework_pick.v1", 0.3),
    STRUCTURE("structure.v1", 0.4),        // ④ 结构化
    ROLE_VIEW("role_view.v1", 0.5),        // 角色视角揭晓
    PPT_OUTLINE("ppt_outline.v1", 0.4),
    REVERSE("reverse.v1", 0.7),            // ⑤ 反向质疑
    INSIGHT("insight.v1", 0.4),
    MICROTRAIN("microtrain.v1", 0.4);      // 救火微训练出题

    private final String code;
    private final double defaultTemperature;

    PromptTemplate(String code, double defaultTemperature) {
        this.code = code;
        this.defaultTemperature = defaultTemperature;
    }
}
