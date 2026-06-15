package com.mindforge.scoring;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.mindforge.scoring.model.StructureScore;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;

import java.util.ArrayList;
import java.util.List;
import java.util.regex.Pattern;

/**
 * 打分源 B —「表达结构」解析（§8 / §3.3 / §7.4）。<b>全产品唯一的结构判定来源</b>：
 * 结论先行度 / 论据充分度 / 含数据事实比例。
 * <p>「是否结论句」「含数据/事实」优先用<b>规则</b>判定（§7.4：降低对模型依赖），
 * 模糊样本才补 LLM。M1 纯规则实现。
 */
@Slf4j
@Service
public class ScoreSourceB {

    private final ObjectMapper om = new ObjectMapper();

    /** 结论句谓词/判断标记（命中则视为结论句，而非名词短语）。 */
    private static final String[] PREDICATE_MARKERS = {
            "符合", "完成", "达成", "需要", "存在", "提升", "下降", "增长", "超出", "低于",
            "导致", "应该", "应当", "建议", "将", "会", "是", "有", "未", "不", "已"
    };

    /** 数据/事实信号：数字、百分号、日期、货币、量词。 */
    private static final Pattern FACT_PATTERN = Pattern.compile(
            "\\d|%|％|[年月日]|[¥$€]|元|万|亿|个|条|项|次|倍");

    /**
     * @param outlineJson §3.3 结构化结果或 PPT 大纲 JSON（{slides:[{title,points[]}]} 或 {pyramid:[{conclusion,points[]}]}）。
     */
    public StructureScore structure(String outlineJson) {
        List<String> titles = new ArrayList<>();
        List<String> points = new ArrayList<>();
        try {
            JsonNode root = om.readTree(outlineJson);
            JsonNode slides = root.path("slides");
            JsonNode pyramid = root.path("pyramid");
            if (slides.isArray()) {
                for (JsonNode s : slides) {
                    titles.add(s.path("title").asText(""));
                    s.path("points").forEach(p -> points.add(p.asText("")));
                }
            } else if (pyramid.isArray()) {
                for (JsonNode g : pyramid) {
                    titles.add(g.path("conclusion").asText(""));
                    g.path("points").forEach(p -> points.add(p.asText("")));
                }
            }
        } catch (Exception e) {
            log.warn("结构解析失败，按空结构处理: {}", e.getMessage());
        }

        double leadRatio = titles.isEmpty() ? 0.0
                : (double) titles.stream().filter(this::isConclusion).count() / titles.size();
        int evidenceCount = points.size();
        double factRatio = points.isEmpty() ? 0.0
                : (double) points.stream().filter(this::hasFact).count() / points.size();

        return StructureScore.builder()
                .leadConclusionRatio(round2(leadRatio))
                .evidenceCount(evidenceCount)
                .factRatio(round2(factRatio))
                .build();
    }

    /**
     * 自由文本 → 可解析的大纲 JSON（首行=标题，其余行=论据），供基线测/复测/用户手写结构
     * 走同一打分口径（§8 无二次拍分：文本也先转结构再过本源解析）。
     */
    public String toOutlineJson(String text) {
        var slide = om.createObjectNode();
        var points = om.createArrayNode();
        if (text != null && !text.isBlank()) {
            String[] lines = text.strip().split("\\r?\\n");
            slide.put("title", lines[0].strip());
            for (int i = 1; i < lines.length; i++) {
                if (!lines[i].isBlank()) {
                    points.add(lines[i].strip().replaceFirst("^[-•·*\\d.、\\s]+", ""));
                }
            }
        } else {
            slide.put("title", "");
        }
        slide.set("points", points);
        var root = om.createObjectNode();
        var slides = om.createArrayNode();
        slides.add(slide);
        root.set("slides", slides);
        return root.toString();
    }

    /** 输入若已是 {slides|pyramid} JSON 原样返回，否则按自由文本转大纲（用户手写结构两种形态都接）。 */
    public String normalizeToOutlineJson(String content) {
        if (content != null) {
            try {
                JsonNode root = om.readTree(content);
                if (root.path("slides").isArray() || root.path("pyramid").isArray()) {
                    return content;
                }
            } catch (Exception ignore) {
                // 非 JSON → 按文本处理
            }
        }
        return toOutlineJson(content);
    }

    /** 规则判定：含谓词/判断标记 → 结论句；纯名词短语 → 否（§3.3 标题=结论）。 */
    public boolean isConclusion(String title) {
        if (title == null || title.isBlank()) {
            return false;
        }
        for (String m : PREDICATE_MARKERS) {
            if (title.contains(m)) {
                return true;
            }
        }
        return false;
    }

    public boolean hasFact(String point) {
        return point != null && FACT_PATTERN.matcher(point).find();
    }

    private double round2(double v) {
        return Math.round(v * 100.0) / 100.0;
    }
}
