package com.mindforge.probe;

import com.mindforge.probe.model.HardConstraint;
import org.springframework.stereotype.Component;

import java.util.List;

/**
 * 硬约束确定性校验（§6.1）。全部规则不依赖 LLM，便于上线前全量验收。
 */
@Component
public class HardConstraintChecker {

    /** 全部约束通过才算硬约束达标。 */
    public boolean check(List<HardConstraint> constraints, String answer) {
        if (constraints == null || constraints.isEmpty()) {
            return notBlank(answer);
        }
        for (HardConstraint c : constraints) {
            if (!checkOne(c, answer)) {
                return false;
            }
        }
        return true;
    }

    private boolean checkOne(HardConstraint c, String answer) {
        String a = answer == null ? "" : answer.strip();
        return switch (c.getRule()) {
            case NON_EMPTY -> notBlank(a);
            case SINGLE_SENTENCE -> notBlank(a) && sentenceCount(a) <= 1;
            case MIN_ITEMS -> itemCount(a) >= c.getArg();
            case LABELED_PAIRS -> labeledPairCount(a) >= c.getArg();
            case HAS_OBJECT_AND_GOAL -> hasObjectAndGoal(a);
        };
    }

    private boolean notBlank(String s) {
        return s != null && !s.isBlank();
    }

    /** 句子数：按句末标点计数。 */
    private int sentenceCount(String s) {
        String[] parts = s.split("[。！？!?\\n]+");
        int n = 0;
        for (String p : parts) {
            if (!p.isBlank()) {
                n++;
            }
        }
        return Math.max(n, 1);
    }

    /** 条目数：按换行 / 分号 / 顿号 / 逗号 / 序号切分。 */
    private int itemCount(String s) {
        if (s.isBlank()) {
            return 0;
        }
        String[] parts = s.split("[\\n;；、,，]+|\\d+[.)、]");
        int n = 0;
        for (String p : parts) {
            if (!p.isBlank()) {
                n++;
            }
        }
        return n;
    }

    /** 成对标注：形如 "xxx: 事实" / "xxx-惯例" 的行数。 */
    private int labeledPairCount(String s) {
        int n = 0;
        for (String line : s.split("\\n+")) {
            if (line.matches(".*[:：\\-—].+")) {
                n++;
            }
        }
        return n;
    }

    /** 含对象与目标的轻量启发式：句中同时出现指向对象与目标性动词/名词。 */
    private boolean hasObjectAndGoal(String s) {
        boolean hasGoal = s.contains("达成") || s.contains("实现") || s.contains("解决")
                || s.contains("想") || s.contains("要") || s.contains("让") || s.contains("提升")
                || s.contains("目标") || s.contains("为了");
        return notBlank(s) && s.length() >= 6 && hasGoal;
    }
}
