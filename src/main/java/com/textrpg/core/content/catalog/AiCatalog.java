package com.textrpg.core.content.catalog;

import com.fasterxml.jackson.annotation.JsonProperty;
import com.fasterxml.jackson.core.JsonLocation;
import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.core.type.TypeReference;
import com.fasterxml.jackson.databind.JsonNode;
import com.textrpg.core.content.base.ContentException;
import com.textrpg.core.content.base.Yaml;
import com.textrpg.core.expr.Expr;
import com.textrpg.core.expr.ExprException;
import com.textrpg.core.expr.ExprParser;
import com.textrpg.core.model.action.IntentParser;

import java.io.IOException;
import java.io.InputStream;
import java.io.UncheckedIOException;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * 声明式 AI 行为配置。
 * <p>
 * 每个原型一份配置：
 * <pre>
 * prototype: goblin
 * bind:                       # 可选，配置级共享绑定
 *   - enemy: { scope: "visible()", where: "...", order: "...", limit: 1 }
 * rules:                      # 有序，第一条 when 成立的生效
 *   - id: goblin.flee
 *     bind: [...]             # 可选，规则私有绑定
 *     when: "..."
 *     do: "flee $enemy"       # 通用意图模板
 * </pre>
 * 这里只定义决策，不定义效果。效果永远在 rules/ 里；玩家和 NPC 共用同一条规则。
 */
public final class AiCatalog {

    private static final TypeReference<List<RawProfile>> LIST = new TypeReference<>() {};

    /**
     * 一条绑定：标量表达式或查询对象。
     *
     * @param expr  标量表达式；查询绑定时为 null
     * @param query 查询对象；标量绑定时为 null
     */
    public record Bind(String name, Expr expr, Query query) {
        public boolean isQuery() {
            return query != null;
        }
    }

    /**
     * 查询对象。scope/where/order 是表达式，当前候选实体是 {@code $it}。
     *
     * @param limit null 表示返回实体集合；1 表示单个实体或 null；大于 1 返回集合
     */
    public record Query(Expr scope, Expr where, Expr order, Integer limit) {}

    /**
     * @param when 条件；省略时为 true
     * @param template 已经语法解析的通用意图模板
     */
    public record Rule(String id, List<Bind> bind, Expr when, IntentParser.Parsed template) {
        public Rule {
            bind = (bind == null) ? List.of() : List.copyOf(bind);
        }
    }

    public record Profile(String prototype, List<Bind> bind, List<Rule> rules) {
        public Profile {
            bind = (bind == null) ? List.of() : List.copyOf(bind);
            rules = (rules == null) ? List.of() : List.copyOf(rules);
        }
    }

    private final Map<String, Profile> byPrototype;

    private AiCatalog(Map<String, Profile> byPrototype) {
        this.byPrototype = byPrototype;
    }

    /** 测试/旧调用便利：使用默认动作表。 */
    public static AiCatalog load(String resource) {
        return load(resource, ActionCatalog.load("/content/template/actions.yaml"));
    }

    public static AiCatalog load(String resource, ActionCatalog actions) {
        try (InputStream in = AiCatalog.class.getResourceAsStream(resource)) {
            if (in == null) {
                throw new ContentException(resource, 0, "资源不存在（检查路径与 resources 目录）");
            }
            List<RawProfile> raws = Yaml.MAPPER.readValue(in, LIST);
            return fromRaws(resource, raws, actions);
        } catch (JsonProcessingException ex) {
            JsonLocation loc = ex.getLocation();
            throw new ContentException(resource,
                    loc == null ? 0 : loc.getLineNr(),
                    ex.getOriginalMessage(), ex);
        } catch (IOException ex) {
            throw new UncheckedIOException(ex);
        }
    }

    private static AiCatalog fromRaws(String resource, List<RawProfile> raws, ActionCatalog actions) {
        Map<String, Profile> map = new LinkedHashMap<>();

        for (int i = 0; i < raws.size(); i++) {
            RawProfile raw = raws.get(i);
            String where = "第 " + (i + 1) + " 条 AI";
            if (raw == null || raw.prototype() == null || raw.prototype().isBlank()) {
                throw new ContentException(resource, 0, where + " 缺少 prototype");
            }
            where = "原型 " + raw.prototype();

            if (raw.rules() == null || raw.rules().isEmpty()) {
                throw new ContentException(resource, 0, where + " 没有 rules");
            }

            Set<String> profileNames = new LinkedHashSet<>();
            List<Bind> profileBinds = parseBinds(resource, where + " 的 bind",
                    raw.bind(), profileNames);

            List<Rule> rules = new ArrayList<>(raw.rules().size());
            Set<String> ruleIds = new HashSet<>();
            for (int r = 0; r < raw.rules().size(); r++) {
                rules.add(parseRule(resource, raw.prototype(), r, raw.rules().get(r),
                        profileNames, actions, ruleIds));
            }

            Profile profile = new Profile(raw.prototype(), profileBinds, rules);
            if (map.putIfAbsent(raw.prototype(), profile) != null) {
                throw new ContentException(resource, 0, "AI 重复定义: " + raw.prototype());
            }
        }
        return new AiCatalog(map);
    }

    private static Rule parseRule(String resource, String prototype, int index, RawRule raw,
                                  Set<String> profileNames, ActionCatalog actions, Set<String> ruleIds) {
        String where = "原型 " + prototype + " 的第 " + (index + 1) + " 条 rule";
        if (raw == null || raw.id() == null || raw.id().isBlank()) {
            throw new ContentException(resource, 0, where + " 缺少 id");
        }
        where = "规则 " + raw.id();
        if (!ruleIds.add(raw.id())) {
            throw new ContentException(resource, 0, "规则 id 重复: " + raw.id());
        }
        if (raw.action() == null || raw.action().isBlank()) {
            throw new ContentException(resource, 0, where + " 缺少 do");
        }

        Set<String> used = new LinkedHashSet<>(profileNames);
        List<Bind> binds = parseBinds(resource, where + " 的 bind",
                raw.bind(), used);
        Set<String> visibleNames = new LinkedHashSet<>(used);

        Expr when;
        if (raw.when() == null || raw.when().isBlank()) {
            when = new Expr.Lit(Boolean.TRUE);
        } else {
            when = parseExpr(resource, where + " 的 when", raw.when());
            validateExprVars(resource, where + " 的 when", when, visibleNames, false);
        }

        IntentParser.Parsed template;
        try {
            template = IntentParser.parse(actions, raw.action(), true);
        } catch (IntentParser.CommandSyntaxException ex) {
            throw new ContentException(resource, 0, where + " 的 do 错误: " + ex.getMessage(), ex);
        }
        validateTemplateVars(resource, where, template, visibleNames);

        return new Rule(raw.id(), binds, when, template);
    }

    /**
     * 解析一组有序绑定。前一个绑定名对后面的绑定可见，因此必须顺序校验。
     * <p>
     * {@code names} 同时用于“已经可见的名字”和“不可重名/不可遮蔽”的集合：
     * 配置级从空集开始；规则级从配置级名字的副本开始。
     */
    private static List<Bind> parseBinds(String resource, String where,
                                         List<Map<String, JsonNode>> raws,
                                         Set<String> names) {
        if (raws == null || raws.isEmpty()) return List.of();
        List<Bind> out = new ArrayList<>();

        for (int i = 0; i < raws.size(); i++) {
            Map<String, JsonNode> entry = raws.get(i);
            if (entry == null || entry.size() != 1) {
                throw new ContentException(resource, 0, where + " 第 " + (i + 1)
                        + " 项必须是“名称: 值”的单键映射");
            }
            Map.Entry<String, JsonNode> kv = entry.entrySet().iterator().next();
            String name = kv.getKey();
            validateBindName(resource, where, name);
            // 本绑定的表达式看不到自己，只能看到此前已定义的绑定。
            Set<String> visible = new LinkedHashSet<>(names);
            if (!names.add(name)) {
                throw new ContentException(resource, 0, where + " 绑定了重复/遮蔽的名字: " + name);
            }

            JsonNode node = kv.getValue();
            Bind bind;
            if (node == null || node.isNull()) {
                bind = new Bind(name, new Expr.Lit(null), null);
            } else if (node.isObject()) {
                RawQuery rawQuery = treeToValue(resource, where + " 的 " + name, node, RawQuery.class);
                Query query = parseQuery(resource, where + " 的 " + name, rawQuery);
                validateExprVars(resource, where + " 的 " + name + ".scope", query.scope(), visible, false);
                validateExprVars(resource, where + " 的 " + name + ".where", query.where(), visible, true);
                if (query.order() != null) {
                    validateExprVars(resource, where + " 的 " + name + ".order", query.order(), visible, true);
                }
                bind = new Bind(name, null, query);
            } else {
                Expr expr;
                if (node.isTextual()) {
                    expr = parseExpr(resource, where + " 的 " + name, node.textValue());
                } else if (node.isNumber()) {
                    expr = new Expr.Lit(node.doubleValue());
                } else if (node.isBoolean()) {
                    expr = new Expr.Lit(node.booleanValue());
                } else {
                    throw new ContentException(resource, 0, where + " 的 " + name
                            + " 只能是表达式字符串或查询对象");
                }
                validateExprVars(resource, where + " 的 " + name, expr, visible, false);
                bind = new Bind(name, expr, null);
            }

            out.add(bind);
        }
        return List.copyOf(out);
    }

    private static Query parseQuery(String resource, String where, RawQuery raw) {
        if (raw.scope() == null || raw.scope().isBlank()) {
            throw new ContentException(resource, 0, where + " 的查询缺少 scope");
        }
        Expr scope = parseExpr(resource, where + " 的 scope", raw.scope());
        Expr filter = (raw.where() == null || raw.where().isBlank())
                ? new Expr.Lit(Boolean.TRUE)
                : parseExpr(resource, where + " 的 where", raw.where());
        Expr order = (raw.order() == null || raw.order().isBlank())
                ? null : parseExpr(resource, where + " 的 order", raw.order());
        if (raw.limit() != null && raw.limit() <= 0) {
            throw new ContentException(resource, 0, where + " 的 limit 必须是正整数");
        }
        return new Query(scope, filter, order, raw.limit());
    }

    private static Expr parseExpr(String resource, String where, String source) {
        try {
            return ExprParser.parse(source);
        } catch (ExprException ex) {
            throw new ContentException(resource, 0, where + " 表达式错误: " + ex.getMessage(), ex);
        }
    }

    private static <T> T treeToValue(String resource, String where, JsonNode node, Class<T> type) {
        try {
            return Yaml.MAPPER.treeToValue(node, type);
        } catch (JsonProcessingException ex) {
            throw new ContentException(resource, 0,
                    where + " 结构错误（可能多了未知字段）: " + ex.getOriginalMessage(), ex);
        }
    }

    private static void validateBindName(String resource, String where, String name) {
        if (name == null || name.isBlank()) {
            throw new ContentException(resource, 0, where + " 中绑定名为空");
        }
        for (int i = 0; i < name.length(); i++) {
            char c = name.charAt(i);
            if (!(Character.isLetterOrDigit(c) || c == '_')) {
                throw new ContentException(resource, 0, where + " 中绑定名不合法: " + name);
            }
        }
        if (Set.of("actor", "item", "target", "self", "world", "it").contains(name)) {
            throw new ContentException(resource, 0, where + " 使用了保留变量名: " + name);
        }
    }

    private static void validateTemplateVars(String resource, String where,
                                            IntentParser.Parsed parsed, Set<String> visible) {
        if (parsed.theme() != null) {
            validateArgVar(resource, where, parsed.theme(), visible);
        }
        for (IntentParser.Arg arg : parsed.roles().values()) {
            validateArgVar(resource, where, arg, visible);
        }
        if (parsed.quantity() != null) {
            validateArgVar(resource, where, parsed.quantity(), visible);
        }
    }

    private static void validateArgVar(String resource, String where,
                                       IntentParser.Arg arg, Set<String> visible) {
        if (arg.variable() && !visible.contains(arg.raw())) {
            throw new ContentException(resource, 0,
                    where + " 的 do 引用了未绑定的变量: $" + arg.raw());
        }
    }

    private static void validateExprVars(String resource, String where, Expr expr,
                                         Set<String> visible, boolean allowIt) {
        Set<String> names = new HashSet<>();
        collectVars(expr, names);
        for (String name : names) {
            if ("actor".equals(name)) continue;
            if (allowIt && "it".equals(name)) continue;
            if (!visible.contains(name)) {
                throw new ContentException(resource, 0,
                        where + " 引用了未绑定/不可见的变量: $" + name);
            }
        }
    }

    private static void collectVars(Expr expr, Set<String> out) {
        if (expr == null) return;
        switch (expr) {
            case Expr.Lit lit -> { }
            case Expr.Var var -> out.add(var.name());
            case Expr.Call call -> call.args().forEach(a -> collectVars(a, out));
            case Expr.Unary unary -> collectVars(unary.operand(), out);
            case Expr.Binary binary -> {
                collectVars(binary.left(), out);
                collectVars(binary.right(), out);
            }
            case Expr.Obj obj -> obj.entries().values().forEach(v -> collectVars(v, out));
        }
    }

    /** 这个原型的配置；没有时返回 null。 */
    public Profile profile(String prototype) {
        return byPrototype.get(prototype);
    }

    public boolean isEmpty() {
        return byPrototype.isEmpty();
    }

    // ---------------- YAML 原始形状 ----------------

    record RawProfile(String prototype,
                      List<Map<String, JsonNode>> bind,
                      List<RawRule> rules) {}

    record RawRule(String id,
                   List<Map<String, JsonNode>> bind,
                   String when,
                   @JsonProperty("do") String action) {}

    record RawQuery(String scope, String where, String order, Integer limit) {}
}
