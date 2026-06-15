package com.mindforge.train.model;

/** ③ 引导拆解分支（§6）。用户进入 ③ 时显式二选一；可组合 SCRIPT_THEN_AI。 */
public enum ProbeBranch {
    SCRIPT,          // 分支 A 固化训练路径
    AI,              // 分支 B AI 自由追问
    SCRIPT_THEN_AI   // 固化走完转 AI 补盲点
}
