package com.textrpg.core.expr;

import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * 表达式的抽象语法树。
 * <p>
 * 为什么需要有树：字符串对程序来说只是一串字符，要能求值，必须先变成结构。
 * 例如 {@code 1 + 2 * 3} 必须是 {@code +(1, *(2, 3))}，而不是从左到右依次算。
 * <p>
 * 六个节点覆盖当前需要的全部形态：
 * <ul>
 *   <li>{@link Lit} —— 字面量：数字、字符串、布尔、null</li>
 *   <li>{@link Var} —— 变量：{@code $actor} / {@code $item} / {@code $target} / {@code $world}</li>
 *   <li>{@link Call} —— 函数调用：{@code attr($target, 'hp', 0.0)}</li>
 *   <li>{@link Unary} —— 一元运算：{@code -x} / {@code not x}</li>
 *   <li>{@link Binary} —— 二元运算：{@code a - b}、{@code a and b}</li>
 *   <li>{@link Obj} —— 结构化的值，来自 YAML 的嵌套 map</li>
 * </ul>
 */
public sealed interface Expr {

    /** 字面量。数值统一为 Double。 */
    record Lit(Object value) implements Expr {}

    /** 变量，名字不含前导 $。 */
    record Var(String name) implements Expr {}

    /** 函数调用。函数名必须出现在 BuiltinFunctions 的白名单里。 */
    record Call(String fn, List<Expr> args) implements Expr {
        public Call {
            args = List.copyOf(args);
        }
    }

    /** 一元运算：{@code -} 或 {@code not}。 */
    record Unary(String op, Expr operand) implements Expr {}

    /** 二元运算：算术、比较、逻辑。 */
    record Binary(String op, Expr left, Expr right) implements Expr {}

    /**
     * 结构化的值：一张"字段名 → 表达式"的表，求值后得到 {@code Map<String,Object>}。
     * <p>
     * 它只能由 YAML 的嵌套 map 构造出来（例如 {@code ENT_CREATE} 的 {@code attrs}），
     * 表达式文法本身没有对象字面量 —— 加语法需要先改规范。
     */
    record Obj(Map<String, Expr> entries) implements Expr {
        public Obj {
            entries = Collections.unmodifiableMap(new LinkedHashMap<>(entries));
        }
    }
}
