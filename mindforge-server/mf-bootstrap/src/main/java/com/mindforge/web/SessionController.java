package com.mindforge.web;

import com.mindforge.common.api.BizException;
import com.mindforge.common.api.Enums;
import com.mindforge.common.api.ErrorCode;
import com.mindforge.common.api.R;
import com.mindforge.probe.model.StepOutcome;
import com.mindforge.train.SessionService;
import com.mindforge.train.model.*;
import com.mindforge.user.UserService;
import com.mindforge.user.model.User;
import lombok.RequiredArgsConstructor;
import org.springframework.http.MediaType;
import org.springframework.http.codec.ServerSentEvent;
import org.springframework.web.bind.annotation.*;
import reactor.core.publisher.Flux;
import reactor.core.publisher.Mono;

import java.util.List;

/**
 * 场景训练 5 步 + 救火微训练 + 穿透分析接口（§18）。
 * 流式接口 H5 走 SSE；小程序端等价消息统一走 /ws/stream（§18.1）。
 * 幂等：流式写操作可带 X-Idempotency-Key 头，重发不重调 LLM（§18.2）。
 */
@RestController
@RequestMapping("/api/sessions")
@RequiredArgsConstructor
public class SessionController {

    private final SessionService sessionService;
    private final StreamFlows flows;
    private final UserService userService;

    public record CreateReq(String mode, String scenarioCode, String frameworkCode, String sessionMode,
                            String personaCode, String question, String topic) {
    }

    public record DumpReq(String rawDump) {
    }

    public record BranchReq(String branch) {
    }

    public record AnswerReq(String answer) {
    }

    public record ContentReq(String content) {
    }

    public record StepReq(String step) {
    }

    // ① 新建会话（mode：scenario 默认 / role_view / ppt / insight）
    @PostMapping
    public R<Session> create(@CurrentUserId String userId, @RequestBody CreateReq req) {
        User user = userService.ensure(userId);
        String mode = req.mode() == null ? "scenario" : req.mode();
        return R.ok(switch (mode) {
            case "scenario" -> {
                SessionMode m = Enums.parseOrDefault(SessionMode.class, req.sessionMode(),
                        SessionMode.TRAIN, "sessionMode");
                yield sessionService.createScenarioSession(user.getId(), user.getExperimentGroup(),
                        req.scenarioCode(), req.frameworkCode(), m);
            }
            case "role_view" -> sessionService.createRoleViewSession(user.getId(),
                    req.personaCode(), req.question());
            case "ppt", "insight" -> sessionService.createAuxSession(user.getId(), mode,
                    req.scenarioCode(), req.topic());
            default -> throw BizException.of(ErrorCode.PARAM_INVALID, "未知会话模式: " + mode);
        });
    }

    @GetMapping("/{id}")
    public R<Session> get(@PathVariable String id) {
        return R.ok(sessionService.get(id));
    }

    // 训练历史：可回看、可继续（§3.4）
    @GetMapping("/me")
    public R<List<Session>> mySessions(@CurrentUserId String userId) {
        return R.ok(sessionService.history(userId));
    }

    // ② 倒出想法
    @PostMapping("/{id}/dump")
    public Mono<R<Session>> dump(@PathVariable String id, @RequestBody DumpReq req) {
        return sessionService.saveDump(id, req.rawDump()).map(R::ok);
    }

    // ③ 选择/切换分支（SCRIPT / AI / SCRIPT_THEN_AI）
    @PutMapping("/{id}/probe/branch")
    public R<ProbeBranchResult> branch(@PathVariable String id, @RequestBody BranchReq req) {
        return R.ok(sessionService.chooseBranch(id, Enums.parse(ProbeBranch.class, req.branch(), "branch")));
    }

    // ③ 分支 A：提交固化步答案（非流式同步，确定性判定）
    @PostMapping("/{id}/probe/script/step")
    public Mono<R<StepOutcome>> scriptStep(@PathVariable String id, @RequestBody AnswerReq req) {
        return sessionService.submitScriptStep(id, req.answer()).map(R::ok);
    }

    // ③ 分支 B：AI 自由追问（SSE；提示阶梯/收束由服务端判定）
    @PostMapping(value = "/{id}/probe/ai", produces = MediaType.TEXT_EVENT_STREAM_VALUE)
    public Flux<ServerSentEvent<Object>> aiProbe(
            @PathVariable String id, @RequestBody AnswerReq req,
            @RequestHeader(value = "X-Idempotency-Key", required = false) String idemKey,
            @RequestParam(value = "lastSeq", defaultValue = "-1") long lastSeq) {
        return SseSupport.toSse(flows.probeAi(id, req.answer(), idemKey, lastSeq));
    }

    // ③ 用户主动「够了，去结构化」：收束当前追问点
    @PostMapping("/{id}/probe/close")
    public R<Session> closeProbe(@PathVariable String id) {
        return R.ok(sessionService.closeProbePoint(id));
    }

    // ④ 结构化输出（SSE；L1 全代劳 / L2 骨架 / L3 引导自做）
    @PostMapping(value = "/{id}/structure", produces = MediaType.TEXT_EVENT_STREAM_VALUE)
    public Flux<ServerSentEvent<Object>> structure(
            @PathVariable String id,
            @RequestHeader(value = "X-Idempotency-Key", required = false) String idemKey,
            @RequestParam(value = "lastSeq", defaultValue = "-1") long lastSeq) {
        return SseSupport.toSse(flows.structure(id, idemKey, lastSeq));
    }

    // ④ 用户产出提交（L2 填结论 / L3 全做；升档 gate 唯一口径 §9.4）
    @PostMapping("/{id}/structure/user")
    public Mono<R<SessionService.UserStructureResult>> userStructure(
            @PathVariable String id, @RequestBody ContentReq req) {
        return sessionService.submitUserStructure(id, req.content()).map(R::ok);
    }

    // ⑤ 反向训练（SSE）
    @PostMapping(value = "/{id}/reverse", produces = MediaType.TEXT_EVENT_STREAM_VALUE)
    public Flux<ServerSentEvent<Object>> reverse(
            @PathVariable String id,
            @RequestHeader(value = "X-Idempotency-Key", required = false) String idemKey,
            @RequestParam(value = "lastSeq", defaultValue = "-1") long lastSeq) {
        return SseSupport.toSse(flows.reverse(id, idemKey, lastSeq));
    }

    // 救火 → 30 秒微训练回看（§12）：取「AI 替你做的 3 个关键判断」
    @GetMapping("/{id}/firescue/micro")
    public Mono<R<List<String>>> microQuestions(@PathVariable String id) {
        return sessionService.microQuestions(id).map(R::ok);
    }

    // 救火微训练提交：D1/D2 任一 ≥2 计 1 次微训练
    @PostMapping("/{id}/firescue/micro")
    public Mono<R<SessionService.MicroResult>> microSubmit(
            @PathVariable String id, @RequestBody AnswerReq req) {
        return sessionService.submitMicro(id, req.answer()).map(R::ok);
    }

    // 穿透分析（SSE，配额校验 §4.4）
    @PostMapping(value = "/{id}/insight", produces = MediaType.TEXT_EVENT_STREAM_VALUE)
    public Flux<ServerSentEvent<Object>> insight(
            @PathVariable String id,
            @RequestHeader(value = "X-Idempotency-Key", required = false) String idemKey,
            @RequestParam(value = "lastSeq", defaultValue = "-1") long lastSeq) {
        return SseSupport.toSse(flows.insight(id, idemKey, lastSeq));
    }

    // 步骤流转 / 重新开始（守卫 §6.0）
    @PutMapping("/{id}/step")
    public R<Session> step(@PathVariable String id, @RequestBody StepReq req) {
        return R.ok(sessionService.stepTransition(id, Enums.parse(SessionStep.class, req.step(), "step")));
    }

    // 归档（关闭会话 → 写成长记录 + 调档，§6.0/§9.3/§10）
    @PostMapping("/{id}/archive")
    public R<SessionService.CloseResult> archive(@PathVariable String id) {
        return R.ok(sessionService.close(id));
    }
}
