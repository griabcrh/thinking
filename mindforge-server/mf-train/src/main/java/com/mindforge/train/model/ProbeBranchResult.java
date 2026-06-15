package com.mindforge.train.model;

import lombok.AllArgsConstructor;
import lombok.Data;

/** ③ 选择/切换分支后的回执（固化分支带首题题面与总步数）。 */
@Data
@AllArgsConstructor
public class ProbeBranchResult {
    private ProbeBranch branch;
    /** 分支 A 首题题面；分支 B 为 null（追问走流式）。 */
    private String firstPrompt;
    private int totalSteps;
    private String scriptCode;
}
