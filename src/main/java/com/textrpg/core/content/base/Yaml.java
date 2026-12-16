package com.textrpg.core.content.base;

import com.fasterxml.jackson.databind.MapperFeature;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.dataformat.yaml.YAMLFactory;

/**
 * 全项目共用的 YAML 解析器。
 * <p>
 * 配置只应该有一处：之前 ContentLoader 和 RuleLoader 各自 new 一份，
 * 迟早会漂移（一边开了某特性、另一边没开）。
 * <p>
 * 大小写不敏感枚举：动作/状态等数据里用 {@code optional} 这样的可读写法，
 * 不要为了 Jackson 全大写。
 */
public final class Yaml {

    public static final ObjectMapper MAPPER = new ObjectMapper(new YAMLFactory())
            .enable(MapperFeature.ACCEPT_CASE_INSENSITIVE_ENUMS);

    private Yaml() {}
}
