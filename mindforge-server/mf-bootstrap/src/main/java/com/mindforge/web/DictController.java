package com.mindforge.web;

import com.mindforge.common.api.R;
import com.mindforge.scenario.ScenarioCatalog;
import com.mindforge.scenario.model.Framework;
import com.mindforge.scenario.model.Persona;
import com.mindforge.scenario.model.Scenario;
import lombok.RequiredArgsConstructor;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;

/** 字典：场景 / 角色(Persona) / 框架（§18）。 */
@RestController
@RequiredArgsConstructor
public class DictController {

    private final ScenarioCatalog catalog;

    @GetMapping("/api/scenarios")
    public R<List<Scenario>> scenarios() {
        return R.ok(catalog.scenarios());
    }

    @GetMapping("/api/personas")
    public R<List<Persona>> personas() {
        return R.ok(catalog.personas());
    }

    @GetMapping("/api/frameworks")
    public R<List<Framework>> frameworks() {
        return R.ok(catalog.frameworks());
    }
}
