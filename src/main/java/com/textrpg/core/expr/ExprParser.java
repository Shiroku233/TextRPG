package com.textrpg.core.expr;

import java.util.ArrayList;
import java.util.List;

/**
 * 把规则里的表达式字符串解析成 {@link Expr} 树。
 * <p>
 * 支持的最小文法（按优先级从低到高）：
 * <pre>
 *   or         := and ( ("or" | "||") and )*
 *   and        := equality ( ("and" | "&&") equality )*
 *   equality   := comparison ( ("==" | "!=") comparison )*
 *   comparison := additive ( ("<" | "<=" | ">" | ">=") additive )*
 *   additive   := multiplicative ( ("+" | "-") multiplicative )*
 *   multiplicative := unary ( ("*" | "/" | "%") unary )*
 *   unary      := ("-" | "not" | "!") unary | primary
 *   primary    := number | string | "true" | "false" | "null"
 *               | "$" ident | ident "(" args ")" | "(" or ")"
 * </pre>
 * <p>
 * 运算符优先级是这个类存在的核心理由：{@code 1 + 2 * 3} 必须是 7，不是 9。
 */
public final class ExprParser {

    private enum Kind { NUMBER, STRING, IDENT, VAR, SYMBOL, EOF }

    private record Token(Kind kind, String text, Object value, int start) {}

    private final String src;
    private int pos;
    private Token tok;

    private ExprParser(String src) {
        this.src = src;
        this.pos = 0;
        this.tok = read();
    }

    /** 解析一个完整表达式；末尾必须没有剩余内容。 */
    public static Expr parse(String source) {
        ExprParser parser = new ExprParser(source == null ? "" : source);
        Expr expr = parser.parseOr();
        if (parser.tok.kind() != Kind.EOF) {
            throw new ExprException("表达式末尾有多余内容: " + parser.tok.text(), parser.tok.start() + 1);
        }
        return expr;
    }

    // ---------------- 各优先级层 ----------------

    private Expr parseOr() {
        Expr left = parseAnd();
        while (isWord("or") || isSym("||")) {
            advance();
            left = new Expr.Binary("or", left, parseAnd());
        }
        return left;
    }

    private Expr parseAnd() {
        Expr left = parseEquality();
        while (isWord("and") || isSym("&&")) {
            advance();
            left = new Expr.Binary("and", left, parseEquality());
        }
        return left;
    }

    private Expr parseEquality() {
        Expr left = parseComparison();
        while (isSym("==") || isSym("!=")) {
            String op = tok.text();
            advance();
            left = new Expr.Binary(op, left, parseComparison());
        }
        return left;
    }

    private Expr parseComparison() {
        Expr left = parseAdditive();
        while (isSym("<") || isSym("<=") || isSym(">") || isSym(">=")) {
            String op = tok.text();
            advance();
            left = new Expr.Binary(op, left, parseAdditive());
        }
        return left;
    }

    private Expr parseAdditive() {
        Expr left = parseMultiplicative();
        while (isSym("+") || isSym("-")) {
            String op = tok.text();
            advance();
            left = new Expr.Binary(op, left, parseMultiplicative());
        }
        return left;
    }

    private Expr parseMultiplicative() {
        Expr left = parseUnary();
        while (isSym("*") || isSym("/") || isSym("%")) {
            String op = tok.text();
            advance();
            left = new Expr.Binary(op, left, parseUnary());
        }
        return left;
    }

    private Expr parseUnary() {
        if (isSym("-")) {
            advance();
            return new Expr.Unary("-", parseUnary());
        }
        if (isWord("not") || isSym("!")) {
            advance();
            return new Expr.Unary("not", parseUnary());
        }
        return parsePrimary();
    }

    private Expr parsePrimary() {
        Token t = tok;
        switch (t.kind()) {
            case NUMBER, STRING -> {
                advance();
                return new Expr.Lit(t.value());
            }
            case VAR -> {
                advance();
                return new Expr.Var(t.text());
            }
            case IDENT -> {
                advance();
                switch (t.text()) {
                    case "true" -> {
                        return new Expr.Lit(Boolean.TRUE);
                    }
                    case "false" -> {
                        return new Expr.Lit(Boolean.FALSE);
                    }
                    case "null" -> {
                        return new Expr.Lit(null);
                    }
                    default -> {
                    }
                }
                if (!isSym("(")) {
                    throw new ExprException(
                            "未知标识符: " + t.text() + "（函数要带括号，变量要加 $ 前缀）",
                            t.start() + 1);
                }
                advance();
                return new Expr.Call(t.text(), parseArgs());
            }
            case SYMBOL -> {
                if (isSym("(")) {
                    advance();
                    Expr inner = parseOr();
                    expectSym(")");
                    return inner;
                }
                throw new ExprException("此处不应出现: " + t.text(), t.start() + 1);
            }
            case EOF -> throw new ExprException("表达式意外结束", t.start() + 1);
            default -> throw new ExprException("无法解析: " + t.text(), t.start() + 1);
        }
    }

    private List<Expr> parseArgs() {
        List<Expr> args = new ArrayList<>();
        if (isSym(")")) {
            advance();
            return args;
        }
        while (true) {
            args.add(parseOr());
            if (isSym(",")) {
                advance();
                continue;
            }
            expectSym(")");
            return args;
        }
    }

    // ---------------- 词法 ----------------

    private Token read() {
        while (pos < src.length() && Character.isWhitespace(src.charAt(pos))) pos++;
        if (pos >= src.length()) return new Token(Kind.EOF, "", null, pos);

        int start = pos;
        char c = src.charAt(pos);

        if (c == '$') {
            pos++;
            int nameStart = pos;
            while (pos < src.length() && isIdentPart(src.charAt(pos))) pos++;
            if (pos == nameStart) throw new ExprException("$ 后面缺少变量名", start + 1);
            return new Token(Kind.VAR, src.substring(nameStart, pos), null, start);
        }

        if (Character.isDigit(c)) {
            int s = pos;
            while (pos < src.length() && Character.isDigit(src.charAt(pos))) pos++;
            if (pos < src.length() && src.charAt(pos) == '.') {
                pos++;
                while (pos < src.length() && Character.isDigit(src.charAt(pos))) pos++;
            }
            String text = src.substring(s, pos);
            try {
                return new Token(Kind.NUMBER, text, Double.parseDouble(text), s);
            } catch (NumberFormatException ex) {
                throw new ExprException("非法数字: " + text, s + 1, ex);
            }
        }

        if (c == '\'' || c == '"') {
            char quote = c;
            pos++;
            StringBuilder sb = new StringBuilder();
            while (true) {
                if (pos >= src.length()) throw new ExprException("字符串没有闭合", start + 1);
                char ch = src.charAt(pos++);
                if (ch == '\\' && pos < src.length()) {
                    sb.append(src.charAt(pos++));
                    continue;
                }
                if (ch == quote) break;
                sb.append(ch);
            }
            String text = sb.toString();
            return new Token(Kind.STRING, text, text, start);
        }

        if (isIdentStart(c)) {
            int s = pos;
            while (pos < src.length() && isIdentPart(src.charAt(pos))) pos++;
            return new Token(Kind.IDENT, src.substring(s, pos), null, s);
        }

        for (String sym : new String[]{"==", "!=", "<=", ">=", "&&", "||"}) {
            if (src.startsWith(sym, pos)) {
                pos += 2;
                return new Token(Kind.SYMBOL, sym, null, start);
            }
        }
        if ("()+-*/%<>,!".indexOf(c) >= 0) {
            pos++;
            return new Token(Kind.SYMBOL, String.valueOf(c), null, start);
        }
        throw new ExprException("无法识别的字符: " + c, start + 1);
    }

    private static boolean isIdentStart(char c) {
        return Character.isLetter(c) || c == '_';
    }

    private static boolean isIdentPart(char c) {
        return Character.isLetterOrDigit(c) || c == '_';
    }

    // ---------------- 辅助 ----------------

    private void advance() {
        tok = read();
    }

    private boolean isSym(String s) {
        return tok.kind() == Kind.SYMBOL && tok.text().equals(s);
    }

    private boolean isWord(String w) {
        return tok.kind() == Kind.IDENT && tok.text().equals(w);
    }

    private void expectSym(String s) {
        if (!isSym(s)) {
            throw new ExprException("期望 " + s + "，实际是 " + describe(tok), tok.start() + 1);
        }
        advance();
    }

    private static String describe(Token t) {
        return t.kind() == Kind.EOF ? "表达式结束" : "「" + t.text() + "」";
    }
}
