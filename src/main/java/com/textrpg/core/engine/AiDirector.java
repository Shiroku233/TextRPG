package com.textrpg.core.engine;

import com.textrpg.core.content.catalog.AiCatalog;
import com.textrpg.core.model.action.ActionDef;
import com.textrpg.core.model.action.IntentParser;
import com.textrpg.core.model.capability.CapabilityDef;
import com.textrpg.core.model.capability.CapabilitySet;
import com.textrpg.core.component.Entity;
import com.textrpg.core.component.Intent;
import com.textrpg.core.expr.EvalContext;
import com.textrpg.core.expr.Expr;
import com.textrpg.core.expr.ExprEvaluator;
import com.textrpg.core.expr.ExprException;
import com.textrpg.core.model.world.Containers;
import com.textrpg.core.model.world.Stacks;
import com.textrpg.core.model.world.World;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Random;
import java.util.Set;

/**
 * AI 导演：决定“谁该在什么时候行动、想做什么”。
 * <p>
 * 行为配置只产出 Intent，不产生任何世界变化 —— 效果永远是 rules/ 的事。
 * <p>
 * 决策顺序：
 * <ol>
 *   <li>求值配置级 bind；</li>
 *   <li>逐条规则求值规则级 bind，再求值 when；</li>
 *   <li>第一条成立的规则，用 do 模板构造 Intent。</li>
 * </ol>
 * 查询和绑定全程只读；目标不再由 Java 里的固定模式决定。
 * <p>
 * 时间模型保持不变：每个行动者记 next_at，到点后按 speed 重新排期。
 */
public final class AiDirector {

    private final AiCatalog catalog;
    private final Random random;
    private final ExprEvaluator evaluator = new ExprEvaluator();
    private final CapabilityDeriver capabilityDeriver;

    /** 实体 id → 下次行动时刻。只放有 AI 定义的实体。 */
    private final Map<Integer, Long> nextAt = new HashMap<>();

    public AiDirector(AiCatalog catalog, List<CapabilityDef> capabilities, Random random) {
        this.catalog = catalog;
        this.random = random;
        this.capabilityDeriver = new CapabilityDeriver(capabilities, random);
    }

    public boolean isEmpty() {
        return catalog.isEmpty();
    }

    /** 扫描世界，把所有有 AI 定义的实体登记进队列。重置世界时调用。 */
    public void register(World world) {
        nextAt.clear();
        for (Entity entity : world.getAllEntity()) {
            if (catalog.profile(entity.prototype()) == null) continue;
            nextAt.put(entity.id(), speedOf(entity));
        }
    }

    /** 存档用：当前所有行动者的下次行动时刻。 */
    public Map<Integer, Long> snapshotSchedule() {
        return Map.copyOf(nextAt);
    }

    /** 读档用：覆盖排期（先 register 再覆盖）。 */
    public void restoreSchedule(Map<Integer, Long> schedule) {
        nextAt.clear();
        if (schedule != null) nextAt.putAll(schedule);
    }

    /** 一个到点的行动者。 */
    public record Due(Entity actor, long at) {}

    /** 找出 {@code limit} 之前最早该行动的实体；没有则空。 */
    public Optional<Due> due(World world, long limit) {
        Due best = null;

        for (Map.Entry<Integer, Long> entry : nextAt.entrySet()) {
            long at = entry.getValue();
            if (at > limit) continue;

            Entity actor = world.findById(entry.getKey()).orElse(null);
            if (actor == null) continue;            // 已经被销毁
            if (actor.hasAttr("dead")) continue;    // 尸体不会行动

            if (best == null
                    || at < best.at()
                    || (at == best.at() && actor.id() < best.actor().id())) {
                best = new Due(actor, at);
            }
        }
        return Optional.ofNullable(best);
    }

    /**
     * 决定这个实体此刻想做什么。
     * <p>
     * 配置级 bind 对本配置所有规则可见；规则级 bind 只对本规则可见。
     * 查询/绑定/条件全是只读的。
     */
    public Optional<Intent> decide(World world, Entity actor) {
        AiCatalog.Profile profile = catalog.profile(actor.prototype());
        if (profile == null) return Optional.empty();

        // 能力推导不需要真实目标：查询和条件只依赖 actor 与绑定。
        Intent probe = new Intent(actor, null, "", null);
        CapabilitySet caps = capabilityDeriver.derive(world, probe);

        Map<String, Object> profileValues = new LinkedHashMap<>();
        for (AiCatalog.Bind bind : profile.bind()) {
            profileValues.put(bind.name(), evalBind(world, actor, caps, profileValues, bind));
        }

        for (AiCatalog.Rule rule : profile.rules()) {
            Map<String, Object> values = new LinkedHashMap<>(profileValues);
            try {
                for (AiCatalog.Bind bind : rule.bind()) {
                    values.put(bind.name(), evalBind(world, actor, caps, values, bind));
                }
                EvalContext ctx = context(world, actor, caps, values);
                if (evaluator.evalBool(rule.when(), ctx)) {
                    return Optional.of(instantiate(world, actor, rule.template(), values));
                }
            } catch (ExprException ex) {
                throw new ExprException("AI 规则 " + rule.id() + " 求值失败: " + ex.getMessage(), 0, ex);
            }
        }
        return Optional.empty();
    }

    /** 行动完重新排期。speed 最小按 1 秒处理，避免时间原地打转。 */
    public void reschedule(Entity actor, long now) {
        nextAt.put(actor.id(), now + speedOf(actor));
    }

    /** 实体被销毁时把它移出队列。 */
    public void forget(Entity entity) {
        nextAt.remove(entity.id());
    }

    private static long speedOf(Entity entity) {
        double speed = entity.attr("speed", 5.0);
        return Math.max(1, Math.round(speed));
    }

    // ---------------- 求值 ----------------

    private EvalContext context(World world, Entity actor, CapabilitySet caps,
                                Map<String, Object> bindings) {
        Intent probe = new Intent(actor, null, "", null);
        return new EvalContext(world, probe, caps, random, null,
                entity -> capabilityDeriver.derive(world, entity), bindings);
    }

    private Object evalBind(World world, Entity actor, CapabilitySet caps,
                            Map<String, Object> bindings, AiCatalog.Bind bind) {
        EvalContext ctx = context(world, actor, caps, bindings);
        if (bind.isQuery()) {
            return evalQuery(world, ctx, bind.query());
        }
        return evaluator.eval(bind.expr(), ctx);
    }

    /**
     * 查询：scope 产出候选集合，where 过滤，order 排序，limit 截取。
     * <ul>
     *   <li>不写 limit：返回 List&lt;Entity&gt;（可能为空）；</li>
     *   <li>limit = 1：返回 Entity 或 null；</li>
     *   <li>limit &gt; 1：返回 List&lt;Entity&gt;。</li>
     * </ul>
     */
    private Object evalQuery(World world, EvalContext outer, AiCatalog.Query query) {
        Object scopeValue = evaluator.eval(query.scope(), outer);
        Map<Integer, Entity> unique = new LinkedHashMap<>();
        collectEntities(scopeValue, unique);

        List<Entity> filtered = new ArrayList<>();
        for (Entity candidate : unique.values()) {
            EvalContext candidateCtx = outer.withVariables(Map.of("it", candidate));
            if (evaluator.evalBool(query.where(), candidateCtx)) {
                filtered.add(candidate);
            }
        }

        List<Entity> ordered;
        if (query.order() == null) {
            ordered = filtered;
            ordered.sort(Comparator.comparingInt(Entity::id));
        } else {
            List<OrderedEntity> scored = new ArrayList<>(filtered.size());
            for (Entity candidate : filtered) {
                EvalContext candidateCtx = outer.withVariables(Map.of("it", candidate));
                Object evaluated = evaluator.eval(query.order(), candidateCtx);
                if (!(evaluated instanceof Number n)) {
                    throw new ExprException("查询 order 必须求值为数值", 0);
                }
                scored.add(new OrderedEntity(candidate, n.doubleValue()));
            }
            scored.sort(Comparator.comparingDouble(OrderedEntity::score)
                    .thenComparingInt(o -> o.entity().id()));
            ordered = new ArrayList<>(scored.size());
            for (OrderedEntity item : scored) ordered.add(item.entity());
        }

        if (query.limit() == null) {
            return List.copyOf(ordered);
        }
        if (query.limit() == 1) {
            return ordered.isEmpty() ? null : ordered.get(0);
        }
        int end = Math.min(query.limit(), ordered.size());
        return List.copyOf(ordered.subList(0, end));
    }

    private record OrderedEntity(Entity entity, double score) {}

    private static void collectEntities(Object scope, Map<Integer, Entity> out) {
        if (scope == null) return;
        if (scope instanceof Entity entity) {
            out.putIfAbsent(entity.id(), entity);
            return;
        }
        if (scope instanceof Iterable<?> iterable) {
            for (Object item : iterable) {
                if (item == null) continue;
                if (!(item instanceof Entity entity)) {
                    throw new ExprException("查询 scope 必须返回实体或实体集合，实际包含 "
                            + item.getClass().getSimpleName(), 0);
                }
                out.putIfAbsent(entity.id(), entity);
            }
            return;
        }
        throw new ExprException("查询 scope 必须返回实体或实体集合，实际是 "
                + scope.getClass().getSimpleName(), 0);
    }

    // ---------------- 意图模板 ----------------

    private Intent instantiate(World world, Entity actor, IntentParser.Parsed parsed,
                               Map<String, Object> bindings) {
        ActionDef def = parsed.action();
        Map<String, Object> slots = new LinkedHashMap<>();
        if (parsed.theme() != null) {
            Object value = resolveArg(world, def.theme(), parsed.theme(), bindings);
            if (value != null) {
                slots.put("theme", value);
            } else if (def.theme().required()) {
                throw new ExprException("动作 " + def.key() + " 的主题为空", 0);
            }
        }
        for (Map.Entry<String, IntentParser.Arg> entry : parsed.roles().entrySet()) {
            ActionDef.Slot slot = def.role(entry.getKey());
            Object value = resolveArg(world, slot, entry.getValue(), bindings);
            if (value != null) {
                slots.put(entry.getKey(), value);
            } else if (slot.required()) {
                throw new ExprException("动作 " + def.key() + " 的 " + entry.getKey() + " 为空", 0);
            }
        }
        Integer amount = resolveAmount(parsed.quantity(), bindings);
        if (amount == null && def.quantity() == ActionDef.QuantityMode.REQUIRED) {
            throw new ExprException("动作 " + def.key() + " 缺少数量", 0);
        }
        return def.createIntent(actor, slots, amount);
    }

    private Object resolveArg(World world, ActionDef.Slot slot, IntentParser.Arg arg,
                              Map<String, Object> bindings) {
        Object raw;
        boolean variable = arg.variable();
        if (variable) {
            if (!bindings.containsKey(arg.raw())) {
                throw new ExprException("未绑定变量: $" + arg.raw(), 0);
            }
            raw = bindings.get(arg.raw());
            if (raw == null) return null;
        } else {
            raw = arg.raw();
        }

        if (slot.type() == ActionDef.ValueType.TEXT) {
            if (!(raw instanceof String s)) {
                throw new ExprException("文本参数期望字符串，实际是 " + typeName(raw), 0);
            }
            return s;
        }
        if (slot.type() == ActionDef.ValueType.DIRECTION) {
            if (!(raw instanceof String s)) {
                throw new ExprException("方向参数期望字符串，实际是 " + typeName(raw), 0);
            }
            return s;
        }

        Entity entity;
        if (variable) {
            if (!(raw instanceof Entity e)) {
                throw new ExprException("实体参数期望实体，实际是 " + typeName(raw), 0);
            }
            entity = e;
        } else {
            entity = resolveLiteralEntity(world, String.valueOf(raw));
        }

        boolean accepted = switch (slot.type()) {
            case ITEM -> Stacks.isItemLike(entity);
            case CONTAINER -> Containers.isContainer(entity) && !Stacks.isStack(entity);
            case CREATURE -> entity.hasAttr("hp");
            case ENTITY -> true;
            default -> true;
        };
        if (!accepted) {
            throw new ExprException("目标 " + entity.name() + " 类型不匹配: " + slot.type(), 0);
        }
        return entity;
    }

    private Entity resolveLiteralEntity(World world, String name) {
        List<Entity> found = world.findByName(name).stream()
                .filter(e -> !Containers.isIntrinsic(e))
                .filter(e -> !Stacks.isStackChild(world, e))
                .toList();
        if (found.isEmpty()) {
            throw new ExprException("找不到实体: " + name, 0);
        }
        if (found.size() > 1) {
            throw new ExprException("实体名有歧义: " + name, 0);
        }
        return found.get(0);
    }

    private Integer resolveAmount(IntentParser.Arg arg, Map<String, Object> bindings) {
        if (arg == null) return null;
        if (!arg.variable()) {
            try {
                int literal = Integer.parseInt(arg.raw().trim());
                if (literal <= 0) {
                    throw new ExprException("数量必须是正整数", 0);
                }
                return literal;
            } catch (NumberFormatException ex) {
                throw new ExprException("数量必须是正整数，实际是 " + arg.raw(), 0, ex);
            }
        }

        if (!bindings.containsKey(arg.raw())) {
            throw new ExprException("未绑定变量: $" + arg.raw(), 0);
        }
        Object raw = bindings.get(arg.raw());
        if (raw == null) return null;
        if (!(raw instanceof Number n)) {
            throw new ExprException("数量期望数值，实际是 " + typeName(raw), 0);
        }
        double value = n.doubleValue();
        int amount = n.intValue();
        if (amount <= 0 || Math.abs(value - amount) > 1e-9) {
            throw new ExprException("数量必须是正整数", 0);
        }
        return amount;
    }

    private static String typeName(Object value) {
        if (value == null) return "null";
        if (value instanceof Number) return "数值";
        if (value instanceof Boolean) return "布尔";
        if (value instanceof String) return "字符串";
        if (value instanceof Entity) return "实体";
        return value.getClass().getSimpleName();
    }
}
