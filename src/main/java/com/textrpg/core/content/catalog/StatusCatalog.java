package com.textrpg.core.content.catalog;

import com.fasterxml.jackson.core.JsonLocation;
import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.core.type.TypeReference;
import com.textrpg.core.content.base.Yaml;
import com.textrpg.core.content.base.ContentException;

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

    /**
     * 到期时是否连实体和内容一起清掉。
     * <p>
     * 用于"气味消散"这类：状态到期的后果不是去掉标记，而是整个世界少一个东西。
     * 默认 false（只移除状态）。尸体使用 {@link #spillsOnExpire(String)}。
     */
    public boolean destroysOnExpire(String key) {
        RawStatus def = byKey.get(key);
        return def != null && "destroy".equalsIgnoreCase(def.onExpire());
    }

    /**
     * 到期时是否把直接内容物弹到所在地面、保留嵌套容器，再销毁实体。
     * 用于尸体：战利品掉在地上，装备和背包不会被摊开。
     */
    public boolean spillsOnExpire(String key) {
        RawStatus def = byKey.get(key);
        return def != null && "spill".equalsIgnoreCase(def.onExpire());
    }

    /** 周期触发的间隔（秒）；0 表示不周期触发。 */
    public long every(String key) {
        RawStatus def = byKey.get(key);
        return (def == null || def.every() == null) ? 0 : Math.max(0, def.every());
    }

    /** 周期触发时要跑的动作名；没有则 null。 */
    public String tickAction(String key) {
        RawStatus def = byKey.get(key);
        return (def == null) ? null : def.tickAction();
    }

    /** 状态到期时要跑的动作名；没有则 null。到期只删标记，想做事就挂在这里。 */
    public String expireAction(String key) {
        RawStatus def = byKey.get(key);
        return (def == null) ? null : def.expireAction();
    }

    /** 是不是"在场状态"：进入即加、离开即删，不参与时间。 */
    public boolean presence(String key) {
        RawStatus def = byKey.get(key);
        return def != null && Boolean.TRUE.equals(def.presence());
    }

    /** 所有在场状态的键，用于"离开时清掉不属于当前地形的那几个"。 */
    public List<String> presenceKeys() {
        return byKey.values().stream()
                .filter(def -> Boolean.TRUE.equals(def.presence()))
                .map(RawStatus::key)
                .toList();
    }

    /** YAML 里一条状态的原始形状。 */
    record RawStatus(String key, String label, String expiredText, String onExpire,
                     Long every, String tickAction, String expireAction, Boolean presence) {}
}
