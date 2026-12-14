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

import java.io.IOException;
import java.io.InputStream;
import java.io.UncheckedIOException;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * AI 决策表：每个原型想做什么。
 * <p>
 * 这里只定义**决策**，不定义效果。效果在 rules/ 里，玩家与 NPC 共用同一条规则 ——
 * 这是"玩家只是一个普通实体"的实现方式。
 */
public final class AiCatalog {

    private static final TypeReference<List<RawProfile>> LIST = new TypeReference<>() {};

    /** 目标怎么选。 */
    public enum TargetMode {
        /** 视野内最近的敌对实体；没有则为 null。 */
        NEAREST,
        /** 10 格内最近的气味实体 → 离气味最近的生物（排除同类）。 */
        SMELL_PREY,
        /** 狩猎锁定的猎物（按 prey_id 属性查）；没有则为 null。 */
        PREY,
        /** 警惕区域（alert_x/alert_y 的 11×11）内的 human / animal。 */
        AREA_NEAREST,
        /** 不指定目标。 */
        NONE
    }

    /**
     * 一条决策：条件成立就产出这个动作。
     *
     * @param when   布尔表达式，{@code $actor} 与 {@code $target} 可用
     * @param action 动词，必须已登记在 actions.yaml
     * @param target 目标选择方式
     */
    public record Goal(Expr when, String action, TargetMode target) {}

    private final Map<String, List<Goal>> byPrototype;

    private AiCatalog(Map<String, List<Goal>> byPrototype) {
        this.byPrototype = byPrototype;
    }

    public static AiCatalog load(String resource) {
        try (InputStream in = AiCatalog.class.getResourceAsStream(resource)) {
            if (in == null) {
                throw new ContentException(resource, 0, "资源不存在（检查路径与 resources 目录）");
            }
            return fromRaws(resource, Yaml.MAPPER.readValue(in, LIST));
        } catch (JsonProcessingException ex) {
            JsonLocation loc = ex.getLocation();
            throw new ContentException(resource,
                    loc == null ? 0 : loc.getLineNr(),
                    ex.getOriginalMessage(), ex);
        } catch (IOException ex) {
            throw new UncheckedIOException(ex);
        }
    }

    private static AiCatalog fromRaws(String resource, List<RawProfile> raws) {
        Map<String, List<Goal>> map = new LinkedHashMap<>();

        for (int i = 0; i < raws.size(); i++) {
            RawProfile raw = raws.get(i);
            if (raw == null || raw.prototype() == null || raw.prototype().isBlank()) {
                throw new ContentException(resource, 0, "第 " + (i + 1) + " 条 AI 缺少 prototype");
            }
            if (raw.goals() == null || raw.goals().isEmpty()) {
                throw new ContentException(resource, 0,
                        "原型 " + raw.prototype() + " 没有 goals");
            }

            List<Goal> goals = new ArrayList<>(raw.goals().size());
            for (int g = 0; g < raw.goals().size(); g++) {
                goals.add(toGoal(resource, raw.prototype(), g, raw.goals().get(g)));
            }
            if (map.putIfAbsent(raw.prototype(), List.copyOf(goals)) != null) {
                throw new ContentException(resource, 0, "AI 重复定义: " + raw.prototype());
            }
        }
        return new AiCatalog(map);
    }

    private static Goal toGoal(String resource, String prototype, int index, RawGoal raw) {
        String where = "原型 " + prototype + " 的第 " + (index + 1) + " 条 goal";

        if (raw == null || raw.action() == null || raw.action().isBlank()) {
            throw new ContentException(resource, 0, where + " 缺少 action");
        }

        Expr when;
        if (raw.condition() == null || raw.condition().isBlank()) {
            when = new Expr.Lit(Boolean.TRUE);
        } else {
            try {
                when = ExprParser.parse(raw.condition());
            } catch (ExprException ex) {
                throw new ContentException(resource, 0,
                        where + " 的 when 表达式错误: " + ex.getMessage(), ex);
            }
        }

        TargetMode mode = TargetMode.NONE;
        if (raw.target() != null && !raw.target().isBlank()) {
            try {
                mode = TargetMode.valueOf(raw.target().trim().toUpperCase());
            } catch (IllegalArgumentException ex) {
                throw new ContentException(resource, 0,
                        where + " 的 target 只能是 nearest / smell_prey / prey / area_nearest / none，实际是 "
                                + raw.target());
            }
        }

        return new Goal(when, raw.action(), mode);
    }

    /** 这个原型的决策；没有 AI 时返回空列表。 */
    public List<Goal> goals(String prototype) {
        return byPrototype.getOrDefault(prototype, List.of());
    }

    public boolean isEmpty() {
        return byPrototype.isEmpty();
    }

    // ---------------- YAML 原始形状 ----------------

    record RawProfile(String prototype, List<RawGoal> goals) {}

    record RawGoal(@JsonProperty("when") String condition, String action, String target) {}
}
