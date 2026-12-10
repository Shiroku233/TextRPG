package com.textrpg.core.content.catalog;

import com.fasterxml.jackson.annotation.JsonProperty;
import com.fasterxml.jackson.core.JsonLocation;
import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.core.type.TypeReference;
import com.textrpg.core.content.base.ContentException;
import com.textrpg.core.content.base.Yaml;
import com.textrpg.core.expr.Expr;
import com.textrpg.core.expr.ExprException;
import com.textrpg.core.expr.ExprParser;
import com.textrpg.core.expr.Exprs;
import com.textrpg.core.model.capability.CapabilityDef;

import java.io.IOException;
import java.io.InputStream;
import java.io.UncheckedIOException;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * 加载能力定义表。
 * <p>
 * 这是不完备项 I-5 的落地：能力不再写死在 {@code CapabilityModifier} 里，
 * 而是"属性满足什么条件 → 获得什么能力、参数怎么算"。
 */
public final class CapabilityCatalog {

    private static final TypeReference<List<RawCapability>> LIST = new TypeReference<>() {};

    private CapabilityCatalog() {}

    public static List<CapabilityDef> load(String resource) {
        List<RawCapability> raws = read(resource);

        List<CapabilityDef> defs = new ArrayList<>(raws.size());
        Set<String> keys = new LinkedHashSet<>();
        for (int i = 0; i < raws.size(); i++) {
            RawCapability raw = raws.get(i);
            if (raw == null || raw.key() == null || raw.key().isBlank()) {
                throw new ContentException(resource, 0, "第 " + (i + 1) + " 条能力缺少 key");
            }
            if (!keys.add(raw.key())) {
                throw new ContentException(resource, 0, "能力 key 重复: " + raw.key());
            }
            defs.add(toDef(resource, raw));
        }
        return defs;
    }

    private static CapabilityDef toDef(String resource, RawCapability raw) {
        Expr when = parse(resource, raw.key(), "when", raw.condition());

        Map<String, Expr> params = new LinkedHashMap<>();
        if (raw.params() != null) {
            for (Map.Entry<String, Object> entry : raw.params().entrySet()) {
                params.put(entry.getKey(), toExpr(resource, raw.key(), entry.getKey(), entry.getValue()));
            }
        }
        return new CapabilityDef(raw.key(), when, params);
    }

    private static Expr parse(String resource, String key, String field, String source) {
        if (source == null || source.isBlank()) {
            // 没写 when 视为恒成立
            return new Expr.Lit(Boolean.TRUE);
        }
        try {
            return ExprParser.parse(source);
        } catch (ExprException ex) {
            throw new ContentException(resource, 0,
                    "能力 " + key + " 的 " + field + " 表达式错误: " + ex.getMessage(), ex);
        }
    }

    private static Expr toExpr(String resource, String key, String field, Object value) {
        try {
            return Exprs.fromYaml(value);
        } catch (ExprException ex) {
            throw new ContentException(resource, 0,
                    "能力 " + key + " 的参数 " + field + " 表达式错误: " + ex.getMessage(), ex);
        }
    }

    private static List<RawCapability> read(String resource) {
        try (InputStream in = CapabilityCatalog.class.getResourceAsStream(resource)) {
            if (in == null) {
                throw new ContentException(resource, 0, "资源不存在（检查路径与 resources 目录）");
            }
            return Yaml.MAPPER.readValue(in, LIST);
        } catch (JsonProcessingException ex) {
            JsonLocation loc = ex.getLocation();
            throw new ContentException(resource,
                    loc == null ? 0 : loc.getLineNr(),
                    ex.getOriginalMessage(), ex);
        } catch (IOException ex) {
            throw new UncheckedIOException(ex);
        }
    }

    /** YAML 里一条能力的原始形状，仅用于反序列化。 */
    record RawCapability(String key,
                         @JsonProperty("when") String condition,
                         Map<String, Object> params) {}
}
