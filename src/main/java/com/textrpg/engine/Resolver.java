package com.textrpg.engine;

import com.textrpg.component.Cell;
import com.textrpg.component.Change;
import com.textrpg.component.Effect;
import com.textrpg.component.Entity;
import com.textrpg.rule.Rule;

import java.util.LinkedHashMap;
import java.util.Map;

public class Resolver {

    public Change resolve(Rule rule, Effect effect) {
        Map<String, Object> params = effect.params();
        return switch (effect.op()) {
            case Effect.MODIFY_ATTR -> new Change.SetAttr(
                    (Entity) params.get("target"),
                    (String) params.get("key"),
                    params.get("value"));

            case Effect.ATTR_ADD -> new Change.AddAttr(
                    (Entity) params.get("target"),
                    (String) params.get("key"),
                    params.get("value"));

            case Effect.ENT_CREATE -> new Change.CreateEntity(
                    (String) params.get("prototype"),
                    (String) params.get("name"),
                    (Entity) params.get("derivedFrom"),
                    (Entity) params.get("at"),
                    cellOf(params),
                    attrsOf(params.get("attrs")));

            case Effect.ENT_DESTROY -> new Change.Destroy((Entity) params.get("target"));

            case Effect.MOVE -> new Change.Move(
                    (Entity) params.get("target"),
                    (Entity) params.get("to"),
                    cellOf(params));

            case Effect.NARRATE -> new Change.Narrate((String) params.get("text"));

            case Effect.STATUS_ADD -> new Change.StatusAdd(
                    (Entity) params.get("target"),
                    (String) params.get("status"),
                    secondsOf(params.get("duration")));

            case Effect.STATUS_REMOVE -> new Change.StatusRemove(
                    (Entity) params.get("target"),
                    (String) params.get("status"));

            default -> throw new IllegalArgumentException("unknown effect: " + effect.op());
        };
    }

    /**
     * 格坐标：x 与 y 必须成对出现。
     * <p>
     * 只给一个多半是规则写错了，直接报出来比默认成 0 好 —— 后者会让东西
     * 悄悄堆到左上角，很难查。
     */
    private static Cell cellOf(Map<String, Object> params) {
        Object x = params.get("x");
        Object y = params.get("y");
        if (x == null && y == null) return null;
        if (x == null || y == null) {
            throw new IllegalArgumentException("MOVE 的 x 与 y 必须同时给出");
        }
        return new Cell(toInt(x, "x"), toInt(y, "y"));
    }

    private static int toInt(Object value, String name) {
        if (value instanceof Number n) return n.intValue();
        throw new IllegalArgumentException(
                "MOVE 的 " + name + " 必须是数值，实际是 "
                        + (value == null ? "null" : value.getClass().getSimpleName()));
    }

    /** 持续时间，单位秒。 */
    private static long secondsOf(Object value) {
        if (value instanceof Number n) return n.longValue();
        throw new IllegalArgumentException(
                "STATUS_ADD 的 duration 必须是数值（秒），实际是 "
                        + (value == null ? "null" : value.getClass().getSimpleName()));
    }

    /** attrs 可选；缺省为空表。非 map 的值是规则写法错误，直接报出来。 */
    private static Map<String, Object> attrsOf(Object raw) {
        if (raw == null) return Map.of();
        if (raw instanceof Map<?, ?> map) {
            Map<String, Object> out = new LinkedHashMap<>();
            for (Map.Entry<?, ?> entry : map.entrySet()) {
                out.put(String.valueOf(entry.getKey()), entry.getValue());
            }
            return out;
        }
        throw new IllegalArgumentException(
                "ENT_CREATE 的 attrs 必须是映射，实际是 " + raw.getClass().getSimpleName());
    }
}
