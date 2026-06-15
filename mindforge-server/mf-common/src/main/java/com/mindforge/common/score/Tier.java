package com.mindforge.common.score;

import lombok.Getter;

/**
 * 统一档位标尺（PRD §4.1.2 / 技术方案 §5）——全产品「深度类」分值唯一标尺。
 * 表面 0–39 / 在路上 40–69 / 穿透 70–100。
 * midValue 用于穿透度归一（§10.1）：表面 20 / 在路上 55 / 穿透 85。
 */
@Getter
public enum Tier {

    SURFACE("表面", 0, 39, 20),
    ONWAY("在路上", 40, 69, 55),
    THROUGH("穿透", 70, 100, 85);

    private final String label;
    private final int min;
    private final int max;
    private final int midValue;

    Tier(String label, int min, int max, int midValue) {
        this.label = label;
        this.min = min;
        this.max = max;
        this.midValue = midValue;
    }

    public static Tier fromScore(int total) {
        if (total <= SURFACE.max) {
            return SURFACE;
        }
        if (total <= ONWAY.max) {
            return ONWAY;
        }
        return THROUGH;
    }

    /** 档位序：表面 0 / 在路上 1 / 穿透 2，用于 §9.2 起步档判定。 */
    public int rank() {
        return ordinal();
    }
}
