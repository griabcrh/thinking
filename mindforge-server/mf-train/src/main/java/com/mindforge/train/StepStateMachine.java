package com.mindforge.train;

import com.mindforge.common.api.BizException;
import com.mindforge.common.api.ErrorCode;
import com.mindforge.train.model.Session;
import com.mindforge.train.model.SessionMode;
import com.mindforge.train.model.SessionStep;
import org.springframework.stereotype.Component;

import java.util.Map;
import java.util.Set;

import static com.mindforge.train.model.SessionStep.*;

/**
 * 5 步主状态机（§6.0）。只接受白名单内跃迁；非法跃迁抛 409 STEP_TRANSITION_ILLEGAL。
 * 规则：只能前进一步或回退到已完成步；不可跳步。例外：FIRESCUE 允许 DUMP→STRUCTURE 跳过 ③。
 */
@Component
public class StepStateMachine {

    /** TRAIN 模式合法跃迁白名单。 */
    private static final Map<SessionStep, Set<SessionStep>> TRAIN_ALLOWED = Map.of(
            SCENARIO, Set.of(DUMP),
            DUMP, Set.of(PROBING),
            PROBING, Set.of(STRUCTURE, PROBING),     // PROBING→PROBING 重新开始
            STRUCTURE, Set.of(REVERSE, PROBING),     // STRUCTURE→PROBING 回炉重练
            REVERSE, Set.of(STRUCTURE)               // REVERSE→STRUCTURE 质疑后改结构
    );

    public boolean isLegal(Session s, SessionStep target) {
        if (!s.isScenario()) {
            return false;
        }
        SessionStep from = s.getStep();
        if (from == null) {
            return target == SCENARIO;
        }
        // 救火例外：DUMP→STRUCTURE 跳过 ③
        if (s.getSessionMode() == SessionMode.FIRESCUE && from == DUMP && target == STRUCTURE) {
            return true;
        }
        return TRAIN_ALLOWED.getOrDefault(from, Set.of()).contains(target);
    }

    /** 执行跃迁（守卫已在 SessionService 校验）。非法即抛 409。 */
    public void transition(Session s, SessionStep target) {
        if (!isLegal(s, target)) {
            throw BizException.of(ErrorCode.STEP_TRANSITION_ILLEGAL,
                    "非法跃迁: " + s.getStep() + " → " + target);
        }
        s.setStep(target);
    }
}
