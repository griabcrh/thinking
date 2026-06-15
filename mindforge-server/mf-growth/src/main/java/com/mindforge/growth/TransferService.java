package com.mindforge.growth;

import com.mindforge.common.api.BizException;
import com.mindforge.common.api.ErrorCode;
import com.mindforge.common.config.MindForgeProperties;
import com.mindforge.scoring.ScoreSourceA;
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
import java.time.Instant;
import java.util.List;
import java.util.concurrent.atomic.AtomicLong;

/**
 * 迁移分（§11.3）。训练结束 3–7 天后回填真实任务效果：一句感受 + 可选上传脱敏产物；
 * 产物用同一 §8 口径打分，与该用户 App 内训练分对比得「迁移分」（真实 vs 练习落差）。
 * 回填给积分激励，不强制。MySQL：mf_transfer。
 */
@Service
@DependsOnDatabaseInitialization
public class TransferService {

    private final ScoreSourceA scoreA;
    private final GrowthService growth;
    private final MindForgeProperties props;
    private final JdbcTemplate jdbc;

    private final AtomicLong seq = new AtomicLong(0);

    public TransferService(ScoreSourceA scoreA, GrowthService growth,
                           MindForgeProperties props, JdbcTemplate jdbc) {
        this.scoreA = scoreA;
        this.growth = growth;
        this.props = props;
        this.jdbc = jdbc;
    }

    @PostConstruct
    void initSeq() {
        Long max = jdbc.queryForObject(
                "SELECT COALESCE(MAX(CAST(SUBSTRING(id,2) AS UNSIGNED)),0) FROM mf_transfer", Long.class);
        seq.set(max == null ? 0 : max);
    }

    public Mono<TransferRecord> submit(String userId, String sessionId, String feedback, String artifact) {
        if (feedback == null || feedback.isBlank()) {
            throw BizException.of(ErrorCode.PARAM_INVALID, "请至少填一句实际效果感受");
        }
        // 无产物：只记感受，不算迁移分（仍给一半积分鼓励回填）。
        if (artifact == null || artifact.isBlank()) {
            TransferRecord r = new TransferRecord(userId, sessionId, feedback, null, null,
                    props.getTransfer().getRewardPoints() / 2, Instant.now());
            store(r);
            return Mono.just(r);
        }
        double trainAvg = growth.summary(userId).getAvgScore();
        return scoreA.depth(artifact, "transfer:" + sessionId, 0).map(ds -> {
            // 迁移分 = 真实任务表现 − 练习表现（≥0 说明能力迁移出去了）。
            double transferScore = Math.round((ds.getTotal() - trainAvg) * 10.0) / 10.0;
            TransferRecord r = new TransferRecord(userId, sessionId, feedback, ds.getTotal(),
                    transferScore, props.getTransfer().getRewardPoints(), Instant.now());
            store(r);
            return r;
        });
    }

    public List<TransferRecord> history(String userId) {
        return jdbc.query(
                "SELECT * FROM mf_transfer WHERE user_id=? ORDER BY create_time ASC, id ASC", MAPPER, userId);
    }

    private void store(TransferRecord r) {
        String id = "t" + seq.incrementAndGet();
        jdbc.update("""
                INSERT INTO mf_transfer (id, user_id, session_id, feedback_text, artifact,
                  artifact_score, transfer_score, reward_points, create_time)
                VALUES (?,?,?,?,?,?,?,?,?)
                """,
                id, r.getUserId(), r.getSessionId(), r.getFeedback(), null,
                r.getArtifactScore(), r.getTransferScore(), r.getRewardPoints(),
                Timestamp.from(r.getCreateTime()));
    }

    private static final RowMapper<TransferRecord> MAPPER = (rs, n) -> mapRow(rs);

    private static TransferRecord mapRow(ResultSet rs) throws SQLException {
        Integer artifactScore = (Integer) rs.getObject("artifact_score");
        java.math.BigDecimal ts = rs.getBigDecimal("transfer_score");
        Double transferScore = ts == null ? null : ts.doubleValue();
        Timestamp t = rs.getTimestamp("create_time");
        return new TransferRecord(rs.getString("user_id"), rs.getString("session_id"),
                rs.getString("feedback_text"), artifactScore, transferScore,
                rs.getInt("reward_points"), t == null ? Instant.now() : t.toInstant());
    }

    @Data
    @AllArgsConstructor
    public static class TransferRecord {
        private String userId;
        private String sessionId;
        private String feedback;
        /** 真实产物深度总分（无产物为 null）。 */
        private Integer artifactScore;
        /** 迁移分 = 真实任务 − 训练平均（无产物为 null）。 */
        private Double transferScore;
        private int rewardPoints;
        private Instant createTime;
    }
}
