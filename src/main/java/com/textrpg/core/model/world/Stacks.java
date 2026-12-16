package com.textrpg.core.model.world;

import com.textrpg.core.component.Cell;
import com.textrpg.core.component.Entity;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;

/**
 * 堆叠管理器。
 * <p>
 * 采用方案 A：堆叠体（原型 {@code stack}）内部装着真实的同质物品实体；
 * 堆叠体自身无质量，只保存引用 {@code ref} 与真实数量 {@code count}。
 * 只有数量 >= 2 时才存在堆叠体；单个物品永远是普通物品。
 * <p>
 * 这里是所有堆叠结构变化的唯一入口：
 * <ul>
 *   <li>{@link #mergeEntity}：把某物品/堆叠体在所在位置与同质组整理到一起；</li>
 *   <li>{@link #extractOne}：单件动作从堆叠体取出一件；</li>
 *   <li>{@link #splitOff}：按数量拆出一组；</li>
 *   <li>{@link #groupLooseItems}：初始化/旧存档把散落同质物品整理成堆叠体；</li>
 *   <li>{@link #validate}：读档/测试时校验不变量。</li>
 * </ul>
 * 这里不经过规则管线，因为堆叠整理是物品归属变化后的结构完整性操作。
 */
public final class Stacks {

    private Stacks() {}

    public static final String PROTOTYPE = "stack";
    public static final String REF = "ref";
    public static final String COUNT = "count";

    public static boolean isStack(Entity entity) {
        return entity != null
                && (PROTOTYPE.equals(entity.prototype()) || Boolean.TRUE.equals(entity.attr("stack")));
    }

    /** 是否是堆叠体内部的真实物品。 */
    public static boolean isStackChild(World world, Entity entity) {
        if (world == null || entity == null) return false;
        return world.parentOf(entity).map(Stacks::isStack).orElse(false);
    }

    /** 可被搬运、放入、拾取的物品类实体：普通物品或堆叠体。 */
    public static boolean isItemLike(Entity entity) {
        if (entity == null) return false;
        if (isStack(entity)) return true;
        if (entity.hasAttr("mass")) return true;
        // 测试夹具/旧内容可能没有给物品填 mass；原型类别仍然表明它是物品。
        return entity.prototype() != null && entity.prototype().startsWith("item/");
    }

    public static String ref(Entity stack) {
        if (stack == null || !isStack(stack)) return null;
        Object raw = stack.attr(REF);
        return raw == null ? null : String.valueOf(raw);
    }

    public static int count(Entity stack) {
        if (stack == null || !isStack(stack)) return 0;
        return stack.attr(COUNT, 0.0).intValue();
    }

    /** 去掉 {@code #id} 的基础名。 */
    public static String baseName(Entity entity) {
        if (entity == null) return "";
        String name = entity.name();
        int hash = name.lastIndexOf('#');
        return hash > 0 ? name.substring(0, hash) : name;
    }

    /** 对玩家/界面显示：堆叠体显示为“物品 ×N”。 */
    public static String displayName(Entity entity) {
        if (entity == null) return "";
        if (isStack(entity)) {
            return baseName(entity) + " ×" + count(entity);
        }
        return entity.name();
    }

    // ---------------- 物品资格与同质判断 ----------------

    /** 可进入堆叠的普通物品实体：有质量、标记可堆叠、最大堆叠数 >= 2、非容器/装备/本体容器。 */
    public static boolean isStackableLeaf(Entity entity) {
        if (entity == null || isStack(entity)) return false;
        if (!Boolean.TRUE.equals(entity.attr("stackable"))) return false;
        if (Containers.isContainer(entity) || Containers.isEquipped(entity)
                || Containers.isIntrinsic(entity)) return false;
        if (!entity.hasAttr("mass")) return false;
        return maxStack(entity) >= 2;
    }

    public static int maxStack(Entity entity) {
        if (entity == null) return 1;
        return Math.max(1, entity.attr("max_stack", 1.0).intValue());
    }

    /** 取一组实体的代表物品：堆叠体取 id 最小的内部物品，普通物品取自己。 */
    private static Entity representative(World world, Entity entity) {
        if (entity == null) return null;
        if (!isStack(entity)) return entity;
        List<Entity> children = new ArrayList<>(world.contents(entity));
        children.sort(Comparator.comparingInt(Entity::id));
        return children.isEmpty() ? null : children.get(0);
    }

    private static boolean sameIdentity(Entity a, Entity b) {
        if (a == null || b == null) return false;
        if (!isStackableLeaf(a) || !isStackableLeaf(b)) return false;
        return a.prototype().equals(b.prototype())
                && baseName(a).equals(baseName(b))
                && a.attrs().equals(b.attrs());
    }

    private static boolean groupMatches(World world, Entity group, Entity reference) {
        if (group == null || reference == null) return false;
        if (!isStack(group)) {
            return isStackableLeaf(group) && sameIdentity(group, reference);
        }
        List<Entity> children = new ArrayList<>(world.contents(group));
        if (children.isEmpty()) return false;
        for (Entity child : children) {
            if (!sameIdentity(child, reference)) return false;
        }
        return true;
    }

    // ---------------- 位置与包装 ----------------

    private record Location(Entity parent, Cell cell) {}

    private static Location locationOf(World world, Entity entity) {
        Entity parent = world.parentOf(entity).orElse(null);
        if (parent == null) return null;
        Cell cell = world.directCellOf(entity).orElse(null);
        if (world.hasGrid(parent) && cell == null) return null;
        if (!world.hasGrid(parent) && cell != null) return null;
        return new Location(parent, cell);
    }

    private static boolean atLocation(World world, Entity entity, Location location) {
        if (world == null || entity == null || location == null) return false;
        Entity parent = world.parentOf(entity).orElse(null);
        if (parent == null || parent.id() != location.parent().id()) return false;
        Cell cell = world.directCellOf(entity).orElse(null);
        return Objects.equals(cell, location.cell());
    }

    private static Entity createWrapper(World world, Location location, Entity reference, int count) {
        Entity wrapper = world.createEntity(baseName(reference), PROTOTYPE);
        wrapper.setAttr("stack", true);
        wrapper.setAttr("container", true);
        wrapper.setAttr(REF, reference.prototype());
        wrapper.setAttr(COUNT, (double) count);
        world.move(wrapper, location.parent(), location.cell());
        return wrapper;
    }

    // ---------------- 合并 ----------------

    /**
     * 把 entity 所在位置中与它同质的组整理到一起。
     * <p>
     * 用于：转移动作落地后、单件动作执行后、新堆叠物品经 ENT_CREATE 创建后。
     * 如果只有它自己一个组，不做任何事。
     */
    public static void mergeEntity(World world, Entity entity) {
        if (world == null || entity == null) return;
        if (world.findById(entity.id()).isEmpty()) return;

        // 堆叠体内部真实物品不作为外层位置上的组处理。
        Entity currentParent = world.parentOf(entity).orElse(null);
        if (currentParent == null || isStack(currentParent)) return;

        Location location = locationOf(world, entity);
        if (location == null) return;

        Entity reference = representative(world, entity);
        if (reference == null || !isStackableLeaf(reference)) return;

        List<Entity> groups = new ArrayList<>();
        for (Entity child : world.contents(location.parent())) {
            if (!atLocation(world, child, location)) continue;
            if (isStack(child)) {
                if (groupMatches(world, child, reference)) groups.add(child);
            } else if (isStackableLeaf(child) && sameIdentity(child, reference)) {
                groups.add(child);
            }
        }

        if (groups.isEmpty()) return;
        int total = 0;
        for (Entity group : groups) {
            total += isStack(group) ? world.contents(group).size() : 1;
        }
        if (groups.size() == 1 && total <= maxStack(reference)) {
            return; // 已经是一个合法组，不重建
        }

        // 把所有匹配组的真实物品摊到同一位置。
        List<Entity> leaves = new ArrayList<>();
        for (Entity group : groups) {
            if (isStack(group)) {
                List<Entity> children = new ArrayList<>(world.contents(group));
                children.sort(Comparator.comparingInt(Entity::id));
                for (Entity child : children) {
                    world.move(child, location.parent(), location.cell());
                    leaves.add(child);
                }
                world.destroyEntity(group);
            } else {
                leaves.add(group);
            }
        }
        leaves.sort(Comparator.comparingInt(Entity::id));

        int limit = maxStack(reference);
        for (int i = 0; i < leaves.size(); i += limit) {
            List<Entity> chunk = leaves.subList(i, Math.min(leaves.size(), i + limit));
            if (chunk.size() < 2) continue;
            Entity wrapper = createWrapper(world, location, reference, chunk.size());
            for (Entity leaf : chunk) {
                world.move(leaf, wrapper, null);
            }
        }
    }

    /**
     * 初始世界/旧存档：把尚未形成堆叠体的散落同质物品整理成堆叠体。
     * 已有堆叠体不会被拆散或互相合并，因此显式 split 出来的堆叠关系可以保留。
     */
    public static void groupLooseItems(World world) {
        if (world == null) return;
        List<Entity> leaves = new ArrayList<>();
        for (Entity entity : world.getAllEntity()) {
            if (isStackableLeaf(entity) && !isStackChild(world, entity)) {
                leaves.add(entity);
            }
        }
        leaves.sort(Comparator.comparingInt(Entity::id));
        for (Entity leaf : leaves) {
            if (world.findById(leaf.id()).isEmpty()) continue;
            if (isStackChild(world, leaf)) continue;
            mergeEntity(world, leaf);
        }
    }

    // ---------------- 取单件 / 拆分 ----------------

    /** 从堆叠体取出 1 件真实物品，剩余部分保持合法（必要时还原）。 */
    public static Entity extractOne(World world, Entity stack) {
        if (!isStack(stack) || count(stack) < 2) {
            throw new IllegalArgumentException("只能从数量至少为 2 的堆叠体取单件");
        }
        Location location = locationOf(world, stack);
        if (location == null) {
            throw new IllegalArgumentException("堆叠体不在合法位置上，无法取出物品: " + stack.name());
        }

        List<Entity> children = new ArrayList<>(world.contents(stack));
        children.sort(Comparator.comparingInt(Entity::id));
        if (children.isEmpty()) {
            throw new IllegalArgumentException("空堆叠体: " + stack.name());
        }

        Entity extracted = children.get(0);
        world.move(extracted, location.parent(), location.cell());

        List<Entity> remaining = new ArrayList<>(world.contents(stack));
        remaining.sort(Comparator.comparingInt(Entity::id));
        if (remaining.size() == 1) {
            world.move(remaining.get(0), location.parent(), location.cell());
            world.destroyEntity(stack);
        } else if (remaining.size() >= 2) {
            stack.setAttr(COUNT, (double) remaining.size());
        } else {
            world.destroyEntity(stack);
        }
        return extracted;
    }

    /**
     * 从堆叠体拆出 amount 件，作为同位置的独立组返回。
     * 1 件返回普通物品；多件返回新堆叠体。原堆剩余 1 件时还原为普通物品。
     */
    public static Entity splitOff(World world, Entity stack, int amount) {
        if (!isStack(stack)) {
            throw new IllegalArgumentException("只能拆分堆叠体: " + (stack == null ? "null" : stack.name()));
        }
        int current = count(stack);
        if (amount <= 0 || amount >= current) {
            throw new IllegalArgumentException("拆分数量必须大于 0 且小于当前数量");
        }
        Location location = locationOf(world, stack);
        if (location == null) {
            throw new IllegalArgumentException("堆叠体不在合法位置上，无法拆分: " + stack.name());
        }

        List<Entity> children = new ArrayList<>(world.contents(stack));
        children.sort(Comparator.comparingInt(Entity::id));
        if (children.size() != current) {
            throw new IllegalArgumentException("堆叠体数量与内部物品不一致: " + stack.name());
        }

        Entity reference = children.get(0);
        List<Entity> selected = new ArrayList<>(children.subList(0, amount));
        for (Entity child : selected) {
            world.move(child, location.parent(), location.cell());
        }

        List<Entity> remaining = new ArrayList<>(world.contents(stack));
        remaining.sort(Comparator.comparingInt(Entity::id));
        if (remaining.size() == 1) {
            world.move(remaining.get(0), location.parent(), location.cell());
            world.destroyEntity(stack);
        } else if (remaining.size() >= 2) {
            stack.setAttr(COUNT, (double) remaining.size());
        } else {
            world.destroyEntity(stack);
        }

        if (amount == 1) {
            return selected.get(0);
        }
        Entity wrapper = createWrapper(world, location, reference, amount);
        for (Entity child : selected) {
            world.move(child, wrapper, null);
        }
        return wrapper;
    }

    // ---------------- 校验 ----------------

    public static boolean hasAnyStack(World world) {
        if (world == null) return false;
        for (Entity entity : world.getAllEntity()) {
            if (isStack(entity)) return true;
        }
        return false;
    }

    /** 校验所有堆叠体不变量；失败时抛 IllegalArgumentException。 */
    public static void validate(World world) {
        if (world == null) return;
        for (Entity stack : world.getAllEntity()) {
            if (!isStack(stack)) continue;
            List<Entity> children = new ArrayList<>(world.contents(stack));
            if (children.size() < 2) {
                throw new IllegalArgumentException("堆叠体内部少于 2 件: " + stack.name());
            }
            Object stored = stack.attr(COUNT);
            if (!(stored instanceof Number n) || n.intValue() != children.size()) {
                throw new IllegalArgumentException("堆叠体 count 与内部物品数量不一致: " + stack.name());
            }
            String ref = ref(stack);
            if (ref == null) {
                throw new IllegalArgumentException("堆叠体缺少 ref: " + stack.name());
            }
            Entity first = representative(world, stack);
            if (first == null || !isStackableLeaf(first)) {
                throw new IllegalArgumentException("堆叠体内部物品不可堆叠: " + stack.name());
            }
            for (Entity child : children) {
                if (isStack(child)) {
                    throw new IllegalArgumentException("堆叠体不能嵌套: " + stack.name());
                }
                if (!sameIdentity(child, first)) {
                    throw new IllegalArgumentException("堆叠体内部物品不同质: " + stack.name());
                }
                if (!ref.equals(child.prototype())) {
                    throw new IllegalArgumentException("堆叠体 ref 与内部物品原型不一致: " + stack.name());
                }
            }
        }
    }

    // ---------------- 杂项 ----------------

    /** 容器里当前可见的堆叠体/物品的基础件数总和（用于查询/显示，不展开内部）。 */
    public static int groupCount(Entity entity) {
        return isStack(entity) ? count(entity) : (isItemLike(entity) ? 1 : 0);
    }
}
