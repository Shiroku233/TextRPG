package com.textrpg.core.model.rule;

import com.fasterxml.jackson.annotation.JsonProperty;
import com.fasterxml.jackson.core.JsonLocation;
import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.core.type.TypeReference;
import com.textrpg.core.content.base.ContentException;
import com.textrpg.core.content.base.Yaml;
import com.textrpg.core.expr.Expr;
import com.textrpg.core.expr.ExprException;
import com.textrpg.core.expr.ExprParser;
import com.textrpg.core.expr.Exprs;

import java.io.IOException;
import java.io.InputStream;
import java.io.UncheckedIOException;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * 从 YAML 加载法则。
 * <p>
 * 两个阶段，错误消息的定位能力不同：
 * <ul>
 *   <li>结构错误（缩进、类型）—— Jackson 给真实行号</li>
 *   <li>语义错误（缺 id、表达式写错）—— 只能给"规则 id + 哪个字段"</li>
 * </ul>
 * 不要假装知道行号：给错的行号比给规则 id 更浪费时间。
 */
public final class RuleLoader {

    private static final TypeReference<List<RawRule>> RULE_LIST = new TypeReference<>() {};

    /**
     * 每个效果 op 的必填参数。
     * <p>
     * 同时充当"已知 op"白名单：写错 op 名（如 {@code MODIFY_ATR}）在这里就失败，
     * 而不是等到玩家触发那一刻才抛 unknown effect。
     * <p>
     * 这张表与 Resolver 的 switch 是重复的知识，等 op 涨到七八个时再抽成注册表；
     * 现在只有两个，重复比抽象便宜。
     */
    private static final Map<String, List<String>> REQUIRED_PARAMS = Map.ofEntries(
            Map.entry(EffectOp.MODIFY_ATTR, List.of("target", "key", "value")),
            Map.entry(EffectOp.ATTR_ADD, List.of("target", "key", "value")),
            Map.entry(EffectOp.REMOVE_ATTR, List.of("target", "key")),
            Map.entry(EffectOp.ENT_CREATE, List.of("prototype", "name")),
            Map.entry(EffectOp.ENT_DESTROY, List.of("target")),
            Map.entry(EffectOp.MOVE, List.of("target", "to")),
            Map.entry(EffectOp.NARRATE, List.of("text")),
            Map.entry(EffectOp.STATUS_ADD, List.of("target", "status", "duration")),
            Map.entry(EffectOp.STATUS_REMOVE, List.of("target", "status")),
            Map.entry(EffectOp.SET_NAME, List.of("target", "name")));

    private RuleLoader() {}

    public static List<Rule> load(String resource) {
        List<RawRule> raws = read(resource);

        List<Rule> rules = new ArrayList<>(raws.size());
        Set<String> ids = new HashSet<>();
        for (int i = 0; i < raws.size(); i++) {
            RawRule raw = raws.get(i);
            Rule rule = toRule(resource, i, raw);
            if (!ids.add(rule.id())) {
                throw new ContentException(resource, 0, "规则 id 重复: " + rule.id());
            }
            rules.add(rule);
        }
        return rules;
    }

    /**
     * 从索引文件加载一整套规则。
     * <p>
     * 索引形如：
     * <pre>
     * files:
     *   - combat.yaml
     *   - item.yaml
     * </pre>
     * 为什么用索引而不是扫描目录：打进 jar 之后目录不可枚举。
     * 好处是**加一个规则文件只改索引，不用改 Java**。
     * <p>
     * 跨文件的 id 也查重：两个文件写同一个 id，玩家会看到哪一条生效说不清。
     */
    public static List<Rule> loadSet(String indexResource) {
        List<String> files = readIndex(indexResource);
        if (files.isEmpty()) {
            throw new ContentException(indexResource, 0, "索引里没有任何规则文件");
        }

        String base = indexResource.substring(0, indexResource.lastIndexOf('/') + 1);
        List<Rule> all = new ArrayList<>();
        Set<String> ids = new HashSet<>();

        for (String file : files) {
            String resource = base + file;
            for (Rule rule : load(resource)) {
                if (!ids.add(rule.id())) {
                    throw new ContentException(resource, 0,
                            "规则 id 与其它文件重复: " + rule.id());
                }
                all.add(rule);
            }
        }
        return all;
    }

    private static List<String> readIndex(String resource) {
        try (InputStream in = RuleLoader.class.getResourceAsStream(resource)) {
            if (in == null) {
                throw new ContentException(resource, 0, "资源不存在（检查路径与 resources 目录）");
            }
            RuleIndex index = Yaml.MAPPER.readValue(in, RuleIndex.class);
            return (index == null || index.files() == null) ? List.of() : index.files();
        } catch (JsonProcessingException ex) {
            JsonLocation loc = ex.getLocation();
            throw new ContentException(resource,
                    loc == null ? 0 : loc.getLineNr(),
                    ex.getOriginalMessage(), ex);
        } catch (IOException ex) {
            throw new UncheckedIOException(ex);
        }
    }

    /** 索引文件的形状。 */
    record RuleIndex(List<String> files) {}

    private static List<RawRule> read(String resource) {
        try (InputStream in = RuleLoader.class.getResourceAsStream(resource)) {
            if (in == null) {
                throw new ContentException(resource, 0, "资源不存在（检查路径与 resources 目录）");
            }
            return Yaml.MAPPER.readValue(in, RULE_LIST);
        } catch (JsonProcessingException ex) {
            JsonLocation loc = ex.getLocation();
            throw new ContentException(resource,
                    loc == null ? 0 : loc.getLineNr(),
                    ex.getOriginalMessage(), ex);
        } catch (IOException ex) {
            throw new UncheckedIOException(ex);
        }
    }

    private static Rule toRule(String resource, int index, RawRule raw) {
        if (raw == null) {
            throw new ContentException(resource, 0, "第 " + (index + 1) + " 条规则是空的");
        }
        if (raw.id() == null || raw.id().isBlank()) {
            throw new ContentException(resource, 0, "第 " + (index + 1) + " 条规则缺少 id");
        }
        if (raw.action() == null || raw.action().isBlank()) {
            throw new ContentException(resource, 0, "规则 " + raw.id() + " 缺少 action");
        }

        Expr condition = (raw.condition() == null || raw.condition().isBlank())
                ? new Expr.Lit(Boolean.TRUE)
                : parseExpr(resource, raw.id(), "when", raw.condition());

        List<Rule.EffectSpec> effects = new ArrayList<>();
        if (raw.effects() != null) {
            for (int i = 0; i < raw.effects().size(); i++) {
                effects.add(toEffect(resource, raw.id(), i, raw.effects().get(i)));
            }
        }
        if (effects.isEmpty()) {
            throw new ContentException(resource, 0, "规则 " + raw.id() + " 没有任何 effects");
        }

        return new Rule(raw.id(), raw.action(), Boolean.TRUE.equals(raw.exclusive()),
                condition, effects);
    }

    private static Rule.EffectSpec toEffect(String resource, String ruleId, int index, Map<String, Object> raw) {
        if (raw == null) {
            throw new ContentException(resource, 0, "规则 " + ruleId + " 的第 " + (index + 1) + " 个效果是空的");
        }
        Object opValue = raw.get("op");
        if (!(opValue instanceof String op) || op.isBlank()) {
            throw new ContentException(resource, 0,
                    "规则 " + ruleId + " 的第 " + (index + 1) + " 个效果缺少 op");
        }

        Map<String, Expr> params = new LinkedHashMap<>();
        for (Map.Entry<String, Object> en : raw.entrySet()) {
            if ("op".equals(en.getKey())) continue;
            params.put(en.getKey(), toExpr(resource, ruleId, en.getKey(), en.getValue()));
        }

        List<String> required = REQUIRED_PARAMS.get(op);
        if (required == null) {
            throw new ContentException(resource, 0,
                    "规则 " + ruleId + " 的第 " + (index + 1) + " 个效果使用了未知 op: " + op);
        }
        for (String param : required) {
            if (!params.containsKey(param)) {
                throw new ContentException(resource, 0,
                        "规则 " + ruleId + " 的 " + op + " 缺少参数 " + param);
            }
        }

        return new Rule.EffectSpec(op, params);
    }

    /**
     * 效果参数的类型规则：
     * <ul>
     *   <li>以 {@code =} 开头的字符串 → 表达式（去掉 = 后解析）</li>
     *   <li>其它字符串 → 字面量，原样保留</li>
     *   <li>数字 / 布尔 → 字面量</li>
     * </ul>
     * <p>
     * 为什么要这个前缀：效果参数里既有"名字"（{@code key: hp}）又有"公式"
     * （{@code value: "= attr($target,'hp',0.0) - 6"}）。如果不加标记，
     * 要么把名字当表达式解析（报错），要么把写错的表达式当字符串（静默出错）。
     * <p>
     * {@code when} 不需要前缀——它的语法位置已经决定了它必须是布尔表达式。
     */
    private static Expr toExpr(String resource, String ruleId, String field, Object value) {
        try {
            return Exprs.fromYaml(value);
        } catch (ExprException ex) {
            throw new ContentException(resource, 0,
                    "规则 " + ruleId + " 的 " + field + " 表达式错误: " + ex.getMessage(), ex);
        }
    }

    private static Expr parseExpr(String resource, String ruleId, String field, String source) {
        try {
            return ExprParser.parse(source);
        } catch (ExprException ex) {
            throw new ContentException(resource, 0,
                    "规则 " + ruleId + " 的 " + field + " 表达式错误: " + ex.getMessage(), ex);
        }
    }

    /** YAML 里一条规则的原始形状，仅用于反序列化。 */
    record RawRule(String id,
                   String action,
                   Boolean exclusive,
                   @JsonProperty("when") String condition,
                   List<Map<String, Object>> effects) {

        RawRule {
            if (exclusive == null) exclusive = false;
        }
    }
}
