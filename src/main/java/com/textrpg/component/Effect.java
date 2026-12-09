package com.textrpg.component;

import java.util.Map;

/**
 * 一条"声明式效果"：规则命中后想造成的影响，比 Change 更接近语义层。
 * <p>
 * 注意：本类只携带 op 与参数，不负责执行；由 engine.Resolver 翻译成具体的 Change。
 * 新增 op 时，必须同时在 Resolver 里实现对应分支，否则会在运行时抛出异常。
 */
public record Effect(String op, Map<String,Object> params) {

    /** 修改目标实体的某个属性（绝对值）。params 需要 target / key / value。 */
    public static final String MODIFY_ATTR = "MODIFY_ATTR";

    /** 在目标实体的某个属性上加增量。params 需要 target / key / value。 */
    public static final String ATTR_ADD = "ATTR_ADD";

    /**
     * 在世界上创建新实体。params 需要 prototype / name，可选 derivedFrom 与 attrs。
     * <p>
     * {@code derivedFrom} 是一个实体：先复制它的全部属性与位置，再用 attrs 覆盖。
     * attrs 是嵌套 map，叶子按 {@code =} 约定决定是表达式还是字面量。
     */
    public static final String ENT_CREATE = "ENT_CREATE";

    /**
     * 移动实体。params 需要 target / to。
     * <p>
     * {@code to} 是新的父空间（实体）；为 null 表示从任何地方拿出来。
     */
    public static final String MOVE = "MOVE";
}
