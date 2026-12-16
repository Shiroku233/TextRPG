package com.textrpg.core.model.action;

import com.textrpg.core.content.catalog.ActionCatalog;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * 通用意图语法的词法/语法解析器。
 * <p>
 * 语法：
 * <pre>
 *   command := action phrase*
 *   phrase  := role value | value
 *   role    := "from" | "to" | "with"
 *   value   := atom [quantity]
 * </pre>
 * 动作后最多一个不带角色的值（主题）；角色短语顺序任意；数量只能跟在主题后。
 * 解析器只依赖 {@link ActionDef} 的语义签名，不认识具体动作的句式。
 * <p>
 * 玩家输入使用具体值；AI 的 {@code do} 模板额外允许 {@code $变量}。
 */
public final class IntentParser {

    private IntentParser() {}

    /** 解析后的一个原始值。变量名不含 {@code $}；引号字符串已去引号。 */
    public record Arg(String raw, boolean variable, boolean quoted) {}

    public record Parsed(ActionDef action, Arg theme, Map<String, Arg> roles, Arg quantity) {
        public Parsed {
            roles = (roles == null) ? Map.of() : Map.copyOf(roles);
        }
    }

    public static final class CommandSyntaxException extends Exception {
        public CommandSyntaxException(String message) {
            super(message);
        }
    }

    public static Parsed parse(ActionCatalog catalog, String line, boolean templateMode)
            throws CommandSyntaxException {
        List<Token> tokens = tokenize(line);
        if (tokens.isEmpty()) {
            throw new CommandSyntaxException("空命令");
        }
        if (tokens.get(0).kind() != Kind.WORD) {
            throw new CommandSyntaxException("用法: 以动作词开头");
        }

        String actionKey = tokens.get(0).text();
        ActionDef def = catalog.find(actionKey).orElse(null);
        if (def == null) {
            throw new CommandSyntaxException("未知动作: " + actionKey + "（可用: " + catalog.keys() + "）");
        }

        Arg theme = null;
        Map<String, Arg> roles = new LinkedHashMap<>();
        Arg quantity = null;

        int i = 1;
        while (i < tokens.size()) {
            Token token = tokens.get(i);
            String role = (token.kind() == Kind.WORD && isRole(token.text())) ? token.text() : null;

            if (role != null) {
                if (!def.hasRole(role)) {
                    throw new CommandSyntaxException("动作 " + def.key() + " 不接受角色 " + role
                            + "；用法: " + def.usage());
                }
                if (roles.containsKey(role)) {
                    throw new CommandSyntaxException("角色 " + role + " 重复；用法: " + def.usage());
                }
                i++;
                if (i >= tokens.size()) {
                    throw new CommandSyntaxException("角色 " + role + " 缺少值；用法: " + def.usage());
                }
                Token valueToken = tokens.get(i);
                if (valueToken.kind() == Kind.WORD && isRole(valueToken.text())) {
                    throw new CommandSyntaxException("角色 " + role + " 缺少值；用法: " + def.usage());
                }
                Arg value = toValue(valueToken, templateMode);
                roles.put(role, value);
                i++;
                continue;
            }

            // 没有角色的值只能是主题；主题只能有一个。
            if (theme != null) {
                throw new CommandSyntaxException("用法: " + def.usage());
            }
            Arg value = toValue(token, templateMode);
            theme = value;
            i++;

            // 数量紧跟在主题值之后。玩家输入只能是正整数；模板可以是 $变量。
            if (i < tokens.size()) {
                Token next = tokens.get(i);
                if (next.kind() == Kind.INTEGER) {
                    if (Integer.parseInt(next.text()) <= 0) {
                        throw new CommandSyntaxException("数量必须是正整数");
                    }
                    quantity = new Arg(next.text(), false, false);
                    i++;
                } else if (next.kind() == Kind.VARIABLE) {
                    if (!templateMode) {
                        throw new CommandSyntaxException("玩家输入不能使用变量: $" + next.text());
                    }
                    quantity = new Arg(next.text(), true, false);
                    i++;
                }
            }
        }

        validateShape(def, theme, roles, quantity);
        return new Parsed(def, theme, roles, quantity);
    }

    private static void validateShape(ActionDef def, Arg theme, Map<String, Arg> roles, Arg quantity)
            throws CommandSyntaxException {
        if (theme == null && def.theme() != null && def.theme().required()) {
            throw new CommandSyntaxException("用法: " + def.usage());
        }
        if (theme != null && def.theme() == null) {
            throw new CommandSyntaxException("动作 " + def.key() + " 不接受主题；用法: " + def.usage());
        }
        for (Map.Entry<String, ActionDef.Slot> entry : def.roles().entrySet()) {
            if (entry.getValue().required() && !roles.containsKey(entry.getKey())) {
                throw new CommandSyntaxException("动作 " + def.key() + " 缺少 " + entry.getKey()
                        + "；用法: " + def.usage());
            }
        }
        if (quantity != null && def.quantity() == ActionDef.QuantityMode.NONE) {
            throw new CommandSyntaxException("动作 " + def.key() + " 不接受数量；用法: " + def.usage());
        }
        if (quantity == null && def.quantity() == ActionDef.QuantityMode.REQUIRED) {
            throw new CommandSyntaxException("动作 " + def.key() + " 需要数量；用法: " + def.usage());
        }
    }

    private static Arg toValue(Token token, boolean templateMode) throws CommandSyntaxException {
        return switch (token.kind()) {
            case WORD -> new Arg(token.text(), false, false);
            case QUOTED -> new Arg(token.text(), false, true);
            case VARIABLE -> {
                if (!templateMode) {
                    throw new CommandSyntaxException("玩家输入不能使用变量: $" + token.text());
                }
                yield new Arg(token.text(), true, false);
            }
            case INTEGER -> throw new CommandSyntaxException("数量前缺少值，或该位置不接受数字");
        };
    }

    private static boolean isRole(String text) {
        return "from".equals(text) || "to".equals(text) || "with".equals(text);
    }

    // ---------------- 词法 ----------------

    private enum Kind { WORD, INTEGER, VARIABLE, QUOTED }

    private record Token(Kind kind, String text) {}

    private static List<Token> tokenize(String line) throws CommandSyntaxException {
        String src = (line == null) ? "" : line.trim();
        List<Token> out = new ArrayList<>();
        int i = 0;
        int n = src.length();

        while (i < n) {
            char c = src.charAt(i);
            if (Character.isWhitespace(c)) {
                i++;
                continue;
            }

            if (c == '"') {
                StringBuilder sb = new StringBuilder();
                i++;
                boolean closed = false;
                while (i < n) {
                    char ch = src.charAt(i++);
                    if (ch == '\\') {
                        if (i >= n) {
                            throw new CommandSyntaxException("字符串没有闭合");
                        }
                        char esc = src.charAt(i++);
                        sb.append(switch (esc) {
                            case 'n' -> '\n';
                            case 't' -> '\t';
                            case '"' -> '"';
                            case '\\' -> '\\';
                            default -> esc;
                        });
                    } else if (ch == '"') {
                        closed = true;
                        break;
                    } else {
                        sb.append(ch);
                    }
                }
                if (!closed) {
                    throw new CommandSyntaxException("字符串没有闭合");
                }
                if (i < n && !Character.isWhitespace(src.charAt(i))) {
                    throw new CommandSyntaxException("引号字符串后必须跟空格");
                }
                out.add(new Token(Kind.QUOTED, sb.toString()));
                continue;
            }

            int start = i;
            while (i < n && !Character.isWhitespace(src.charAt(i))) {
                i++;
            }
            String word = src.substring(start, i);

            if (word.startsWith("$") && word.length() > 1) {
                String name = word.substring(1);
                if (!isIdentifier(name)) {
                    throw new CommandSyntaxException("变量名不合法: " + word);
                }
                out.add(new Token(Kind.VARIABLE, name));
            } else if (isInteger(word)) {
                out.add(new Token(Kind.INTEGER, word));
            } else {
                out.add(new Token(Kind.WORD, word));
            }
        }
        return out;
    }

    private static boolean isInteger(String word) {
        if (word.isEmpty()) return false;
        for (int i = 0; i < word.length(); i++) {
            if (!Character.isDigit(word.charAt(i))) return false;
        }
        return true;
    }

    private static boolean isIdentifier(String name) {
        if (name.isEmpty()) return false;
        for (int i = 0; i < name.length(); i++) {
            char c = name.charAt(i);
            if (!(Character.isLetterOrDigit(c) || c == '_')) return false;
        }
        return true;
    }
}
