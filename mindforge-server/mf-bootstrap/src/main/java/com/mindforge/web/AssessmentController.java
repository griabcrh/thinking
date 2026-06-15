package com.mindforge.web;

import com.mindforge.common.api.R;
import com.mindforge.growth.AssessmentService;
import com.mindforge.growth.TransferService;
import lombok.RequiredArgsConstructor;
import org.springframework.web.bind.annotation.*;
import reactor.core.publisher.Mono;

import java.util.Map;

/**
 * 前后测 / 迁移分（§11/§18）。基线测同时确定初始脚手架档位（§9.2）；
 * 复测满 4 周或 8 次先到为准；迁移回填给积分激励。
 */
@RestController
@RequiredArgsConstructor
public class AssessmentController {

    private final AssessmentService assessmentService;
    private final TransferService transferService;

    public record AssessReq(String topic, String artifact) {
    }

    public record TransferReq(String sessionId, String feedback, String artifact) {
    }

    // 基线测：限时产出 → 仅评分不教学 → 定初始档
    @PostMapping("/api/assessment/baseline")
    public Mono<R<AssessmentService.BaselineResult>> baseline(
            @CurrentUserId String userId, @RequestBody AssessReq req) {
        return assessmentService.baseline(userId, req.topic(), req.artifact()).map(R::ok);
    }

    // 复测资格查询
    @GetMapping("/api/assessment/retest/eligibility")
    public R<Map<String, Object>> eligibility(@CurrentUserId String userId) {
        return R.ok(assessmentService.retestEligibility(userId));
    }

    // 复测：同口径盲评，输出「你的进步在哪一维」
    @PostMapping("/api/assessment/retest")
    public Mono<R<AssessmentService.RetestResult>> retest(
            @CurrentUserId String userId, @RequestBody AssessReq req) {
        return assessmentService.retest(userId, req.topic(), req.artifact()).map(R::ok);
    }

    // 迁移回填：一句感受 + 可选脱敏产物 → 迁移分 + 积分
    @PostMapping("/api/transfer")
    public Mono<R<TransferService.TransferRecord>> transfer(
            @CurrentUserId String userId, @RequestBody TransferReq req) {
        return transferService.submit(userId, req.sessionId(), req.feedback(), req.artifact())
                .map(R::ok);
    }
}
