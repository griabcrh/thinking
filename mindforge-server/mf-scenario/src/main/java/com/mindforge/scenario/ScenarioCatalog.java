package com.mindforge.scenario;

import com.fasterxml.jackson.core.type.TypeReference;
import com.mindforge.common.util.Json;
import com.mindforge.scenario.model.Framework;
import com.mindforge.scenario.model.Persona;
import com.mindforge.scenario.model.Scenario;
import org.springframework.boot.sql.init.dependency.DependsOnDatabaseInitialization;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Component;

import jakarta.annotation.PostConstruct;
import java.util.List;
import java.util.Optional;

/**
 * 字典门面。数据落 MySQL（mf_scenario / mf_persona / mf_framework）：
 * 首启 seed 内置定义（表空时写入），启动后从 DB 加载到内存缓存供 O(n) 查找。
 * 5 场景全上、6 角色全上；8 深度框架 + 5 结构框架。
 */
@Component
@DependsOnDatabaseInitialization
public class ScenarioCatalog {

    private final JdbcTemplate jdbc;
    private final Json json;

    private List<Scenario> scenarios = List.of();
    private List<Persona> personas = List.of();
    private List<Framework> frameworks = List.of();

    private static final TypeReference<List<String>> STR_LIST = new TypeReference<>() {};

    public ScenarioCatalog(JdbcTemplate jdbc, Json json) {
        this.jdbc = jdbc;
        this.json = json;
    }

    @PostConstruct
    void initFromDb() {
        seedIfEmpty();
        scenarios = jdbc.query("SELECT * FROM mf_scenario WHERE enabled=1 ORDER BY sort ASC, code ASC",
                (rs, n) -> new Scenario(rs.getString("code"), rs.getString("name"), rs.getString("icon"),
                        rs.getString("intro"), json.read(rs.getString("guide_questions_json"), STR_LIST)));
        personas = jdbc.query("SELECT * FROM mf_persona WHERE enabled=1 ORDER BY sort ASC, code ASC",
                (rs, n) -> new Persona(rs.getString("code"), rs.getString("name"), rs.getString("icon"),
                        rs.getString("title"), json.read(rs.getString("focus_dims_json"), STR_LIST)));
        frameworks = jdbc.query("SELECT * FROM mf_framework WHERE enabled=1 ORDER BY sort ASC, code ASC",
                (rs, n) -> new Framework(rs.getString("code"), rs.getString("name"), rs.getString("type"),
                        rs.getString("intro")));
    }

    public List<Scenario> scenarios() {
        return scenarios;
    }

    public List<Persona> personas() {
        return personas;
    }

    public List<Framework> frameworks() {
        return frameworks;
    }

    public Optional<Scenario> scenario(String code) {
        return scenarios.stream().filter(s -> s.getCode().equals(code)).findFirst();
    }

    public Optional<Persona> persona(String code) {
        return personas.stream().filter(p -> p.getCode().equals(code)).findFirst();
    }

    public Optional<Framework> framework(String code) {
        return frameworks.stream().filter(f -> f.getCode().equals(code)).findFirst();
    }

    // ============ 首启 seed（表空时写入内置字典）============
    private void seedIfEmpty() {
        Integer sc = jdbc.queryForObject("SELECT COUNT(*) FROM mf_scenario", Integer.class);
        if (sc == null || sc == 0) {
            int i = 0;
            for (Scenario s : seedScenarios()) {
                jdbc.update("""
                        INSERT INTO mf_scenario (code, name, icon, intro, guide_questions_json, sort, enabled)
                        VALUES (?,?,?,?,?,?,1) ON DUPLICATE KEY UPDATE code=code
                        """, s.getCode(), s.getName(), s.getIcon(), s.getIntro(),
                        json.write(s.getGuideQuestions()), i++);
            }
        }
        Integer pc = jdbc.queryForObject("SELECT COUNT(*) FROM mf_persona", Integer.class);
        if (pc == null || pc == 0) {
            int i = 0;
            for (Persona p : seedPersonas()) {
                jdbc.update("""
                        INSERT INTO mf_persona (code, name, icon, title, focus_dims_json, sort, enabled)
                        VALUES (?,?,?,?,?,?,1) ON DUPLICATE KEY UPDATE code=code
                        """, p.getCode(), p.getName(), p.getIcon(), p.getTitle(),
                        json.write(p.getFocusDims()), i++);
            }
        }
        Integer fc = jdbc.queryForObject("SELECT COUNT(*) FROM mf_framework", Integer.class);
        if (fc == null || fc == 0) {
            int i = 0;
            for (Framework f : seedFrameworks()) {
                jdbc.update("""
                        INSERT INTO mf_framework (code, name, type, intro, sort, enabled)
                        VALUES (?,?,?,?,?,1) ON DUPLICATE KEY UPDATE code=code
                        """, f.getCode(), f.getName(), f.getType(), f.getIntro(), i++);
            }
        }
    }

    private List<Scenario> seedScenarios() {
        return List.of(
                new Scenario("work_report", "工作汇报", "📊", "把项目进展讲清楚、抓重点、给结论",
                        List.of("项目进展如何？", "遇到什么问题？", "有什么风险？")),
                new Scenario("defense", "答辩", "🎯", "经得起追问的论证",
                        List.of("为什么这么做？", "替代方案是什么？", "风险评估了吗？")),
                new Scenario("year_summary", "年终总结", "📅", "从流水账到有结构的复盘",
                        List.of("今年核心成果是什么？", "价值体现在哪？", "明年计划？")),
                new Scenario("public_speech", "公开演讲", "🎤", "让听众记得住、被打动",
                        List.of("核心观点是什么？", "听众能记住什么？", "如何打动人心？")),
                new Scenario("manage_up", "向上管理", "👔", "简洁高效地对上汇报与管理预期",
                        List.of("老板的关注点是什么？", "如何简洁高效汇报？", "怎么管理预期？"))
        );
    }

    private List<Persona> seedPersonas() {
        return List.of(
                new Persona("cio", "CIO / 高管", "👤", "高管视角",
                        List.of("战略影响", "风险评估", "投资回报", "全局视角", "业务连续性")),
                new Persona("pm", "项目经理", "📋", "项目交付",
                        List.of("进度", "资源", "范围", "干系人", "交付")),
                new Persona("dev", "开发工程师", "💻", "技术实现",
                        List.of("技术可行性", "工时", "技术债", "依赖", "质量")),
                new Persona("product", "产品经理", "🎨", "用户与价值",
                        List.of("用户价值", "需求优先级", "体验", "数据")),
                new Persona("finance", "财务", "💰", "成本与回报",
                        List.of("成本", "预算", "ROI", "现金流", "合规")),
                new Persona("hr", "HR", "🤝", "人与团队",
                        List.of("人力配置", "团队状态", "绩效", "协作"))
        );
    }

    private List<Framework> seedFrameworks() {
        return List.of(
                new Framework("first_principle", "第一性原理", "depth", "剥掉惯例前提，回到不可再分的事实重新推"),
                new Framework("reverse_thinking", "逆向思维", "depth", "从如何成功翻转为如何必然失败，反推关键防线"),
                new Framework("analogy", "类比推理", "depth", "借成熟领域的结构迁移解法并校验边界"),
                new Framework("system_thinking", "系统思维", "depth", "从孤立事件看到要素、关系、反馈与杠杆点"),
                new Framework("dialectic", "辩证思维", "depth", "在对立与代价中求更高阶的解，而非选边站"),
                new Framework("root_arrow", "追本之箭", "depth", "连问到机制层根因，避免停在表象或归咎单点"),
                new Framework("concept_anatomy", "概念解剖", "depth", "把含混大词拆成可检验的定义"),
                new Framework("reduce_core", "降维归核", "depth", "从一堆因素压出 2–3 个核心变量"),
                new Framework("mece", "MECE 原则", "structure", "相互独立、完全穷尽"),
                new Framework("pyramid", "金字塔原理", "structure", "结论先行、以上统下、归类分组、逻辑递进"),
                new Framework("5w1h", "5W1H", "structure", "What/Why/Who/When/Where/How"),
                new Framework("swot", "SWOT", "structure", "优势/劣势/机会/威胁"),
                new Framework("logic_tree", "逻辑树", "structure", "问题/议题层层拆解")
        );
    }
}
