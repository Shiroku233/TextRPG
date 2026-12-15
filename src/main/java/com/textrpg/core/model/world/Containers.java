package com.textrpg.core.model.world;

import com.textrpg.core.component.Entity;

import java.util.ArrayList;
import java.util.List;

/**
 * 容器、本体容器与装备的通用语义。
 * <p>
 * 这些判断被规则表达式、Session 和 Viewport 共用，避免"手上"或"能拿"
 * 在不同地方各有一套口径。这里只读世界，不修改任何实体。
 * <p>
 * 模型约定：
 * <ul>
 *   <li>{@code container}：可以装东西的实体；</li>
 *   <li>{@code intrinsic}：生物的本体容器（手/嘴），属于身体，不可掉落、不可搜刮；</li>
 *   <li>{@code equipped}：正被装备的物品，例如背上的背包；</li>
 *   <li>{@code capacity_mode}：容量口径，{@code mass}（默认）或 {@code count}。</li>
 * </ul>
 */
public final class Containers {

    private Containers() {}

    public static boolean truthy(Object value) {
        return Boolean.TRUE.equals(value);
    }

    public static boolean isIntrinsic(Entity entity) {
        return entity != null && truthy(entity.attr("intrinsic"));
    }

    public static boolean isEquipped(Entity entity) {
        return entity != null && truthy(entity.attr("equipped"));
    }

    /** 活着的携带者：有 hp 且没有倒下。 */
    public static boolean isLiving(Entity entity) {
        return entity != null && entity.hasAttr("hp") && !truthy(entity.attr("dead"));
    }

    public static boolean isContainer(Entity entity) {
        return entity != null && truthy(entity.attr("container"));
    }

    public static boolean isLootable(Entity entity) {
        return entity != null && truthy(entity.attr("lootable")) && isContainer(entity);
    }

    /** 生物的本体容器（手或嘴）；没有就返回空表。 */
    public static List<Entity> bodyContainersOf(World world, Entity owner) {
        List<Entity> out = new ArrayList<>();
        if (world == null || owner == null) return out;
        for (Entity child : world.contents(owner)) {
            if (isContainer(child) && isIntrinsic(child)) out.add(child);
        }
        return out;
    }

    /**
     * 手部容器。没有手部容器时退回携带者本身，兼容旧的世界夹具与旧存档迁移期。
     * 这个兜底只让"直接挂在生物身上、非容器、非装备"的物品仍被视为手持。
     */
    public static Entity handOf(World world, Entity owner) {
        if (world == null || owner == null) return null;
        for (Entity child : bodyContainersOf(world, owner)) {
            if ("hand".equals(String.valueOf(child.attr("body_type", "")))) {
                return child;
            }
        }
        return owner;
    }

    /** 已装备的背包（本轮装备的唯一容器用途）；没有就返回 null。 */
    public static Entity equippedContainerOf(World world, Entity owner) {
        if (world == null || owner == null) return null;
        for (Entity child : world.contents(owner)) {
            if (isContainer(child) && isEquipped(child) && !isIntrinsic(child)) {
                return child;
            }
        }
        return null;
    }

    public static int equippedCount(World world, Entity owner, String slot) {
        if (world == null || owner == null) return 0;
        String wanted = (slot == null) ? "" : slot;
        int count = 0;
        for (Entity child : world.contents(owner)) {
            if (!isEquipped(child)) continue;
            if (wanted.equals(String.valueOf(child.attr("equip_slot", "")))) count++;
        }
        return count;
    }

    /**
     * 物品是否在手上（手部容器的直接内容物）。
     * 没有本体容器时容忍旧模型：生物的直接子实体、且不是容器/装备/本体容器。
     */
    public static boolean inHand(World world, Entity owner, Entity item) {
        if (world == null || owner == null || item == null) return false;
        if (isIntrinsic(item) || isEquipped(item)) return false;
        Entity parent = world.parentOf(item).orElse(null);
        if (parent == null) return false;

        Entity hand = handOf(world, owner);
        if (hand != null && hand.id() != owner.id()) {
            if (parent.id() == hand.id()) return true;
        }
        // 兼容旧夹具/迁移期：物品直接挂在生物身上，且不是容器/装备。
        return parent.id() == owner.id() && !isContainer(item);
    }

    /** 够得着：相邻/同格，或装在携带者身上（沿父链）。 */
    public static boolean reach(World world, Entity from, Entity other) {
        if (world == null || from == null || other == null) return false;
        if (from.id() == other.id()) return true;

        double distance = world.distance(from, other);
        if (distance >= 0 && distance <= 1) return true;

        Entity current = world.parentOf(other).orElse(null);
        while (current != null) {
            if (current.id() == from.id()) return true;
            current = world.parentOf(current).orElse(null);
        }
        return false;
    }

    /**
     * 玩家/行动者能否访问目标：够得着，并且从目标向上的路径上没有
     * 别的活着生物（装备者的手、嘴、背包都算被它占有）。
     */
    public static boolean canAccess(World world, Entity actor, Entity target) {
        if (world == null || actor == null || target == null) return false;
        if (target.id() == actor.id()) return true;
        if (!reach(world, actor, target)) return false;

        Entity cursor = target;
        while (cursor != null) {
            if (cursor.id() == actor.id()) return true;
            if (isLiving(cursor)) return false;
            cursor = world.parentOf(cursor).orElse(null);
        }
        return true;
    }

    /** 容器所有后代（不含容器自己）的质量之和。 */
    public static double contentsMass(World world, Entity container) {
        if (world == null || container == null) return 0.0;
        double total = 0.0;
        for (Entity child : world.contents(container)) {
            total += grossMass(world, child);
        }
        return total;
    }

    /** 实体自身加全部后代的质量。 */
    public static double grossMass(World world, Entity entity) {
        if (world == null || entity == null) return 0.0;
        double total = Math.max(0.0, entity.attr("mass", 0.0));
        for (Entity child : world.contents(entity)) {
            total += grossMass(world, child);
        }
        return total;
    }

    /** 直接内容物的件数（件数口径的容器用）。 */
    public static int contentsCount(World world, Entity container) {
        if (world == null || container == null) return 0;
        return world.contents(container).size();
    }

    public static String capacityMode(Entity container) {
        Object raw = container == null ? null : container.attr("capacity_mode");
        return raw == null ? "mass" : String.valueOf(raw);
    }

    /**
     * 能否把 item 放进 container：容量足够，并且不会形成"自己装自己"的环。
     * 没有 capacity 属性的容器视为不限容量。
     */
    public static boolean canFit(World world, Entity container, Entity item) {
        if (world == null || container == null || item == null) return false;
        if (!isContainer(container)) return false;
        if (wouldCycle(world, container, item)) return false;
        if (!container.hasAttr("capacity")) return true;

        double capacity = container.attr("capacity", 0.0);
        if ("count".equalsIgnoreCase(capacityMode(container))) {
            return contentsCount(world, container) + 1 <= capacity + 1e-9;
        }
        return contentsMass(world, container) + grossMass(world, item) <= capacity + 1e-9;
    }

    /** 把 item 放进 container 是否会形成环。 */
    public static boolean wouldCycle(World world, Entity container, Entity item) {
        Entity cursor = container;
        while (cursor != null) {
            if (cursor.id() == item.id()) return true;
            cursor = world.parentOf(cursor).orElse(null);
        }
        return false;
    }
}
