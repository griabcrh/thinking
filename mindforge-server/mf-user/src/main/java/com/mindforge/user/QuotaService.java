package com.mindforge.user;

import com.mindforge.common.api.BizException;
import com.mindforge.common.api.ErrorCode;
import com.mindforge.common.config.MindForgeProperties;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;

import java.time.LocalDate;
import java.time.ZoneId;
import java.time.ZonedDateTime;
import java.util.Map;

/**
 * 配额服务（§4.4 / §15.1）。MySQL mf_quota 为单一真相源（按 用户×类型×自然日 计数）：
 * 预扣 1 次（原子条件更新做越限判定）+ 失败回补，越限抛 429 QUOTA_EXCEEDED 并带下次可用时间。
 * 跨日自然重置（period 取当日日期，新一天落新行）。
 */
@Service
public class QuotaService {

    public enum QuotaType { PROBE_DAILY, INSIGHT_DAILY, PPT_DAILY }

    private final MindForgeProperties props;
    private final JdbcTemplate jdbc;

    public QuotaService(MindForgeProperties props, JdbcTemplate jdbc) {
        this.props = props;
        this.jdbc = jdbc;
    }

    /** 请求受理前预扣 1 次（§15.1 扣减时机）。越限抛 429 + resetTime。 */
    public void acquire(String userId, QuotaType type) {
        int limit = limitOf(type);
        String period = period();
        // 1) 确保当日行存在并刷新 limit。
        jdbc.update("""
                INSERT INTO mf_quota (user_id, quota_type, period, used, limit_)
                VALUES (?,?,?,0,?)
                ON DUPLICATE KEY UPDATE limit_=VALUES(limit_)
                """, userId, type.name(), period, limit);
        // 2) 原子条件自增：仅当 used < limit 才成功（等价 Lua 原子判定）。
        int updated = jdbc.update("""
                UPDATE mf_quota SET used = used + 1
                WHERE user_id=? AND quota_type=? AND period=? AND used < limit_
                """, userId, type.name(), period);
        if (updated == 0) {
            throw BizException.of(ErrorCode.QUOTA_EXCEEDED,
                    typeLabel(type) + "今日配额已用尽（" + limit + " 次），" + resetTime() + " 后恢复");
        }
    }

    /** LLM 调用失败原子回补，保证「失败不计数」（§15.1）。 */
    public void refund(String userId, QuotaType type) {
        jdbc.update("""
                UPDATE mf_quota SET used = used - 1
                WHERE user_id=? AND quota_type=? AND period=? AND used > 0
                """, userId, type.name(), period());
    }

    /** 当前用量快照（运营对账/前端展示）。 */
    public Map<String, Object> snapshot(String userId) {
        return Map.of(
                "probeDaily", usage(userId, QuotaType.PROBE_DAILY, props.getQuota().getProbeDaily()),
                "insightDaily", usage(userId, QuotaType.INSIGHT_DAILY, props.getQuota().getInsightDaily()),
                "pptDaily", usage(userId, QuotaType.PPT_DAILY, props.getQuota().getPptDaily()),
                "resetTime", resetTime());
    }

    private Map<String, Integer> usage(String userId, QuotaType type, int limit) {
        Integer used = jdbc.queryForObject("""
                SELECT COALESCE((SELECT used FROM mf_quota
                  WHERE user_id=? AND quota_type=? AND period=?),0)
                """, Integer.class, userId, type.name(), period());
        return Map.of("used", used == null ? 0 : used, "limit", limit);
    }

    private int limitOf(QuotaType type) {
        return switch (type) {
            case PROBE_DAILY -> props.getQuota().getProbeDaily();
            case INSIGHT_DAILY -> props.getQuota().getInsightDaily();
            case PPT_DAILY -> props.getQuota().getPptDaily();
        };
    }

    private String typeLabel(QuotaType type) {
        return switch (type) {
            case PROBE_DAILY -> "深度追问";
            case INSIGHT_DAILY -> "穿透分析";
            case PPT_DAILY -> "PPT 大纲生成";
        };
    }

    private String period() {
        return LocalDate.now().toString();
    }

    private String resetTime() {
        return ZonedDateTime.now(ZoneId.systemDefault()).toLocalDate().plusDays(1).atStartOfDay() + "";
    }
}
