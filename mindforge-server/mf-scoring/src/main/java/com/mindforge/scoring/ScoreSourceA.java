package com.mindforge.scoring;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.mindforge.common.api.BizException;
import com.mindforge.common.api.ErrorCode;
import com.mindforge.common.score.Tier;
import com.mindforge.llm.LlmProvider;
import com.mindforge.llm.LlmRequest;
import com.mindforge.llm.PromptTemplate;
import com.mindforge.scoring.model.DepthScore;
import com.mindforge.scoring.model.DimScore;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;
import reactor.core.publisher.Mono;

import java.util.ArrayList;
import java.util.List;

/**
 * 打分源 A —「思考深度」D1–D5 rubric（§7 / §8）。<b>全产品唯一的深度判定来源</b>：
 * AI 自由追问评分、固化脚本每步达标、雷达「追问穿透度」、前后测深度项，全部调它。
 * <p>本服务只做：组装评分 Prompt → 调 LLM → 解析 JSON → 校验硬约束（§7.2 验收红线）→ 映射标尺。
 * 不在别处二次拍分。
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class ScoreSourceA {

    private static final List<String> DIM_KEYS = List.of("D1", "D2", "D3", "D4", "D5");

    private final LlmProvider llm;
    private final ObjectMapper om = new ObjectMapper();

    /**
     * 对一轮回答评分。
     *
     * @param answer    用户本轮回答
     * @param context   上下文（场景/框架/历史摘要），可空
     * @param prevTotal 上一轮总分，用于 delta
     */
    public Mono<DepthScore> depth(String answer, String context, int prevTotal) {
        LlmRequest req = LlmRequest.builder()
                .template(PromptTemplate.DEPTH_SCORE)
                .var("answer", answer == null ? "" : answer)
                .var("context", context == null ? "" : context)
                .var("prevTotal", prevTotal)
                .build();
        return llm.complete(req).map(json -> parseAndValidate(json, prevTotal));
    }

    private DepthScore parseAndValidate(String json, int prevTotal) {
        try {
            JsonNode root = om.readTree(json);
            List<DimScore> dims = new ArrayList<>();
            int sum = 0;
            for (JsonNode dn : root.path("dims")) {
                String key = dn.path("key").asText();
                int score = dn.path("score").asInt();
                String evidence = dn.path("evidence").asText("");
                String tip = dn.path("tip").asText("");
                // §7.2 硬约束：score<4 必须带非空 evidence + tip，否则该条无效。
                if (score < 4 && (evidence.isBlank() || tip.isBlank())) {
                    throw BizException.of(ErrorCode.SCORING_INVALID,
                            "维度 " + key + " 扣分但缺少 evidence/tip，评分无效");
                }
                dims.add(new DimScore(key, score, evidence, tip));
                sum += score;
            }
            if (dims.size() != DIM_KEYS.size()) {
                throw BizException.of(ErrorCode.SCORING_INVALID, "评分维度数不为 5");
            }
            int total = (int) Math.round(sum / 20.0 * 100);
            Tier tier = Tier.fromScore(total);
            // §7.2 delta = 本轮总分 − 上一轮总分，服务端计算，不信任 LLM 返回值
            //（提示阶梯触发与有效推进轮次都依赖 delta，不能押在模型输出上）。
            int delta = total - prevTotal;
            String oneLine = root.path("one_line").asText("");
            return DepthScore.builder()
                    .total(total).tier(tier).delta(delta).dims(dims).oneLine(oneLine)
                    .build();
        } catch (BizException be) {
            throw be;
        } catch (Exception e) {
            log.warn("深度评分 JSON 解析失败: {}", e.getMessage());
            throw BizException.of(ErrorCode.SCORING_INVALID, "评分结果解析失败");
        }
    }
}
