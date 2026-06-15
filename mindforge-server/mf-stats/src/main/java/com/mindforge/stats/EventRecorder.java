package com.mindforge.stats;

import com.fasterxml.jackson.core.type.TypeReference;
import com.mindforge.common.util.Json;
import lombok.AllArgsConstructor;
import lombok.Data;
import lombok.extern.slf4j.Slf4j;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.core.RowMapper;
import org.springframework.stereotype.Service;

import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Timestamp;
import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.function.Predicate;

/**
 * 埋点记录（PRD §8 指标埋点）。落 MySQL（mf_event）+ 日志；
 * props 以 JSON 列持久化，{@link StatsService} 据此聚合北极星与漏斗。
 * 关键事件：会话开始/结束、5 步流转、分支选择、每轮追问、深度分变化、提示阶梯触发、
 * 救火→微训练、PPT 生成导出、雷达维度等。
 */
@Slf4j
@Service
public class EventRecorder {

    private final JdbcTemplate jdbc;
    private final Json json;

    private static final TypeReference<Map<String, Object>> PROPS = new TypeReference<>() {};

    public EventRecorder(JdbcTemplate jdbc, Json json) {
        this.jdbc = jdbc;
        this.json = json;
    }

    public void record(String eventType, String userId, String sessionId, Map<String, Object> props) {
        jdbc.update("""
                INSERT INTO mf_event (user_id, session_id, event_type, props_json, create_time)
                VALUES (?,?,?,?,?)
                """,
                userId, sessionId, eventType, json.write(props == null ? Map.of() : props),
                Timestamp.from(Instant.now()));
        log.info("[event] type={} user={} session={} props={}", eventType, userId, sessionId, props);
    }

    public void record(String eventType, String userId, String sessionId) {
        record(eventType, userId, sessionId, Map.of());
    }

    public List<Event> all() {
        return jdbc.query("SELECT * FROM mf_event ORDER BY id ASC", MAPPER);
    }

    public long count(String eventType) {
        Long c = jdbc.queryForObject(
                "SELECT COUNT(*) FROM mf_event WHERE event_type=?", Long.class, eventType);
        return c == null ? 0 : c;
    }

    /** 谓词过滤计数：拉取该类型事件在 Java 端按 props 过滤（保持原内存版语义）。 */
    public long count(String eventType, Predicate<Event> filter) {
        return jdbc.query("SELECT * FROM mf_event WHERE event_type=? ORDER BY id ASC", MAPPER, eventType)
                .stream().filter(filter).count();
    }

    private final RowMapper<Event> MAPPER = (rs, n) -> mapRow(rs);

    private Event mapRow(ResultSet rs) throws SQLException {
        Map<String, Object> props = json.read(rs.getString("props_json"), PROPS);
        Timestamp t = rs.getTimestamp("create_time");
        return new Event(rs.getString("event_type"), rs.getString("user_id"), rs.getString("session_id"),
                props == null ? Map.of() : props, t == null ? Instant.now() : t.toInstant());
    }

    @Data
    @AllArgsConstructor
    public static class Event {
        private String type;
        private String userId;
        private String sessionId;
        private Map<String, Object> props;
        private Instant time;
    }
}
