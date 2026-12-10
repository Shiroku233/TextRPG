package com.textrpg.core.content.catalog;

import com.fasterxml.jackson.core.JsonLocation;
import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.core.type.TypeReference;
import com.textrpg.core.content.base.ContentException;
import com.textrpg.core.content.base.Yaml;
import com.textrpg.core.model.action.ActionDef;

import java.io.IOException;
import java.io.InputStream;
import java.io.UncheckedIOException;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.stream.Collectors;

/**
 * 动作词表：哪些动词合法、各自要什么输入。
 * <p>
 * 它是"输入合法性"的唯一来源。规则里出现却没登记的动作会在启动期被
 * {@code Session} 检测出来——这是有意的严苛：词表和规则不一致，
 * 玩家会看到"这个动词没反应"，很难查。
 */
public final class ActionCatalog {

    private static final TypeReference<List<ActionDef>> LIST = new TypeReference<>() {};

    private final Map<String, ActionDef> byKey;
    private final List<ActionDef> ordered;

    private ActionCatalog(List<ActionDef> defs) {
        this.ordered = List.copyOf(defs);
        this.byKey = new LinkedHashMap<>();
        for (ActionDef def : defs) {
            if (def.key() == null || def.key().isBlank()) {
                throw new IllegalArgumentException("动作缺少 key");
            }
            if (byKey.putIfAbsent(def.key(), def) != null) {
                throw new IllegalArgumentException("动作重复: " + def.key());
            }
        }
    }

    public static ActionCatalog load(String resource) {
        try (InputStream in = ActionCatalog.class.getResourceAsStream(resource)) {
            if (in == null) {
                throw new ContentException(resource, 0, "资源不存在（检查路径与 resources 目录）");
            }
            return new ActionCatalog(Yaml.MAPPER.readValue(in, LIST));
        } catch (JsonProcessingException ex) {
            JsonLocation loc = ex.getLocation();
            throw new ContentException(resource,
                    loc == null ? 0 : loc.getLineNr(),
                    ex.getOriginalMessage(), ex);
        } catch (IOException ex) {
            throw new UncheckedIOException(ex);
        }
    }

    public Optional<ActionDef> find(String key) {
        return Optional.ofNullable(byKey.get(key));
    }

    public List<ActionDef> all() {
        return ordered;
    }

    /** 形如 {@code attack <目标> / break <目标> / ignite <目标>}。只列玩家可用的动作。 */
    public String help() {
        return ordered.stream()
                .filter(action -> !action.internal())
                .map(ActionDef::usage)
                .collect(Collectors.joining(" / "));
    }

    /** 玩家可见的动作。内部动作（AI 游荡、燃烧周期）不列出来。 */
    public List<ActionDef> visible() {
        return ordered.stream().filter(action -> !action.internal()).toList();
    }

    /** 供错误提示使用：所有已知动词。 */
    public String keys() {
        return byKey.keySet().stream().collect(Collectors.joining(" / "));
    }

    /** 启动期一致性检查：规则用到的动作必须都已登记。 */
    public void requireKnown(Iterable<String> usedActions) {
        List<String> missing = new ArrayList<>();
        for (String action : usedActions) {
            if (!byKey.containsKey(action)) {
                missing.add(action);
            }
        }
        if (!missing.isEmpty()) {
            throw new ContentException("content/template/actions.yaml", 0,
                    "规则使用了未登记的动作: " + String.join(", ", missing));
        }
    }
}
