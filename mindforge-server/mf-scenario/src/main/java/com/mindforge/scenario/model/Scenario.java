package com.mindforge.scenario.model;

import lombok.AllArgsConstructor;
import lombok.Data;

import java.util.List;

/** 场景字典项（PRD §3.1 五场景）。 */
@Data
@AllArgsConstructor
public class Scenario {
    private String code;
    private String name;
    private String icon;
    private String intro;
    /** 内置引导问题 */
    private List<String> guideQuestions;
}
