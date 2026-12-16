package com.textrpg.core.model.action;

import com.textrpg.core.component.Entity;
import com.textrpg.core.component.Intent;

import java.util.LinkedHashMap;
import java.util.Map;

/**
 * 一个动作的语义签名。
 * <p>
 * 动作表只声明“这个动作收哪些语义槽、槽里是什么类型、是否必填、数量怎么用”，
 * 不声明每个动作专属的命令句式。玩家输入和 AI 的 {@code do} 模板共用同一个
 * 通用意图语法，解析器只查这份签名。
 * <p>
 * 规则参数映射：{@link Slot#param()} 决定解析后的值放进 {@code Intent} 的哪个参数。
 * 现有规则继续使用 {@code $item} / {@code $target}；新的动作可以声明新的具名参数。
 */
public record ActionDef(String key, String label, int cost, boolean internal,
                        Slot theme, Map<String, Slot> roles,
                        QuantityMode quantity, UnitMode unit) {

    /** 语义值类型。类型只做粗粒度校验，具体条件仍由 rules 判断。 */
    public enum ValueType {
        ENTITY, ITEM, CONTAINER, CREATURE, DIRECTION, TEXT
    }

    /** 数量槽的处理方式。 */
    public enum QuantityMode { NONE, OPTIONAL, REQUIRED }

    /** 单件动作：从主题所指的物品组里取 1 件再执行规则。 */
    public enum UnitMode { NONE, THEME }

    /**
     * @param type     槽的语义类型
     * @param required 是否必填
     * @param param    映射到 Intent 的参数名；null 时主题默认 target、角色默认角色名
     */
    public record Slot(ValueType type, boolean required, String param) {
        public Slot {
            if (type == null) {
                throw new IllegalArgumentException("动作槽缺少 type");
            }
        }

        public String paramOrDefault(String fallback) {
            return (param == null || param.isBlank()) ? fallback : param;
        }
    }

    public ActionDef {
        if (key == null || key.isBlank()) {
            throw new IllegalArgumentException("动作缺少 key");
        }
        if (label == null || label.isBlank()) {
            label = key;
        }
        if (cost < 0) {
            cost = 0;
        }
        if (roles == null) {
            roles = Map.of();
        } else {
            roles = Map.copyOf(roles);
        }
        if (quantity == null) {
            quantity = QuantityMode.NONE;
        }
        if (unit == null) {
            unit = UnitMode.NONE;
        }
    }

    public Slot role(String role) {
        return roles.get(role);
    }

    public boolean hasRole(String role) {
        return roles.containsKey(role);
    }

    /** 主题映射到的 Intent 参数名；没有主题时返回 null。 */
    public String themeParam() {
        return (theme == null) ? null : theme.paramOrDefault("target");
    }

    public String paramOf(String role) {
        Slot slot = roles.get(role);
        return (slot == null) ? null : slot.paramOrDefault(role);
    }

    /**
     * 由解析后的语义槽值构造 Intent。
     *
     * @param slots 键：{@code "theme"} 与角色名（from/to/with）
     */
    public Intent createIntent(Entity actor, Map<String, Object> slots, Integer amount) {
        Entity item = null;
        Entity target = null;
        Map<String, Object> args = new LinkedHashMap<>();

        Map<String, Object> values = (slots == null) ? Map.of() : slots;
        if (theme != null && values.containsKey("theme")) {
            String param = themeParam();
            Object value = values.get("theme");
            if ("item".equals(param)) {
                item = (Entity) value;
            } else if ("target".equals(param)) {
                target = (Entity) value;
            } else {
                args.put(param, value);
            }
        }
        for (Map.Entry<String, Slot> entry : roles.entrySet()) {
            if (!values.containsKey(entry.getKey())) continue;
            Object value = values.get(entry.getKey());
            String param = entry.getValue().paramOrDefault(entry.getKey());
            if ("item".equals(param)) {
                item = (Entity) value;
            } else if ("target".equals(param)) {
                target = (Entity) value;
            } else {
                args.put(param, value);
            }
        }
        if (amount != null) {
            args.put("amount", amount);
        }
        return new Intent(actor, item, key, target, args);
    }

    /** 通用语法下的命令用法，供帮助/错误提示使用。 */
    public String usage() {
        StringBuilder sb = new StringBuilder(key);
        if (theme != null) {
            String token = placeholder(theme.type());
            sb.append(' ').append(theme.required() ? "<" + token + ">" : "[" + token + "]");
        }
        for (String role : new String[]{"from", "to", "with"}) {
            Slot slot = roles.get(role);
            if (slot == null) continue;
            String token = role + " <" + placeholder(slot.type()) + ">";
            sb.append(' ').append(slot.required() ? token : "[" + token + "]");
        }
        if (quantity == QuantityMode.OPTIONAL) {
            sb.append(" [quantity]");
        } else if (quantity == QuantityMode.REQUIRED) {
            sb.append(" <quantity>");
        }
        return sb.toString();
    }

    private static String placeholder(ValueType type) {
        return switch (type) {
            case ENTITY -> "entity";
            case ITEM -> "item";
            case CONTAINER -> "container";
            case CREATURE -> "creature";
            case DIRECTION -> "direction";
            case TEXT -> "text";
        };
    }
}
