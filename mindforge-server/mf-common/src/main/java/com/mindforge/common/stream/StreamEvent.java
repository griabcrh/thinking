package com.mindforge.common.stream;

import lombok.AllArgsConstructor;
import lombok.Data;

/**
 * 统一流式下行消息（§18.1）。SSE(H5) 与 WS(小程序) 共用同一业务负载，仅传输层不同。
 * 下行：{ seq, event: token|score|done|error, data }，seq 单调递增供断点续传去重（§18.2）。
 */
@Data
@AllArgsConstructor
public class StreamEvent {

    public static final String TOKEN = "token";
    public static final String SCORE = "score";
    public static final String STRUCTURE = "structure";
    public static final String DONE = "done";
    public static final String ERROR = "error";

    private long seq;
    private String event;
    private Object data;

    public static StreamEvent token(long seq, String text) {
        return new StreamEvent(seq, TOKEN, text);
    }

    public static StreamEvent of(long seq, String event, Object data) {
        return new StreamEvent(seq, event, data);
    }
}
