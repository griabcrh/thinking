package com.mindforge.user.model;

import lombok.Data;

import java.time.Instant;

/** 用户（§17 mf_user）。experiment_group 为 Holdout 分组，全程固定。 */
@Data
public class User {
    private String id;
    private String nickname;
    private String avatar;
    private String phone;
    /** wechat_mp / web */
    private String source;
    /** 系统角色（RBAC）：user / admin。区别于训练角色 Persona。 */
    private String sysRole = "user";
    /** TRAIN / HOLDOUT（§11.2） */
    private String experimentGroup = "TRAIN";
    /** 兜底初始脚手架档 */
    private String scaffoldDefault = "L1";
    private String status = "active";
    private Instant createTime = Instant.now();
}
