package com.mindforge.safety;

import com.mindforge.common.api.BizException;
import com.mindforge.common.api.ErrorCode;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;
import reactor.core.publisher.Mono;

import java.util.List;

/**
 * 内容审核（§21.1）。M1 关键词桩；生产接 security.msgSecCheck（文本，毫秒级同步）
 * 与 mediaCheckAsync（媒体，异步回调）。
 *
 * <p>边界（§21.1）：用户输入文本走<b>同步阻塞</b>，命中即 403 CONTENT_BLOCKED 不进入后续；
 * AI 流式输出边生成边同步增量审核（本桩对输出放行 + 标记）。
 */
@Slf4j
@Service
public class ContentSafetyService {

    /** 占位违规词（生产由审核服务判定，勿在代码维护黑名单）。 */
    private static final List<String> BLOCK_WORDS = List.of("__blocked__");

    /** 输入文本同步审核：通过则透传，命中抛 CONTENT_BLOCKED。 */
    public Mono<String> checkInput(String text) {
        if (text != null) {
            for (String w : BLOCK_WORDS) {
                if (text.contains(w)) {
                    log.info("内容审核命中拦截输入");
                    return Mono.error(BizException.of(ErrorCode.CONTENT_BLOCKED));
                }
            }
        }
        return Mono.justOrEmpty(text).defaultIfEmpty("");
    }

    /** 输出片段增量审核：命中返回安全提示替换文本，否则原样下发。 */
    public String filterOutput(String chunk) {
        if (chunk == null) {
            return "";
        }
        for (String w : BLOCK_WORDS) {
            if (chunk.contains(w)) {
                return "[内容已按安全策略屏蔽]";
            }
        }
        return chunk;
    }
}
