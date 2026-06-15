package com.mindforge.probe.model;

import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;

import java.util.List;

/**
 * 固化脚本单步（§6.1 steps_json 结构）。统一结构：题面变体 + 主考 D 维 + 硬约束 + 3 级降级。
 */
@Data
@Builder
@AllArgsConstructor
public class ProbeStep {
    private int seq;
    /** 主考 D 维（达标需该维 ≥ minDim），如 D1。 */
    private String primaryDim;
    /** 题库轮换变体（每考查点 ≥2，防背套路 §3.1）。 */
    private List<String> promptVariants;
    /** 结构化输入约束类型：single_line | list | tag_pairs。 */
    private String inputType;
    /** 可解析硬约束。 */
    private List<HardConstraint> hardConstraints;
    /** 3 级降级（更具体小问题 / 方向选项 / 填空脚手架），始终不给完整答案。 */
    private List<String> hintLadder;
}
