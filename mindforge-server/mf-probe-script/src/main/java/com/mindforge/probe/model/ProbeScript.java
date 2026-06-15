package com.mindforge.probe.model;

import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;

import java.util.List;

/** 一条固化脚本 = 有序步骤序列（§6.1）。可版本化 / A-B / 灰度。 */
@Data
@Builder
@AllArgsConstructor
public class ProbeScript {
    private String scriptCode;
    private String frameworkCode;
    private String version;
    private List<ProbeStep> steps;

    public int stepCount() {
        return steps == null ? 0 : steps.size();
    }

    public ProbeStep step(int seq) {
        return steps.get(seq - 1);
    }
}
