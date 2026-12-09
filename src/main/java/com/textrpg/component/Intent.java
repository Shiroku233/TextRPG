package com.textrpg.component;

/**
 * 一次交互请求：谁、用什么、做什么、对谁。
 * <p>
 * 由界面层（控制台 / Web）组装，交给引擎求值。引擎只读，不改它。
 * <p>
 * 字段约定：
 * <ul>
 *   <li>{@code actor} —— 发起者，通常是玩家。约定不为 null</li>
 *   <li>{@code item} —— 使用的物品，**可以为 null**，表示徒手/不使用物品。
 *       规则里读它的属性前必须先判空（{@code attr} / {@code hasAttr} / {@code hasCap}
 *       对 null 实体有兜底，不会 NPE）</li>
 *   <li>{@code action} —— 动作名。与规则里的 {@code action} 精确匹配才成为候选</li>
 *   <li>{@code target} —— 目标，**可以为 null**，表示不及物动作（如"看"）。
 *       规则若需要目标，必须自己判空（{@code hasAttr($target, ...)} 对 null 返回 false）</li>
 * </ul>
 */
public record Intent(Entity actor, Entity item, String action, Entity target) {
}
