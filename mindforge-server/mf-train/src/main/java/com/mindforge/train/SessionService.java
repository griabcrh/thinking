package com.mindforge.train;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.mindforge.common.api.BizException;
import com.mindforge.common.api.ErrorCode;
import com.mindforge.common.score.Tier;
import com.mindforge.common.stream.StreamEvent;
import com.mindforge.growth.GrowthService;
import com.mindforge.growth.PenetrationNormalizer;
import com.mindforge.llm.LlmProvider;
import com.mindforge.llm.LlmRequest;
import com.mindforge.llm.PromptTemplate;
import com.mindforge.probe.ProbeScriptLibrary;
import com.mindforge.probe.ProbeScriptService;
import com.mindforge.probe.model.ProbeRun;
import com.mindforge.probe.model.ProbeScript;
import com.mindforge.probe.model.StepOutcome;
import com.mindforge.safety.ContentSafetyService;
import com.mindforge.scaffold.ScaffoldEngine;
import com.mindforge.scaffold.ScaffoldLevel;
import com.mindforge.scaffold.ScaffoldStateStore;
import com.mindforge.scenario.ScenarioCatalog;
import com.mindforge.common.config.MindForgeProperties;
import com.mindforge.scoring.ScoreSourceA;
import com.mindforge.scoring.ScoreSourceB;
import com.mindforge.scoring.model.DepthScore;
import com.mindforge.scoring.model.StructureScore;
import com.mindforge.stats.EventRecorder;
import com.mindforge.train.model.*;
import com.mindforge.train.repo.SessionRepository;
import lombok.AllArgsConstructor;
import lombok.Data;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;
import reactor.core.publisher.Flux;
import reactor.core.publisher.Mono;

import java.time.Instant;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.atomic.AtomicLong;

/**
 * 场景训练 5 步编排（§6.0 / §6）。串起 ①选场景 ②倒想法 ③双分支拆解 ④结构化 ⑤反向训练，
 * 守卫所有步骤跃迁、调度固化/AI 双分支、衔接评分与内容审核；归档时聚合 5 维雷达写成长记录
 * 并驱动脚手架调档（§9/§10 闭环）。亦承载 mode=role_view/ppt/insight 的非 5 步会话（step=NULL）。
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class SessionService {

    private final SessionRepository repo;
    private final StepStateMachine stepSM;
    private final ScenarioCatalog catalog;
    private final ProbeScriptService probeScript;
    private final ProbeScriptLibrary scriptLib;
    private final ProbeAiService probeAi;
    private final ScoreSourceA scoreA;
    private final ScoreSourceB scoreB;
    private final MindForgeProperties props;
    private final LlmProvider llm;
    private final ContentSafetyService safety;
    private final EventRecorder events;
    private final GrowthService growth;
    private final PenetrationNormalizer penetration;
    private final ScaffoldEngine scaffoldEngine;
    private final ScaffoldStateStore scaffoldState;

    private final ObjectMapper om = new ObjectMapper();

    // ---------- ① 选择场景：新建会话（含非 5 步模式） ----------
    public Session createScenarioSession(String userId, String experimentGroup, String scenarioCode,
                                         String frameworkCode, SessionMode mode) {
        catalog.scenario(scenarioCode)
                .orElseThrow(() -> BizException.of(ErrorCode.PARAM_INVALID, "未知场景: " + scenarioCode));
        Session s = new Session();
        s.setUserId(userId);
        s.setExperimentGroup(experimentGroup == null ? "TRAIN" : experimentGroup);
        s.setMode("scenario");
        SessionMode m = mode == null ? SessionMode.TRAIN : mode;
        // §11.2 HOLDOUT 组仅救火、不做训练（对照纯净）。
        if ("HOLDOUT".equals(s.getExperimentGroup())) {
            m = SessionMode.FIRESCUE;
        }
        s.setSessionMode(m);
        s.setScenarioCode(scenarioCode);
        s.setFrameworkCode(frameworkCode == null ? "first_principle" : frameworkCode);
        // §9 当前档位 =「该用户 × 该场景」状态（基线测定初始档）。
        s.setScaffoldLevel(scaffoldState.levelFor(userId, scenarioCode));
        s.setStep(SessionStep.DUMP); // ① 已选场景+框架 → 进入 ②
        repo.save(s);
        events.record("session_start", userId, s.getId(),
                Map.of("scenario", scenarioCode, "mode", s.getSessionMode().name(),
                        "scaffold", s.getScaffoldLevel().name()));
        return s;
    }

    /** mode=role_view 会话（§13/§18 角色视角绑定 session，不走 5 步状态机）。 */
    public Session createRoleViewSession(String userId, String personaCode, String question) {
        catalog.persona(personaCode)
                .orElseThrow(() -> BizException.of(ErrorCode.PARAM_INVALID, "未知角色: " + personaCode));
        Session s = new Session();
        s.setUserId(userId);
        s.setMode("role_view");
        s.setStep(null);
        s.setPersonaCode(personaCode);
        s.setRoleQuestion(question);
        repo.save(s);
        events.record("session_start", userId, s.getId(), Map.of("mode", "role_view", "persona", personaCode));
        return s;
    }

    /** mode=ppt / insight 会话（不走 5 步状态机，step=NULL）。 */
    public Session createAuxSession(String userId, String mode, String scenarioCode, String topic) {
        Session s = new Session();
        s.setUserId(userId);
        s.setMode(mode);
        s.setStep(null);
        s.setScenarioCode(scenarioCode);
        s.setTopic(topic);
        repo.save(s);
        events.record("session_start", userId, s.getId(), Map.of("mode", mode));
        return s;
    }

    public Session get(String id) {
        return require(id);
    }

    public List<Session> history(String userId) {
        return repo.findByUser(userId);
    }

    // ---------- ② 倒出想法 ----------
    public Mono<Session> saveDump(String id, String rawDump) {
        Session s = require(id);
        return safety.checkInput(rawDump).map(safe -> {
            s.setRawDump(rawDump);
            if (s.getStep() == SessionStep.DUMP && s.getSessionMode() != SessionMode.FIRESCUE) {
                stepSM.transition(s, SessionStep.PROBING); // ② 完成 → ③（救火停在 DUMP，可跳 ④）
            }
            repo.save(s);
            events.record("dump_saved", s.getUserId(), s.getId());
            return s;
        });
    }

    // ---------- ③ 选择/切换分支 ----------
    public ProbeBranchResult chooseBranch(String id, ProbeBranch branch) {
        Session s = require(id);
        ensureStep(s, SessionStep.PROBING);
        events.record("probe_branch", s.getUserId(), s.getId(), Map.of("branch", branch.name()));

        // §6.3 可组合：固化走完转 SCRIPT_THEN_AI，保留运行态与上下文，直接进入分支 B。
        if (branch == ProbeBranch.SCRIPT_THEN_AI) {
            if (s.getProbeRun() == null || !s.getProbeRun().isDone()) {
                throw BizException.of(ErrorCode.STEP_TRANSITION_ILLEGAL,
                        "「再用 AI 追问补盲点」需先走完固化路径（§6.3）");
            }
            s.setProbeBranch(branch);
            s.setProbePointClosed(false); // AI 补盲点重新开一个追问点
            repo.save(s);
            return new ProbeBranchResult(branch, null, 0, s.getProbeRun().getScriptCode());
        }

        s.setProbeBranch(branch);
        if (branch == ProbeBranch.AI) {
            repo.save(s);
            return new ProbeBranchResult(branch, null, 0, null);
        }
        // SCRIPT / SCRIPT_THEN_AI（从头开始）：启动固化运行态。
        ProbeScript script = scriptLib.byFramework(s.getFrameworkCode())
                .orElseThrow(() -> BizException.of(ErrorCode.NOT_FOUND,
                        "该框架暂无固化脚本（M1 仅 4 条）: " + s.getFrameworkCode()));
        ProbeRun run = probeScript.startRun(s.getId(), script.getScriptCode());
        s.setProbeRun(run);
        repo.save(s);
        return new ProbeBranchResult(branch, probeScript.currentPrompt(run),
                script.stepCount(), script.getScriptCode());
    }

    // ---------- ③ 分支 A：提交固化步答案 ----------
    public Mono<StepOutcome> submitScriptStep(String id, String answer) {
        Session s = require(id);
        ensureStep(s, SessionStep.PROBING);
        ProbeRun run = s.getProbeRun();
        if (run == null) {
            throw BizException.of(ErrorCode.PARAM_INVALID, "尚未选择固化分支");
        }
        return safety.checkInput(answer)
                .then(probeScript.submit(run, answer))
                .doOnNext(outcome -> {
                    if (outcome.getDepthScore() != null) {
                        s.setDepthTotal(outcome.getDepthScore().getTotal());
                        s.setDepthTier(outcome.getDepthScore().getTier().getLabel());
                        s.setMaxDepthTotal(Math.max(s.getMaxDepthTotal(), outcome.getDepthScore().getTotal()));
                    }
                    s.setTurnCount(s.getTurnCount() + 1);
                    if (outcome.getHintLevel() > 0) {
                        s.setHintTriggers(s.getHintTriggers() + 1);
                        events.record("hint_ladder_trigger", s.getUserId(), s.getId(),
                                Map.of("level", outcome.getHintLevel(), "branch", "SCRIPT"));
                    }
                    repo.save(s);
                });
    }

    // ---------- ③ 分支 B：AI 自由追问（流式，服务端提示阶梯/收束） ----------
    public Flux<StreamEvent> streamAiProbe(String id, String answer) {
        Session s = require(id);
        ensureStep(s, SessionStep.PROBING);
        if (s.getProbeBranch() == null) {
            throw BizException.of(ErrorCode.PARAM_INVALID, "请先选择 ③ 分支（PUT /probe/branch）");
        }
        if (s.getProbeBranch() == ProbeBranch.SCRIPT
                && (s.getProbeRun() == null || !s.getProbeRun().isDone())) {
            throw BizException.of(ErrorCode.STEP_TRANSITION_ILLEGAL,
                    "固化路径未走完；走完后可选「再用 AI 追问补盲点」（SCRIPT_THEN_AI）");
        }
        return probeAi.stream(s, answer)
                .doOnComplete(() -> repo.save(s));
    }

    /** ③ 用户主动「够了，去结构化」：收束追问点，满足 PROBING→STRUCTURE 守卫（§6.0）。 */
    public Session closeProbePoint(String id) {
        Session s = require(id);
        ensureStep(s, SessionStep.PROBING);
        probeAi.closePoint(s);
        repo.save(s);
        return s;
    }

    // ---------- ④ 结构化输出（流式，按档位决定代劳程度 §9.1） ----------
    public Flux<StreamEvent> structureStream(String id) {
        Session s = require(id);
        // §6.0 例外：FIRESCUE 允许 DUMP→STRUCTURE 跳过 ③。
        if (s.getSessionMode() == SessionMode.FIRESCUE && s.getStep() == SessionStep.DUMP) {
            stepSM.transition(s, SessionStep.STRUCTURE);
        } else if (s.getStep() == SessionStep.PROBING) {
            guardToStructure(s);
            stepSM.transition(s, SessionStep.STRUCTURE);
        } else {
            ensureStep(s, SessionStep.STRUCTURE); // 重新生成
        }
        repo.save(s);
        AtomicLong seq = new AtomicLong();

        ScaffoldLevel level = s.getScaffoldLevel();
        boolean firescue = s.getSessionMode() == SessionMode.FIRESCUE;

        // L3 放手（非救火）：不代劳，引导用户自行提交结构（POST /structure/user）。
        if (level == ScaffoldLevel.L3 && !firescue) {
            Map<String, Object> data = new LinkedHashMap<>();
            data.put("outline", null);
            data.put("scaffoldLevel", level.name());
            data.put("guidance", "放手模式：请自己拆结构、写结论句（金字塔/MECE），提交后 AI 只挑错/质疑");
            events.record("structure_l3_handoff", s.getUserId(), s.getId());
            return Flux.just(
                    StreamEvent.of(seq.getAndIncrement(), StreamEvent.STRUCTURE, data),
                    StreamEvent.of(seq.getAndIncrement(), StreamEvent.DONE, Map.of()));
        }

        LlmRequest req = LlmRequest.builder()
                .template(PromptTemplate.STRUCTURE)
                .var("rawDump", s.getRawDump() == null ? "" : s.getRawDump())
                .var("scaffoldLevel", level.name())
                .build();

        return llm.complete(req).flatMapMany(json -> {
            StructureScore ss = scoreB.structure(json);
            // AI 产物分仅对照灰线，不进升档 gate（§9.4(b)）。
            s.setAiLeadConclusionRatio(ss.getLeadConclusionRatio());
            s.setAiFactRatio(ss.getFactRatio());
            s.setAiEvidenceCount(ss.getEvidenceCount());

            Object outline;
            String guidance;
            if (level == ScaffoldLevel.L2 && !firescue) {
                // L2 半扶：给空骨架，结论句留给用户填（提交走 /structure/user）。
                outline = blankConclusions(json);
                guidance = "半扶模式：骨架已给出，请自己补上每组的结论句，AI 只点评是否「结论先行」";
            } else {
                // L1 全扶 / 救火：AI 直接给结构+结论句，用户确认即可（产物完成）。
                outline = parseOrRaw(json);
                guidance = firescue ? "救火模式产出完成；交付前请完成 30 秒微训练回看" : "全扶模式：先体验好结构长什么样";
                s.setStructureDone(true);
            }
            Map<String, Object> data = new LinkedHashMap<>();
            data.put("outline", outline);
            data.put("score", ss);
            data.put("scaffoldLevel", level.name());
            data.put("guidance", guidance);
            events.record("structure_generated", s.getUserId(), s.getId(),
                    Map.of("leadConclusionRatio", ss.getLeadConclusionRatio(), "level", level.name()));
            repo.save(s);
            return Flux.just(
                    StreamEvent.of(seq.getAndIncrement(), StreamEvent.STRUCTURE, data),
                    StreamEvent.of(seq.getAndIncrement(), StreamEvent.DONE, Map.of()));
        });
    }

    // ---------- ④ 用户产出提交（L2 填结论 / L3 全做，升档 gate 的唯一口径 §9.4(b)） ----------
    public Mono<UserStructureResult> submitUserStructure(String id, String content) {
        Session s = require(id);
        if (s.getStep() == SessionStep.PROBING) {
            guardToStructure(s);
            stepSM.transition(s, SessionStep.STRUCTURE);
        } else {
            ensureStep(s, SessionStep.STRUCTURE);
        }
        return safety.checkInput(content).map(safe -> {
            String outlineJson = scoreB.normalizeToOutlineJson(content);
            StructureScore ss = scoreB.structure(outlineJson);
            s.setUserLeadConclusionRatio(ss.getLeadConclusionRatio());
            s.setUserFactRatio(ss.getFactRatio());
            s.setUserEvidenceCount(ss.getEvidenceCount());
            s.setStructureDone(true);
            repo.save(s);

            List<String> critiques = critique(outlineJson);
            events.record("structure_user_submitted", s.getUserId(), s.getId(),
                    Map.of("leadConclusionRatio", ss.getLeadConclusionRatio()));
            String comment = ss.getLeadConclusionRatio() >= 0.7
                    ? "结论先行 ✓ —— 结构站住了，去 ⑤ 接受质疑吧"
                    : "部分标题还不是结论句（名词短语≠结论），把「做了什么」改成「说明了什么」";
            return new UserStructureResult(ss, comment, critiques, parseOrRaw(outlineJson));
        });
    }

    /** L3 挑错/质疑：非结论句标题 + 无数据/事实的论据，逐条指出（AI 只挑错不代写）。 */
    private List<String> critique(String outlineJson) {
        List<String> out = new ArrayList<>();
        try {
            JsonNode root = om.readTree(outlineJson);
            JsonNode groups = root.path("slides").isArray() ? root.path("slides") : root.path("pyramid");
            for (JsonNode g : groups) {
                String title = g.path("title").asText(g.path("conclusion").asText(""));
                if (!scoreB.isConclusion(title)) {
                    out.add("「" + title + "」是名词短语不是结论句——它想让听众记住的判断是什么？");
                }
                for (JsonNode p : g.path("points")) {
                    if (!scoreB.hasFact(p.asText(""))) {
                        out.add("论据「" + p.asText("") + "」缺数据/事实支撑，容易被一句「凭什么」问倒");
                    }
                }
            }
        } catch (Exception ignore) {
            // 解析失败不出点评
        }
        return out;
    }

    // ---------- ⑤ 反向训练（流式） ----------
    public Flux<StreamEvent> reverseStream(String id) {
        Session s = require(id);
        if (s.getStep() != SessionStep.STRUCTURE || !s.isStructureDone()) {
            throw BizException.of(ErrorCode.STEP_TRANSITION_ILLEGAL, "需先完成 ④ 结构化输出");
        }
        stepSM.transition(s, SessionStep.REVERSE);
        repo.save(s);
        AtomicLong seq = new AtomicLong();

        LlmRequest req = LlmRequest.builder()
                .template(PromptTemplate.REVERSE)
                .var("rawDump", s.getRawDump() == null ? "" : s.getRawDump())
                .build();
        Flux<StreamEvent> tokens = llm.streamTokens(req)
                .map(safety::filterOutput)
                .map(t -> StreamEvent.token(seq.getAndIncrement(), t));
        Mono<StreamEvent> done = Mono.fromSupplier(
                () -> StreamEvent.of(seq.getAndIncrement(), StreamEvent.DONE, Map.of()));
        events.record("reverse_start", s.getUserId(), s.getId());
        return Flux.concat(tokens, done.flux());
    }

    // ---------- 救火 → 微训练回看（§12） ----------

    /** 取「AI 替你做的 3 个关键判断」问题（仅 TRAIN 组 FIRESCUE 会话；HOLDOUT 跳过保对照纯净）。 */
    public Mono<List<String>> microQuestions(String id) {
        Session s = require(id);
        guardMicro(s);
        if (s.getMicroQuestions() != null) {
            return Mono.just(s.getMicroQuestions());
        }
        LlmRequest req = LlmRequest.builder()
                .template(PromptTemplate.MICROTRAIN)
                .var("rawDump", s.getRawDump() == null ? "" : s.getRawDump())
                .build();
        return llm.complete(req).map(json -> {
            List<String> qs = new ArrayList<>();
            try {
                om.readTree(json).path("questions").forEach(q -> qs.add(q.asText("")));
            } catch (Exception ignore) {
                // 解析失败给兜底题
            }
            if (qs.isEmpty()) {
                qs.add("为什么把第一页的判断当成结论？用一句话复述理由。");
            }
            s.setMicroQuestions(qs);
            repo.save(s);
            events.record("micro_questions", s.getUserId(), s.getId(), Map.of("count", qs.size()));
            return qs;
        });
    }

    /**
     * 提交微训练复述。「答对」= microtrain.dims（D1/D2）任一维 ≥ microtrain.pass.minDim，
     * 计 1 次微训练写成长记录（is_micro=1）；答错给提示后放行不阻塞（救火场景不为难用户）。
     */
    public Mono<MicroResult> submitMicro(String id, String answer) {
        Session s = require(id);
        guardMicro(s);
        return safety.checkInput(answer)
                .then(scoreA.depth(answer, "microtrain:" + s.getScenarioCode(), 0))
                .map(ds -> {
                    boolean passed = props.getMicrotrain().getDims().stream()
                            .anyMatch(dim -> ds.dimScore(dim) >= props.getMicrotrain().getPassMinDim());
                    if (passed) {
                        s.setMicroPassCount(s.getMicroPassCount() + 1);
                        GrowthService.GrowthRecord r = new GrowthService.GrowthRecord();
                        r.setUserId(s.getUserId());
                        r.setSessionId(s.getId());
                        r.setScenarioCode(s.getScenarioCode());
                        r.setTotalScore(ds.getTotal());
                        r.setRadar(new GrowthService.Radar(0, 0, 0, ds.getTotal(), 0, 0));
                        r.setPenetrationBranch("MICRO");
                        r.setMicro(true);
                        r.setFirescue(true);
                        growth.record(r);
                    }
                    repo.save(s);
                    events.record("micro_train_submit", s.getUserId(), s.getId(),
                            Map.of("passed", passed, "total", ds.getTotal()));
                    String note = passed ? "答对了！这次代劳你看懂了门道，计 1 次微训练"
                            : "再想想：这个判断背后的「因为…所以…」是什么？（不阻塞，可直接拿走产物）";
                    return new MicroResult(passed, ds, note);
                });
    }

    private void guardMicro(Session s) {
        if (s.getSessionMode() != SessionMode.FIRESCUE) {
            throw BizException.of(ErrorCode.PARAM_INVALID, "仅救火会话有微训练回看");
        }
        if ("HOLDOUT".equals(s.getExperimentGroup())) {
            throw BizException.of(ErrorCode.PARAM_INVALID,
                    "对照组（HOLDOUT）救火产出直接交付，不参加微训练（§11.2 对照纯净）");
        }
        if (!s.isStructureDone()) {
            throw BizException.of(ErrorCode.STEP_TRANSITION_ILLEGAL, "请先完成救火产出（④ 结构化）");
        }
    }

    // ---------- 角色视角（mode=role_view）：先猜（§13） ----------
    public Session saveRoleGuess(String id, List<String> guess) {
        Session s = require(id);
        if (!"role_view".equals(s.getMode())) {
            throw BizException.of(ErrorCode.PARAM_INVALID, "非角色视角会话");
        }
        s.setRoleGuess(guess);
        repo.save(s);
        events.record("role_guess", s.getUserId(), s.getId(),
                Map.of("persona", s.getPersonaCode(), "guessCount", guess == null ? 0 : guess.size()));
        return s;
    }

    // ---------- 通用步骤流转 / 关闭（归档闭环） ----------
    public Session stepTransition(String id, SessionStep target) {
        Session s = require(id);
        if (target == SessionStep.PROBING && s.getStep() == SessionStep.PROBING) {
            // PROBING→PROBING 重新开始：清空本步运行态（固化 + AI 计数），保留 ②raw_dump。
            s.setProbeRun(null);
            s.setAiRounds(0);
            s.setNoProgressStreak(0);
            s.setProbePointClosed(false);
        }
        stepSM.transition(s, target);
        repo.save(s);
        events.record("step_transition", s.getUserId(), s.getId(), Map.of("to", target.name()));
        return s;
    }

    /**
     * 归档（§6.0 完成→写 mf_growth_record + §9.3 调档）。
     * 雷达 5 维全部引用打分源 A/B 已产出信号聚合，不二次拍分（§8）。
     */
    public CloseResult close(String id) {
        Session s = require(id);
        boolean reverseSkipped = s.isScenario() && s.getStep() != SessionStep.REVERSE;
        s.setReverseSkipped(reverseSkipped);
        s.setStatus("closed");
        s.setEndTime(Instant.now());

        GrowthService.Radar radar = null;
        ScaffoldStateStore.Adjustment adj = null;
        if (s.isScenario() && !s.isGrowthRecorded()) {
            radar = buildRadar(s);
            boolean firescue = s.getSessionMode() == SessionMode.FIRESCUE;
            GrowthService.GrowthRecord r = new GrowthService.GrowthRecord();
            r.setUserId(s.getUserId());
            r.setSessionId(s.getId());
            r.setScenarioCode(s.getScenarioCode());
            r.setTotalScore(s.getDepthTotal());
            r.setRadar(radar);
            r.setPenetrationBranch(penetrationBranch(s));
            r.setMicro(false);
            r.setFirescue(firescue);
            growth.record(r); // 救火在 record 内被剔除成长统计
            s.setGrowthRecorded(true);

            // §9.3 调档：仅训练模式会话产生升降档信号。
            if (!firescue) {
                boolean qualified = scaffoldEngine.sessionQualified(
                        radar.getIndependence() / 100.0, s.getUserLeadConclusionRatio());
                boolean struggle = scaffoldEngine.sessionStruggle(s.getHintTriggers());
                adj = scaffoldState.onSessionResult(s.getUserId(), s.getScenarioCode(), qualified, struggle);
                events.record("scaffold_adjust", s.getUserId(), s.getId(),
                        Map.of("qualified", qualified, "struggle", struggle,
                                "level", adj.getAfter().name(), "changed", adj.isChanged()));
            }
        }
        repo.save(s);
        events.record("session_end", s.getUserId(), s.getId(),
                Map.of("reverseSkipped", reverseSkipped,
                        "firescue", s.getSessionMode() == SessionMode.FIRESCUE));
        return new CloseResult(s, radar, adj);
    }

    /** 5 维雷达聚合（统一 0–100 标尺；user/ai 两条结论先行度，§9.4/§10）。 */
    private GrowthService.Radar buildRadar(Session s) {
        // 追问穿透度（§10.1 分支归一）
        Double scriptPen = null;
        if (s.getProbeRun() != null && !s.getProbeRun().getStepDimScores().isEmpty()) {
            scriptPen = penetration.scriptPen(s.getProbeRun().getStepDimScores());
        }
        Double aiPen = null;
        if (s.getAiRounds() > 0) {
            aiPen = penetration.aiPen(Tier.fromScore(s.getMaxDepthTotal()), s.getEffRounds());
        }
        double pen = penetration.merge(scriptPen, aiPen);

        // 独立完成度（§9.4(a)）：③ 用户亲自作答 → indep≈1；④ 用户亲自提交产出 → 按实际操作计。
        double probeIndep = s.getTurnCount() > 0 ? 1.0 : 0.0;
        boolean userStructure = s.getUserLeadConclusionRatio() >= 0;
        double indep = scaffoldEngine.independence(probeIndep, s.getScaffoldLevel(), userStructure, false) * 100;

        double leadUser = Math.max(s.getUserLeadConclusionRatio(), 0) * 100;
        double leadAi = s.getAiLeadConclusionRatio() * 100;
        double evidence = (s.getUserLeadConclusionRatio() >= 0 ? s.getUserFactRatio() : s.getAiFactRatio()) * 100;
        double roleVision = growth.latestRoleVision(s.getUserId()) * 100;
        return new GrowthService.Radar(round1(leadUser), round1(leadAi), round1(evidence),
                round1(pen), round1(indep), round1(roleVision));
    }

    private String penetrationBranch(Session s) {
        boolean script = s.getProbeRun() != null && !s.getProbeRun().getStepDimScores().isEmpty();
        boolean ai = s.getAiRounds() > 0;
        if (script && ai) {
            return "MIXED";
        }
        return script ? "SCRIPT" : (ai ? "AI" : "NONE");
    }

    // ---------- 守卫 / 工具 ----------
    private void guardToStructure(Session s) {
        ensureStep(s, SessionStep.PROBING);
        ProbeBranch b = s.getProbeBranch();
        boolean ready;
        if (b == ProbeBranch.SCRIPT) {
            ready = s.getProbeRun() != null && s.getProbeRun().isDone();
        } else if (b == ProbeBranch.SCRIPT_THEN_AI) {
            ready = s.getProbeRun() != null && s.getProbeRun().isDone();
        } else {
            // AI 分支：≥1 个追问点已收束，或已有有效深度分且用户主动结束。
            ready = s.isProbePointClosed() || (s.getAiRounds() >= 1 && s.getDepthTotal() > 0);
        }
        if (!ready || s.getDepthTotal() <= 0) {
            throw BizException.of(ErrorCode.STEP_TRANSITION_ILLEGAL,
                    "③ 未达「可结构化」门槛（固化需走完脚本；AI 需至少一轮有效深度分）");
        }
    }

    private void ensureStep(Session s, SessionStep expected) {
        if (s.getStep() != expected) {
            throw BizException.of(ErrorCode.STEP_TRANSITION_ILLEGAL,
                    "当前步为 " + s.getStep() + "，需在 " + expected);
        }
    }

    /** L2 半扶：把大纲的结论句挖空成骨架，留给用户填（§9.1）。 */
    private Object blankConclusions(String json) {
        try {
            JsonNode root = om.readTree(json);
            var copy = (com.fasterxml.jackson.databind.node.ObjectNode) root.deepCopy();
            JsonNode groups = copy.path("slides").isArray() ? copy.path("slides") : copy.path("pyramid");
            for (JsonNode g : groups) {
                var go = (com.fasterxml.jackson.databind.node.ObjectNode) g;
                if (go.has("title")) {
                    go.put("title", "【请你写一句结论句】");
                }
                if (go.has("conclusion")) {
                    go.put("conclusion", "【请你写一句结论句】");
                }
            }
            return om.convertValue(copy, Object.class);
        } catch (Exception e) {
            return parseOrRaw(json);
        }
    }

    private Object parseOrRaw(String json) {
        try {
            JsonNode node = om.readTree(json);
            return om.convertValue(node, Object.class);
        } catch (Exception e) {
            return json;
        }
    }

    private double round1(double v) {
        return Math.round(v * 10.0) / 10.0;
    }

    private Session require(String id) {
        return repo.findById(id)
                .orElseThrow(() -> BizException.of(ErrorCode.NOT_FOUND, "会话不存在: " + id));
    }

    // ---------- 返回体 ----------

    @Data
    @AllArgsConstructor
    public static class UserStructureResult {
        private StructureScore score;
        /** L2：是否「结论先行」的点评。 */
        private String comment;
        /** L3：逐条挑错/质疑。 */
        private List<String> critiques;
        private Object outline;
    }

    @Data
    @AllArgsConstructor
    public static class MicroResult {
        private boolean passed;
        private DepthScore score;
        private String note;
    }

    @Data
    @AllArgsConstructor
    public static class CloseResult {
        private Session session;
        /** 本次会话 5 维雷达（非 scenario 会话为 null）。 */
        private GrowthService.Radar radar;
        /** 调档结果（救火/非 scenario 为 null）。 */
        private ScaffoldStateStore.Adjustment scaffoldAdjustment;
    }
}
