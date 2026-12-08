package com.textrpg.component;

import com.textrpg.game.Entity;

/**
 * 一条原子变更指令：把某个实体的某个属性改成某个值。
 * <p>
 * 注意：本类只描述"要改什么"，不负责执行；执行在 engine.Applicator。
 * 新增 op 时，必须同时在 Applicator 里实现对应分支，否则会在运行时抛出异常。
 */
public record Change(String op, Entity target, String key, Object value) {

    /** 设置属性为给定值。值应当已经是最终值，而不是增量。 */
    public static final String SET_ATTR = "SET_ATTR";
}
