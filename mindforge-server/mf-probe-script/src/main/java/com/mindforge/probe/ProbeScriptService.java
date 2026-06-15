package com.mindforge.probe;

import com.mindforge.common.api.BizException;
import com.mindforge.common.api.ErrorCode;
import com.mindforge.common.config.MindForgeProperties;
import com.mindforge.probe.model.ProbeRun;
import com.mindforge.probe.model.ProbeScript;
import com.mindforge.probe.model.ProbeStep;
import com.mindforge.probe.model.StepOutcome;
import com.mindforge.scoring.ScoreSourceA;
import com.mindforge.scoring.model.DepthScore;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;
import reactor.core.publisher.Mono;

/**
 * 分支 A 固化路径步进状态机（§6.1）。题目来自脚本库，LLM 只评分不出题。
 * <p>达标 = 全部硬约束通过 且 主考 D 维 ≥ scoring.pass.minDim。
 * retry↔hintLadder 映射定死：hint_level = clamp(retry-1,0,3)，retry≥stepRetryMax 兜底放行。
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class ProbeScriptService {

    private final ProbeScriptLibrary library;
    private final HardConstraintChecker checker;
    private final ScoreSourceA scoreA;
    private final MindForgeProperties props;

    /** 启动一条固化运行实例，返回首题题面随运行态由调用方持久化。 */
    public ProbeRun startRun(String sessionId, String scriptCode) {
        ProbeScript script = requireScript(scriptCode);
        ProbeRun run = new ProbeRun();
        run.setSessionId(sessionId);
        run.setScriptCode(script.getScriptCode());
        run.setScriptVersion(script.getVersion());
        run.setCurStep(1);
        return run;
    }

    /** 当前应呈现给用户的题面（按 hint_level 决定基础题面或降级题面）。 */
    public String currentPrompt(ProbeRun run) {
        if (run.isDone()) {
            return null;
        }
        ProbeScript script = requireScript(run.getScriptCode());
        return present(run, script.step(run.getCurStep()), run.getHintLevel());
    }

    /**
     * 提交某步答案，推进状态机。内容审核由调用方在此之前完成（§21.1 同步阻塞）。
     */
    public Mono<StepOutcome> submit(ProbeRun run, String answer) {
        if (run.isDone()) {
            return Mono.error(BizException.of(ErrorCode.STEP_TRANSITION_ILLEGAL, "固化脚本已完成"));
        }
        ProbeScript script = requireScript(run.getScriptCode());
        ProbeStep step = script.step(run.getCurStep());

        // 1) 硬约束（确定性）。不通过直接走重问/降级，不触发评分（省成本，对齐 §6.1 时序）。
        if (!checker.check(step.getHardConstraints(), answer)) {
            return Mono.just(fail(run, script, step, answer, null, 0));
        }
        // 2) 硬约束通过 → 主考 D 维评分。
        int minDim = props.getScoring().getPassMinDim();
        return scoreA.depth(answer, "固化:" + script.getFrameworkCode(), 0)
                .map(ds -> {
                    int dim = ds.dimScore(step.getPrimaryDim());
                    if (dim >= minDim) {
                        return advance(run, script, step, answer, ds, dim);
                    }
                    return fail(run, script, step, answer, ds, dim);
                });
    }

    // ---------- 推进 ----------
    private StepOutcome advance(ProbeRun run, ProbeScript script, ProbeStep step,
                                String answer, DepthScore ds, int dim) {
        recordAnswer(run, step, answer, true, false, dim);
        run.getStepDimScores().add(dim);
        run.setStepRetry(0);
        run.setHintLevel(0);
        run.setCurStep(run.getCurStep() + 1);

        boolean done = run.getCurStep() > script.stepCount();
        if (done) {
            run.setStatus("done");
            return StepOutcome.builder()
                    .action(StepOutcome.Action.DONE).passed(true).fallback(false)
                    .curStep(script.stepCount()).totalSteps(script.stepCount())
                    .nextPrompt(null).hintLevel(0).dimScore(dim).depthScore(ds)
                    .note("固化脚本已走完，可「再用 AI 追问补盲点」").build();
        }
        return StepOutcome.builder()
                .action(StepOutcome.Action.ADVANCE).passed(true).fallback(false)
                .curStep(run.getCurStep()).totalSteps(script.stepCount())
                .nextPrompt(present(run, script.step(run.getCurStep()), 0))
                .hintLevel(0).dimScore(dim).depthScore(ds).note("达标，进入下一步").build();
    }

    // ---------- 未达标：重问 / 降级 / 兜底 ----------
    private StepOutcome fail(ProbeRun run, ProbeScript script, ProbeStep step,
                             String answer, DepthScore ds, int dim) {
        int max = props.getProbe().getScriptStepRetryMax();
        run.setStepRetry(run.getStepRetry() + 1);

        if (run.getStepRetry() >= max) {
            // 兜底放行（§6.1）：标记 fallback，穿透度按实际档位计、不补分。
            run.setHintLevel(3);
            recordAnswer(run, step, answer, false, true, dim);
            run.getStepDimScores().add(dim);
            run.setStepRetry(0);
            run.setHintLevel(0);
            run.setCurStep(run.getCurStep() + 1);
            boolean done = run.getCurStep() > script.stepCount();
            if (done) {
                run.setStatus("done");
            }
            return StepOutcome.builder()
                    .action(done ? StepOutcome.Action.DONE : StepOutcome.Action.FALLBACK_PASS)
                    .passed(false).fallback(true)
                    .curStep(done ? script.stepCount() : run.getCurStep())
                    .totalSteps(script.stepCount())
                    .nextPrompt(done ? null : present(run, script.step(run.getCurStep()), 0))
                    .hintLevel(0).dimScore(dim).depthScore(ds)
                    .note("已到本步上限，兜底放行（本步按实际档位计入，不补分）").build();
        }

        int hintLevel = clamp(run.getStepRetry() - 1, 0, 3);
        run.setHintLevel(hintLevel);
        StepOutcome.Action action = run.getStepRetry() == 1
                ? StepOutcome.Action.RETRY : StepOutcome.Action.DOWNGRADE;
        return StepOutcome.builder()
                .action(action).passed(false).fallback(false)
                .curStep(run.getCurStep()).totalSteps(script.stepCount())
                .nextPrompt(present(run, step, hintLevel))
                .hintLevel(hintLevel).dimScore(dim).depthScore(ds)
                .note(hintLevel == 0 ? "再想想，原题重问" : "给你降一个台阶（不会直接给答案）").build();
    }

    private void recordAnswer(ProbeRun run, ProbeStep step, String answer,
                              boolean passed, boolean fallback, int dim) {
        ProbeRun.StepAnswer sa = new ProbeRun.StepAnswer();
        sa.setSeq(step.getSeq());
        sa.setPrimaryDim(step.getPrimaryDim());
        sa.setAnswer(answer);
        sa.setPassed(passed);
        sa.setFallback(fallback);
        sa.setDimScore(dim);
        run.getAnswers().add(sa);
    }

    /** hint_level=0 出基础题面（轮换变体）；否则出对应降级题面。 */
    private String present(ProbeRun run, ProbeStep step, int hintLevel) {
        if (hintLevel <= 0) {
            var variants = step.getPromptVariants();
            int idx = Math.floorMod(run.getSessionId().hashCode() + step.getSeq(), variants.size());
            return variants.get(idx);
        }
        return step.getHintLadder().get(Math.min(hintLevel - 1, step.getHintLadder().size() - 1));
    }

    private ProbeScript requireScript(String code) {
        return library.byCode(code)
                .orElseThrow(() -> BizException.of(ErrorCode.NOT_FOUND, "固化脚本不存在: " + code));
    }

    private int clamp(int v, int lo, int hi) {
        return Math.max(lo, Math.min(hi, v));
    }
}
