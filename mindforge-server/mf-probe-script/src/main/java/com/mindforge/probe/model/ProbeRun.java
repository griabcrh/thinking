package com.mindforge.probe.model;

import lombok.Data;

import java.util.ArrayList;
import java.util.List;

/**
 * 固化路径运行态（§6.1，对应 mf_probe_run）。一次会话一条脚本运行实例。
 * 仅存进度/retry/达标记录；对话 transcript 由 mf_message 记。
 */
@Data
public class ProbeRun {

    private String sessionId;
    private String scriptCode;
    private String scriptVersion;
    /** 当前步（从 1 起）。 */
    private int curStep = 1;
    /** 当前步已重问次数（从 0 起，每次未达标 ++）。 */
    private int stepRetry = 0;
    /** 当前提示阶梯档：hint_level = clamp(retry-1,0,3)。 */
    private int hintLevel = 0;
    /** done | running */
    private String status = "running";

    /** 各步主考 D 维档位（0–4），供穿透度均值（§10.1 script_pen）。 */
    private List<Integer> stepDimScores = new ArrayList<>();
    /** 各步答案与达标记录。 */
    private List<StepAnswer> answers = new ArrayList<>();

    @Data
    public static class StepAnswer {
        private int seq;
        private String primaryDim;
        private String answer;
        private boolean passed;
        private boolean fallback; // 兜底通过（穿透度按实际档位计，不补分）
        private int dimScore;     // 主考 D 维实际档位
    }

    public boolean isDone() {
        return "done".equals(status);
    }
}
