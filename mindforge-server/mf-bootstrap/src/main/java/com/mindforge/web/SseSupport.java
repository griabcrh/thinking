package com.mindforge.web;

import com.mindforge.common.stream.StreamEvent;
import org.springframework.http.codec.ServerSentEvent;
import reactor.core.publisher.Flux;

/** StreamEvent → SSE。小程序端等价消息走 /ws/stream（§18.1），二者业务负载一致。 */
final class SseSupport {

    private SseSupport() {
    }

    static Flux<ServerSentEvent<Object>> toSse(Flux<StreamEvent> events) {
        return events.map(e -> ServerSentEvent.builder()
                .id(String.valueOf(e.getSeq()))
                .event(e.getEvent())
                .data(e.getData())
                .build());
    }
}
