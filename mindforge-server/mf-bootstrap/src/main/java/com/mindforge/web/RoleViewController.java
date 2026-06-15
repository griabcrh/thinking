package com.mindforge.web;

import com.mindforge.common.api.R;
import com.mindforge.train.SessionService;
import com.mindforge.train.model.Session;
import lombok.RequiredArgsConstructor;
import org.springframework.http.MediaType;
import org.springframework.http.codec.ServerSentEvent;
import org.springframework.web.bind.annotation.*;
import reactor.core.publisher.Flux;

import java.util.List;

/**
 * 角色视角「先猜后揭晓」（§13/§18，绑定 session）。
 * 流程：POST /api/sessions (mode=role_view, personaCode, question) → guess → reveal。
 * 命中率写入雷达「换位视野度」；未先猜（L1 纯看）不计入。
 */
@RestController
@RequestMapping("/api/sessions")
@RequiredArgsConstructor
public class RoleViewController {

    private final SessionService sessionService;
    private final StreamFlows flows;

    public record GuessReq(List<String> guess) {
    }

    // 先猜：提交「我认为该角色会关注什么」
    @PostMapping("/{id}/role-view/guess")
    public R<Session> guess(@PathVariable String id, @RequestBody GuessReq req) {
        return R.ok(sessionService.saveRoleGuess(id, req.guess()));
    }

    // 揭晓 + 命中/遗漏对比（SSE；小程序走 /ws/stream type=ROLE_REVEAL）
    @PostMapping(value = "/{id}/role-view/reveal", produces = MediaType.TEXT_EVENT_STREAM_VALUE)
    public Flux<ServerSentEvent<Object>> reveal(
            @PathVariable String id,
            @RequestHeader(value = "X-Idempotency-Key", required = false) String idemKey,
            @RequestParam(value = "lastSeq", defaultValue = "-1") long lastSeq) {
        return SseSupport.toSse(flows.roleReveal(id, idemKey, lastSeq));
    }
}
