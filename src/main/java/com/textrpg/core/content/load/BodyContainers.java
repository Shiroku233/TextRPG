package com.textrpg.core.content.load;

import com.textrpg.core.component.Entity;
import com.textrpg.core.content.catalog.PrototypeCatalog;
import com.textrpg.core.model.world.Containers;
import com.textrpg.core.model.world.World;

/**
 * 本体容器（手/嘴）的创建与补建。
 * <p>
 * 生物原型用 {@code body_container} 指向一个本体容器原型（见 prototypes.yaml），
 * 创建生物时同时在它身上挂一个不可掉落、不可搜刮的容器实体。
 * 旧存档没有这些实体，读档时用同一入口补建。
 */
public final class BodyContainers {

    private BodyContainers() {}

    /**
     * 确保 owner 拥有自己的本体容器；没有声明则返回 null。
     * <p>
     * 需要的原型不存在时抛 {@link IllegalArgumentException}，由调用方决定
     * 转换成内容错误还是存档错误。
     */
    public static Entity ensure(World world, Entity owner, PrototypeCatalog prototypes) {
        if (world == null || owner == null || prototypes == null) return null;

        for (Entity child : world.contents(owner)) {
            if (Containers.isIntrinsic(child) && Containers.isContainer(child)) {
                return child;
            }
        }

        Object raw = effective(owner, prototypes, "body_container");
        if (raw == null) return null;
        String prototypeKey = String.valueOf(raw);
        if (prototypeKey.isBlank()) return null;
        if (!prototypes.has(prototypeKey)) {
            throw new IllegalArgumentException(
                    "本体容器原型不存在: " + prototypeKey + "（" + owner.name() + "）");
        }

        String label = String.valueOf(prototypes.defaults(prototypeKey)
                .getOrDefault("body_label", "身体"));
        Entity container = world.createEntity(baseNameOf(owner) + "的" + label, prototypeKey);
        for (var entry : prototypes.defaults(prototypeKey).entrySet()) {
            container.setAttr(entry.getKey(), entry.getValue());
        }
        container.setAttr("intrinsic", true);

        Object capacity = effective(owner, prototypes, "body_capacity");
        if (capacity instanceof Number n) {
            container.setAttr("capacity", n.doubleValue());
        }

        world.move(container, owner);
        return container;
    }

    private static Object effective(Entity owner, PrototypeCatalog prototypes, String key) {
        if (owner.hasAttr(key)) return owner.attr(key);
        return prototypes.defaults(owner.prototype()).get(key);
    }

    private static String baseNameOf(Entity entity) {
        String name = entity.name();
        int hash = name.lastIndexOf('#');
        return hash > 0 ? name.substring(0, hash) : name;
    }
}
