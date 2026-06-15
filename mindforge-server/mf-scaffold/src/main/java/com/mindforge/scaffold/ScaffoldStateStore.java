package com.mindforge.scaffold;

import com.mindforge.common.config.MindForgeProperties;
import lombok.AllArgsConstructor;
import lombok.Data;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.core.RowMapper;
import org.springframework.stereotype.Service;

import java.sql.ResultSet;
import java.sql.SQLException;
import java.util.List;

/**
 * 脚手架档位运行态（§9.3 调档状态机的状态持有方）。粒度 =「该用户 × 该场景」；
 * 连续达标 N 次升档、连续吃力 N 次降档，由 {@link ScaffoldEngine} 判定规则。
 * 初始档由基线测写入（§9.2，存 user×'*' 全局行），未做基线时落 L1 兜底。MySQL：mf_scaffold_state。
 */
@Service
public class ScaffoldStateStore {

    private static final String GLOBAL = "*";

    private final ScaffoldEngine engine;
    private final MindForgeProperties props;
    private final JdbcTemplate jdbc;

    public ScaffoldStateStore(ScaffoldEngine engine, MindForgeProperties props, JdbcTemplate jdbc) {
        this.engine = engine;
        this.props = props;
        this.jdbc = jdbc;
    }

    @Data
    public static class State {
        private ScaffoldLevel level = ScaffoldLevel.L1;
        private int consecutiveQualified;
        private int consecutiveStruggle;
    }

    /** 基线测结果写入全局初始档（§9.2）。 */
    public void assignInitial(String userId, ScaffoldLevel level) {
        upsert(userId, GLOBAL, level, 0, 0);
    }

    /** 取该用户×该场景当前档位；场景无记录时继承基线初始档。 */
    public ScaffoldLevel levelFor(String userId, String scenarioCode) {
        return stateFor(userId, scenarioCode).getLevel();
    }

    /** 用户手动调档（§9.1「用户也可手动调」）。 */
    public synchronized ScaffoldLevel manualSet(String userId, String scenarioCode, ScaffoldLevel level) {
        upsert(userId, scenarioCode, level, 0, 0);
        return level;
    }

    /**
     * 一次训练会话结束后回写信号并按 §9.3 调档。
     *
     * @return 调档结果（含是否变化与解锁进度提示，§9.3 可见性）
     */
    public synchronized Adjustment onSessionResult(String userId, String scenarioCode,
                                                   boolean qualified, boolean struggle) {
        State s = stateFor(userId, scenarioCode);
        s.setConsecutiveQualified(qualified ? s.getConsecutiveQualified() + 1 : 0);
        s.setConsecutiveStruggle(struggle ? s.getConsecutiveStruggle() + 1 : 0);

        ScaffoldLevel before = s.getLevel();
        ScaffoldLevel after = engine.nextLevel(before, s.getConsecutiveQualified(), s.getConsecutiveStruggle());
        if (after != before) {
            s.setLevel(after);
            s.setConsecutiveQualified(0);
            s.setConsecutiveStruggle(0);
        }
        upsert(userId, scenarioCode, s.getLevel(), s.getConsecutiveQualified(), s.getConsecutiveStruggle());

        int need = props.getScaffold().getUpgradeConsecutive() - s.getConsecutiveQualified();
        String hint = after == ScaffoldLevel.L3 ? "已是放手模式"
                : "再练 " + Math.max(need, 1) + " 次（达标）可解锁 " + after.up().name() + " " + after.up().getLabel();
        return new Adjustment(before, after, after != before, hint);
    }

    // ---------- 内部 ----------
    /** 取场景态；无记录时继承全局初始档（不落库，读时合成）。 */
    private State stateFor(String userId, String scenarioCode) {
        State s = load(userId, scenarioCode);
        if (s != null) {
            return s;
        }
        State global = load(userId, GLOBAL);
        State fresh = new State();
        if (global != null) {
            fresh.setLevel(global.getLevel());
        }
        return fresh;
    }

    private State load(String userId, String scenarioCode) {
        List<State> list = jdbc.query(
                "SELECT level, consecutive_qualified, consecutive_struggle FROM mf_scaffold_state "
                        + "WHERE user_id=? AND scenario_code=?",
                MAPPER, userId, scenarioCode);
        return list.stream().findFirst().orElse(null);
    }

    private void upsert(String userId, String scenarioCode, ScaffoldLevel level, int qualified, int struggle) {
        jdbc.update("""
                INSERT INTO mf_scaffold_state (user_id, scenario_code, level,
                  consecutive_qualified, consecutive_struggle)
                VALUES (?,?,?,?,?)
                ON DUPLICATE KEY UPDATE level=VALUES(level),
                  consecutive_qualified=VALUES(consecutive_qualified),
                  consecutive_struggle=VALUES(consecutive_struggle)
                """, userId, scenarioCode, level.name(), qualified, struggle);
    }

    private static final RowMapper<State> MAPPER = (rs, n) -> mapRow(rs);

    private static State mapRow(ResultSet rs) throws SQLException {
        State s = new State();
        String lvl = rs.getString("level");
        s.setLevel(lvl == null ? ScaffoldLevel.L1 : ScaffoldLevel.valueOf(lvl));
        s.setConsecutiveQualified(rs.getInt("consecutive_qualified"));
        s.setConsecutiveStruggle(rs.getInt("consecutive_struggle"));
        return s;
    }

    @Data
    @AllArgsConstructor
    public static class Adjustment {
        private ScaffoldLevel before;
        private ScaffoldLevel after;
        private boolean changed;
        /** §9.3 可见性：「再练 X 次可解锁放手模式」正向激励文案。 */
        private String unlockHint;
    }
}
