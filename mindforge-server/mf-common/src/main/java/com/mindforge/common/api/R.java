package com.mindforge.common.api;

import lombok.Data;

import java.io.Serializable;

/**
 * 统一响应体（技术方案 §18）：{ code, msg, data, traceId }。
 * code = 0 表示成功；非 0 表示业务/系统错误，含义见 {@link ErrorCode}。
 */
@Data
public class R<T> implements Serializable {

    private int code;
    private String msg;
    private T data;
    private String traceId;

    public static <T> R<T> ok(T data) {
        R<T> r = new R<>();
        r.code = ErrorCode.OK.getCode();
        r.msg = "ok";
        r.data = data;
        return r;
    }

    public static <T> R<T> ok() {
        return ok(null);
    }

    public static <T> R<T> fail(ErrorCode ec) {
        return fail(ec, ec.getDefaultMsg());
    }

    public static <T> R<T> fail(ErrorCode ec, String msg) {
        R<T> r = new R<>();
        r.code = ec.getCode();
        r.msg = msg;
        return r;
    }

    public R<T> withTraceId(String traceId) {
        this.traceId = traceId;
        return this;
    }
}
