package com.mindforge.scenario.model;

import lombok.AllArgsConstructor;
import lombok.Data;

/**
 * 方法论框架字典（PRD §2.1/§2.2）。type=depth（想透）或 structure（排清）。
 */
@Data
@AllArgsConstructor
public class Framework {
    private String code;
    private String name;
    /** depth | structure */
    private String type;
    private String intro;
}
