package com.mindforge.config;

import com.mindforge.web.ws.StreamWebSocketHandler;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.web.reactive.HandlerMapping;
import org.springframework.web.reactive.handler.SimpleUrlHandlerMapping;
import org.springframework.web.reactive.socket.server.support.WebSocketHandlerAdapter;

import java.util.Map;

/**
 * 小程序统一流式通道 /ws/stream（§18.1）。小程序不支持 EventSource(SSE)，
 * 全部流式消息（③④⑤/角色揭晓/PPT 大纲/穿透）在小程序端走本 WS 端点；H5 走各自 SSE。
 */
@Configuration
public class WebSocketConfig {

    @Bean
    public HandlerMapping wsHandlerMapping(StreamWebSocketHandler handler) {
        return new SimpleUrlHandlerMapping(Map.of("/ws/stream", handler), -1);
    }

    @Bean
    public WebSocketHandlerAdapter webSocketHandlerAdapter() {
        return new WebSocketHandlerAdapter();
    }
}
