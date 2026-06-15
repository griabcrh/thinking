package com.mindforge.web;

import com.mindforge.common.api.BizException;
import com.mindforge.common.api.ErrorCode;
import com.mindforge.common.stream.IdempotencyStore;
import com.mindforge.common.stream.StreamEvent;
import com.mindforge.growth.GrowthService;
import com.mindforge.insight.InsightService;
import com.mindforge.ppt.PptService;
import com.mindforge.roleview.RoleViewService;
import com.mindforge.stats.EventRecorder;
import com.mindforge.train.SessionService;
import com.mindforge.train.model.Session;
import com.mindforge.user.QuotaService;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;
import reactor.core.publisher.Flux;

import java.util.LinkedHashMap;
import java.util.Map;
import java.util.concurrent.atomic.AtomicLong;

/**
 * 流式业务编排（§18.1）：SSE 控制器与 /ws/stream 共用同一套逻辑，仅传输层不同。
 * 统一处理：配额预扣（§15.1）→ 幂等回放（§18.2）→ 业务流。
 */
@Component
@RequiredArgsConstructor
public class StreamFlows {

    private final SessionService sessionService;
    private final RoleViewService roleViewService;
    private final PptService pptService;
    private final InsightService insightService;
    private final GrowthService growthService;
    private final QuotaService quota;
    private final IdempotencyStore idempotency;
    private final EventRecorder events;

    /** ③ 分支 B AI 追问（PROBE_AI）。每轮预扣一次 probe 日配额。 */
    public Flux<StreamEvent> probeAi(String sessionId, String answer, String idemKey, long lastSeq) {
        Session s = sessionService.get(sessionId);
        return idempotency.execute(idemKey, lastSeq, () -> {
            quota.acquire(s.getUserId(), QuotaService.QuotaType.PROBE_DAILY);
            return sessionService.streamAiProbe(sessionId, answer);
        });
    }

    /** ④ 结构化（STRUCTURE）。 */
    public Flux<StreamEvent> structure(String sessionId, String idemKey, long lastSeq) {
        return idempotency.execute(idemKey, lastSeq, () -> sessionService.structureStream(sessionId));
    }

    /** ⑤ 反向质疑（REVERSE）。 */
    public Flux<StreamEvent> reverse(String sessionId, String idemKey, long lastSeq) {
        return idempotency.execute(idemKey, lastSeq, () -> sessionService.reverseStream(sessionId));
    }

    /**
     * 角色视角揭晓（ROLE_REVEAL，§13 绑定 session）。先猜后揭晓：命中率写雷达「换位视野度」；
     * 未先猜（L1 纯看 AI）不计入换位视野度。
     */
    public Flux<StreamEvent> roleReveal(String sessionId, String idemKey, long lastSeq) {
        return idempotency.execute(idemKey, lastSeq, () -> {
            Session s = sessionService.get(sessionId);
            if (!"role_view".equals(s.getMode())) {
                throw BizException.of(ErrorCode.PARAM_INVALID, "非角色视角会话");
            }
            RoleViewService.RevealResult result = roleViewService.reveal(
                    s.getPersonaCode(), s.getRoleQuestion(), s.getRoleGuess());
            boolean guessed = s.getRoleGuess() != null && !s.getRoleGuess().isEmpty();
            if (guessed) {
                growthService.updateRoleVision(s.getUserId(), result.getHitRatio());
            }
            events.record("role_reveal", s.getUserId(), s.getId(),
                    Map.of("persona", s.getPersonaCode(), "hitRatio", result.getHitRatio(),
                            "guessed", guessed));
            AtomicLong seq = new AtomicLong();
            Map<String, Object> data = new LinkedHashMap<>();
            data.put("reveal", result);
            data.put("visionCounted", guessed);
            return Flux.just(
                    StreamEvent.of(seq.getAndIncrement(), "reveal", data),
                    StreamEvent.of(seq.getAndIncrement(), StreamEvent.DONE, Map.of()));
        });
    }

    /** PPT 大纲（PPT_OUTLINE，§14 绑定 session）。预扣 ppt 日配额。 */
    public Flux<StreamEvent> pptOutline(String sessionId, String idemKey, long lastSeq) {
        return idempotency.execute(idemKey, lastSeq, () -> {
            Session s = sessionService.get(sessionId);
            quota.acquire(s.getUserId(), QuotaService.QuotaType.PPT_DAILY);
            String scenario = s.getScenarioCode() == null ? "work_report" : s.getScenarioCode();
            AtomicLong seq = new AtomicLong();
            return pptService.generate(scenario, s.getRawDump(), s.getId())
                    .flatMapMany(outline -> {
                        events.record("ppt_generated", s.getUserId(), s.getId(),
                                Map.of("outlineId", outline.getId(),
                                        "leadConclusionRatio", outline.getLeadConclusionRatio()));
                        return Flux.just(
                                StreamEvent.of(seq.getAndIncrement(), "outline", outline),
                                StreamEvent.of(seq.getAndIncrement(), StreamEvent.DONE,
                                        Map.of("outlineId", outline.getId())));
                    });
        });
    }

    /** 穿透分析（INSIGHT，§3.5 高成本）。预扣 insight 日配额。 */
    public Flux<StreamEvent> insight(String sessionId, String idemKey, long lastSeq) {
        return idempotency.execute(idemKey, lastSeq, () -> {
            Session s = sessionService.get(sessionId);
            quota.acquire(s.getUserId(), QuotaService.QuotaType.INSIGHT_DAILY);
            events.record("insight_start", s.getUserId(), s.getId());
            String context = (s.getRawDump() == null ? "" : s.getRawDump())
                    + (s.getDepthTier() == null ? "" : "\n当前深度档位：" + s.getDepthTier());
            return insightService.stream(context);
        });
    }
}
