package com.textrpg.engine;

import com.textrpg.component.Cell;
import com.textrpg.component.Change;
import com.textrpg.component.Entity;
import com.textrpg.content.PrototypeCatalog;
import com.textrpg.game.World;

import java.util.List;

public class Applicator {

    private final World world;
    private final PrototypeCatalog prototypes;

    public Applicator(World world){ this(world, PrototypeCatalog.empty()); }

    public Applicator(World world, PrototypeCatalog prototypes){
        this.world=world;
        this.prototypes=prototypes;
    }

    public void apply(List<Change> changes)
    {
        for (Change change : changes) {
            switch (change) {
                case Change.SetAttr c -> world.setEntityAttr(c.target(), c.key(), c.value());
                case Change.AddAttr c -> applyAdd(c);
                case Change.CreateEntity c -> create(c);
                case Change.Move c -> world.move(c.target(), c.destination(), c.cell());
                case Change.SetName c -> world.rename(c.target(), c.baseName());
                case Change.Destroy c -> world.destroyEntity(c.target());
                case Change.Narrate c -> {
                    // 叙述不改世界，渲染层负责输出
                }
                case Change.StatusAdd c -> {
                    world.setEntityAttr(c.target(), c.status(), true);
                    world.setEntityAttr(c.target(),
                            c.status() + World.STATUS_UNTIL_SUFFIX,
                            (double) (world.now() + c.seconds()));
                }
                case Change.StatusRemove c -> {
                    world.removeEntityAttr(c.target(), c.status());
                    world.removeEntityAttr(c.target(), c.status() + World.STATUS_UNTIL_SUFFIX);
                }
            }
        }
    }

    /**
     * 增量写入：先取当前值，加上增量，再写回。
     * <p>
     * 两个约定：
     * <ul>
     *   <li>属性不存在时按 0 处理 —— 所以增量会隐式创建属性；</li>
     *   <li>当前值或增量不是数值时直接报错，不静默当成 0。</li>
     * </ul>
     */
    private void applyAdd(Change.AddAttr c)
    {
        String key = c.key();
        Object current = c.target().attr(key);
        double base = (current == null) ? 0.0 : requireNumber(current, key, "当前值");
        double delta = requireNumber(c.value(), key, "增量");
        world.setEntityAttr(c.target(), key, base + delta);
    }

    /**
     * 创建实体，属性按三层叠加，后写的覆盖先写的：
     * <ol>
     *   <li>原型默认值 —— "这类东西本来长什么样"</li>
     *   <li>{@code derivedFrom} —— "它更像哪个已有的东西"</li>
     *   <li>{@code attrs} —— "这一次的差异"</li>
     * </ol>
     * <p>
     * 位置优先级：显式 {@code at} &gt; {@code derivedFrom} 的位置 &gt; 不在任何地方。
     */
    private void create(Change.CreateEntity c)
    {
        Entity entity = world.createEntity(c.name(), c.prototype());

        for (var entry : prototypes.defaults(c.prototype()).entrySet()) {
            entity.setAttr(entry.getKey(), entry.getValue());
        }

        if (c.derivedFrom() != null) {
            for (var entry : c.derivedFrom().attrs().entrySet()) {
                entity.setAttr(entry.getKey(), entry.getValue());
            }
        }

        for (var entry : c.attrs().entrySet()) {
            entity.setAttr(entry.getKey(), entry.getValue());
        }

        Entity space;
        Cell cell;
        if (c.at() != null) {
            space = c.at();
            cell = c.cell();
        } else if (c.derivedFrom() != null) {
            space = world.locationOf(c.derivedFrom()).orElse(null);
            cell = world.cellOf(c.derivedFrom()).orElse(null);
        } else {
            space = null;
            cell = null;
        }

        if (space != null) {
            world.move(entity, space, cell);
        }
    }

    private static double requireNumber(Object value, String key, String what)
    {
        if (value instanceof Number n) return n.doubleValue();
        throw new IllegalArgumentException(
                "ATTR_ADD 需要数值，但属性 " + key + " 的" + what + "是 "
                        + (value == null ? "null" : value.getClass().getSimpleName()));
    }
}
