package com.mindforge.train;

import com.mindforge.common.api.BizException;
import com.mindforge.common.api.ErrorCode;
import com.mindforge.common.config.MindForgeProperties;
import com.mindforge.common.stream.StreamEvent;
import com.mindforge.llm.LlmProvider;
import com.mindforge.llm.LlmRequest;
import com.mindforge.llm.PromptTemplate;
import com.mindforge.safety.ContentSafetyService;
import com.mindforge.scoring.ScoreSourceA;
import com.mindforge.stats.EventRecorder;
import com.mindforge.train.model.Session;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;
import reactor.core.publisher.Flux;
import reactor.core.publisher.Mono;

import java.util.LinkedHashMap;
import java.util.Map;
import java.util.concurrent.atomic.AtomicLong;

/**
 * 分支 B：AI 自由追问（§6.2）。一来一回：流式出下一问（token）→ 对本轮回答评分（score）→ done。
 * <p>提示阶梯由<b>服务端</b>判定（§3.1/§6.2）：delta ≤ probe.hint.deltaThreshold 连续
 * probe.hint.triggerRounds 轮 → 逐级降级（1 更小问题 / 2 方向选项 / 3 填空），不依赖客户端传档。
 * 单追问点达 quota.probe.perPoint 轮自动收束并小结「卡在哪、下次往哪想」。
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class ProbeAiService {

    private final LlmProvider llm;
    private final ScoreSourceA scoreA;
    private final ContentSafetyService safety;
    private final EventRecorder events;
    private final MindForgeProperties props;

    /** 提交本轮回答，流式返回「下一个追问 + 本轮深度分」；到达轮次上限改为收束小结。 */
    public Flux<StreamEvent> stream(Session session, String answer) {
        if (session.isProbePointClosed()) {
            throw BizException.of(ErrorCode.STEP_TRANSITION_ILLEGAL,
                    "本追问点已收束，请进入 ④ 结构化，或「重新开始本步」再开一个追问点");
        }
        AtomicLong seq = new AtomicLong();

        // 服务端判定提示阶梯档（基于到上一轮为止的无进展轮数）。
        int hintLevel = hintLevelOf(session);
        if (hintLevel > 0) {
            session.setHintTriggers(session.getHintTriggers() + 1);
            events.record("hint_ladder_trigger", session.getUserId(), session.getId(),
                    Map.of("level", hintLevel, "branch", "AI"));
        }

        LlmRequest probeReq = LlmRequest.builder()
                .template(PromptTemplate.PROBING)
                .var("frameworkCode", session.getFrameworkCode() == null ? "" : session.getFrameworkCode())
                .var("rawDump", session.getRawDump() == null ? "" : session.getRawDump())
                .var("answer", answer)
                .var("hintLevel", hintLevel == 0 ? "" : String.valueOf(hintLevel))
                .temperature(props.getProbe().getTemperature())
                .build();

        Flux<StreamEvent> tokens = llm.streamTokens(probeReq)
                .map(safety::filterOutput)
                .map(t -> StreamEvent.token(seq.getAndIncrement(), t));

        int prevTotal = session.getDepthTotal();
        Mono<StreamEvent> score = scoreA.depth(answer, "AI:" + session.getFrameworkCode(), prevTotal)
                .doOnNext(ds -> {
                    session.setDepthTotal(ds.getTotal());
                    session.setDepthTier(ds.getTier().getLabel());
                    session.setMaxDepthTotal(Math.max(session.getMaxDepthTotal(), ds.getTotal()));
                    session.setTurnCount(session.getTurnCount() + 1);
                    session.setAiRounds(session.getAiRounds() + 1);
                    // §10.1 有效推进轮次 / §3.1 无进展计数
                    if (ds.getDelta() > props.getProbe().getHintDeltaThreshold()) {
                        session.setEffRounds(session.getEffRounds() + 1);
                        session.setNoProgressStreak(0);
                    } else {
                        session.setNoProgressStreak(session.getNoProgressStreak() + 1);
                    }
                    events.record("probe_ai_turn", session.getUserId(), session.getId(),
                            Map.of("total", ds.getTotal(), "delta", ds.getDelta(),
                                    "round", session.getAiRounds()));
                })
                .map(ds -> StreamEvent.of(seq.getAndIncrement(), StreamEvent.SCORE, ds));

        Mono<StreamEvent> done = Mono.fromSupplier(() -> {
            Map<String, Object> data = new LinkedHashMap<>();
            data.put("turn", session.getTurnCount());
            data.put("round", session.getAiRounds());
            // §6.2 单追问点上限：自动收束并小结。
            if (session.getAiRounds() >= props.getQuota().getProbePerPoint()) {
                session.setProbePointClosed(true);
                data.put("closed", true);
                data.put("summary", closureSummary(session));
                events.record("probe_point_closed", session.getUserId(), session.getId(),
                        Map.of("rounds", session.getAiRounds(), "maxTotal", session.getMaxDepthTotal()));
            }
            return StreamEvent.of(seq.getAndIncrement(), StreamEvent.DONE, data);
        });

        return safety.checkInput(answer)
                .thenMany(Flux.concat(tokens, score.flux(), done.flux()))
                .onErrorResume(BizException.class, Mono::error)
                .onErrorResume(e -> {
                    log.warn("AI 追问流式失败: {}", e.getMessage());
                    return Flux.just(StreamEvent.of(seq.getAndIncrement(), StreamEvent.ERROR, e.getMessage()));
                });
    }

    /** 用户主动「够了，去结构化」：收束当前追问点（§6.0 PROBING→STRUCTURE 守卫的另一来源）。 */
    public void closePoint(Session session) {
        session.setProbePointClosed(true);
        events.record("probe_point_closed", session.getUserId(), session.getId(),
                Map.of("rounds", session.getAiRounds(), "byUser", true));
    }

    /** hint_level：连续无进展达 triggerRounds 后从 1 起逐轮加深，封顶 3（§3.1 提示阶梯）。 */
    private int hintLevelOf(Session s) {
        int trigger = props.getProbe().getHintTriggerRounds();
        if (s.getNoProgressStreak() < trigger) {
            return 0;
        }
        return Math.min(s.getNoProgressStreak() - trigger + 1, 3);
    }

    private String closureSummary(Session s) {
        return "本追问点已到 " + props.getQuota().getProbePerPoint() + " 轮上限。我们卡在了「"
                + (s.getDepthTier() == null ? "表面" : s.getDepthTier())
                + "」档；下次可以往「先质疑一个隐含前提，再补一条完整因果链」的方向想。";
    }
}
