package com.textrpg.engine;

import com.textrpg.component.Change;
import com.textrpg.component.Entity;
import com.textrpg.game.World;

import java.util.List;

public class Applicator {

    private final World world;
    public Applicator(World world){this.world=world;}

    public void apply(List<Change> changes)
    {
        for (Change change : changes) {
            switch (change) {
                case Change.SetAttr c -> world.setEntityAttr(c.target(), c.key(), c.value());
                case Change.AddAttr c -> applyAdd(c);
                case Change.CreateEntity c -> create(c);
                case Change.Move c -> world.move(c.target(), c.destination());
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
     * 创建实体：先继承来源实体的属性与位置，再用 attrs 覆盖。
     * <p>
     * 顺序不能反：如果先写 attrs 再继承，覆盖值会被继承值盖掉。
     * 位置继承让"折断木棍"得到的断木棍落在原木棍所在的地方，
     * 而不是凭空消失在一个没有位置的虚空里。
     */
    private void create(Change.CreateEntity c)
    {
        Entity entity = world.createEntity(c.name(), c.prototype());

        if (c.derivedFrom() != null) {
            for (var entry : c.derivedFrom().attrs().entrySet()) {
                entity.setAttr(entry.getKey(), entry.getValue());
            }
            world.locationOf(c.derivedFrom()).ifPresent(space -> world.move(entity, space));
        }

        for (var entry : c.attrs().entrySet()) {
            entity.setAttr(entry.getKey(), entry.getValue());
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
