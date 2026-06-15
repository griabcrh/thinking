package com.mindforge.web;

import java.lang.annotation.ElementType;
import java.lang.annotation.Retention;
import java.lang.annotation.RetentionPolicy;
import java.lang.annotation.Target;

/**
 * 注入当前登录用户 id（§18）。userId 是身份而非业务入参，由服务端解析、前端不应也无需传业务参数。
 * M1：从 X-User-Id 头解析（缺省 u1，便于直连联调）；生产：换成网关校验后的 token 主体，仅改解析器一处。
 */
@Target(ElementType.PARAMETER)
@Retention(RetentionPolicy.RUNTIME)
public @interface CurrentUserId {
}
