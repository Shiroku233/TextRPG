package com.textrpg.core.expr;

import com.textrpg.core.model.capability.Capability;
import com.textrpg.core.component.Cell;
import com.textrpg.core.component.Entity;

import java.util.List;
import java.util.Optional;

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
 *   <li>{@code cellX(e)} / {@code cellY(e)} —— 格坐标；没有坐标时为 -1</li>
 *   <li>{@code distance(a, b)} —— 切比雪夫距离；不可比时为 -1</li>
 *   <li>{@code samePlace(a, b)} —— 是否处在同一个空间</li>
 *   <li>{@code contains(a, b)} —— b 是否直接被 a 装着</li>
 *   <li>{@code containerOf(e)} —— e 随身的容器（背包）；没有则 null</li>
 *   <li>{@code contentsMass(e)} —— e 里面东西的总质量</li>
 *   <li>{@code canWalk(space, x, y)} —— 这一格能不能站人（边界 + 地形）</li>
 *   <li>{@code terrainAt(space, x, y)} —— 这一格的地形实体；普通地面为 null</li>
 *   <li>{@code slotOf(terrain, name)} —— 地形的槽（按需创建）</li>
 *   <li>{@code standingOn(e)} —— 脚下的地形；空地上为 null</li>
 *   <li>{@code prototypeOf(e)} —— 原型键</li>
 *   <li>{@code byName(name)} —— 按名字找第一个实体</li>
 *   <li>{@code nearbyHas(e, key, radius)} —— 身上或附近有没有带某标记的东西</li>
 *   <li>{@code countSlot(e, slot)} —— 某个槽里有几件（手按件数限量）</li>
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
            case "containerOf" -> containerOf(name, args, ctx);
            case "contentsMass" -> contentsMass(name, args, ctx);
            case "canWalk" -> canWalk(name, args, ctx);
            case "terrainAt" -> terrainAt(name, args, ctx);
            case "slotOf" -> slotOf(name, args, ctx);
            case "standingOn" -> standingOn(name, args, ctx);
            case "prototypeOf" -> prototypeOf(name, args, ctx);
            case "byName" -> byName(name, args, ctx);
            case "countSlot" -> countSlot(name, args, ctx);
            case "slotMass" -> slotMass(name, args, ctx);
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
        return ctx.capabilities().has(entity, key);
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
        if (entity == null) return null;

        for (Entity carried : ctx.world().contents(entity)) {
            if (truthy(carried.attr("container"))) return carried;
        }
        return null;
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
        if (entity == null) return 0.0;

        double total = 0.0;
        for (Entity inner : ctx.world().contents(entity)) {
            total += Math.max(0.0, inner.attr("mass", 0.0));
        }
        return total;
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

        for (Entity carried : ctx.world().contents(center)) {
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

    /** 标记算不算"有"：true，或大于 0 的数值。 */
    private static boolean truthy(Object value) {
        if (value instanceof Boolean b) return b;
        if (value instanceof Number n) return n.doubleValue() > 0;
        return false;
    }

    /** {@code countSlot(e, slot)}：e 身上某个槽里有几件东西。手按件数限量。 */    private static Object countSlot(String name, List<Object> args, EvalContext ctx) {
        arity(name, args, 2, 2);
        Entity entity = Values.entity(args.get(0), name);
        String slot = Values.str(args.get(1), name);
        if (entity == null) return 0.0;

        long count = ctx.world().contents(entity).stream()
                .filter(item -> slot.equals(item.attr("slot")))
                .count();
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
