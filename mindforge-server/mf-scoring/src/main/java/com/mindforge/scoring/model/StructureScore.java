package com.mindforge.scoring.model;

import lombok.Builder;
import lombok.Data;

/**
 * 打分源 B 的输出（§8 / §3.3）。结构类指标统一用比例。
 */
@Data
@Builder
public class StructureScore {
    /** 标题=结论句的比例（结论先行度） */
    private double leadConclusionRatio;
    /** 论据条数总计 */
    private int evidenceCount;
    /** 含数据/事实的论据比例（论据充分度） */
    private double factRatio;
}
