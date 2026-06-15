package com.mindforge.user;

import com.mindforge.stats.HoldoutAssigner;
import com.mindforge.user.model.User;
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
import java.util.Optional;
import java.util.concurrent.atomic.AtomicLong;

/**
 * 用户服务（MySQL：mf_user）。首登分配 Holdout 组（§11.2），全程固定。
 * external_key 唯一映射登录来源（wx:{code}/web:{account}/id:{x}），保证幂等注册。
 */
@Service
@DependsOnDatabaseInitialization
public class UserService {

    private final HoldoutAssigner holdoutAssigner;
    private final JdbcTemplate jdbc;
    private final AtomicLong seq = new AtomicLong(0);

    public UserService(HoldoutAssigner holdoutAssigner, JdbcTemplate jdbc) {
        this.holdoutAssigner = holdoutAssigner;
        this.jdbc = jdbc;
    }

    @PostConstruct
    void initSeq() {
        Long max = jdbc.queryForObject(
                "SELECT COALESCE(MAX(CAST(SUBSTRING(id,2) AS UNSIGNED)),0) FROM mf_user", Long.class);
        seq.set(max == null ? 0 : max);
    }

    private final RowMapper<User> mapper = (rs, n) -> mapRow(rs);

    /** 按来源标识查找或注册用户（首登分 Holdout 组）。 */
    public synchronized User findOrCreate(String externalKey, String source) {
        User existing = byExternalKey(externalKey);
        if (existing != null) {
            return existing;
        }
        String id = "u" + seq.incrementAndGet();
        User u = newUser(id, externalKey, source);
        insert(u, externalKey);
        return u;
    }

    public Optional<User> findById(String id) {
        List<User> list = jdbc.query("SELECT * FROM mf_user WHERE id=?", mapper, id);
        return list.stream().findFirst();
    }

    /** 按 id 取用户；不存在则以该 id 注册（便于 X-User-Id 直连联调，仍走 Holdout 分组）。 */
    public synchronized User ensure(String id) {
        return findById(id).orElseGet(() -> {
            User u = newUser(id, "id:" + id, "header");
            insert(u, "id:" + id);
            return u;
        });
    }

    // ---------- 内部 ----------
    private User newUser(String id, String externalKey, String source) {
        User u = new User();
        u.setId(id);
        u.setNickname("锻造者" + id);
        u.setSource(source);
        u.setExperimentGroup(holdoutAssigner.assign().name());
        u.setCreateTime(Instant.now());
        return u;
    }

    private void insert(User u, String externalKey) {
        jdbc.update("""
                INSERT INTO mf_user (id, external_key, nickname, avatar, phone, source, sys_role,
                  experiment_group, scaffold_default, status, create_time)
                VALUES (?,?,?,?,?,?,?,?,?,?,?)
                ON DUPLICATE KEY UPDATE id=id
                """,
                u.getId(), externalKey, u.getNickname(), u.getAvatar(), u.getPhone(), u.getSource(),
                u.getSysRole(), u.getExperimentGroup(), u.getScaffoldDefault(), u.getStatus(),
                Timestamp.from(u.getCreateTime()));
    }

    private User byExternalKey(String externalKey) {
        List<User> list = jdbc.query("SELECT * FROM mf_user WHERE external_key=?", mapper, externalKey);
        return list.stream().findFirst().orElse(null);
    }

    private User mapRow(ResultSet rs) throws SQLException {
        User u = new User();
        u.setId(rs.getString("id"));
        u.setNickname(rs.getString("nickname"));
        u.setAvatar(rs.getString("avatar"));
        u.setPhone(rs.getString("phone"));
        u.setSource(rs.getString("source"));
        u.setSysRole(rs.getString("sys_role"));
        u.setExperimentGroup(rs.getString("experiment_group"));
        u.setScaffoldDefault(rs.getString("scaffold_default"));
        u.setStatus(rs.getString("status"));
        Timestamp t = rs.getTimestamp("create_time");
        u.setCreateTime(t == null ? Instant.now() : t.toInstant());
        return u;
    }
}
