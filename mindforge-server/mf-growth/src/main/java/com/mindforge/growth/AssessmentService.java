package com.mindforge.growth;

import com.mindforge.common.api.BizException;
import com.mindforge.common.api.ErrorCode;
import com.mindforge.common.config.MindForgeProperties;
import com.mindforge.common.util.Json;
import com.mindforge.scaffold.ScaffoldEngine;
import com.mindforge.scaffold.ScaffoldLevel;
import com.mindforge.scaffold.ScaffoldStateStore;
import com.mindforge.scoring.ScoreSourceA;
import com.mindforge.scoring.ScoreSourceB;
import com.mindforge.scoring.model.DepthScore;
import com.mindforge.scoring.model.StructureScore;
import lombok.AllArgsConstructor;
import lombok.Data;
import org.springframework.boot.sql.init.dependency.DependsOnDatabaseInitialization;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.core.RowMapper;
import org.springframework.stereotype.Service;
import reactor.core.publisher.Mono;

import jakarta.annotation.PostConstruct;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Timestamp;
import java.time.Duration;
import java.time.Instant;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.atomic.AtomicLong;

/**
 * 前后测（§11.1）。基线测：首次使用限时产出，仅评分不教学，结果同时定 §9.2 初始脚手架档；
 * 复测：满 retest.triggerWeeks 周或 triggerSessions 次（先到为准），同口径盲评取前后差值。
 * 评分全部走打分源 A（深度）+ B（结构），同一把尺（§8 无二次拍分）。MySQL：mf_assessment。
 */
@Service
@DependsOnDatabaseInitialization
public class AssessmentService {

    private final ScoreSourceA scoreA;
    private final ScoreSourceB scoreB;
    private final ScaffoldEngine scaffoldEngine;
    private final ScaffoldStateStore scaffoldState;
    private final GrowthService growth;
    private final MindForgeProperties props;
    private final JdbcTemplate jdbc;
    private final Json json;

    private final AtomicLong seq = new AtomicLong(0);

    public AssessmentService(ScoreSourceA scoreA, ScoreSourceB scoreB, ScaffoldEngine scaffoldEngine,
                             ScaffoldStateStore scaffoldState, GrowthService growth,
                             MindForgeProperties props, JdbcTemplate jdbc, Json json) {
        this.scoreA = scoreA;
        this.scoreB = scoreB;
        this.scaffoldEngine = scaffoldEngine;
        this.scaffoldState = scaffoldState;
        this.growth = growth;
        this.props = props;
        this.jdbc = jdbc;
        this.json = json;
    }

    @PostConstruct
    void initSeq() {
        Long max = jdbc.queryForObject(
                "SELECT COALESCE(MAX(CAST(SUBSTRING(id,2) AS UNSIGNED)),0) FROM mf_assessment", Long.class);
        seq.set(max == null ? 0 : max);
    }

    /** 基线测：评分 + 定初始档（§9.2）。重复提交以首次为准（基线不可刷）。 */
    public Mono<BaselineResult> baseline(String userId, String topic, String artifact) {
        if (hasBaseline(userId)) {
            throw BizException.of(ErrorCode.PARAM_INVALID, "基线测已完成，不可重做（防刷基线）");
        }
        return score(userId, "baseline", topic, artifact).map(a -> {
            ScaffoldLevel level = scaffoldEngine.initialLevel(
                    a.getStructure().getLeadConclusionRatio(), a.getDepth().getTier());
            insert(a, level.name());
            scaffoldState.assignInitial(userId, level);
            return new BaselineResult(a, level,
                    switch (level) {
                        case L3 -> "基线已展现「结论先行 + 穿透」——直接从放手模式起步";
                        case L2 -> "基线结构不错——从半扶模式起步，结论句自己写";
                        case L1 -> "从全扶模式起步，先体验好结构长什么样";
                    });
        });
    }

    /** 复测资格：满 N 周 或 满 N 次完整训练（先到为准，§11.1）。 */
    public Map<String, Object> retestEligibility(String userId) {
        Assessment base = baselineOf(userId);
        Map<String, Object> m = new LinkedHashMap<>();
        if (base == null) {
            m.put("eligible", false);
            m.put("reason", "尚未完成基线测");
            return m;
        }
        long weeks = Duration.between(base.getCreateTime(), Instant.now()).toDays() / 7;
        int sessions = growth.trainCount(userId);
        boolean eligible = weeks >= props.getRetest().getTriggerWeeks()
                || sessions >= props.getRetest().getTriggerSessions();
        m.put("eligible", eligible);
        m.put("weeksSinceBaseline", weeks);
        m.put("trainSessions", sessions);
        m.put("needWeeks", props.getRetest().getTriggerWeeks());
        m.put("needSessions", props.getRetest().getTriggerSessions());
        return m;
    }

    /** 复测：同口径评分，输出与基线的逐维差值（你的进步在哪一维）。 */
    public Mono<RetestResult> retest(String userId, String topic, String artifact) {
        Assessment base = baselineOf(userId);
        if (base == null) {
            throw BizException.of(ErrorCode.PARAM_INVALID, "尚未完成基线测，无法复测");
        }
        Map<String, Object> elig = retestEligibility(userId);
        if (!(boolean) elig.get("eligible")) {
            throw BizException.of(ErrorCode.PARAM_INVALID,
                    "未达复测触发条件（满 " + props.getRetest().getTriggerWeeks() + " 周或 "
                            + props.getRetest().getTriggerSessions() + " 次训练，先到为准）");
        }
        return score(userId, "retest", topic, artifact).map(a -> {
            insert(a, null);
            Map<String, Object> diff = new LinkedHashMap<>();
            diff.put("depthTotal", a.getDepth().getTotal() - base.getDepth().getTotal());
            diff.put("leadConclusionRatio", round2(a.getStructure().getLeadConclusionRatio()
                    - base.getStructure().getLeadConclusionRatio()));
            diff.put("factRatio", round2(a.getStructure().getFactRatio()
                    - base.getStructure().getFactRatio()));
            return new RetestResult(base, a, diff);
        });
    }

    /** 取该用户最近一次基线测（用列里的标量重建评分对象，无需反序列化 builder 模型）。 */
    public Assessment baselineOf(String userId) {
        List<Assessment> list = jdbc.query(
                "SELECT * FROM mf_assessment WHERE user_id=? AND type='baseline' ORDER BY create_time DESC, id DESC LIMIT 1",
                MAPPER, userId);
        return list.stream().findFirst().orElse(null);
    }

    // ---------- 内部 ----------
    private boolean hasBaseline(String userId) {
        Integer c = jdbc.queryForObject(
                "SELECT COUNT(*) FROM mf_assessment WHERE user_id=? AND type='baseline'", Integer.class, userId);
        return c != null && c > 0;
    }

    private void insert(Assessment a, String scaffoldAssigned) {
        String id = "a" + seq.incrementAndGet();
        jdbc.update("""
                INSERT INTO mf_assessment (id, user_id, type, topic, artifact, depth_total,
                  lead_conclusion_ratio, fact_ratio, evidence_count, depth_json, structure_json,
                  scaffold_assigned, create_time)
                VALUES (?,?,?,?,?,?,?,?,?,?,?,?,?)
                """,
                id, a.getUserId(), a.getType(), a.getTopic(), a.getArtifact(),
                a.getDepth().getTotal(), a.getStructure().getLeadConclusionRatio(),
                a.getStructure().getFactRatio(), a.getStructure().getEvidenceCount(),
                json.write(a.getDepth()), json.write(a.getStructure()),
                scaffoldAssigned, Timestamp.from(a.getCreateTime()));
    }

    /** 统一评分入口：文本产物 → A 深度 + B 结构（文本先转大纲再解析，口径不变）。 */
    private Mono<Assessment> score(String userId, String type, String topic, String artifact) {
        if (artifact == null || artifact.isBlank()) {
            throw BizException.of(ErrorCode.PARAM_INVALID, "产物内容不能为空");
        }
        StructureScore ss = scoreB.structure(scoreB.toOutlineJson(artifact));
        return scoreA.depth(artifact, type + ":" + (topic == null ? "" : topic), 0)
                .map(ds -> new Assessment(userId, type, topic, artifact, ds, ss, Instant.now()));
    }

    private double round2(double v) {
        return Math.round(v * 100.0) / 100.0;
    }

    private final RowMapper<Assessment> MAPPER = (rs, n) -> mapRow(rs);

    private Assessment mapRow(ResultSet rs) throws SQLException {
        // 用标量列重建最小评分对象（diff/资格判定只需 total / leadConclusion / factRatio）。
        DepthScore depth = DepthScore.builder().total(rs.getInt("depth_total")).build();
        StructureScore structure = StructureScore.builder()
                .leadConclusionRatio(rs.getDouble("lead_conclusion_ratio"))
                .factRatio(rs.getDouble("fact_ratio"))
                .evidenceCount(rs.getInt("evidence_count"))
                .build();
        Timestamp t = rs.getTimestamp("create_time");
        return new Assessment(rs.getString("user_id"), rs.getString("type"), rs.getString("topic"),
                rs.getString("artifact"), depth, structure, t == null ? Instant.now() : t.toInstant());
    }

    @Data
    @AllArgsConstructor
    public static class Assessment {
        private String userId;
        /** baseline / retest */
        private String type;
        private String topic;
        private String artifact;
        private DepthScore depth;
        private StructureScore structure;
        private Instant createTime;
    }

    @Data
    @AllArgsConstructor
    public static class BaselineResult {
        private Assessment assessment;
        /** §9.2 基线测定的初始档位。 */
        private ScaffoldLevel scaffoldAssigned;
        private String note;
    }

    @Data
    @AllArgsConstructor
    public static class RetestResult {
        private Assessment baseline;
        private Assessment retest;
        /** 前后差值：depthTotal / leadConclusionRatio / factRatio。 */
        private Map<String, Object> diff;
    }
}
