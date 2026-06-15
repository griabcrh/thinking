package com.mindforge.web;

import com.mindforge.admin.AdminService;
import com.mindforge.common.api.R;
import com.mindforge.probe.model.ProbeScript;
import com.mindforge.stats.StatsService;
import lombok.RequiredArgsConstructor;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;
import java.util.Map;

/**
 * 运营后台（§3 mf-admin，M1 只读）：固化脚本评审视图 + 北极星/漏斗统计。
 * 穿透分析已绑定 session（POST /api/sessions/{id}/insight，配额校验）。
 */
@RestController
@RequiredArgsConstructor
public class AdminController {

    private final AdminService adminService;
    private final StatsService statsService;

    @GetMapping("/api/admin/scripts")
    public R<List<ProbeScript>> scripts() {
        return R.ok(adminService.listM1Scripts());
    }

    // 北极星（剔除救火）/ 5 步漏斗 / 救火→微训练转化率（§12 指标对齐）
    @GetMapping("/api/admin/stats")
    public R<Map<String, Object>> stats() {
        return R.ok(statsService.summary());
    }
}
