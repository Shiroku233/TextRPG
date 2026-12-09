package com.textrpg.content;

import com.fasterxml.jackson.core.JsonLocation;
import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.core.type.TypeReference;

import java.io.IOException;
import java.io.InputStream;
import java.io.UncheckedIOException;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * 状态定义表：状态的中文名与到期说法。
 * <p>
 * 为什么不把文案写进 Java：状态会越加越多（中毒、流血、湿透……），
 * 每加一种就改代码是不必要的工作量。
 */
public final class StatusCatalog {

    private static final TypeReference<List<RawStatus>> LIST = new TypeReference<>() {};

    private final Map<String, RawStatus> byKey = new LinkedHashMap<>();

    private StatusCatalog(List<RawStatus> defs) {
        for (RawStatus def : defs) {
            if (def.key() == null || def.key().isBlank()) {
                throw new IllegalArgumentException("状态缺少 key");
            }
            if (byKey.putIfAbsent(def.key(), def) != null) {
                throw new IllegalArgumentException("状态重复: " + def.key());
            }
        }
    }

    public static StatusCatalog load(String resource) {
        try (InputStream in = StatusCatalog.class.getResourceAsStream(resource)) {
            if (in == null) {
                throw new ContentException(resource, 0, "资源不存在（检查路径与 resources 目录）");
            }
            return new StatusCatalog(Yaml.MAPPER.readValue(in, LIST));
        } catch (JsonProcessingException ex) {
            JsonLocation loc = ex.getLocation();
            throw new ContentException(resource,
                    loc == null ? 0 : loc.getLineNr(),
                    ex.getOriginalMessage(), ex);
        } catch (IOException ex) {
            throw new UncheckedIOException(ex);
        }
    }

    public boolean isKnown(String key) {
        return byKey.containsKey(key);
    }

    /** 中文名；未登记时退回 key 本身。 */
    public String label(String key) {
        RawStatus def = byKey.get(key);
        return (def == null || def.label() == null) ? key : def.label();
    }

    /** 到期时的说法；未登记时用通用说法。 */
    public String expiredText(String key) {
        RawStatus def = byKey.get(key);
        return (def == null || def.expiredText() == null) ? "的状态结束了" : def.expiredText();
    }

    /** YAML 里一条状态的原始形状。 */
    record RawStatus(String key, String label, String expiredText) {}
}
