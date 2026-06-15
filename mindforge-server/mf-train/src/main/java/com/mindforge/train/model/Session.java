package com.mindforge.train.model;

import com.mindforge.probe.model.ProbeRun;
import com.mindforge.scaffold.ScaffoldLevel;
import lombok.Data;

import java.time.Instant;

/**
 * 训练会话（§17 mf_session）。真实落 MySQL（JdbcSessionRepository）。
 * mode：scenario/role_view/ppt/insight/baseline/retest；仅 scenario 走 5 步状态机。
 */
@Data
public class Session {

    private String id;
    private String userId;
    /** scenario / role_view / ppt / insight / baseline / retest */
    private String mode = "scenario";
    private SessionMode sessionMode = SessionMode.TRAIN;
    private ProbeBranch probeBranch;
    private String scenarioCode;
    private String frameworkCode;
    private String topic;
    /** 5 步主状态机当前步；mode≠scenario 时为 null。 */
    private SessionStep step;
    /** 1=未走⑤即关闭，不计完成会话（北极星口径）。 */
    private boolean reverseSkipped;
    /** active / closed */
    private String status = "active";
    private ScaffoldLevel scaffoldLevel = ScaffoldLevel.L1;

    /** TRAIN / HOLDOUT（§11.2），建会话时从用户复制，决定救火微训练是否触发。 */
    private String experimentGroup = "TRAIN";

    private String rawDump;
    private int depthTotal;
    private String depthTier;
    private int turnCount;
    private long tokenUsed;

    /** 分支 A 固化运行态（随会话内存持有；生产为 mf_probe_run 表）。 */
    private ProbeRun probeRun;

    // ---------- ③ 分支 B 运行态（§6.2 服务端提示阶梯/收束） ----------
    /** 本追问点已进行轮次；达 quota.probe.perPoint 自动收束。 */
    private int aiRounds;
    /** 有效推进轮次（delta > 阈值），穿透度归一用（§10.1 effRounds）。 */
    private int effRounds;
    /** 连续无实质进展轮数（delta ≤ 阈值），触发提示阶梯。 */
    private int noProgressStreak;
    /** 本会话历史最高深度总分（§10.1 maxTier 取值依据）。 */
    private int maxDepthTotal;
    /** 本会话提示阶梯触发总数（§9.3 降档「吃力」信号）。 */
    private int hintTriggers;
    /** 追问点已收束（到达轮次上限或用户主动「够了」）。 */
    private boolean probePointClosed;

    // ---------- ④ 结构化产物分（打分源 B，user/ai 两条口径，§9.4） ----------
    /** AI 产物结论先行度（仅对照灰线，不进升档 gate）。 */
    private double aiLeadConclusionRatio;
    private double aiFactRatio;
    private int aiEvidenceCount;
    /** 用户亲自产出的结论先行度；-1 = 本会话无用户产出（L1 全代劳），gate 不计入。 */
    private double userLeadConclusionRatio = -1;
    private double userFactRatio;
    private int userEvidenceCount;
    private boolean structureDone;

    // ---------- 救火 → 微训练（§12） ----------
    private java.util.List<String> microQuestions;
    /** 已答对的微训练次数。 */
    private int microPassCount;

    // ---------- 角色视角会话（mode=role_view，§13） ----------
    private String personaCode;
    private String roleQuestion;
    private java.util.List<String> roleGuess;

    /** 成长记录是否已写（防归档重复计）。 */
    private boolean growthRecorded;

    private Instant startTime = Instant.now();
    private Instant endTime;

    public boolean isScenario() {
        return "scenario".equals(mode);
    }
}
