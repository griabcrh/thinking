package com.mindforge.common.util;

import com.fasterxml.jackson.core.type.TypeReference;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.springframework.stereotype.Component;

/**
 * JSON 读写门面，包装 Spring Boot 配置好的 {@link ObjectMapper}
 * （含 parameter-names / JavaTime 模块，能反序列化仅含全参构造的领域对象）。
 * 用于 JSON 列（probe_run/radar/steps 等）落库与回读，统一异常语义。
 */
@Component
public class Json {

    private final ObjectMapper om;

    public Json(ObjectMapper om) {
        this.om = om;
    }

    /** 序列化为 JSON 字符串；null 入参返回 null（落 NULL 列）。 */
    public String write(Object value) {
        if (value == null) {
            return null;
        }
        try {
            return om.writeValueAsString(value);
        } catch (Exception e) {
            throw new IllegalStateException("JSON 序列化失败: " + e.getMessage(), e);
        }
    }

    /** 反序列化为指定类型；空串/null 返回 null。 */
    public <T> T read(String json, Class<T> type) {
        if (json == null || json.isBlank()) {
            return null;
        }
        try {
            return om.readValue(json, type);
        } catch (Exception e) {
            throw new IllegalStateException("JSON 反序列化失败: " + e.getMessage(), e);
        }
    }

    /** 反序列化为泛型类型（List/Map 等）；空串/null 返回 null。 */
    public <T> T read(String json, TypeReference<T> type) {
        if (json == null || json.isBlank()) {
            return null;
        }
        try {
            return om.readValue(json, type);
        } catch (Exception e) {
            throw new IllegalStateException("JSON 反序列化失败: " + e.getMessage(), e);
        }
    }

    public ObjectMapper mapper() {
        return om;
    }
}
