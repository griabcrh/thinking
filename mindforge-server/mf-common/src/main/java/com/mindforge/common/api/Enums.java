package com.mindforge.common.api;

import java.util.Arrays;
import java.util.stream.Collectors;

/**
 * 前端字符串 → 枚举的安全解析。失败统一抛 {@link ErrorCode#PARAM_INVALID}（400），
 * 并在消息里回带合法取值，避免原生 {@link IllegalArgumentException} 被兜成 500
 * 让前端无从判断是自己传错了参数。
 */
public final class Enums {

    private Enums() {
    }

    /** 解析枚举；value 为 null 返回 null（交由调用方决定默认值）。 */
    public static <E extends Enum<E>> E parse(Class<E> type, String value, String paramName) {
        if (value == null) {
            return null;
        }
        try {
            return Enum.valueOf(type, value.trim());
        } catch (IllegalArgumentException e) {
            String valid = Arrays.stream(type.getEnumConstants())
                    .map(Enum::name).collect(Collectors.joining(" / "));
            throw BizException.of(ErrorCode.PARAM_INVALID,
                    "非法的 " + paramName + "：" + value + "（合法取值：" + valid + "）");
        }
    }

    /** 解析枚举；value 为 null 时返回 defaultValue。 */
    public static <E extends Enum<E>> E parseOrDefault(Class<E> type, String value, E defaultValue,
                                                       String paramName) {
        E parsed = parse(type, value, paramName);
        return parsed == null ? defaultValue : parsed;
    }
}
