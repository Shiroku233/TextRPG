package com.textrpg.expr;

import com.textrpg.capability.CapabilitySet;
import com.textrpg.component.Intent;
import com.textrpg.game.World;

import java.util.Random;

/**
 * 表达式求值时的环境：表达式"能看到什么"。
 * <p>
 * 没有它，表达式只能算常量：{@code $target} 没人提供，能力表查不到，随机数没有来源。
 * <p>
 * 它是原 {@code Rule.Ctx} 的升级版：Ctx 里本来就装着 world/intent/caps，
 * 这次只是把 capList 换成按实体区分的 CapabilitySet，并补上随机源。
 */
public final class EvalContext {

    private final World world;
    private final Intent intent;
    private final CapabilitySet capabilities;
    private final Random random;

    public EvalContext(World world, Intent intent, CapabilitySet capabilities, Random random) {
        this.world = world;
        this.intent = intent;
        this.capabilities = capabilities;
        this.random = random;
    }

    /**
     * 解析 {@code $xxx} 变量。
     * <p>
     * 只暴露四个：$actor / $item / $target / $world。
     * 变量表故意很小 —— 表达式能碰到的东西越多，规则越难分析。
     */
    public Object variable(String name) {
        return switch (name) {
            case "actor" -> intent.actor();
            case "item" -> intent.item();
            case "target" -> intent.target();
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
