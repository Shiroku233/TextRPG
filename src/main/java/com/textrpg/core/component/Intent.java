package com.textrpg.core.component;

import java.util.Map;

/**
 * 一次交互请求：谁、用什么、做什么、对谁，外加一组**字面参数**。
 * <p>
 * 由界面层（控制台 / Web）或 AI 导演组装，交给引擎求值。引擎只读，不改它。
 * <p>
 * 字段约定：
 * <ul>
 *   <li>{@code actor} —— 发起者，通常是玩家或 NPC。约定不为 null</li>
 *   <li>{@code item} —— 使用的物品，**可以为 null**，表示徒手/不使用物品</li>
 *   <li>{@code action} —— 动作名。与规则里的 {@code action} 精确匹配才成为候选</li>
 *   <li>{@code target} —— 目标，**可以为 null**，表示不及物动作</li>
 *   <li>{@code args} —— 不是实体的参数：方向、坐标、新名字、数量……
 *       规则里用 {@code arg('dx')} 读</li>
 * </ul>
 * <p>
 * 为什么需要 {@code args}：{@code Intent} 原本只有四个字段，所有"不是实体"的参数
 * （往哪走、改什么名）只能靠界面层特判并绕过规则管线。移动是第一个真正需要它的动作。
 */
public record Intent(Entity actor, Entity item, String action, Entity target,
                     Map<String, Object> args) {

    public Intent {
        args = (args == null) ? Map.of() : Map.copyOf(args);
    }

    /** 没有额外参数的常见情况。 */
    public Intent(Entity actor, Entity item, String action, Entity target) {
        this(actor, item, action, target, Map.of());
    }

    /** 读一个参数；没有则返回 null。 */
    public Object arg(String name) {
        return args.get(name);
    }

    /**
     * 按参数名读取：{@code item}/{@code target} 是兼容字段，其余从 args 取。
     * 动作签名负责把主题和 from/to/with 角色映射到这些参数名。
     */
    public Object param(String name) {
        return switch (name) {
            case "item" -> item;
            case "target" -> target;
            default -> args.get(name);
        };
    }

    /** 替换一个具名参数，返回新 Intent；其余参数保持不变。 */
    public Intent withParam(String name, Object value) {
        if ("item".equals(name)) {
            return new Intent(actor, (Entity) value, action, target, args);
        }
        if ("target".equals(name)) {
            return new Intent(actor, item, action, (Entity) value, args);
        }
        Map<String, Object> next = new java.util.LinkedHashMap<>(args);
        if (value == null) {
            next.remove(name);
        } else {
            next.put(name, value);
        }
        return new Intent(actor, item, action, target, next);
    }
}
