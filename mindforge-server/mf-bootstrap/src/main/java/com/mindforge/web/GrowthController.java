package com.mindforge.web;

import com.mindforge.common.api.Enums;
import com.mindforge.common.api.R;
import com.mindforge.growth.GrowthService;
import com.mindforge.growth.TransferService;
import com.mindforge.scaffold.ScaffoldLevel;
import com.mindforge.scaffold.ScaffoldStateStore;
import com.mindforge.user.QuotaService;
import lombok.RequiredArgsConstructor;
import org.springframework.web.bind.annotation.*;

import java.util.List;
import java.util.Map;

/** 成长系统：统计 + 5 维雷达 + 历史 + 配额 + 档位（§10/§18）。 */
@RestController
@RequiredArgsConstructor
public class GrowthController {

    private final GrowthService growthService;
    private final TransferService transferService;
    private final ScaffoldStateStore scaffoldState;
    private final QuotaService quotaService;

    @GetMapping("/api/me/growth")
    public R<GrowthService.GrowthSummary> growth(@CurrentUserId String userId) {
        return R.ok(growthService.summary(userId));
    }

    // 成长记录明细（可对比进步）
    @GetMapping("/api/me/growth/history")
    public R<List<GrowthService.GrowthRecord>> history(@CurrentUserId String userId) {
        return R.ok(growthService.history(userId));
    }

    // 迁移回填历史
    @GetMapping("/api/me/transfer")
    public R<List<TransferService.TransferRecord>> transfers(@CurrentUserId String userId) {
        return R.ok(transferService.history(userId));
    }

    // 配额用量（前端友好提示「下次可用时间」）
    @GetMapping("/api/me/quota")
    public R<Map<String, Object>> quota(@CurrentUserId String userId) {
        return R.ok(quotaService.snapshot(userId));
    }

    public record ScaffoldReq(String scenarioCode, String level) {
    }

    // 当前档位（§9.3 可见性）
    @GetMapping("/api/me/scaffold")
    public R<Map<String, String>> scaffold(@CurrentUserId String userId,
                                           @RequestParam String scenarioCode) {
        ScaffoldLevel level = scaffoldState.levelFor(userId, scenarioCode);
        return R.ok(Map.of("scenarioCode", scenarioCode, "level", level.name(),
                "label", level.getLabel(), "desc", level.getDesc()));
    }

    // 手动调档（§9.1 用户可手调）
    @PutMapping("/api/me/scaffold")
    public R<Map<String, String>> setScaffold(@CurrentUserId String userId,
                                              @RequestBody ScaffoldReq req) {
        ScaffoldLevel level = scaffoldState.manualSet(userId, req.scenarioCode(),
                Enums.parse(ScaffoldLevel.class, req.level(), "level"));
        return R.ok(Map.of("scenarioCode", req.scenarioCode(), "level", level.name()));
    }
}
