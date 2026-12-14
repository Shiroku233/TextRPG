package com.textrpg.core.component;

import java.util.Map;

/**
 * 一条原子变更指令。
 * <p>
 * 为什么是 sealed 而不是四元组 {@code (op, target, key, value)}：
 * 不同操作要的参数形状根本不同 —— 改属性需要 target/key/value，
 * 创建实体需要 prototype/name/attrs，移动需要 target/目的地。
 * 硬塞进四元组只能靠占位符凑。
 * <p>
 * 注意：本接口只描述"要改什么"，不负责执行；执行在 engine.Applicator。
 * 新增一种变更时，必须同时在 Applicator 里实现对应分支（sealed 会让编译器提醒你）。
 */
public sealed interface Change {

    /** 把属性设为给定值。值是最终值，不是增量。 */
    record SetAttr(Entity target, String key, Object value) implements Change {}

    /**
     * 在属性当前值上加减一个增量。
     * <p>
     * 与 {@link SetAttr} 的关键区别：多条 SetAttr 互相覆盖，多条 AddAttr **可交换**。
     * 并列的效果（基础伤害、锋利加成）必须用增量才能共存。
     */
    record AddAttr(Entity target, String key, Object value) implements Change {}

    /**
     * 在世界上创建新实体。
     * <p>
     * 位置优先级：{@code at} 显式指定 &gt; {@code derivedFrom} 的位置 &gt; 不在任何地方。
     * 两边都没有位置信息时，新实体会漂浮在"没有位置"的状态里 —— 能查到，但看不见。
     * <p>
     * {@code derivedFrom} 非空时，先把原实体的全部属性复制过来，再用 {@code attrs} 覆盖。
     */
    record CreateEntity(String prototype, String name, Entity derivedFrom,
                        Entity at, Cell cell, Map<String, Object> attrs) implements Change {
        public CreateEntity {
            attrs = Map.copyOf(attrs);
        }
    }

    /**
     * 从世界上彻底移除一个实体。
     * <p>
     * 前提：它不能还装着东西。否则内容物会跟着一起消失，
     * 或者变成"父不存在"的孤儿 —— 两种都是难查的静默错误，所以直接拒绝。
     */
    record Destroy(Entity target) implements Change {}

    /**
     * 移除实体，但先把里面的东西弹到它所在的格子上。
     * <p>
     * 用于"树倒了，树下的人、树冠的果子掉到地上"这类场景。
     * 普通 {@link Destroy} 仍然拒绝销毁非空实体。
     */
    record DestroyAndEject(Entity target) implements Change {}

    /**
     * 改变实体的位置（父空间 + 可选格坐标）。
     * <p>
     * {@code destination} 为 null 表示"从任何地方拿出来"。
     * {@code cell} 只有在目的地有网格时才非空。
     * 拒绝环：不能把东西移进它自己的子孙里（由 World.move 检查）。
     */
    record Move(Entity target, Entity destination, Cell cell) implements Change {}

    /**
     * 改名。只带 {@code #} 之前的基础名，后缀 {@code #id} 由 World 补上。
     * <p>
     * 为什么不让调用方直接给全名：那样每处调用都要自己拼 id，
     * 漏拼一次就会破坏"名字唯一"这条约定。
     */
    record SetName(Entity target, String baseName) implements Change {}

    /**
     * 一行叙述：不改变世界，只解释。
     * <p>
     * 为什么让规则产生它：只有规则知道"这一条是锋利加成"，
     * 引擎看到的效果只是"加了个数"。
     */
    record Narrate(String text) implements Change {}

    /**
     * 施加一个限时状态。
     * <p>
     * 落地为两个属性：{@code <status> = true} 与 {@code <status>_until = 到期时刻}。
     * 用属性而不是独立结构，是因为规则里 {@code hasAttr($t, 'burning')} 立刻可用，
     * 不需要新增读取函数。
     *
     * @param seconds 持续时间；到期由 World.advance 发现
     */
    record StatusAdd(Entity target, String status, long seconds) implements Change {}

    /** 移除状态（连同到期时间一起）。手动熄灭与自动到期走同一条路。 */
    record StatusRemove(Entity target, String status) implements Change {}

    /**
     * 删掉一个属性。
     * <p>
     * 与 {@code SetAttr(key, false)} 不同：{@code hasAttr} 看的是"有没有这个键"，
     * 设成 false 仍然算"有"。要真正回到"没有这个标记"的状态（比如复活后
     * 去掉 {@code dead}），必须删键。
     */
    record RemoveAttr(Entity target, String key) implements Change {}
}
