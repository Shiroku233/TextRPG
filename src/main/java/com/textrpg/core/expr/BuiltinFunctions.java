package com.textrpg.core.expr;

import com.textrpg.core.model.capability.Capability;
import com.textrpg.core.model.capability.CapabilitySet;
import com.textrpg.core.component.Cell;
import com.textrpg.core.component.Entity;
import com.textrpg.core.model.world.Containers;
import com.textrpg.core.model.world.Stacks;
import com.textrpg.core.model.world.World;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Deque;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;

/**
 * 表达式能调用的全部函数 —— 这就是规则语言的能力边界。
 * <p>
 * 想知道"YAML 里能写什么"，看这一个文件。加一个函数就是扩大一次边界。
 * <p>
 * 这份白名单故意很短，而且没有副作用：
 * 没有循环、没有赋值、不能改世界。弱的语言才能被静态校验、才能保证终止。
 *
 * <h2>参数与返回</h2>
 * <ul>
 *   <li>{@code attr(e, key)} / {@code attr(e, key, def)} —— 读属性；实体为 null 时返回 def</li>
 *   <li>{@code hasAttr(e, key)} —— 属性是否存在</li>
 *   <li>{@code hasCap(e, key)} —— 能力是否存在</li>
 *   <li>{@code capParam(e, key, param)} —— 取能力参数</li>
 *   <li>{@code min(a, b)} / {@code max(a, b)} / {@code clamp(v, lo, hi)}</li>
 *   <li>{@code location(e)} —— 实体所在的空间；不在任何地方时为 null</li>
 *   <li>{@code arg('name')} —— Intent 里的字面参数；没有则为 null</li>
 *   <li>{@code gridWidth(space)} / {@code gridHeight(space)} —— 网格边长；不是网格时 -1</li>
 *   <li>{@code rollInt(lo, hi)} —— [lo, hi] 闭区间随机整数</li>
 *   <li>{@code reach(e, other)} —— e 够得着 other：相邻，或 other 装在 e 身上（含箱子套箱子）</li>
 *   <li>{@code heatNear(e, radius)} —— 半径内（含身上）正在燃烧的东西里最大的火势</li>
 *   <li>{@code cellX(e)} / {@code cellY(e)} —— 格坐标；没有坐标时为 -1</li>
 *   <li>{@code distance(a, b)} —— 切比雪夫距离；不可比时为 -1</li>
 *   <li>{@code samePlace(a, b)} —— 是否处在同一个空间</li>
 *   <li>{@code contains(a, b)} —— b 是否直接被 a 装着</li>
 *   <li>{@code containerOf(e)} —— e 已装备的背包容器；没有则 null</li>
 *   <li>{@code handOf(e)} —— e 的手部容器；旧模型下退回 e 自己</li>
 *   <li>{@code inHand(actor, item)} —— item 是否正拿在 actor 手上</li>
 *   <li>{@code canAccess(actor, target)} —— actor 能否访问 target（不越过别的活物）</li>
 *   <li>{@code canFit(container, item)} —— item 能否放进 container（容量与防环）</li>
 *   <li>{@code contentsMass(e)} —— e 里面所有后代的总质量（递归）</li>
 *   <li>{@code contentsCount(e)} —— e 的直接内容物件数</li>
 *   <li>{@code equippedCount(e, slot)} —— e 在某个装备位上装备了几件</li>
 *   <li>{@code canWalk(space, x, y)} —— 这一格能不能站人（边界 + 地形）</li>
 *   <li>{@code terrainAt(space, x, y)} —— 这一格的地形实体；普通地面为 null</li>
 *   <li>{@code slotOf(terrain, name)} —— 地形的槽（按需创建）</li>
 *   <li>{@code standingOn(e)} —— 脚下的地形；空地上为 null</li>
 *   <li>{@code prototypeOf(e)} —— 原型键</li>
 *   <li>{@code byName(name)} —— 按名字找第一个实体</li>
 *   <li>{@code nearbyHas(e, key, radius)} —— 身上或附近有没有带某标记的东西</li>
 *   <li>{@code nearbyCap(e, cap, radius)} —— 身上或附近有没有具备某能力的实体</li>
 *   <li>{@code id(e)} —— 实体编号（用于锁定目标）；不是实体时为 0</li>
 *   <li>{@code inSlot(e, name)} —— 实体是否在某个名字的槽里（躲藏判据）</li>
 *   <li>{@code onGround(e)} —— 是否在地面/地形槽里（不是被手、背包、箱子装着）</li>
 *   <li>{@code stepX(e, target)} / {@code stepY(e, target)} —— 朝目标走一步的下一格坐标（绕开阻挡）；无路可走时原地</li>
 *   <li>{@code distanceToCell(e, x, y)} —— 实体到某格的切比雪夫距离；没有坐标时 -1</li>
 *   <li>{@code nearbyTerrain(e, prototype, radius)} —— 附近有没有某种地形（脚下也算）</li>
 *   <li>{@code countSlot(e, slot)} —— 某个槽里有几件（手按件数限量）</li>
 *   <li>{@code countProto(prototype)} —— 世界里有几个该原型的实体</li>
 *   <li>{@code countMarked(prototype, key)} —— 世界里有几个实体带某标记；prototype 写 {@code *} 表示任意</li>
 *   <li>{@code slotMass(e, slot)} —— 某个槽里东西的总质量（背包按重量限量）</li>
 *   <li>{@code roll()} —— [0,1) 随机数</li>
 * </ul>
 */
public final class BuiltinFunctions {

    public Object call(String name, List<Object> args, EvalContext ctx) {
        return switch (name) {
            case "attr" -> attr(args);
            case "hasAttr" -> hasAttr(args);
            case "hasCap" -> hasCap(args, ctx);
            case "capParam" -> capParam(args, ctx);
            case "min" -> {
                arity(name, args, 2, 2);
                yield Math.min(Values.num(args.get(0), name), Values.num(args.get(1), name));
            }
            case "max" -> {
                arity(name, args, 2, 2);
                yield Math.max(Values.num(args.get(0), name), Values.num(args.get(1), name));
            }
            case "clamp" -> clamp(args);
            case "location" -> {
                arity(name, args, 1, 1);
                Entity entity = Values.entity(args.get(0), name);
                yield (entity == null) ? null : ctx.world().locationOf(entity).orElse(null);
            }
            case "arg" -> {
                arity(name, args, 1, 1);
                yield ctx.intent().arg(Values.str(args.get(0), name));
            }
            case "gridWidth" -> gridSize(name, args, ctx, true);
            case "gridHeight" -> gridSize(name, args, ctx, false);
            case "cellX" -> cellCoordinate(name, args, ctx, true);
            case "cellY" -> cellCoordinate(name, args, ctx, false);
            case "distance" -> {
                arity(name, args, 2, 2);
                yield ctx.world().distance(
                        Values.entity(args.get(0), name),
                        Values.entity(args.get(1), name));
            }
            case "samePlace" -> samePlace(name, args, ctx);
            case "contains" -> contains(name, args, ctx);
            case "nearbyHas" -> nearbyHas(name, args, ctx);
            case "nearbyCap" -> nearbyCap(name, args, ctx);
            case "id" -> id(name, args);
            case "inSlot" -> inSlot(name, args, ctx);
            case "onGround" -> onGround(name, args, ctx);
            case "stepX" -> stepToward(name, args, ctx, true);
            case "stepY" -> stepToward(name, args, ctx, false);
            case "distanceToCell" -> distanceToCell(name, args, ctx);
            case "nearbyTerrain" -> nearbyTerrain(name, args, ctx);
            case "reach" -> reach(name, args, ctx);
            case "heatNear" -> heatNear(name, args, ctx);
            case "containerOf" -> containerOf(name, args, ctx);
            case "handOf" -> handOf(name, args, ctx);
            case "inHand" -> inHand(name, args, ctx);
            case "canAccess" -> canAccess(name, args, ctx);
            case "canFit" -> canFit(name, args, ctx);
            case "contentsMass" -> contentsMass(name, args, ctx);
            case "contentsCount" -> contentsCount(name, args, ctx);
            case "equippedCount" -> equippedCount(name, args, ctx);
            case "canWalk" -> canWalk(name, args, ctx);
            case "terrainAt" -> terrainAt(name, args, ctx);
            case "slotOf" -> slotOf(name, args, ctx);
            case "standingOn" -> standingOn(name, args, ctx);
            case "prototypeOf" -> prototypeOf(name, args, ctx);
            case "byName" -> byName(name, args, ctx);
            case "countSlot" -> countSlot(name, args, ctx);
            case "countProto" -> countProto(name, args, ctx);
            case "countMarked" -> countMarked(name, args, ctx);
            case "slotMass" -> slotMass(name, args, ctx);
            case "isItemLike" -> {
                arity(name, args, 1, 1);
                yield Stacks.isItemLike(Values.entity(args.get(0), name));
            }
            case "isStack" -> {
                arity(name, args, 1, 1);
                yield Stacks.isStack(Values.entity(args.get(0), name));
            }
            case "stackCount" -> {
                arity(name, args, 1, 1);
                yield (double) Stacks.groupCount(Values.entity(args.get(0), name));
            }
            case "stackRef" -> {
                arity(name, args, 1, 1);
                String ref = Stacks.ref(Values.entity(args.get(0), name));
                yield ref == null ? "" : ref;
            }
            case "visible" -> queryVisible(name, args, ctx);
            case "space" -> querySpace(name, args, ctx);
            case "contents" -> queryContents(name, args, ctx);
            case "carried" -> queryCarried(name, args, ctx);
            case "byId" -> queryById(name, args, ctx);
            case "roll" -> {
                arity(name, args, 0, 0);
                yield ctx.random().nextDouble();
            }
            case "rollInt" -> {
                arity(name, args, 2, 2);
                int lo = (int) Values.num(args.get(0), name);
                int hi = (int) Values.num(args.get(1), name);
                if (hi < lo) {
                    throw new ExprException("rollInt 的上界 " + hi + " 小于下界 " + lo, 0);
                }
                yield (double) (lo + ctx.random().nextInt(hi - lo + 1));
            }
            default -> throw new ExprException("未知函数: " + name + "（可用函数见 BuiltinFunctions）", 0);
        };
    }

    private static Object attr(List<Object> args) {
        arity("attr", args, 2, 3);
        Entity entity = Values.entity(args.get(0), "attr");
        String key = Values.str(args.get(1), "attr");
        Object def = (args.size() == 3) ? args.get(2) : null;
        if (entity == null) return def;
        return entity.hasAttr(key) ? entity.attr(key) : def;
    }

    private static Object hasAttr(List<Object> args) {
        arity("hasAttr", args, 2, 2);
        Entity entity = Values.entity(args.get(0), "hasAttr");
        String key = Values.str(args.get(1), "hasAttr");
        return entity != null && entity.hasAttr(key);
    }

    private static Object hasCap(List<Object> args, EvalContext ctx) {
        arity("hasCap", args, 2, 2);
        Entity entity = Values.entity(args.get(0), "hasCap");
        String key = Values.str(args.get(1), "hasCap");
        if (ctx.capabilities().has(entity, key)) return true;
        // 查询的候选实体（$it）不在本次 Intent 的 actor/item/target 里，
        // 需要按需推导一次能力。
        CapabilitySet derived = ctx.capabilitiesOf(entity);
        return derived != null && derived.has(entity, key);
    }

    // ---------------- 声明式 AI 查询作用域 ----------------

    private static boolean queryHidden(World world, Entity entity) {
        if (entity == null) return true;
        if (Containers.isIntrinsic(entity)) return true;
        if (Stacks.isStackChild(world, entity)) return true;
        if (Boolean.TRUE.equals(entity.attr("terrain"))) return true;
        if (Boolean.TRUE.equals(entity.attr("slot"))) return true;
        return false;
    }

    private static boolean queryConcealed(World world, Entity entity) {
        Entity parent = world.parentOf(entity).orElse(null);
        return parent != null
                && Boolean.TRUE.equals(parent.attr("slot"))
                && "树洞".equals(parent.attr("slot_name"));
    }

    /** visible()：行为者同空间、视距内、可见且不在树洞/容器里的实体。 */
    private static Object queryVisible(String name, List<Object> args, EvalContext ctx) {
        arity(name, args, 0, 0);
        Entity actor = ctx.intent().actor();
        if (actor == null) return List.of();
        Entity space = ctx.world().locationOf(actor).orElse(null);
        if (space == null || !ctx.world().hasGrid(space)) return List.of();

        double sight = actor.attr("sight_range", 3.0);
        List<Entity> out = new ArrayList<>();
        for (Entity other : ctx.world().descendants(space)) {
            if (other.id() == actor.id()) continue;
            if (queryHidden(ctx.world(), other)) continue;
            if (!ctx.world().isOnGround(other)) continue;
            if (queryConcealed(ctx.world(), other)) continue;
            double d = ctx.world().distance(actor, other);
            if (d >= 0 && d <= sight) out.add(other);
        }
        return out;
    }

    /** space()：行为者所在空间内的原始实体集合，由调用者的 where 过滤。 */
    private static Object querySpace(String name, List<Object> args, EvalContext ctx) {
        arity(name, args, 0, 0);
        Entity actor = ctx.intent().actor();
        if (actor == null) return List.of();
        Entity space = ctx.world().locationOf(actor).orElse(null);
        if (space == null) return List.of();

        List<Entity> out = new ArrayList<>();
        for (Entity other : ctx.world().descendants(space)) {
            if (other.id() == actor.id()) continue;
            if (queryHidden(ctx.world(), other)) continue;
            out.add(other);
        }
        return out;
    }

    /** contents(e)：容器的直接内容物；堆叠体不暴露内部真实物品。 */
    private static Object queryContents(String name, List<Object> args, EvalContext ctx) {
        arity(name, args, 1, 1);
        Entity container = Values.entity(args.get(0), name);
        if (container == null || Stacks.isStack(container)) return List.of();
        List<Entity> out = new ArrayList<>();
        for (Entity child : ctx.world().contents(container)) {
            if (Containers.isIntrinsic(child)) continue;
            if (Stacks.isStackChild(ctx.world(), child)) continue;
            out.add(child);
        }
        return out;
    }

    /** carried(e)：手部容器与已装备背包的直接内容物。 */
    private static Object queryCarried(String name, List<Object> args, EvalContext ctx) {
        arity(name, args, 1, 1);
        Entity actor = Values.entity(args.get(0), name);
        if (actor == null) return List.of();

        Set<Entity> out = new java.util.LinkedHashSet<>();
        Entity hand = Containers.handOf(ctx.world(), actor);
        if (hand != null) {
            if (hand.id() != actor.id()) {
                for (Entity child : ctx.world().contents(hand)) {
                    if (!Containers.isIntrinsic(child)) out.add(child);
                }
            } else {
                for (Entity child : ctx.world().contents(actor)) {
                    if (Stacks.isItemLike(child)) out.add(child);
                }
            }
        }
        Entity bag = Containers.equippedContainerOf(ctx.world(), actor);
        if (bag != null) {
            for (Entity child : ctx.world().contents(bag)) {
                if (!Containers.isIntrinsic(child)) out.add(child);
            }
        }
        return new ArrayList<>(out);
    }

    /** byId(id)：按 id 取一个可见实体；找不到返回 null。 */
    private static Object queryById(String name, List<Object> args, EvalContext ctx) {
        arity(name, args, 1, 1);
        int id = (int) Values.num(args.get(0), name);
        Entity entity = ctx.world().findById(id).orElse(null);
        if (entity == null) return null;
        if (queryHidden(ctx.world(), entity)) return null;
        return entity;
    }

    private static Object capParam(List<Object> args, EvalContext ctx) {
        arity("capParam", args, 3, 3);
        Entity entity = Values.entity(args.get(0), "capParam");
        String capKey = Values.str(args.get(1), "capParam");
        String param = Values.str(args.get(2), "capParam");

        Optional<Capability> cap = ctx.capabilities().get(entity, capKey);
        if (cap.isEmpty()) {
            throw new ExprException("实体没有能力 " + capKey + " 可供读取参数 " + param, 0);
        }
        if (!cap.get().params().containsKey(param)) {
            throw new ExprException("能力 " + capKey + " 没有参数 " + param, 0);
        }
        return cap.get().params().get(param);
    }

    private static Object clamp(List<Object> args) {
        arity("clamp", args, 3, 3);
        double v = Values.num(args.get(0), "clamp");
        double lo = Values.num(args.get(1), "clamp");
        double hi = Values.num(args.get(2), "clamp");
        return Math.max(lo, Math.min(hi, v));
    }

    /** 格坐标；没有坐标时返回 -1。 */
    private static Object cellCoordinate(String name, List<Object> args, EvalContext ctx, boolean xAxis) {
        arity(name, args, 1, 1);
        Entity entity = Values.entity(args.get(0), name);
        if (entity == null) return -1;

        Cell cell = ctx.world().cellOf(entity).orElse(null);
        if (cell == null) return -1;
        return xAxis ? cell.x() : cell.y();
    }

    /** 空间的网格边长；不是网格空间时返回 -1。 */
    private static Object gridSize(String name, List<Object> args, EvalContext ctx, boolean width) {
        arity(name, args, 1, 1);
        Entity space = Values.entity(args.get(0), name);
        if (space == null || !ctx.world().hasGrid(space)) return -1;
        return width ? ctx.world().gridWidth(space) : ctx.world().gridHeight(space);
    }

    private static Object samePlace(String name, List<Object> args, EvalContext ctx) {
        arity(name, args, 2, 2);
        Entity a = Values.entity(args.get(0), name);
        Entity b = Values.entity(args.get(1), name);
        if (a == null || b == null) return Boolean.FALSE;

        Optional<Entity> spaceA = ctx.world().locationOf(a);
        Optional<Entity> spaceB = ctx.world().locationOf(b);
        return spaceA.isPresent() && spaceB.isPresent()
                && spaceA.get().id() == spaceB.get().id();
    }

    /** {@code contains(container, inner)}：inner 是不是直接被 container 装着。 */
    private static Object contains(String name, List<Object> args, EvalContext ctx) {
        arity(name, args, 2, 2);
        Entity container = Values.entity(args.get(0), name);
        Entity inner = Values.entity(args.get(1), name);
        if (container == null || inner == null) return Boolean.FALSE;

        return ctx.world().parentOf(inner)
                .map(parent -> parent.id() == container.id())
                .orElse(Boolean.FALSE);
    }

    /**
     * {@code containerOf(e)}：e 随身带着的容器（背包）。
     * <p>
     * 约定：容器是"直接带在身上的、带 container 标记"的实体。
     * 没有就返回 null —— 规则里要先用 {@code != null} 挡住。
     */
    private static Object containerOf(String name, List<Object> args, EvalContext ctx) {
        arity(name, args, 1, 1);
        Entity entity = Values.entity(args.get(0), name);
        return Containers.equippedContainerOf(ctx.world(), entity);
    }

    private static Object handOf(String name, List<Object> args, EvalContext ctx) {
        arity(name, args, 1, 1);
        Entity entity = Values.entity(args.get(0), name);
        return (entity == null) ? null : Containers.handOf(ctx.world(), entity);
    }

    private static Object inHand(String name, List<Object> args, EvalContext ctx) {
        arity(name, args, 2, 2);
        Entity actor = Values.entity(args.get(0), name);
        Entity item = Values.entity(args.get(1), name);
        return Containers.inHand(ctx.world(), actor, item);
    }

    private static Object canAccess(String name, List<Object> args, EvalContext ctx) {
        arity(name, args, 2, 2);
        Entity actor = Values.entity(args.get(0), name);
        Entity target = Values.entity(args.get(1), name);
        return Containers.canAccess(ctx.world(), actor, target);
    }

    private static Object canFit(String name, List<Object> args, EvalContext ctx) {
        arity(name, args, 2, 2);
        Entity container = Values.entity(args.get(0), name);
        Entity item = Values.entity(args.get(1), name);
        return Containers.canFit(ctx.world(), container, item);
    }

    private static Object contentsCount(String name, List<Object> args, EvalContext ctx) {
        arity(name, args, 1, 1);
        Entity container = Values.entity(args.get(0), name);
        return (double) Containers.contentsCount(ctx.world(), container);
    }

    private static Object equippedCount(String name, List<Object> args, EvalContext ctx) {
        arity(name, args, 2, 2);
        Entity owner = Values.entity(args.get(0), name);
        String slot = Values.str(args.get(1), name);
        return (double) Containers.equippedCount(ctx.world(), owner, slot);
    }

    /** {@code canWalk(space, x, y)}：这一格能不能站人（边界 + 地形）。 */
    private static Object canWalk(String name, List<Object> args, EvalContext ctx) {
        arity(name, args, 3, 3);
        Entity space = Values.entity(args.get(0), name);
        int x = (int) Values.num(args.get(1), name);
        int y = (int) Values.num(args.get(2), name);
        return ctx.world().canWalk(space, new Cell(x, y));
    }

    /** {@code terrainAt(space, x, y)}：这一格的地形实体；普通地面为 null。 */
    private static Object terrainAt(String name, List<Object> args, EvalContext ctx) {
        arity(name, args, 3, 3);
        Entity space = Values.entity(args.get(0), name);
        int x = (int) Values.num(args.get(1), name);
        int y = (int) Values.num(args.get(2), name);
        return ctx.world().terrainAt(space, new Cell(x, y)).orElse(null);
    }

    /**
     * {@code slotOf(terrain, name)}：地形上的槽。
     * <p>
     * 槽是**按需创建**的：第一次往里放东西时才有实体。
     */
    private static Object slotOf(String name, List<Object> args, EvalContext ctx) {
        arity(name, args, 2, 2);
        Entity terrain = Values.entity(args.get(0), name);
        String slotName = Values.str(args.get(1), name);
        if (terrain == null) return null;
        return ctx.world().slotOf(terrain, slotName);
    }

    /** {@code standingOn(e)}：脚下的地形；站在空地上为 null。 */
    private static Object standingOn(String name, List<Object> args, EvalContext ctx) {
        arity(name, args, 1, 1);
        Entity entity = Values.entity(args.get(0), name);
        if (entity == null) return null;
        return ctx.world().standingOn(entity).orElse(null);
    }

    /** {@code prototypeOf(e)}：原型键。 */
    private static Object prototypeOf(String name, List<Object> args, EvalContext ctx) {
        arity(name, args, 1, 1);
        Entity entity = Values.entity(args.get(0), name);
        return entity == null ? "" : entity.prototype();
    }

    /** {@code byName(name)}：按名字找第一个实体。用于门配对这类"指向别处"。 */
    private static Object byName(String name, List<Object> args, EvalContext ctx) {
        arity(name, args, 1, 1);
        String target = Values.str(args.get(0), name);
        return ctx.world().findByName(target).stream().findFirst().orElse(null);
    }

    /** {@code contentsMass(e)}：e 里面东西的总质量。 */
    private static Object contentsMass(String name, List<Object> args, EvalContext ctx) {
        arity(name, args, 1, 1);
        Entity entity = Values.entity(args.get(0), name);
        return Containers.contentsMass(ctx.world(), entity);
    }

    /**
     * {@code nearbyHas(e, key, radius)}：身边有没有"带某个标记"的东西。
     * <p>
     * 检查两处：身上带着的，以及同一空间半径内的。用于"附近有火""手边有火种"
     * 这类环境条件 —— 表达式没有列表，所以做成一个专用的存在性判断。
     */
    private static Object nearbyHas(String name, List<Object> args, EvalContext ctx) {
        arity(name, args, 3, 3);
        Entity center = Values.entity(args.get(0), name);
        String key = Values.str(args.get(1), name);
        double radius = Values.num(args.get(2), name);
        if (center == null) return Boolean.FALSE;

        for (Entity carried : ctx.world().descendants(center)) {
            if (truthy(carried.attr(key))) return Boolean.TRUE;
        }

        Entity space = ctx.world().locationOf(center).orElse(null);
        if (space == null || !ctx.world().hasGrid(space)) return Boolean.FALSE;

        for (Entity other : ctx.world().contents(space)) {
            if (other.id() == center.id()) continue;
            double distance = ctx.world().distance(center, other);
            if (distance < 0 || distance > radius) continue;
            if (truthy(other.attr(key))) return Boolean.TRUE;
        }
        return Boolean.FALSE;
    }

    /**
     * {@code nearbyTerrain(e, prototype, radius)}：附近有没有某种地形（脚下也算）。
     * <p>
     * 用于"旁边有水才能接水/钓鱼"这类环境条件。地形查询走 World 的格索引，
     * 所以半径扫描是 (2r+1)² 次查表，不是整空间遍历。
     */
    private static Object nearbyTerrain(String name, List<Object> args, EvalContext ctx) {
        arity(name, args, 3, 3);
        Entity center = Values.entity(args.get(0), name);
        String prototype = Values.str(args.get(1), name);
        int radius = (int) Values.num(args.get(2), name);
        if (center == null || radius < 0) return Boolean.FALSE;

        Entity space = ctx.world().locationOf(center).orElse(null);
        Cell cell = ctx.world().cellOf(center).orElse(null);
        if (space == null || cell == null) return Boolean.FALSE;

        for (int dx = -radius; dx <= radius; dx++) {
            for (int dy = -radius; dy <= radius; dy++) {
                Entity terrain = ctx.world()
                        .terrainAt(space, new Cell(cell.x() + dx, cell.y() + dy))
                        .orElse(null);
                if (terrain != null && prototype.equals(terrain.prototype())) {
                    return Boolean.TRUE;
                }
            }
        }
        return Boolean.FALSE;
    }

    /**
     * {@code reach(e, other)}：e 够得着 other。
     * <p>
     * 两种情况算够得着：
     * <ul>
     *   <li>距离 0 或 1（同一格或相邻格）；</li>
     *   <li>other 装在 e 身上（手、背包、手里的箱子——沿父链任一层）。</li>
     * </ul>
     * 为什么不用 {@code distance}：拿在手上的箱子没有坐标，里面的苹果
     * {@code distance} 是 -1，会变成"拿不到自己抱着的东西"。
     */
    private static Object reach(String name, List<Object> args, EvalContext ctx) {
        arity(name, args, 2, 2);
        Entity e = Values.entity(args.get(0), name);
        Entity other = Values.entity(args.get(1), name);
        return Containers.reach(ctx.world(), e, other);
    }

    /**
     * {@code heatNear(e, radius)}：附近最大的火势。
     * <p>
     * "火势" = 正在燃烧（有 {@code burning}）的实体的 {@code fire_power} 属性。
     * 没点着的火把不算，因为没点着的火把没有 {@code burning}。
     * 火把 1、柴火 3 —— 烤东西需要 2 以上，这样"有火"和"火够大"才分得开。
     */
    private static Object heatNear(String name, List<Object> args, EvalContext ctx) {
        arity(name, args, 2, 2);
        Entity center = Values.entity(args.get(0), name);
        int radius = (int) Values.num(args.get(1), name);
        if (center == null || radius < 0) return 0.0;

        double max = 0.0;

        // 身上带着的（点着的火把；背包里的也算）
        for (Entity carried : ctx.world().descendants(center)) {
            max = Math.max(max, heatOf(carried));
        }

        // 同一空间、半径内的（地上的柴火、篝火）
        Entity space = ctx.world().locationOf(center).orElse(null);
        if (space != null && ctx.world().hasGrid(space)) {
            for (Entity other : ctx.world().contents(space)) {
                double distance = ctx.world().distance(center, other);
                if (distance < 0 || distance > radius) continue;
                max = Math.max(max, heatOf(other));
            }
        }
        return max;
    }

    private static double heatOf(Entity entity) {
        if (!truthy(entity.attr("burning"))) return 0.0;
        Object power = entity.attr("fire_power");
        return (power instanceof Number n) ? n.doubleValue() : 0.0;
    }

    /**
     * {@code nearbyCap(e, cap, radius)}：身上或附近有没有具备某能力的实体。
     * <p>
     * 与 {@code nearbyHas} 的区别：这里问的是**能力**（由属性推导），不是属性名。
     * 例如"身边有没有火"＝{@code nearbyCap($actor, 'FLAME', 1)}，
     * 木棍、木头、魔法火焰只要推导出 FLAME 都算，规则不认识它们的原型。
     * <p>
     * 代价：每个候选实体都要现推一次能力，所以半径别开太大。
     */
    private static Object nearbyCap(String name, List<Object> args, EvalContext ctx) {
        arity(name, args, 3, 3);
        Entity center = Values.entity(args.get(0), name);
        String capability = Values.str(args.get(1), name);
        int radius = (int) Values.num(args.get(2), name);
        if (center == null || radius < 0) return Boolean.FALSE;

        // 身上带着的（手、背包、背包里的箱子）
        for (Entity carried : ctx.world().descendants(center)) {
            if (hasCapability(ctx, carried, capability)) return Boolean.TRUE;
        }

        // 同一空间、半径内的
        Entity space = ctx.world().locationOf(center).orElse(null);
        if (space != null && ctx.world().hasGrid(space)) {
            for (Entity other : ctx.world().contents(space)) {
                double distance = ctx.world().distance(center, other);
                if (distance < 0 || distance > radius) continue;
                if (hasCapability(ctx, other, capability)) return Boolean.TRUE;
            }
        }
        return Boolean.FALSE;
    }

    private static boolean hasCapability(EvalContext ctx, Entity entity, String key) {
        CapabilitySet set = ctx.capabilitiesOf(entity);
        return set != null && set.get(entity, key).isPresent();
    }

    /** {@code id(e)}：实体编号；用于把它写进属性（锁定目标）。 */
    private static Object id(String name, List<Object> args) {
        arity(name, args, 1, 1);
        Entity entity = Values.entity(args.get(0), name);
        return entity == null ? 0.0 : (double) entity.id();
    }

    /** {@code distanceToCell(e, x, y)}：实体到某个格子的切比雪夫距离。 */
    private static Object distanceToCell(String name, List<Object> args, EvalContext ctx) {
        arity(name, args, 3, 3);
        Entity entity = Values.entity(args.get(0), name);
        int x = (int) Values.num(args.get(1), name);
        int y = (int) Values.num(args.get(2), name);
        if (entity == null) return -1.0;

        Cell cell = ctx.world().cellOf(entity).orElse(null);
        if (cell == null) return -1.0;

        return (double) Math.max(Math.abs(cell.x() - x), Math.abs(cell.y() - y));
    }

    /**
     * {@code stepX(e, target)} / {@code stepY(e, target)}：朝目标走一步的下一格。
     * <p>
     * 用 BFS 找路，所以会绕开墙和水（会躲危险的生物还绕开 danger 地形）。
     * 找不到路时返回自己当前的坐标（原地），调用方的 MOVE 会静默失败。
     */
    private static Object stepToward(String name, List<Object> args, EvalContext ctx, boolean xAxis) {
        arity(name, args, 2, 2);
        Entity entity = Values.entity(args.get(0), name);
        Entity target = Values.entity(args.get(1), name);
        if (entity == null || target == null) return -1.0;

        Entity space = ctx.world().locationOf(entity).orElse(null);
        Cell start = ctx.world().cellOf(entity).orElse(null);
        Cell goal = ctx.world().cellOf(target).orElse(null);
        if (space == null || start == null || goal == null) return -1.0;

        Cell next = nextStep(ctx.world(), space, start, goal,
                Boolean.TRUE.equals(entity.attr("avoid_danger")));
        if (next == null) next = start;

        return (double) (xAxis ? next.x() : next.y());
    }

    /** BFS 的下一格；八方向，目标格本身允许进入（否则永远够不着水里的目标）。 */
    private static Cell nextStep(World world, Entity space, Cell start, Cell goal, boolean avoidDanger) {
        if (start.equals(goal)) return start;

        Deque<Cell> queue = new ArrayDeque<>();
        Map<Cell, Cell> parent = new HashMap<>();
        Set<Cell> seen = new HashSet<>();

        queue.add(start);
        seen.add(start);

        while (!queue.isEmpty()) {
            Cell current = queue.poll();

            for (int dx = -1; dx <= 1; dx++) {
                for (int dy = -1; dy <= 1; dy++) {
                    if (dx == 0 && dy == 0) continue;

                    Cell next = new Cell(current.x() + dx, current.y() + dy);
                    if (seen.contains(next)) continue;

                    boolean isGoal = next.equals(goal);
                    if (!isGoal && !world.canWalk(space, next)) continue;
                    if (!isGoal && avoidDanger && dangerous(world, space, next)) continue;

                    seen.add(next);
                    parent.put(next, current);

                    if (isGoal) return firstStep(parent, start, goal);

                    queue.add(next);
                }
            }
        }
        return null;
    }

    private static Cell firstStep(Map<Cell, Cell> parent, Cell start, Cell goal) {
        Cell current = goal;
        while (parent.get(current) != null && !parent.get(current).equals(start)) {
            current = parent.get(current);
        }
        return current;
    }

    private static boolean dangerous(World world, Entity space, Cell cell) {
        return world.terrainAt(space, cell)
                .map(t -> t.attr("danger", 0.0) > 0)
                .orElse(false);
    }

    /** {@code inSlot(e, name)}：实体是否直接在某个名字的槽里。 */
    private static Object inSlot(String name, List<Object> args, EvalContext ctx) {
        arity(name, args, 2, 2);
        Entity entity = Values.entity(args.get(0), name);
        String slot = Values.str(args.get(1), name);
        if (entity == null) return Boolean.FALSE;

        Entity parent = ctx.world().parentOf(entity).orElse(null);
        return parent != null
                && Boolean.TRUE.equals(parent.attr("slot"))
                && slot.equals(parent.attr("slot_name"));
    }

    /** {@code onGround(e)}：在地面或地形槽里（不是被实体容器装着）。 */
    private static Object onGround(String name, List<Object> args, EvalContext ctx) {
        arity(name, args, 1, 1);
        Entity entity = Values.entity(args.get(0), name);
        return entity != null && ctx.world().isOnGround(entity);
    }

    /** 标记算不算"有"：true，或大于 0 的数值。 */
    private static boolean truthy(Object value) {
        if (value instanceof Boolean b) return b;
        if (value instanceof Number n) return n.doubleValue() > 0;
        return false;
    }

    /** {@code countSlot(e, slot)}：e 身上某个槽里有几件东西。手按件数限量。 */
    private static Object countSlot(String name, List<Object> args, EvalContext ctx) {
        arity(name, args, 2, 2);
        Entity entity = Values.entity(args.get(0), name);
        String slot = Values.str(args.get(1), name);
        if (entity == null) return 0.0;

        long count = ctx.world().contents(entity).stream()
                .filter(item -> slot.equals(item.attr("slot")))
                .count();
        return (double) count;
    }

    /** {@code countProto(prototype)}：世界里有几个该原型的实体。 */
    private static Object countProto(String name, List<Object> args, EvalContext ctx) {
        arity(name, args, 1, 1);
        String prototype = Values.str(args.get(0), name);
        long count = 0;
        for (Entity entity : ctx.world().getAllEntity()) {
            if (prototype.equals(entity.prototype())) count++;
        }
        return (double) count;
    }

    /** {@code countMarked(prototype, key)}：带某标记的实体数量；原型写 * 表示任意。 */
    private static Object countMarked(String name, List<Object> args, EvalContext ctx) {
        arity(name, args, 2, 2);
        String prototype = Values.str(args.get(0), name);
        String key = Values.str(args.get(1), name);
        long count = 0;
        for (Entity entity : ctx.world().getAllEntity()) {
            if (!"*".equals(prototype) && !prototype.equals(entity.prototype())) continue;
            if (truthy(entity.attr(key))) count++;
        }
        return (double) count;
    }

    /** {@code slotMass(e, slot)}：e 身上某个槽里东西的总质量。背包按重量限量。 */
    private static Object slotMass(String name, List<Object> args, EvalContext ctx) {
        arity(name, args, 2, 2);
        Entity entity = Values.entity(args.get(0), name);
        String slot = Values.str(args.get(1), name);
        if (entity == null) return 0.0;

        double total = 0.0;
        for (Entity item : ctx.world().contents(entity)) {
            if (!slot.equals(item.attr("slot"))) continue;
            total += Math.max(0.0, item.attr("mass", 0.0));
        }
        return total;
    }

    /** 校验参数个数；不合法直接抛。 */
    private static void arity(String name, List<Object> args, int min, int max) {
        if (args.size() < min || args.size() > max) {
            String expect = (min == max) ? String.valueOf(min) : (min + "~" + max);
            throw new ExprException(
                    "函数 " + name + " 需要 " + expect + " 个参数，实际 " + args.size(), 0);
        }
    }
}
