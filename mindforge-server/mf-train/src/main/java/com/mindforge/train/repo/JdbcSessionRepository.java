package com.mindforge.train.repo;

import com.fasterxml.jackson.core.type.TypeReference;
import com.mindforge.common.util.Json;
import com.mindforge.probe.model.ProbeRun;
import com.mindforge.scaffold.ScaffoldLevel;
import com.mindforge.train.model.ProbeBranch;
import com.mindforge.train.model.Session;
import com.mindforge.train.model.SessionMode;
import com.mindforge.train.model.SessionStep;
import org.springframework.boot.sql.init.dependency.DependsOnDatabaseInitialization;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.core.RowMapper;
import org.springframework.stereotype.Repository;

import jakarta.annotation.PostConstruct;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Timestamp;
import java.time.Instant;
import java.util.List;
import java.util.Optional;
import java.util.concurrent.atomic.AtomicLong;

/**
 * 会话仓储 MySQL 实现（mf_session）。整库真实落库：标量列直存，
 * ③ 固化运行态 / 微训练题 / 角色先猜等嵌套结构以 JSON 列持久化。
 * id 沿用应用生成的字符串（s{n}），跨重启由 MAX(id) 续号保证不冲突。
 */
@Repository
@DependsOnDatabaseInitialization
public class JdbcSessionRepository implements SessionRepository {

    private final JdbcTemplate jdbc;
    private final Json json;
    private final AtomicLong seq = new AtomicLong(1000);

    private static final TypeReference<List<String>> STR_LIST = new TypeReference<>() {};

    public JdbcSessionRepository(JdbcTemplate jdbc, Json json) {
        this.jdbc = jdbc;
        this.json = json;
    }

    /** 启动续号：从已存 id 的最大数字后缀接着发号，避免重启后 id 撞车。 */
    @PostConstruct
    void initSeq() {
        Long max = jdbc.queryForObject(
                "SELECT COALESCE(MAX(CAST(SUBSTRING(id,2) AS UNSIGNED)),1000) FROM mf_session", Long.class);
        seq.set(max == null ? 1000 : max);
    }

    private static final String UPSERT = """
            INSERT INTO mf_session (id, user_id, mode, session_mode, probe_branch, experiment_group,
              scenario_code, framework_code, topic, step, reverse_skipped, status, scaffold_level,
              raw_dump, depth_total, depth_tier, turn_count, token_used,
              ai_rounds, eff_rounds, no_progress_streak, max_depth_total, hint_triggers, probe_point_closed,
              ai_lead_conclusion_ratio, ai_fact_ratio, ai_evidence_count,
              user_lead_conclusion_ratio, user_fact_ratio, user_evidence_count, structure_done,
              micro_pass_count, persona_code, role_question, growth_recorded,
              probe_run_json, micro_questions_json, role_guess_json, start_time, end_time)
            VALUES (?,?,?,?,?,?, ?,?,?,?,?,?,?, ?,?,?,?,?, ?,?,?,?,?,?, ?,?,?, ?,?,?,?, ?,?,?,?, ?,?,?,?,?)
            ON DUPLICATE KEY UPDATE
              user_id=VALUES(user_id), mode=VALUES(mode), session_mode=VALUES(session_mode),
              probe_branch=VALUES(probe_branch), experiment_group=VALUES(experiment_group),
              scenario_code=VALUES(scenario_code), framework_code=VALUES(framework_code), topic=VALUES(topic),
              step=VALUES(step), reverse_skipped=VALUES(reverse_skipped), status=VALUES(status),
              scaffold_level=VALUES(scaffold_level), raw_dump=VALUES(raw_dump), depth_total=VALUES(depth_total),
              depth_tier=VALUES(depth_tier), turn_count=VALUES(turn_count), token_used=VALUES(token_used),
              ai_rounds=VALUES(ai_rounds), eff_rounds=VALUES(eff_rounds), no_progress_streak=VALUES(no_progress_streak),
              max_depth_total=VALUES(max_depth_total), hint_triggers=VALUES(hint_triggers),
              probe_point_closed=VALUES(probe_point_closed),
              ai_lead_conclusion_ratio=VALUES(ai_lead_conclusion_ratio), ai_fact_ratio=VALUES(ai_fact_ratio),
              ai_evidence_count=VALUES(ai_evidence_count),
              user_lead_conclusion_ratio=VALUES(user_lead_conclusion_ratio), user_fact_ratio=VALUES(user_fact_ratio),
              user_evidence_count=VALUES(user_evidence_count), structure_done=VALUES(structure_done),
              micro_pass_count=VALUES(micro_pass_count), persona_code=VALUES(persona_code),
              role_question=VALUES(role_question), growth_recorded=VALUES(growth_recorded),
              probe_run_json=VALUES(probe_run_json), micro_questions_json=VALUES(micro_questions_json),
              role_guess_json=VALUES(role_guess_json), start_time=VALUES(start_time), end_time=VALUES(end_time)
            """;

    @Override
    public Session save(Session s) {
        if (s.getId() == null) {
            s.setId("s" + seq.incrementAndGet());
        }
        jdbc.update(UPSERT,
                s.getId(), s.getUserId(), s.getMode(), name(s.getSessionMode()), name(s.getProbeBranch()),
                s.getExperimentGroup(),
                s.getScenarioCode(), s.getFrameworkCode(), s.getTopic(), name(s.getStep()),
                bool(s.isReverseSkipped()), s.getStatus(), name(s.getScaffoldLevel()),
                s.getRawDump(), s.getDepthTotal(), s.getDepthTier(), s.getTurnCount(), s.getTokenUsed(),
                s.getAiRounds(), s.getEffRounds(), s.getNoProgressStreak(), s.getMaxDepthTotal(),
                s.getHintTriggers(), bool(s.isProbePointClosed()),
                s.getAiLeadConclusionRatio(), s.getAiFactRatio(), s.getAiEvidenceCount(),
                s.getUserLeadConclusionRatio(), s.getUserFactRatio(), s.getUserEvidenceCount(),
                bool(s.isStructureDone()),
                s.getMicroPassCount(), s.getPersonaCode(), s.getRoleQuestion(), bool(s.isGrowthRecorded()),
                json.write(s.getProbeRun()), json.write(s.getMicroQuestions()), json.write(s.getRoleGuess()),
                ts(s.getStartTime()), ts(s.getEndTime()));
        return s;
    }

    @Override
    public Optional<Session> findById(String id) {
        List<Session> list = jdbc.query("SELECT * FROM mf_session WHERE id=?", MAPPER, id);
        return list.stream().findFirst();
    }

    @Override
    public List<Session> findByUser(String userId) {
        return jdbc.query("SELECT * FROM mf_session WHERE user_id=? ORDER BY start_time DESC", MAPPER, userId);
    }

    private final RowMapper<Session> MAPPER = (rs, n) -> mapRow(rs);

    private Session mapRow(ResultSet rs) throws SQLException {
        Session s = new Session();
        s.setId(rs.getString("id"));
        s.setUserId(rs.getString("user_id"));
        s.setMode(rs.getString("mode"));
        s.setSessionMode(enumOf(SessionMode.class, rs.getString("session_mode")));
        s.setProbeBranch(enumOf(ProbeBranch.class, rs.getString("probe_branch")));
        s.setExperimentGroup(rs.getString("experiment_group"));
        s.setScenarioCode(rs.getString("scenario_code"));
        s.setFrameworkCode(rs.getString("framework_code"));
        s.setTopic(rs.getString("topic"));
        s.setStep(enumOf(SessionStep.class, rs.getString("step")));
        s.setReverseSkipped(rs.getBoolean("reverse_skipped"));
        s.setStatus(rs.getString("status"));
        ScaffoldLevel lvl = enumOf(ScaffoldLevel.class, rs.getString("scaffold_level"));
        s.setScaffoldLevel(lvl == null ? ScaffoldLevel.L1 : lvl);
        s.setRawDump(rs.getString("raw_dump"));
        s.setDepthTotal(rs.getInt("depth_total"));
        s.setDepthTier(rs.getString("depth_tier"));
        s.setTurnCount(rs.getInt("turn_count"));
        s.setTokenUsed(rs.getLong("token_used"));
        s.setAiRounds(rs.getInt("ai_rounds"));
        s.setEffRounds(rs.getInt("eff_rounds"));
        s.setNoProgressStreak(rs.getInt("no_progress_streak"));
        s.setMaxDepthTotal(rs.getInt("max_depth_total"));
        s.setHintTriggers(rs.getInt("hint_triggers"));
        s.setProbePointClosed(rs.getBoolean("probe_point_closed"));
        s.setAiLeadConclusionRatio(rs.getDouble("ai_lead_conclusion_ratio"));
        s.setAiFactRatio(rs.getDouble("ai_fact_ratio"));
        s.setAiEvidenceCount(rs.getInt("ai_evidence_count"));
        s.setUserLeadConclusionRatio(rs.getDouble("user_lead_conclusion_ratio"));
        s.setUserFactRatio(rs.getDouble("user_fact_ratio"));
        s.setUserEvidenceCount(rs.getInt("user_evidence_count"));
        s.setStructureDone(rs.getBoolean("structure_done"));
        s.setMicroPassCount(rs.getInt("micro_pass_count"));
        s.setPersonaCode(rs.getString("persona_code"));
        s.setRoleQuestion(rs.getString("role_question"));
        s.setGrowthRecorded(rs.getBoolean("growth_recorded"));
        s.setProbeRun(json.read(rs.getString("probe_run_json"), ProbeRun.class));
        s.setMicroQuestions(json.read(rs.getString("micro_questions_json"), STR_LIST));
        s.setRoleGuess(json.read(rs.getString("role_guess_json"), STR_LIST));
        s.setStartTime(toInstant(rs.getTimestamp("start_time")));
        s.setEndTime(toInstant(rs.getTimestamp("end_time")));
        return s;
    }

    // ---------- 映射工具 ----------
    private static String name(Enum<?> e) {
        return e == null ? null : e.name();
    }

    private static <E extends Enum<E>> E enumOf(Class<E> type, String v) {
        return (v == null || v.isBlank()) ? null : Enum.valueOf(type, v);
    }

    private static int bool(boolean b) {
        return b ? 1 : 0;
    }

    private static Timestamp ts(Instant i) {
        return i == null ? null : Timestamp.from(i);
    }

    private static Instant toInstant(Timestamp t) {
        return t == null ? null : t.toInstant();
    }
}
