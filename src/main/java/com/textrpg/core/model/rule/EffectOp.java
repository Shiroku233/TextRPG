package com.textrpg.core.model.rule;

import java.util.Map;

/**
 * 一条"声明式效果"：规则命中后想造成的影响，比 Change 更接近语义层。
 * <p>
 * 注意：本类只携带 op 与参数，不负责执行；由 engine.Resolver 翻译成具体的 Change。
 * 新增 op 时，必须同时在 Resolver 里实现对应分支，否则会在运行时抛出异常。
 */
public record EffectOp(String op, Map<String,Object> params) {

    /** 修改目标实体的某个属性（绝对值）。params 需要 target / key / value。 */
    public static final String MODIFY_ATTR = "MODIFY_ATTR";

    /** 在目标实体的某个属性上加增量。params 需要 target / key / value。 */
    public static final String ATTR_ADD = "ATTR_ADD";

    /** 移除目标实体的某个属性（不存在也不报错）。params 需要 target / key。 */
    public static final String REMOVE_ATTR = "REMOVE_ATTR";

    /**
     * 在世界上创建新实体。params 需要 prototype / name，可选 derivedFrom、at、x/y、attrs。
     * <p>
     * 位置优先级：{@code at} &gt; {@code derivedFrom} 的位置 &gt; 不在任何地方。
     * {@code derivedFrom} 先复制它的全部属性，再用 attrs 覆盖。
     */
    public static final String ENT_CREATE = "ENT_CREATE";

    /**
     * 从世界上移除一个实体。params 需要 target。
     * <p>
     * 拒绝销毁"还装着东西"的实体：内容物一起消失或变成孤儿，都是难查的静默错误。
     */
    public static final String ENT_DESTROY = "ENT_DESTROY";

    /**
     * 移动实体。params 需要 target / to，可选 x / y（格坐标，必须成对）。
     * <p>
     * {@code to} 是新的父空间（实体）；为 null 表示从任何地方拿出来。
     * 目的地有网格时必须给 x/y。
     */
    public static final String MOVE = "MOVE";

    /**
     * 输出一行叙述。params 需要 text（字符串字面量）。
     * <p>
     * 它不改变世界，只解释"为什么"。规则自己最清楚这一条在做什么，
     * 所以由规则给出说明，而不是让引擎去猜。
     */
    public static final String NARRATE = "NARRATE";

    /**
     * 施加限时状态。params 需要 target / status / duration（秒）。
     * <p>
     * 状态落地为 {@code <status>} 与 {@code <status>_until} 两个属性。
     */
    public static final String STATUS_ADD = "STATUS_ADD";

    /** 移除状态。params 需要 target / status。 */
    public static final String STATUS_REMOVE = "STATUS_REMOVE";

    /**
     * 改名。params 需要 target / name。
     * <p>
     * 只改 {@code #} 之前的部分，id 后缀由 World 补上。
     * 用于"变残缺"这类语义：断掉的匕首还是那把匕首，只是不再是匕首了。
     */
    public static final String SET_NAME = "SET_NAME";
}
