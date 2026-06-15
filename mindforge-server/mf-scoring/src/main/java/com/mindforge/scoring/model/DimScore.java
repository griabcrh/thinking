package com.mindforge.scoring.model;

import lombok.AllArgsConstructor;
import lombok.Data;
import lombok.NoArgsConstructor;

/**
 * 单维度评分（§7.2）。score ∈ {0,2,4}。score<4 时 evidence/tip 必须非空（硬约束）。
 */
@Data
@NoArgsConstructor
@AllArgsConstructor
public class DimScore {
    /** D1..D5 */
    private String key;
    private int score;
    /** 指向用户原话的依据片段 */
    private String evidence;
    /** 一句改进指引 */
    private String tip;
}
