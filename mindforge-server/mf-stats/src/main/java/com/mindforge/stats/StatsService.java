package com.mindforge.stats;

import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;

import java.util.LinkedHashMap;
import java.util.Map;

/**
 * 运营统计聚合（§17 mf_stat_daily / §12 指标对齐）。M1 实时聚合内存埋点；生产为 W3 离线聚合。
 * 北极星 =「完成训练会话数」：剔除纯救火（is_firescue）且剔除未走 ⑤ 的会话（reverse_skipped）；
 * 救火→微训练转化率单列为健康度指标。
 */
@Service
@RequiredArgsConstructor
public class StatsService {

    private final EventRecorder events;

    public Map<String, Object> summary() {
        long sessionStart = events.count("session_start");
        long sessionEnd = events.count("session_end");
        // 北极星口径：完成（走到 ⑤）且非救火。
        long northStar = events.count("session_end", e ->
                Boolean.FALSE.equals(e.getProps().get("firescue"))
                        && Boolean.FALSE.equals(e.getProps().get("reverseSkipped")));
        long firescueEnd = events.count("session_end", e ->
                Boolean.TRUE.equals(e.getProps().get("firescue")));
        long microSubmit = events.count("micro_train_submit");
        long microPassed = events.count("micro_train_submit", e ->
                Boolean.TRUE.equals(e.getProps().get("passed")));

        // 5 步漏斗（PRD §3.1：③ 是最高风险流失点，重点监控）。
        Map<String, Long> funnel = new LinkedHashMap<>();
        funnel.put("①session_start", sessionStart);
        funnel.put("②dump_saved", events.count("dump_saved"));
        funnel.put("③probe_branch", events.count("probe_branch"));
        funnel.put("③probe_turns", events.count("probe_ai_turn") + scriptTurns());
        funnel.put("④structure", events.count("structure_generated") + events.count("structure_user_submitted"));
        funnel.put("⑤reverse", events.count("reverse_start"));
        funnel.put("closed", sessionEnd);

        Map<String, Object> m = new LinkedHashMap<>();
        m.put("northStarTrainSessions", northStar);
        m.put("firescueSessions", firescueEnd);
        m.put("microConvertRate", firescueEnd == 0 ? 0.0
                : Math.round((double) microPassed / firescueEnd * 100.0) / 100.0);
        m.put("microSubmits", microSubmit);
        m.put("microPassed", microPassed);
        m.put("hintLadderTriggers", events.count("hint_ladder_trigger"));
        m.put("probePointClosed", events.count("probe_point_closed"));
        m.put("scaffoldAdjusts", events.count("scaffold_adjust", e ->
                Boolean.TRUE.equals(e.getProps().get("changed"))));
        m.put("funnel", funnel);
        m.put("totalEvents", events.all().size());
        return m;
    }

    /** 固化分支轮次：埋点中无独立事件名，按 hint+session 维度近似（M1 简化）。 */
    private long scriptTurns() {
        return events.count("hint_ladder_trigger", e -> "SCRIPT".equals(e.getProps().get("branch")));
    }
}
