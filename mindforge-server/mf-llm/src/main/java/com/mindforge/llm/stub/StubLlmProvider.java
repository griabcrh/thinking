package com.mindforge.llm.stub;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.node.ArrayNode;
import com.fasterxml.jackson.databind.node.ObjectNode;
import com.mindforge.common.score.Tier;
import com.mindforge.llm.LlmProvider;
import com.mindforge.llm.LlmRequest;
import lombok.extern.slf4j.Slf4j;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.stereotype.Component;
import reactor.core.publisher.Flux;
import reactor.core.publisher.Mono;

import java.time.Duration;
import java.util.List;
import java.util.Map;

/**
 * 桩 LLM（M1 替身，§1「先用桩/内存替身」）。
 * <p>用<b>确定性启发式</b>替代真实模型：评分依据答案文本中的关键信号给档，
 * 追问/结构化/角色揭晓等返回可解析的模板化输出。接真实厂商时换实现即可，
 * 业务层与评分契约（§7.2）不变。
 * <p>启用条件：{@code mindforge.llm.provider=stub}（缺省即启用）。
 */
@Slf4j
@Component
@ConditionalOnProperty(name = "mindforge.llm.provider", havingValue = "stub", matchIfMissing = true)
public class StubLlmProvider implements LlmProvider {

    private final ObjectMapper om = new ObjectMapper();

    /** 各维度的关键信号词（仅凭内容判定；不因出现「第一性原理」等术语加分，§7.2 反爬黑话）。 */
    private static final Map<String, String[]> DIM_SIGNALS = Map.of(
            "D1", new String[]{"前提", "假设", "默认", "凭什么", "未必", "真的吗", "质疑"},
            "D2", new String[]{"因为", "导致", "由于", "通过", "机制", "传导", "根因", "之所以"},
            "D3", new String[]{"本质", "规律", "层面", "归纳", "抽象", "一类", "更高"},
            "D4", new String[]{"如果", "换个", "另一个", "变量", "视角", "新的", "引入"},
            "D5", new String[]{"修正", "重新", "其实", "调整", "改一下", "推翻", "之前错"}
    );

    @Override
    public String name() {
        return "stub";
    }

    @Override
    public Mono<String> complete(LlmRequest request) {
        return Mono.fromCallable(() -> switch (request.getTemplate()) {
            case DEPTH_SCORE -> depthScoreJson(request);
            case STRUCTURE -> structureJson(request);
            case PPT_OUTLINE -> pptOutlineJson(request);
            case ROLE_VIEW -> roleViewJson(request);
            case FRAMEWORK_PICK -> frameworkPickJson(request);
            case MICROTRAIN -> microtrainJson(request);
            default -> "{\"text\":\"" + escape(plainText(request)) + "\"}";
        });
    }

    @Override
    public Flux<String> streamTokens(LlmRequest request) {
        String full = switch (request.getTemplate()) {
            case PROBING -> probingQuestion(request);
            case REVERSE -> reverseChallenge(request);
            case INSIGHT -> insightText(request);
            default -> plainText(request);
        };
        // 模拟逐 token 流式：按 ~6 字切块，小延迟。
        return Flux.fromIterable(chunk(full, 6))
                .delayElements(Duration.ofMillis(12));
    }

    // ============ 评分（打分源 A，§7.2 输出契约） ============

    private String depthScoreJson(LlmRequest req) {
        String answer = req.varStr("answer");
        int prevTotal = parseInt(req.var("prevTotal"), 0);

        ObjectNode root = om.createObjectNode();
        ArrayNode dims = om.createArrayNode();
        int sum = 0;
        for (String key : List.of("D1", "D2", "D3", "D4", "D5")) {
            int score = scoreDim(key, answer);
            sum += score;
            ObjectNode d = om.createObjectNode();
            d.put("key", key);
            d.put("score", score);
            // 硬约束（§7.2）：score<4 必须带 evidence + tip，否则该条无效。桩始终给出。
            d.put("evidence", evidenceSnippet(answer));
            d.put("tip", tipFor(key, score));
            dims.add(d);
        }
        int total = (int) Math.round(sum / 20.0 * 100);
        Tier tier = Tier.fromScore(total);
        root.put("total", total);
        root.put("tier", tier.getLabel());
        root.put("delta", total - prevTotal);
        root.set("dims", dims);
        root.put("one_line", oneLine(tier));
        return root.toString();
    }

    /** 0/2/4 选档：命中信号词 →4；答案较充实（>30 字）→2；否则 0。 */
    private int scoreDim(String key, String answer) {
        if (answer == null) {
            return 0;
        }
        for (String sig : DIM_SIGNALS.getOrDefault(key, new String[0])) {
            if (answer.contains(sig)) {
                return 4;
            }
        }
        return answer.length() > 30 ? 2 : 0;
    }

    private String evidenceSnippet(String answer) {
        if (answer == null || answer.isBlank()) {
            return "（未检测到有效作答内容）";
        }
        String s = answer.strip();
        return s.length() <= 24 ? s : s.substring(0, 24) + "…";
    }

    private String tipFor(String key, int score) {
        if (score >= 4) {
            return "这一维已穿透，继续保持";
        }
        return switch (key) {
            case "D1" -> "试着指出并质疑一个你默认成立的前提";
            case "D2" -> "补上中间机制：A 通过什么一步步传导到 B？";
            case "D3" -> "从这个具体例子往上归纳一条更普适的规律";
            case "D4" -> "引入一个会改变问题结构的新变量或视角";
            default -> "基于刚才的追问，看看原结论是否需要修正";
        };
    }

    private String oneLine(Tier tier) {
        return switch (tier) {
            case SURFACE -> "还停在表面——先挑一个前提质疑，再补一条因果链";
            case ONWAY -> "已经在路上，补上跳步的中间机制即可上一档";
            case THROUGH -> "已触及本质，注意把结论收敛到核心变量上";
        };
    }

    // ============ 追问 / 质疑（流式） ============

    private String probingQuestion(LlmRequest req) {
        String framework = req.varStr("frameworkCode");
        String hintLevel = req.varStr("hintLevel"); // "", "1", "2", "3" 由 LLM 即时降级
        if ("3".equals(hintLevel)) {
            return "我们换个更小的台阶——用填空说说看：「我之所以这么判断，是因为我假设了 ___」。";
        }
        if ("2".equals(hintLevel)) {
            return "给你三个方向选一个先想：a) 这个前提从哪来？ b) 还有别的解释吗？ c) 反过来会怎样？";
        }
        return switch (framework) {
            case "first_principle" -> "你刚才的做法默认了哪个「大家都这么干」的前提？它真的不可动摇吗？";
            case "root_arrow" -> "这个原因又是为什么会出现的？再往上游追一层。";
            case "reduce_core" -> "这些因素里，去掉哪个结论也不会变？把真正决定成败的收敛到 2–3 个。";
            case "dialectic" -> "站在反方，最有力的一条反驳是什么？请认真替对方说话。";
            default -> "你为什么觉得这是问题的关键？背后的因果链是什么？";
        };
    }

    private String reverseChallenge(LlmRequest req) {
        return "我不太信你这个结论——如果数据其实指向相反方向，你的论据还站得住吗？凭什么这条是结论而不是另一条？";
    }

    private String insightText(LlmRequest req) {
        return "核心分析：议题被你收敛到了少数关键变量。关键发现：前提中有一条属于惯例而非事实。"
                + "压缩结论：抓住核心变量即可决策。可行建议：先验证那条惯例前提再行动。";
    }

    // ============ 结构化 / PPT / 角色 / 其它（JSON） ============

    private String structureJson(LlmRequest req) {
        String dump = req.varStr("rawDump");
        ObjectNode root = om.createObjectNode();
        ArrayNode pyramid = om.createArrayNode();
        ObjectNode group = om.createObjectNode();
        group.put("conclusion", "整体进展符合预期");
        ArrayNode points = om.createArrayNode();
        points.add(snippetOr(dump, "完成了关键节点 A/B/C"));
        points.add("有 2 个风险需要关注");
        group.set("points", points);
        pyramid.add(group);
        root.set("pyramid", pyramid);
        root.put("leadConclusionRatio", 1.0);
        return root.toString();
    }

    private String pptOutlineJson(LlmRequest req) {
        ObjectNode root = om.createObjectNode();
        ArrayNode slides = om.createArrayNode();
        slides.add(slide("项目整体进展符合预期", "开门见山给结论", "进度 80%", "里程碑 3/4 达成"));
        slides.add(slide("本周完成 3 个关键节点", "用「完成了什么」而非「做了什么」", "节点 A", "节点 B", "节点 C"));
        slides.add(slide("有 2 个风险需要关注", "主动暴露风险比被追问好", "风险一：依赖延期", "风险二：资源紧张"));
        slides.add(slide("需要决策/支持的事项", "明确告诉领导你需要什么", "增派 1 名开发", "确认优先级"));
        root.set("slides", slides);
        return root.toString();
    }

    private ObjectNode slide(String title, String note, String... points) {
        ObjectNode s = om.createObjectNode();
        s.put("title", title);
        s.put("note", note);
        ArrayNode arr = om.createArrayNode();
        for (String p : points) {
            arr.add(p);
        }
        s.set("points", arr);
        return s;
    }

    private String roleViewJson(LlmRequest req) {
        // 揭晓该 persona 的关注维度（实际维度由 mf-role-view 从字典传入 focusDims）。
        ObjectNode root = om.createObjectNode();
        ArrayNode reveal = om.createArrayNode();
        Object dims = req.var("focusDims");
        if (dims instanceof List<?> list) {
            list.forEach(d -> reveal.add(String.valueOf(d)));
        }
        root.set("revealDims", reveal);
        root.put("analysis", "从该角色视角看，最关心的是上述维度对其目标的影响。");
        return root.toString();
    }

    private String frameworkPickJson(LlmRequest req) {
        ObjectNode root = om.createObjectNode();
        root.put("framework", "first_principle");
        root.put("reason", "议题涉及对既有做法的根本质疑，适合第一性原理拆解。");
        return root.toString();
    }

    private String microtrainJson(LlmRequest req) {
        ObjectNode root = om.createObjectNode();
        ArrayNode qs = om.createArrayNode();
        qs.add("为什么把「进展符合预期」当成结论而不是风险？");
        qs.add("为什么「依赖延期」被算作风险？");
        qs.add("为什么这三个节点是关键节点？");
        root.set("questions", qs);
        return root.toString();
    }

    // ============ 工具 ============

    private String plainText(LlmRequest req) {
        return "（stub）已收到：" + req.varStr("answer");
    }

    private String snippetOr(String text, String fallback) {
        if (text == null || text.isBlank()) {
            return fallback;
        }
        String s = text.strip();
        return s.length() <= 40 ? s : s.substring(0, 40) + "…";
    }

    private List<String> chunk(String s, int size) {
        var out = new java.util.ArrayList<String>();
        for (int i = 0; i < s.length(); i += size) {
            out.add(s.substring(i, Math.min(s.length(), i + size)));
        }
        return out.isEmpty() ? List.of("") : out;
    }

    private int parseInt(Object v, int def) {
        if (v == null) {
            return def;
        }
        try {
            return (int) Double.parseDouble(String.valueOf(v));
        } catch (NumberFormatException e) {
            return def;
        }
    }

    private String escape(String s) {
        return s == null ? "" : s.replace("\\", "\\\\").replace("\"", "\\\"")
                .replace("\n", "\\n").replace("\r", "");
    }
}
