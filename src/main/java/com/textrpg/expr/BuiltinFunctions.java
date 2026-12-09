package com.textrpg.expr;

import com.textrpg.capability.Capability;
import com.textrpg.component.Entity;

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
            case "roll" -> {
                arity(name, args, 0, 0);
                yield ctx.random().nextDouble();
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

    /** 校验参数个数；不合法直接抛。 */
    private static void arity(String name, List<Object> args, int min, int max) {
        if (args.size() < min || args.size() > max) {
            String expect = (min == max) ? String.valueOf(min) : (min + "~" + max);
            throw new ExprException(
                    "函数 " + name + " 需要 " + expect + " 个参数，实际 " + args.size(), 0);
        }
    }
}
