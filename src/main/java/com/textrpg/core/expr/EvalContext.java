package com.textrpg.core.expr;

import com.textrpg.core.model.capability.CapabilitySet;
import com.textrpg.core.component.Entity;
import com.textrpg.core.component.Intent;
import com.textrpg.core.model.world.World;

import java.util.Random;
import java.util.function.Function;

/**
 * 表达式求值时的环境：表达式"能看到什么"。
 * <p>
 * 没有它，表达式只能算常量：{@code $target} 没人提供，能力表查不到，随机数没有来源。
 */
public final class EvalContext {

    private final World world;
    private final Intent intent;
    private final CapabilitySet capabilities;
    private final Random random;
    private final Entity self;
    private final Function<Entity, CapabilitySet> capabilityLookup;

    /** 规则求值用：没有 {@code $self}。 */
    public EvalContext(World world, Intent intent, CapabilitySet capabilities, Random random) {
        this(world, intent, capabilities, random, null, null);
    }

    /**
     * 能力推导用：多一个 {@code $self}，指向"正在被推导的这个实体"。
     * <p>
     * 注意推导期 {@code capabilities} 是空的——能力条件不能依赖其它能力，
     * 否则要处理"谁先算"的循环。要依赖就得多轮推导，目前不做。
     */
    public EvalContext(World world, Intent intent, CapabilitySet capabilities, Random random, Entity self) {
        this(world, intent, capabilities, random, self, null);
    }

    /**
     * @param capabilityLookup 给 {@code nearbyCap} 用：按实体现推能力。
     *                         为 null 时 {@code nearbyCap} 一律返回 false。
     */
    public EvalContext(World world, Intent intent, CapabilitySet capabilities, Random random,
                       Entity self, Function<Entity, CapabilitySet> capabilityLookup) {
        this.world = world;
        this.intent = intent;
        this.capabilities = capabilities;
        this.random = random;
        this.self = self;
        this.capabilityLookup = capabilityLookup;
    }

    /** 现推一个实体的能力；没有推导器时返回 null。 */
    public CapabilitySet capabilitiesOf(Entity entity) {
        return (capabilityLookup == null || entity == null) ? null : capabilityLookup.apply(entity);
    }

    /**
     * 解析 {@code $xxx} 变量。
     * <p>
     * 变量表故意很小 —— 表达式能碰到的东西越多，规则越难分析。
     */
    public Object variable(String name) {
        return switch (name) {
            case "actor" -> intent.actor();
            case "item" -> intent.item();
            case "target" -> intent.target();
            case "self" -> self;
            case "world" -> world;
            default -> throw new ExprException("未知变量: $" + name, 0);
        };
    }

    public World world() {
        return world;
    }

    public Intent intent() {
        return intent;
    }

    public CapabilitySet capabilities() {
        return capabilities;
    }

    public Random random() {
        return random;
    }
}
