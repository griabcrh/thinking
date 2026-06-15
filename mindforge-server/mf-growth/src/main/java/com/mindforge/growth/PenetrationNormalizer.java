package com.mindforge.growth;

import com.mindforge.common.config.MindForgeProperties;
import com.mindforge.common.score.Tier;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;

import java.util.List;

/**
 * 追问穿透度分支归一（§10.1）。固化与 AI 追问轮次不可比，各自先归一到 0–100 再按来源合并。
 */
@Service
@RequiredArgsConstructor
public class PenetrationNormalizer {

    private final MindForgeProperties props;

    /** 分支 A：script_pen = clamp(avg(各步主考D维档位)×25, 0, cap)。兜底步按实际档位计入。 */
    public double scriptPen(List<Integer> stepDimScores) {
        if (stepDimScores == null || stepDimScores.isEmpty()) {
            return 0;
        }
        double avg = stepDimScores.stream().mapToInt(Integer::intValue).average().orElse(0);
        double cap = props.getPenetration().getNormScriptCap();
        return clamp(avg * 25, 0, cap);
    }

    /** 分支 B：ai_pen = clamp(maxTierMid + aiRoundWeight×min(effRounds,5)×5, 0, 100)。 */
    public double aiPen(Tier maxTier, int effRounds) {
        double base = maxTier == null ? 0 : maxTier.getMidValue();
        double w = props.getPenetration().getNormAiRoundWeight();
        return clamp(base + w * Math.min(effRounds, 5) * 5, 0, 100);
    }

    /** 合并（SCRIPT_THEN_AI 两段同时存在时按权重）。单分支直接取对应项。 */
    public double merge(Double scriptPen, Double aiPen) {
        if (scriptPen == null) {
            return aiPen == null ? 0 : aiPen;
        }
        if (aiPen == null) {
            return scriptPen;
        }
        double ws = props.getPenetration().getMergeWeights().getOrDefault("script", 0.5);
        double wa = props.getPenetration().getMergeWeights().getOrDefault("ai", 0.5);
        return round2(ws * scriptPen + wa * aiPen);
    }

    private double clamp(double v, double lo, double hi) {
        return Math.max(lo, Math.min(hi, v));
    }

    private double round2(double v) {
        return Math.round(v * 100.0) / 100.0;
    }
}
