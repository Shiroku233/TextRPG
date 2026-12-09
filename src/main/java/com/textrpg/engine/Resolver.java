package com.textrpg.engine;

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
                    attrsOf(params.get("attrs")));

            case Effect.MOVE -> new Change.Move(
                    (Entity) params.get("target"),
                    (Entity) params.get("to"));

            default -> throw new IllegalArgumentException("unknown effect: " + effect.op());
        };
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
