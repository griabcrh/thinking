package com.mindforge.scaffold;

import lombok.Getter;

/**
 * 三档脚手架（§9.1）。L1 全扶 → L2 半扶 → L3 放手，AI 帮助随熟练度逐步退出。
 */
@Getter
public enum ScaffoldLevel {

    L1("全扶", "AI 直接给结构+结论句，用户确认；角色视角直接看 AI 分析"),
    L2("半扶", "AI 给空骨架，用户填结论句，AI 仅点评是否结论先行；角色视角先猜后揭晓"),
    L3("放手", "用户自己拆结构、写结论，AI 只挑错/质疑；角色视角用户独立分析");

    private final String label;
    private final String desc;

    ScaffoldLevel(String label, String desc) {
        this.label = label;
        this.desc = desc;
    }

    public ScaffoldLevel up() {
        return this == L1 ? L2 : L3;
    }

    public ScaffoldLevel down() {
        return this == L3 ? L2 : L1;
    }

    /** ④ 结构化的独立完成度贡献（§9.4(a)）：L1=0 全代劳 / L2=0.5 填结论句 / L3=1 全做。 */
    public double structureIndependence() {
        return switch (this) {
            case L1 -> 0.0;
            case L2 -> 0.5;
            case L3 -> 1.0;
        };
    }
}
