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
 * 显示符号：原型 → 一个字符。
 * <p>
 * 只给渲染用。改名字不会改变地图上的样子；查找永远走 name / id。
 */
public final class SymbolCatalog {

    private static final TypeReference<Map<String, String>> SHAPE = new TypeReference<>() {};

    private final Map<String, String> symbols;

    private SymbolCatalog(Map<String, String> symbols) {
        this.symbols = symbols;
    }

    public static SymbolCatalog empty() {
        return new SymbolCatalog(Map.of());
    }

    public static SymbolCatalog load(String resource) {
        try (InputStream in = SymbolCatalog.class.getResourceAsStream(resource)) {
            if (in == null) {
                throw new ContentException(resource, 0, "资源不存在（检查路径与 resources 目录）");
            }
            Map<String, String> raw = Yaml.MAPPER.readValue(in, SHAPE);
            return new SymbolCatalog(raw == null
                    ? Map.of() : Collections.unmodifiableMap(new LinkedHashMap<>(raw)));
        } catch (JsonProcessingException ex) {
            JsonLocation loc = ex.getLocation();
            throw new ContentException(resource,
                    loc == null ? 0 : loc.getLineNr(),
                    ex.getOriginalMessage(), ex);
        } catch (IOException ex) {
            throw new UncheckedIOException(ex);
        }
    }

    /** 符号；没登记的原型给一个不抢眼的问号。 */
    public String of(String prototype) {
        return symbols.getOrDefault(prototype, "?");
    }
}
