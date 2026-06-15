package com.mindforge.common.api;

import lombok.Getter;

/**
 * 业务异常。由全局异常处理器（mf-bootstrap）翻译为统一响应体 + 对应 HTTP 状态。
 */
@Getter
public class BizException extends RuntimeException {

    private final ErrorCode errorCode;

    public BizException(ErrorCode errorCode) {
        super(errorCode.getDefaultMsg());
        this.errorCode = errorCode;
    }

    public BizException(ErrorCode errorCode, String message) {
        super(message);
        this.errorCode = errorCode;
    }

    public static BizException of(ErrorCode ec) {
        return new BizException(ec);
    }

    public static BizException of(ErrorCode ec, String msg) {
        return new BizException(ec, msg);
    }
}
