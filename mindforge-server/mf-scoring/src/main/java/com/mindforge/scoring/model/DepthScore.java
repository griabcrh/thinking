package com.mindforge.scoring.model;

import com.mindforge.common.score.Tier;
import lombok.Builder;
import lombok.Data;

import java.util.List;

/**
 * 打分源 A 的输出（§7.2）。total=(ΣD1..D5/20)×100，tier 按统一标尺，delta=本轮−上轮。
 */
@Data
@Builder
public class DepthScore {

    private int total;
    private Tier tier;
    private int delta;
    private List<DimScore> dims;
    private String oneLine;

    public DimScore dim(String key) {
        if (dims == null) {
            return null;
        }
        return dims.stream().filter(d -> key.equals(d.getKey())).findFirst().orElse(null);
    }

    /** 取某主考 D 维的档位（0–4），固化脚本达标判定用（§6.1）。 */
    public int dimScore(String key) {
        DimScore d = dim(key);
        return d == null ? 0 : d.getScore();
    }
}
