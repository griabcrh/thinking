package com.mindforge.admin;

import com.mindforge.probe.ProbeScriptLibrary;
import com.mindforge.probe.model.ProbeScript;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;

import java.util.List;

/**
 * 运营后台（§3 mf-admin）。M1 占位：仅暴露固化脚本只读列表，便于内容评审。
 * 生产承载脚本/Prompt/校准集管理与 §7.3/§7.4 效度回归发布门槛（§23）。
 */
@Service
@RequiredArgsConstructor
public class AdminService {

    private final ProbeScriptLibrary library;

    public List<ProbeScript> listM1Scripts() {
        return List.of("FIRST_PRINCIPLE", "ROOT_ARROW", "REDUCE_CORE", "DIALECTIC").stream()
                .map(library::byCode)
                .filter(java.util.Optional::isPresent)
                .map(java.util.Optional::get)
                .toList();
    }
}
