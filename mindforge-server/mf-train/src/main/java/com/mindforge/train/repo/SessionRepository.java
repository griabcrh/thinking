package com.mindforge.train.repo;

import com.mindforge.train.model.Session;

import java.util.List;
import java.util.Optional;

/**
 * 会话仓储抽象。由 {@code JdbcSessionRepository} 实现（真实 MySQL mf_session，
 * JdbcTemplate + HikariCP）；接口同步语义，与 WebFlux 上层经阻塞调用桥接。
 */
public interface SessionRepository {

    Session save(Session session);

    Optional<Session> findById(String id);

    List<Session> findByUser(String userId);
}
