package com.mindforge.probe;

import com.fasterxml.jackson.core.type.TypeReference;
import com.mindforge.common.util.Json;
import com.mindforge.probe.model.HardConstraint;
import com.mindforge.probe.model.HardConstraint.Rule;
import com.mindforge.probe.model.ProbeScript;
import com.mindforge.probe.model.ProbeStep;
import org.springframework.boot.sql.init.dependency.DependsOnDatabaseInitialization;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Component;

import jakarta.annotation.PostConstruct;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;

/**
 * 固化脚本库（§6.1 / PRD §11）。M1 先上 4 条核心：
 * 第一性原理(D1) / 追本之箭(D2) / 降维归核(D3·D4) / 辩证思维(D5)。
 * <p>每步 = 2 个题面变体 + 主考 D 维 + 可解析硬约束 + 3 级降级（始终不给完整答案）。
 * 数据落 MySQL（mf_probe_script，steps_json 存步骤结构）：首启 seed 内置定义，
 * 启动后从 DB 加载到内存缓存供 ③ 取脚本（可版本化/灰度）。
 */
@Component
@DependsOnDatabaseInitialization
public class ProbeScriptLibrary {

    private final JdbcTemplate jdbc;
    private final Json json;
    private final Map<String, ProbeScript> scripts = new LinkedHashMap<>();

    private static final TypeReference<List<ProbeStep>> STEP_LIST = new TypeReference<>() {};

    public ProbeScriptLibrary(JdbcTemplate jdbc, Json json) {
        this.jdbc = jdbc;
        this.json = json;
    }

    @PostConstruct
    void initFromDb() {
        seedIfEmpty();
        scripts.clear();
        jdbc.query("SELECT * FROM mf_probe_script WHERE enabled=1", (rs, n) -> {
            ProbeScript s = ProbeScript.builder()
                    .scriptCode(rs.getString("script_code"))
                    .frameworkCode(rs.getString("framework_code"))
                    .version(rs.getString("version"))
                    .steps(json.read(rs.getString("steps_json"), STEP_LIST))
                    .build();
            scripts.put(s.getScriptCode(), s);
            return s;
        });
    }

    /** 首启 seed：表空时写入内置 4 条脚本（steps 序列化为 JSON）。 */
    private void seedIfEmpty() {
        Integer c = jdbc.queryForObject("SELECT COUNT(*) FROM mf_probe_script", Integer.class);
        if (c != null && c > 0) {
            return;
        }
        for (ProbeScript s : List.of(firstPrinciple(), rootArrow(), reduceCore(), dialectic())) {
            jdbc.update("""
                    INSERT INTO mf_probe_script (script_code, framework_code, version, steps_json, status, enabled)
                    VALUES (?,?,?,?,'online',1) ON DUPLICATE KEY UPDATE script_code=script_code
                    """, s.getScriptCode(), s.getFrameworkCode(), s.getVersion(), json.write(s.getSteps()));
        }
    }

    public Optional<ProbeScript> byCode(String scriptCode) {
        return Optional.ofNullable(scripts.get(scriptCode));
    }

    /** 框架 code → 脚本 code 映射（③ 选定框架后取对应固化脚本）。 */
    public Optional<ProbeScript> byFramework(String frameworkCode) {
        return scripts.values().stream()
                .filter(s -> s.getFrameworkCode().equals(frameworkCode))
                .findFirst();
    }

    // ---------- §11.1 第一性原理（D1，4 步）----------
    private ProbeScript firstPrinciple() {
        return ProbeScript.builder()
                .scriptCode("FIRST_PRINCIPLE").frameworkCode("first_principle").version("1.0")
                .steps(List.of(
                        step(1, "D1", "single_line",
                                List.of("你要解决的【问题】究竟是什么？用一句话写出。",
                                        "把你面对的核心问题，浓缩成一句话写下来。"),
                                List.of(HardConstraint.of(Rule.SINGLE_SENTENCE), HardConstraint.of(Rule.HAS_OBJECT_AND_GOAL)),
                                List.of("把它缩到一句话——【谁】在【什么情境】下想达成【什么】？",
                                        "从这三个里挑：a)对象 b)情境 c)目标，先写清楚哪个？",
                                        "填空：我想帮 ___ 在 ___ 情况下，实现 ___。")),
                        step(2, "D1", "list",
                                List.of("现在的做法或结论，【默认了哪些前提】？至少列 2 条。",
                                        "支撑你这个做法的隐含假设有哪些？写出至少 2 条。"),
                                List.of(HardConstraint.of(Rule.MIN_ITEMS, 2)),
                                List.of("逐句补：「之所以这么做，是因为我假设了 ___」。",
                                        "想想：时间、资源、别人会怎么做，各自你假设了什么？",
                                        "填空三句：我假设了 ___；我假设了 ___；我假设了 ___。")),
                        step(3, "D1", "tag_pairs",
                                List.of("这些前提里，哪些是【真的不可动摇的事实】，哪些只是「大家都这么干」的惯例？逐条标注。",
                                        "对上一步每条前提，标注它是『事实』还是『惯例』，并各给一句理由。"),
                                List.of(HardConstraint.of(Rule.LABELED_PAIRS, 2)),
                                List.of("用判别口诀：物理/法律/合同=事实；习惯/默认/历史=惯例。",
                                        "逐条问：换个人/换个时间，这条还成立吗？成立=事实。",
                                        "填空：前提A 是 ___（事实/惯例），因为 ___。")),
                        step(4, "D4", "single_line",
                                List.of("如果【推翻】其中一个惯例前提，问题会变成什么样？写出新解法雏形。",
                                        "挑一条惯例前提把它拿掉，最省事的新做法会是什么？"),
                                List.of(HardConstraint.of(Rule.NON_EMPTY), HardConstraint.of(Rule.MIN_ITEMS, 1)),
                                List.of("假如这条前提不存在，最省事的做法会是____？",
                                        "想想：去掉这条限制后，谁的做法可以直接照搬？",
                                        "填空：如果不必 ___，我就可以直接 ___。"))
                ))
                .build();
    }

    // ---------- §11.6 追本之箭（D2，5 步）----------
    private ProbeScript rootArrow() {
        return ProbeScript.builder()
                .scriptCode("ROOT_ARROW").frameworkCode("root_arrow").version("1.0")
                .steps(List.of(
                        step(1, "D2", "single_line",
                                List.of("你观察到的【现象/问题】是什么？尽量具体（含时间、数据）。",
                                        "把你要追根的现象写清楚：什么时候、发生了什么、有多严重？"),
                                List.of(HardConstraint.of(Rule.NON_EMPTY)),
                                List.of("什么时候、发生了什么、有多严重？补上一个数据。",
                                        "从『时间 / 对象 / 量级』三项里，先补最缺的那项。",
                                        "填空：在 ___（时间），___ 出现了 ___（多严重）。")),
                        step(2, "D2", "single_line",
                                List.of("它【为什么会发生】？（第 1 问）写出直接原因。",
                                        "紧挨着这个现象前面，直接的原因是什么？"),
                                List.of(HardConstraint.of(Rule.NON_EMPTY)),
                                List.of("紧挨着它前面发生了什么？",
                                        "是『谁做/没做了什么』直接引发的？",
                                        "填空：直接是因为 ___ 才导致了它。")),
                        step(3, "D2", "single_line",
                                List.of("那个原因【又为什么会出现】？（第 2 问）",
                                        "再往上游追一层：这个原因背后的原因是什么？"),
                                List.of(HardConstraint.of(Rule.NON_EMPTY)),
                                List.of("这是偶发，还是某个机制必然导致的？",
                                        "如果换一个人/换一天，还会发生吗？",
                                        "填空：这个原因之所以出现，是因为 ___。")),
                        step(4, "D2", "single_line",
                                List.of("继续追到【第 3–4 问】，直到触及流程/机制/激励层面的原因。",
                                        "再追两层，直到原因落在制度/流程/激励上，而非『某人不小心』。"),
                                List.of(HardConstraint.of(Rule.NON_EMPTY)),
                                List.of("如果换一个人/换一天，还会发生吗？会→继续往上。",
                                        "这是哪个环节的规则/激励在起作用？",
                                        "填空：根上是 ___（流程/制度/激励）出了问题。")),
                        step(5, "D2", "single_line",
                                List.of("验证——【消除这个根因，现象是否就不再复发】？若不能，回到第 4 问继续。",
                                        "假设根因被解决了，还有别的路径会导致同样现象吗？"),
                                List.of(HardConstraint.of(Rule.NON_EMPTY)),
                                List.of("你说的根因解决了，还有别的路径能导致同样现象吗？",
                                        "做个反证：根因不变，现象一定还在吗？",
                                        "填空：消除 ___ 后，现象会/不会复发，因为 ___。"))
                ))
                .build();
    }

    // ---------- §11.8 降维归核（D3·D4，4 步）----------
    private ProbeScript reduceCore() {
        return ProbeScript.builder()
                .scriptCode("REDUCE_CORE").frameworkCode("reduce_core").version("1.0")
                .steps(List.of(
                        step(1, "D3", "list",
                                List.of("影响这件事结果的因素，【先尽量多列】（≥5 个）。",
                                        "把所有可能左右结果的因素都倒出来，至少 5 个。"),
                                List.of(HardConstraint.of(Rule.MIN_ITEMS, 5)),
                                List.of("从『投入 / 能力 / 时机 / 外部 / 风险』五类各想一个。",
                                        "再补两个：最容易忽略的、最不愿提的。",
                                        "填空：因素有 ___、___、___、___、___。")),
                        step(2, "D3", "tag_pairs",
                                List.of("逐个判断——哪些是【真正能左右成败的关键变量】，哪些只是噪音/次要？",
                                        "给每个因素标『关键』或『次要』，并各给一句理由。"),
                                List.of(HardConstraint.of(Rule.LABELED_PAIRS, 3)),
                                List.of("判别法：去掉它结论会变吗？不变=次要。",
                                        "逐条标：因素X = 关键/次要。",
                                        "填空：X 是 ___（关键/次要），因为去掉它结论会/不会变。")),
                        step(3, "D4", "list",
                                List.of("把关键变量收敛到【2–3 个】，并说明为什么是它们。",
                                        "如果只能盯 2–3 个变量，你留哪几个？为什么？"),
                                List.of(HardConstraint.of(Rule.MIN_ITEMS, 2)),
                                List.of("如果只能盯 3 个指标，你盯哪 3 个？",
                                        "哪几个一动，结果立刻不同？",
                                        "填空：核心是 ___ 和 ___，因为它们直接决定 ___。")),
                        step(4, "D4", "single_line",
                                List.of("围绕这 2–3 个核心变量，你的【结论/行动】应该是什么？",
                                        "基于核心变量，给出不再被次要因素牵扯的结论。"),
                                List.of(HardConstraint.of(Rule.NON_EMPTY)),
                                List.of("这 3 个变量分别该往哪个方向推？",
                                        "把结论写成『盯住X，推动Y』的句式。",
                                        "填空：结论是——围绕 ___，应当 ___。"))
                ))
                .build();
    }

    // ---------- §11.5 辩证思维（D5，4 步）----------
    private ProbeScript dialectic() {
        return ProbeScript.builder()
                .scriptCode("DIALECTIC").frameworkCode("dialectic").version("1.0")
                .steps(List.of(
                        step(1, "D5", "single_line",
                                List.of("你现在倾向的【主张/结论】是什么？一句话。",
                                        "用一句话写出你目前的立场。"),
                                List.of(HardConstraint.of(Rule.SINGLE_SENTENCE)),
                                List.of("给『我认为应该____』填空。",
                                        "你站哪一边？先把立场说死。",
                                        "填空：我主张 ___。")),
                        step(2, "D5", "single_line",
                                List.of("站在【反方】，最有力的一条反驳是什么？（请认真替对方说话）",
                                        "一个聪明且反对你的人，会先攻击你哪一点？"),
                                List.of(HardConstraint.of(Rule.NON_EMPTY)),
                                List.of("如果一个聪明且反对你的人在场，他会先攻击哪点？",
                                        "别打稻草人——找反方最强的那条。",
                                        "填空：反方会说——你忽略了 ___。")),
                        step(3, "D5", "list",
                                List.of("正反双方各自【成立的前提/适用条件】是什么？",
                                        "正方在什么情况下对？反方在什么情况下对？"),
                                List.of(HardConstraint.of(Rule.MIN_ITEMS, 2)),
                                List.of("正方在什么情况下对？反方在什么情况下对？",
                                        "各写一句『当 ___ 时，这一方成立』。",
                                        "填空：正方成立条件 ___；反方成立条件 ___。")),
                        step(4, "D5", "single_line",
                                List.of("有没有一个【同时容纳两者合理性、或在更高层面化解对立】的方案？",
                                        "给一个分场景/分阶段/升维的整合方案，而非简单选边。"),
                                List.of(HardConstraint.of(Rule.NON_EMPTY)),
                                List.of("从『分场景 / 分阶段 / 设条件 / 换目标』四种整合套路里挑一个。",
                                        "能不能在更高目标下让两者各得其所？",
                                        "填空：在 ___ 情况下用正方，在 ___ 情况下用反方。"))
                ))
                .build();
    }

    private ProbeStep step(int seq, String dim, String inputType,
                           List<String> variants, List<HardConstraint> hc, List<String> hints) {
        return ProbeStep.builder()
                .seq(seq).primaryDim(dim).inputType(inputType)
                .promptVariants(variants).hardConstraints(hc).hintLadder(hints)
                .build();
    }
}
