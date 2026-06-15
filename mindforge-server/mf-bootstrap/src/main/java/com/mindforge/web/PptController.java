package com.mindforge.web;

import com.mindforge.common.api.BizException;
import com.mindforge.common.api.ErrorCode;
import com.mindforge.common.api.R;
import com.mindforge.ppt.PptService;
import lombok.RequiredArgsConstructor;
import org.springframework.http.MediaType;
import org.springframework.http.codec.ServerSentEvent;
import org.springframework.web.bind.annotation.*;
import reactor.core.publisher.Flux;

/**
 * PPT 结构输出（§14/§18）。生成绑定 session（POST /api/sessions/{id}/ppt/outline），
 * 导出按产物 id（GET /api/ppt/{id}/export，P0 Markdown；.pptx 为 P1）。
 */
@RestController
@RequiredArgsConstructor
public class PptController {

    private final PptService pptService;
    private final StreamFlows flows;

    // 生成 PPT 大纲（SSE，绑定 session；配额校验在 StreamFlows）
    @PostMapping(value = "/api/sessions/{id}/ppt/outline", produces = MediaType.TEXT_EVENT_STREAM_VALUE)
    public Flux<ServerSentEvent<Object>> outline(
            @PathVariable String id,
            @RequestHeader(value = "X-Idempotency-Key", required = false) String idemKey,
            @RequestParam(value = "lastSeq", defaultValue = "-1") long lastSeq) {
        return SseSupport.toSse(flows.pptOutline(id, idemKey, lastSeq));
    }

    // 回看产物
    @GetMapping("/api/ppt/{id}")
    public R<PptService.Outline> get(@PathVariable String id) {
        return R.ok(require(id));
    }

    // 导出（P0：Markdown，前端复制；P1：.pptx/海报）
    @GetMapping("/api/ppt/{id}/export")
    public R<String> export(@PathVariable String id,
                            @RequestParam(value = "format", defaultValue = "markdown") String format) {
        if (!"markdown".equals(format)) {
            throw BizException.of(ErrorCode.PARAM_INVALID, "M1 仅支持 markdown 导出（.pptx 为 P1）");
        }
        return R.ok(pptService.toMarkdown(require(id)));
    }

    private PptService.Outline require(String id) {
        return pptService.byId(id)
                .orElseThrow(() -> BizException.of(ErrorCode.NOT_FOUND, "大纲不存在: " + id));
    }
}
