package com.textrpg.core.content.catalog;

import com.fasterxml.jackson.core.JsonLocation;
import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.core.type.TypeReference;
import com.textrpg.core.content.base.Yaml;
import com.textrpg.core.content.base.ContentException;

import java.io.IOException;
import java.io.InputStream;
import java.io.UncheckedIOException;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.Map;

/**
 * 属性名的中文标签。
 * <p>
 * 只影响显示，不影响任何规则。没登记的键原样返回 ——
 * 加新属性时可以先不加标签，等它有玩家可见的语义再补。
 */
public final class LabelCatalog {

    private static final TypeReference<Raw> SHAPE = new TypeReference<>() {};

    private final Map<String, String> attrs;

    private LabelCatalog(Map<String, String> attrs) {
        this.attrs = attrs;
    }

    public static LabelCatalog empty() {
        return new LabelCatalog(Map.of());
    }

    public static LabelCatalog load(String resource) {
        try (InputStream in = LabelCatalog.class.getResourceAsStream(resource)) {
            if (in == null) {
                throw new ContentException(resource, 0, "资源不存在（检查路径与 resources 目录）");
            }
            Raw raw = Yaml.MAPPER.readValue(in, SHAPE);
            if (raw == null || raw.attrs() == null) {
                return new LabelCatalog(Map.of());
            }
            return new LabelCatalog(Collections.unmodifiableMap(new LinkedHashMap<>(raw.attrs())));
        } catch (JsonProcessingException ex) {
            JsonLocation loc = ex.getLocation();
            throw new ContentException(resource,
                    loc == null ? 0 : loc.getLineNr(),
                    ex.getOriginalMessage(), ex);
        } catch (IOException ex) {
            throw new UncheckedIOException(ex);
        }
    }

    /** 中文名；没登记时返回键本身。 */
    public String attr(String key) {
        return attrs.getOrDefault(key, key);
    }

    record Raw(Map<String, String> attrs) {}
}
