package com.mindforge.web.ws;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.node.ObjectNode;
import com.mindforge.common.api.BizException;
import com.mindforge.common.stream.StreamEvent;
import com.mindforge.web.StreamFlows;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Component;
import org.springframework.web.reactive.socket.WebSocketHandler;
import org.springframework.web.reactive.socket.WebSocketMessage;
import org.springframework.web.reactive.socket.WebSocketSession;
import reactor.core.publisher.Flux;
import reactor.core.publisher.Mono;

/**
 * /ws/stream 消息路由（§18.1）。
 * 上行：{ reqId, type: PROBE_AI|STRUCTURE|REVERSE|ROLE_REVEAL|PPT_OUTLINE|INSIGHT,
 *        sessionId, payload, idempotencyKey, lastSeq }
 * 下行：{ reqId, seq, event: token|score|structure|reveal|outline|done|error, data }，
 * seq 单调递增供断点续传去重（§18.2，重连带 lastSeq 由幂等缓冲回放）。
 */
@Slf4j
@Component
@RequiredArgsConstructor
public class StreamWebSocketHandler implements WebSocketHandler {

    private final StreamFlows flows;
    private final ObjectMapper om = new ObjectMapper();

    @Override
    public Mono<Void> handle(WebSocketSession session) {
        Flux<WebSocketMessage> out = session.receive()
                .map(WebSocketMessage::getPayloadAsText)
                .concatMap(this::route)
                .map(session::textMessage);
        return session.send(out);
    }

    private Flux<String> route(String text) {
        String reqId = "";
        try {
            JsonNode msg = om.readTree(text);
            reqId = msg.path("reqId").asText("");
            String type = msg.path("type").asText("");
            String sessionId = msg.path("sessionId").asText("");
            String idemKey = msg.path("idempotencyKey").asText(null);
            long lastSeq = msg.path("lastSeq").asLong(-1);
            JsonNode payload = msg.path("payload");

            Flux<StreamEvent> events = switch (type) {
                case "PROBE_AI" -> flows.probeAi(sessionId, payload.path("answer").asText(""), idemKey, lastSeq);
                case "STRUCTURE" -> flows.structure(sessionId, idemKey, lastSeq);
                case "REVERSE" -> flows.reverse(sessionId, idemKey, lastSeq);
                case "ROLE_REVEAL" -> flows.roleReveal(sessionId, idemKey, lastSeq);
                case "PPT_OUTLINE" -> flows.pptOutline(sessionId, idemKey, lastSeq);
                case "INSIGHT" -> flows.insight(sessionId, idemKey, lastSeq);
                default -> Flux.error(new IllegalArgumentException("未知消息类型: " + type));
            };
            String rid = reqId;
            return events.map(e -> downstream(rid, e))
                    .onErrorResume(e -> Flux.just(errorFrame(rid, e)));
        } catch (Exception e) {
            return Flux.just(errorFrame(reqId, e));
        }
    }

    private String downstream(String reqId, StreamEvent e) {
        ObjectNode n = om.createObjectNode();
        n.put("reqId", reqId);
        n.put("seq", e.getSeq());
        n.put("event", e.getEvent());
        n.set("data", om.valueToTree(e.getData()));
        return n.toString();
    }

    private String errorFrame(String reqId, Throwable e) {
        ObjectNode n = om.createObjectNode();
        n.put("reqId", reqId);
        n.put("seq", -1);
        n.put("event", StreamEvent.ERROR);
        ObjectNode data = n.putObject("data");
        if (e instanceof BizException be) {
            data.put("code", be.getErrorCode().getCode());
        }
        data.put("msg", e.getMessage());
        log.warn("ws 路由失败: {}", e.getMessage());
        return n.toString();
    }
}
