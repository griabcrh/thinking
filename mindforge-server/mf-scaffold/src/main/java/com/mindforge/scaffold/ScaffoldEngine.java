package com.mindforge.scaffold;

import com.mindforge.common.config.MindForgeProperties;
import com.mindforge.common.score.Tier;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;

import java.util.Map;

/**
 * 脚手架递减引擎（§9）。负责：基线测定初始档、独立完成度计算、调档判定。
 * 「升档不自锁」修复（§9.4）：③ 引导拆解任何档位都由用户亲自作答（indep(③)≈1，权重 0.5），
 * 故 L1 用户仅凭 ③ 即可达 0.50，再在 ④ 部分参与即可越过 0.60 升档门槛。
 */
@Service
@RequiredArgsConstructor
public class ScaffoldEngine {

    private final MindForgeProperties props;

    /**
     * §9.2 初始档位 = 基线测结果（不再一律 L1）。
     *
     * @param baselineLeadConclusionRatio 基线结论先行度
     * @param baselineTier                基线深度档位
     */
    public ScaffoldLevel initialLevel(double baselineLeadConclusionRatio, Tier baselineTier) {
        double leadGate = props.getScaffold().getUpgradeLeadConclusion();
        boolean leadOk = baselineLeadConclusionRatio >= leadGate;
        if (leadOk && baselineTier == Tier.THROUGH) {
            return ScaffoldLevel.L3;
        }
        if (leadOk && baselineTier.rank() >= Tier.ONWAY.rank()) {
            return ScaffoldLevel.L2;
        }
        return ScaffoldLevel.L1;
    }

    /**
     * §9.4(a) 独立完成度 = 跨步骤加权操作占比。
     * indep(③)≈1（用户亲自作答）；indep(④)=档位基准 + 实际操作上浮；indep(角色视角)=看AI 0 / 先猜 1。
     *
     * @param userStructureSubmitted ④ 用户是否亲自提交了产出（/structure/user）。L1 档位基准为 0（全代劳），
     *                               但用户实际动手时按 ≥0.5 计——否则 L1 恒 0.50 &lt; 0.60 升档门槛，永远无法自动升档。
     */
    public double independence(double probeIndep, ScaffoldLevel level,
                               boolean userStructureSubmitted, boolean roleViewGuessed) {
        Map<String, Double> w = props.getScaffold().getIndepWeights();
        double structureIndep = userStructureSubmitted
                ? Math.max(level.structureIndependence(), 0.5)
                : level.structureIndependence();
        double roleviewIndep = roleViewGuessed ? 1.0 : 0.0;
        double v = w.getOrDefault("probe", 0.5) * probeIndep
                + w.getOrDefault("structure", 0.4) * structureIndep
                + w.getOrDefault("roleview", 0.1) * roleviewIndep;
        return round2(v);
    }

    /**
     * 单次会话是否「达标」（升档信号源）。
     * §9.4(b)：结论先行度只取用户亲自产出的产物分；L1 下 ④ 为 AI 产物 → 传入 userLeadConclusion<0 表示无效不计。
     */
    public boolean sessionQualified(double independence, double userLeadConclusion) {
        boolean indepOk = independence >= props.getScaffold().getUpgradeIndependence();
        if (props.getScaffold().isUpgradeUserProducedOnly() && userLeadConclusion < 0) {
            // L1：无用户产出结论先行度 → 此项不计入，仅靠独立完成度 + ③ 深度信号驱动升档。
            return indepOk;
        }
        return indepOk && userLeadConclusion >= props.getScaffold().getUpgradeLeadConclusion();
    }

    /** 单次会话是否「吃力」（降档信号源，§9.3）：提示阶梯触发数 ≥ 阈值。 */
    public boolean sessionStruggle(int hintTriggersInSession) {
        return hintTriggersInSession >= props.getScaffold().getDowngradeHintPerSession();
    }

    /**
     * 调档状态机（§9.3）。连续达标 → 升档；连续吃力 → 降档兜底。
     */
    public ScaffoldLevel nextLevel(ScaffoldLevel current, int consecutiveQualified, int consecutiveStruggle) {
        if (consecutiveStruggle >= props.getScaffold().getDowngradeConsecutive()) {
            return current.down();
        }
        if (consecutiveQualified >= props.getScaffold().getUpgradeConsecutive()) {
            return current.up();
        }
        return current;
    }

    private double round2(double v) {
        return Math.round(v * 100.0) / 100.0;
    }
}
