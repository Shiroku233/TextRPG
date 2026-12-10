package com.textrpg.core.expr;

import java.util.ArrayList;
import java.util.List;

/**
 * 按 {@link Expr} 树求值。
 * <p>
 * 有树没有它，等于有菜谱没厨师。它负责三件事：
 * <ul>
 *   <li>遍历节点，取变量的值</li>
 *   <li>算术与比较（两侧必须是数值）</li>
 *   <li>逻辑运算，并且<b>短路</b>：{@code hasAttr($x,'y') and attr($x,'y',0) > 0}
 *       左半边为假时，右半边不会求值 —— 否则属性不存在会直接报错</li>
 * </ul>
 */
public final class ExprEvaluator {

    private final BuiltinFunctions functions = new BuiltinFunctions();

    public Object eval(Expr expr, EvalContext ctx) {
        return switch (expr) {
            case Expr.Lit lit -> lit.value();
            case Expr.Var var -> ctx.variable(var.name());
            case Expr.Call call -> call(call, ctx);
            case Expr.Unary unary -> unary(unary, ctx);
            case Expr.Binary binary -> binary(binary, ctx);
            case Expr.Obj obj -> object(obj, ctx);
        };
    }

    /** 把一个结构化值逐字段求值，得到 Map。 */
    private Object object(Expr.Obj obj, EvalContext ctx) {
        java.util.Map<String, Object> out = new java.util.LinkedHashMap<>();
        for (var entry : obj.entries().entrySet()) {
            out.put(entry.getKey(), eval(entry.getValue(), ctx));
        }
        return out;
    }

    /** 求值并要求结果是布尔 —— 规则条件用这个。 */
    public boolean evalBool(Expr expr, EvalContext ctx) {
        return Values.bool(eval(expr, ctx), "条件");
    }

    /**
     * 编译 + 求值，方便调用方一次写完。
     * 注意：解析失败抛的是 ExprException，不是这里捕获的异常。
     */
    public Object eval(String source, EvalContext ctx) {
        return eval(ExprParser.parse(source), ctx);
    }

    private Object call(Expr.Call call, EvalContext ctx) {
        List<Object> args = new ArrayList<>(call.args().size());
        for (Expr arg : call.args()) {
            args.add(eval(arg, ctx));
        }
        return functions.call(call.fn(), args, ctx);
    }

    private Object unary(Expr.Unary unary, EvalContext ctx) {
        Object value = eval(unary.operand(), ctx);
        return switch (unary.op()) {
            case "-" -> -Values.num(value, "一元 -");
            case "not" -> !Values.bool(value, "not");
            default -> throw new ExprException("未知一元运算符: " + unary.op(), 0);
        };
    }

    private Object binary(Expr.Binary binary, EvalContext ctx) {
        String op = binary.op();

        // 逻辑运算必须短路求值
        if (op.equals("and")) {
            return Values.bool(eval(binary.left(), ctx), "and")
                    && Values.bool(eval(binary.right(), ctx), "and");
        }
        if (op.equals("or")) {
            return Values.bool(eval(binary.left(), ctx), "or")
                    || Values.bool(eval(binary.right(), ctx), "or");
        }

        Object l = eval(binary.left(), ctx);
        Object r = eval(binary.right(), ctx);

        return switch (op) {
            case "==" -> Values.equal(l, r);
            case "!=" -> !Values.equal(l, r);
            case "<" -> Values.num(l, "<") < Values.num(r, "<");
            case "<=" -> Values.num(l, "<=") <= Values.num(r, "<=");
            case ">" -> Values.num(l, ">") > Values.num(r, ">");
            case ">=" -> Values.num(l, ">=") >= Values.num(r, ">=");
            case "+" -> Values.num(l, "+") + Values.num(r, "+");
            case "-" -> Values.num(l, "-") - Values.num(r, "-");
            case "*" -> Values.num(l, "*") * Values.num(r, "*");
            case "/" -> divide(l, r);
            case "%" -> modulo(l, r);
            default -> throw new ExprException("未知二元运算符: " + op, 0);
        };
    }

    private static Object divide(Object l, Object r) {
        double a = Values.num(l, "/");
        double b = Values.num(r, "/");
        if (b == 0) throw new ExprException("除以零", 0);
        return a / b;
    }

    private static Object modulo(Object l, Object r) {
        double a = Values.num(l, "%");
        double b = Values.num(r, "%");
        if (b == 0) throw new ExprException("对零取余", 0);
        return a % b;
    }
}
