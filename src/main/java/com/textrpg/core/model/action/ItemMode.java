package com.textrpg.core.model.action;

/** 动作对物品的需求程度。 */
public enum ItemMode {

    /** 不需要物品。 */
    NONE,

    /** 可选：给不给都行。例：attack 既能徒手也能持械。 */
    OPTIONAL,

    /** 必须给物品。例：throw 必须说明扔的是什么。 */
    REQUIRED
}
