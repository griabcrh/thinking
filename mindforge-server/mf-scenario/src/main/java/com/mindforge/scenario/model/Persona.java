package com.mindforge.scenario.model;

import lombok.AllArgsConstructor;
import lombok.Data;

import java.util.List;

/**
 * 训练角色（Persona，PRD §3.2 六角色）。注意：这是「换位视角」的人物，
 * 非系统权限角色（RBAC），也非 LLM 扮演角色。
 */
@Data
@AllArgsConstructor
public class Persona {
    private String code;
    private String name;
    private String icon;
    private String title;
    /** 关注维度（先猜后揭晓的命中比对基准，§13） */
    private List<String> focusDims;
}
