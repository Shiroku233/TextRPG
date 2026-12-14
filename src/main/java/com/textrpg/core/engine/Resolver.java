package com.textrpg.core.engine;

import com.textrpg.core.component.Cell;
import com.textrpg.core.component.Change;
import com.textrpg.core.model.rule.EffectOp;
import com.textrpg.core.component.Entity;
import com.textrpg.core.model.rule.Rule;

import java.util.LinkedHashMap;
import java.util.Map;

public class Resolver {

    public Change resolve(Rule rule, EffectOp effect) {
        Map<String, Object> params = effect.params();
        return switch (effect.op()) {
            case EffectOp.MODIFY_ATTR -> new Change.SetAttr(
                    (Entity) params.get("target"),
                    (String) params.get("key"),
                    params.get("value"));

            case EffectOp.ATTR_ADD -> new Change.AddAttr(
                    (Entity) params.get("target"),
                    (String) params.get("key"),
                    params.get("value"));

            case EffectOp.REMOVE_ATTR -> new Change.RemoveAttr(
                    (Entity) params.get("target"),
                    (String) params.get("key"));

            case EffectOp.ENT_CREATE -> new Change.CreateEntity(
                    (String) params.get("prototype"),
                    (String) params.get("name"),
                    (Entity) params.get("derivedFrom"),
                    (Entity) params.get("at"),
                    cellOf(params),
                    attrsOf(params.get("attrs")));

            case EffectOp.ENT_DESTROY -> Boolean.TRUE.equals(params.get("eject"))
                    ? new Change.DestroyAndEject((Entity) params.get("target"))
                    : new Change.Destroy((Entity) params.get("target"));

            case EffectOp.MOVE -> new Change.Move(
                    (Entity) params.get("target"),
                    (Entity) params.get("to"),
                    cellOf(params));

            case EffectOp.NARRATE -> new Change.Narrate((String) params.get("text"));

            case EffectOp.STATUS_ADD -> new Change.StatusAdd(
                    (Entity) params.get("target"),
                    (String) params.get("status"),
                    secondsOf(params.get("duration")));

            case EffectOp.STATUS_REMOVE -> new Change.StatusRemove(
                    (Entity) params.get("target"),
                    (String) params.get("status"));

            case EffectOp.SET_NAME -> new Change.SetName(
                    (Entity) params.get("target"),
                    (String) params.get("name"));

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
