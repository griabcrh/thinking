package com.mindforge.probe.model;

import lombok.AllArgsConstructor;
import lombok.Getter;

/**
 * 可解析硬约束（§6.1）——确定性判定，不依赖 LLM。题面中「至少 N 条」「一句话」等落到这里。
 */
@Getter
@AllArgsConstructor
public class HardConstraint {

    public enum Rule {
        SINGLE_SENTENCE,      // 单句
        NON_EMPTY,            // 非空
        MIN_ITEMS,            // 至少 arg 条（按换行/分号/逗号切分）
        HAS_OBJECT_AND_GOAL,  // 含对象与目标（轻量启发式）
        LABELED_PAIRS         // 逐条标注（形如 "x: 事实" 的成对标注，至少 arg 对）
    }

    private final Rule rule;
    private final int arg;

    public static HardConstraint of(Rule rule) {
        return new HardConstraint(rule, 0);
    }

    public static HardConstraint of(Rule rule, int arg) {
        return new HardConstraint(rule, arg);
    }
}
