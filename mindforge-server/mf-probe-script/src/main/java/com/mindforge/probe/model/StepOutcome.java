package com.mindforge.probe.model;

import com.mindforge.scoring.model.DepthScore;
import lombok.Builder;
import lombok.Data;

/**
 * 一次固化步提交的结果（返回前端：达标推进 / 原地重问 / 降级 / 兜底 / 完成）。
 */
@Data
@Builder
public class StepOutcome {

    public enum Action {
        ADVANCE,        // 达标，推进到下一题
        RETRY,          // 未达标，原地重问（hint_level=0）
        DOWNGRADE,      // 未达标，按提示阶梯降级重出本步
        FALLBACK_PASS,  // 到达单步上限，兜底放行（标记 fallback）
        DONE            // 脚本走完
    }

    private Action action;
    /** 提交答案是否达标（兜底放行也算未真正达标）。 */
    private boolean passed;
    private boolean fallback;
    /** 当前步号（推进后为新步）。 */
    private int curStep;
    private int totalSteps;
    /** 下一题题面（达标→下一步基础题面；未达标→本步按 hintLevel 降级题面；DONE→null）。 */
    private String nextPrompt;
    private int hintLevel;
    /** 主考 D 维档位（穿透度采集）。 */
    private int dimScore;
    /** 本步提交答案的完整深度评分（前端渲染深度条）。 */
    private DepthScore depthScore;
    private String note;
}
