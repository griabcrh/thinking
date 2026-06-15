package com.mindforge.train.model;

/** 场景训练 5 步（§6.0 主状态机）。mode≠scenario 的会话 step 为 null。 */
public enum SessionStep {
    SCENARIO,   // ① 选择场景
    DUMP,       // ② 倒出想法
    PROBING,    // ③ 引导拆解（双分支）
    STRUCTURE,  // ④ 结构化输出
    REVERSE     // ⑤ 反向训练（M1 必含，不可后移）
}
