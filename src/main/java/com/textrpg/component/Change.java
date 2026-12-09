package com.textrpg.component;

import java.util.Map;

/**
 * 一条原子变更指令。
 * <p>
 * 为什么是 sealed 而不是四元组 {@code (op, target, key, value)}：
 * 不同操作要的参数形状根本不同 —— 改属性需要 target/key/value，
 * 创建实体需要 prototype/name/attrs。硬塞进四元组只能靠占位符凑，
 * 每加一个操作就多一次形状扭曲。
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
     * 没有 {@code at} 参数：位置模型还不存在（不完备项 I-6），新实体暂时不属于任何地方。
     * 也没有返回引用：当前场景下新实体的属性在创建时一次给全，不需要后续再改它。
     */
    record CreateEntity(String prototype, String name, Map<String, Object> attrs) implements Change {
        public CreateEntity {
            attrs = Map.copyOf(attrs);
        }
    }
}
