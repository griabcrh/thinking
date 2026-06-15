package com.mindforge.ppt;

import com.fasterxml.jackson.core.type.TypeReference;
import com.fasterxml.jackson.databind.JsonNode;
import com.mindforge.common.util.Json;
import com.mindforge.llm.LlmProvider;
import com.mindforge.llm.LlmRequest;
import com.mindforge.llm.PromptTemplate;
import com.mindforge.scoring.ScoreSourceB;
import lombok.AllArgsConstructor;
import lombok.Data;
import org.springframework.boot.sql.init.dependency.DependsOnDatabaseInitialization;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.core.RowMapper;
import org.springframework.stereotype.Service;
import reactor.core.publisher.Mono;

import jakarta.annotation.PostConstruct;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.concurrent.atomic.AtomicLong;

/**
 * PPT 结构输出（§14）。三条强约束：① 一页一问题 ② 标题=结论句 ③ 内容=论据。
 * 对名词短语标题自动改写为结论句（M1 规则桩），并由打分源 B 计结论先行度/论据充分度。
 * 产物落 MySQL（mf_ppt_outline），id 供导出/回看。
 */
@Service
@DependsOnDatabaseInitialization
public class PptService {

    private final LlmProvider llm;
    private final ScoreSourceB scoreB;
    private final JdbcTemplate jdbc;
    private final Json json;

    private final AtomicLong seq = new AtomicLong(0);
    private static final TypeReference<List<Slide>> SLIDE_LIST = new TypeReference<>() {};

    public PptService(LlmProvider llm, ScoreSourceB scoreB, JdbcTemplate jdbc, Json json) {
        this.llm = llm;
        this.scoreB = scoreB;
        this.jdbc = jdbc;
        this.json = json;
    }

    @PostConstruct
    void initSeq() {
        Long max = jdbc.queryForObject(
                "SELECT COALESCE(MAX(CAST(SUBSTRING(id,2) AS UNSIGNED)),0) FROM mf_ppt_outline", Long.class);
        seq.set(max == null ? 0 : max);
    }

    public Mono<Outline> generate(String scenarioCode, String structuredText) {
        return generate(scenarioCode, structuredText, null);
    }

    /** 生成大纲并落库（绑定 session 时记 sessionId，§18 /api/sessions/{id}/ppt/outline）。 */
    public Mono<Outline> generate(String scenarioCode, String structuredText, String sessionId) {
        LlmRequest req = LlmRequest.builder()
                .template(PromptTemplate.PPT_OUTLINE)
                .var("scenarioCode", scenarioCode)
                .var("structured", structuredText == null ? "" : structuredText)
                .build();
        return llm.complete(req).map(jsonStr -> {
            List<Slide> slides = parseSlides(jsonStr);
            // §14 结论句校验改写：非结论句标题改写为结论句。
            slides.forEach(s -> {
                if (!scoreB.isConclusion(s.getTitle())) {
                    s.setTitle(rewriteToConclusion(s.getTitle()));
                    s.setRewritten(true);
                }
            });
            var ss = scoreB.structure(jsonStr);
            Outline outline = new Outline("p" + seq.incrementAndGet(), sessionId, scenarioCode, slides,
                    ss.getLeadConclusionRatio(), ss.getEvidenceCount(), ss.getFactRatio());
            insert(outline);
            return outline;
        });
    }

    public Optional<Outline> byId(String id) {
        List<Outline> list = jdbc.query("SELECT * FROM mf_ppt_outline WHERE id=?", MAPPER, id);
        return list.stream().findFirst();
    }

    /** 导出 Markdown（P0）。 */
    public String toMarkdown(Outline outline) {
        StringBuilder sb = new StringBuilder();
        int i = 1;
        for (Slide s : outline.getSlides()) {
            sb.append("## ").append(i++).append(". ").append(s.getTitle()).append("\n\n");
            for (String p : s.getPoints()) {
                sb.append("- ").append(p).append("\n");
            }
            if (s.getNote() != null && !s.getNote().isBlank()) {
                sb.append("\n> 教练旁注：").append(s.getNote()).append("\n");
            }
            sb.append("\n");
        }
        return sb.toString();
    }

    // ---------- 内部 ----------
    private void insert(Outline o) {
        jdbc.update("""
                INSERT INTO mf_ppt_outline (id, session_id, scenario_code, slides_json,
                  lead_conclusion_ratio, evidence_count, fact_ratio, export_format)
                VALUES (?,?,?,?,?,?,?,?)
                """,
                o.getId(), o.getSessionId(), o.getScenarioCode(), json.write(o.getSlides()),
                o.getLeadConclusionRatio(), o.getEvidenceCount(), o.getFactRatio(), "markdown");
    }

    private final RowMapper<Outline> MAPPER = (rs, n) -> mapRow(rs);

    private Outline mapRow(ResultSet rs) throws SQLException {
        List<Slide> slides = json.read(rs.getString("slides_json"), SLIDE_LIST);
        return new Outline(rs.getString("id"), rs.getString("session_id"), rs.getString("scenario_code"),
                slides == null ? new ArrayList<>() : slides,
                rs.getDouble("lead_conclusion_ratio"), rs.getInt("evidence_count"), rs.getDouble("fact_ratio"));
    }

    private List<Slide> parseSlides(String jsonStr) {
        List<Slide> slides = new ArrayList<>();
        try {
            JsonNode root = json.mapper().readTree(jsonStr);
            for (JsonNode s : root.path("slides")) {
                List<String> points = new ArrayList<>();
                s.path("points").forEach(p -> points.add(p.asText("")));
                slides.add(new Slide(s.path("title").asText(""), points,
                        s.path("note").asText(""), false));
            }
        } catch (Exception ignore) {
            // 解析失败返回空大纲
        }
        return slides;
    }

    private String rewriteToConclusion(String nounPhrase) {
        if (nounPhrase == null || nounPhrase.isBlank()) {
            return "本页结论待补充";
        }
        return nounPhrase + "符合预期"; // M1 占位改写；生产需评测集防误改（§7.4）
    }

    @Data
    @AllArgsConstructor
    public static class Slide {
        private String title;
        private List<String> points;
        private String note;
        private boolean rewritten;
    }

    @Data
    @AllArgsConstructor
    public static class Outline {
        private String id;
        /** 绑定的会话（独立生成时为 null）。 */
        private String sessionId;
        private String scenarioCode;
        private List<Slide> slides;
        private double leadConclusionRatio;
        private int evidenceCount;
        private double factRatio;
    }
}
