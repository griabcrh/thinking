package com.mindforge.growth;

import com.mindforge.common.util.Json;
import lombok.AllArgsConstructor;
import lombok.Data;
import org.springframework.boot.sql.init.dependency.DependsOnDatabaseInitialization;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.core.RowMapper;
import org.springframework.stereotype.Service;

import jakarta.annotation.PostConstruct;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Timestamp;
import java.time.Instant;
import java.util.List;
import java.util.concurrent.atomic.AtomicLong;

/**
 * 成长系统（§10）。5 维雷达：结论先行度(user/ai 两条) / 论据充分度 / 追问穿透度 /
 * 独立完成度 / 换位视野度。全部引用打分源 A/B 已产出信号，不二次拍分。
 * 救火会话（is_firescue）不进成长统计。MySQL：mf_growth_record + mf_role_vision。
 */
@Service
@DependsOnDatabaseInitialization
public class GrowthService {

    private final JdbcTemplate jdbc;
    private final Json json;
    private final AtomicLong seq = new AtomicLong(0);

    public GrowthService(JdbcTemplate jdbc, Json json) {
        this.jdbc = jdbc;
        this.json = json;
    }

    @PostConstruct
    void initSeq() {
        Long max = jdbc.queryForObject(
                "SELECT COALESCE(MAX(CAST(SUBSTRING(id,2) AS UNSIGNED)),0) FROM mf_growth_record", Long.class);
        seq.set(max == null ? 0 : max);
    }

    public void record(GrowthRecord r) {
        if (r.isFirescue() && !r.isMicro()) {
            return; // 纯救火不进成长统计（微训练例外，§12 计 1 次微训练）
        }
        String id = "g" + seq.incrementAndGet();
        Instant ct = r.getCreateTime() == null ? Instant.now() : r.getCreateTime();
        jdbc.update("""
                INSERT INTO mf_growth_record (id, user_id, session_id, scenario_code, total_score,
                  radar_json, penetration_branch, is_micro, is_firescue, create_time)
                VALUES (?,?,?,?,?,?,?,?,?,?)
                """,
                id, r.getUserId(), r.getSessionId(), r.getScenarioCode(), r.getTotalScore(),
                json.write(r.getRadar()), r.getPenetrationBranch(),
                r.isMicro() ? 1 : 0, r.isFirescue() ? 1 : 0, Timestamp.from(ct));
    }

    public List<GrowthRecord> history(String userId) {
        return jdbc.query(
                "SELECT * FROM mf_growth_record WHERE user_id=? ORDER BY create_time ASC, id ASC",
                mapper, userId);
    }

    /** 完整训练次数（不含微训练），复测触发条件之一（§11.1 retest.triggerSessions）。 */
    public int trainCount(String userId) {
        Integer c = jdbc.queryForObject(
                "SELECT COUNT(*) FROM mf_growth_record WHERE user_id=? AND is_micro=0", Integer.class, userId);
        return c == null ? 0 : c;
    }

    public void updateRoleVision(String userId, double hitRatio) {
        jdbc.update("""
                INSERT INTO mf_role_vision (user_id, hit_ratio) VALUES (?,?)
                ON DUPLICATE KEY UPDATE hit_ratio=VALUES(hit_ratio)
                """, userId, hitRatio);
    }

    public double latestRoleVision(String userId) {
        Double v = jdbc.queryForObject("""
                SELECT COALESCE((SELECT hit_ratio FROM mf_role_vision WHERE user_id=?),0)
                """, Double.class, userId);
        return v == null ? 0.0 : v;
    }

    /** 统计卡片 + 当前 5 维雷达（取最近一次完整训练；曲线只画 user 分，§9.4）。 */
    public GrowthSummary summary(String userId) {
        List<GrowthRecord> h = history(userId);
        List<GrowthRecord> full = h.stream().filter(r -> !r.isMicro()).toList();
        int microCount = h.size() - full.size();
        if (full.isEmpty()) {
            return new GrowthSummary(0, microCount, 0, new Radar(0, 0, 0, 0, 0, 0));
        }
        double avg = full.stream().mapToInt(GrowthRecord::getTotalScore).average().orElse(0);
        Radar latest = full.get(full.size() - 1).getRadar();
        return new GrowthSummary(full.size(), microCount, Math.round(avg * 10.0) / 10.0, latest);
    }

    private final RowMapper<GrowthRecord> mapper = (rs, n) -> mapRow(rs);

    private GrowthRecord mapRow(ResultSet rs) throws SQLException {
        GrowthRecord r = new GrowthRecord();
        r.setUserId(rs.getString("user_id"));
        r.setSessionId(rs.getString("session_id"));
        r.setScenarioCode(rs.getString("scenario_code"));
        r.setTotalScore(rs.getInt("total_score"));
        r.setRadar(json.read(rs.getString("radar_json"), Radar.class));
        r.setPenetrationBranch(rs.getString("penetration_branch"));
        r.setMicro(rs.getBoolean("is_micro"));
        r.setFirescue(rs.getBoolean("is_firescue"));
        Timestamp t = rs.getTimestamp("create_time");
        r.setCreateTime(t == null ? Instant.now() : t.toInstant());
        return r;
    }

    @Data
    public static class GrowthRecord {
        private String userId;
        private String sessionId;
        private String scenarioCode;
        private int totalScore;
        private Radar radar;
        /** SCRIPT / AI / MIXED */
        private String penetrationBranch;
        private boolean micro;
        private boolean firescue;
        private Instant createTime = Instant.now();
    }

    /**
     * 5 维雷达快照（全部归一到 0–100）。结论先行度拆 user/ai（§9.4），曲线只画 user、ai 仅对照灰线。
     */
    @Data
    @AllArgsConstructor
    public static class Radar {
        private double leadConclusionUser;
        private double leadConclusionAi;
        private double evidenceSufficiency;
        private double penetration;
        private double independence;
        private double roleViewVision;
    }

    @Data
    @AllArgsConstructor
    public static class GrowthSummary {
        /** 完整训练次数（北极星口径素材，不含微训练）。 */
        private int trainCount;
        /** 救火→微训练次数（§12 健康度）。 */
        private int microCount;
        private double avgScore;
        private Radar radar;
    }
}
