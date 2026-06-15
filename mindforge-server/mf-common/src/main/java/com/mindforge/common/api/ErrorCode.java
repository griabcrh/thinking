package com.mindforge.common.api;

import lombok.Getter;

/**
 * 全局错误码。HTTP 语义码与技术方案对齐：
 * - 409 STEP_TRANSITION_ILLEGAL（§6.0 非法跃迁）
 * - 429 QUOTA_EXCEEDED（§15.1 越限）
 * - 403 CONTENT_BLOCKED（§21.1 输入命中审核）
 */
@Getter
public enum ErrorCode {

    OK(0, 200, "ok"),

    PARAM_INVALID(40000, 400, "参数错误"),
    UNAUTHORIZED(40100, 401, "未登录或登录失效"),
    CONTENT_BLOCKED(40300, 403, "内容未通过安全审核"),
    NOT_FOUND(40400, 404, "资源不存在"),
    STEP_TRANSITION_ILLEGAL(40900, 409, "非法的步骤跃迁"),
    QUOTA_EXCEEDED(42900, 429, "配额已用尽"),

    SYSTEM_ERROR(50000, 500, "系统繁忙，请稍后再试"),
    LLM_UNAVAILABLE(50010, 503, "AI 服务暂时不可用"),
    SCORING_INVALID(50020, 500, "评分结果不合规");

    private final int code;
    private final int httpStatus;
    private final String defaultMsg;

    ErrorCode(int code, int httpStatus, String defaultMsg) {
        this.code = code;
        this.httpStatus = httpStatus;
        this.defaultMsg = defaultMsg;
    }
}
