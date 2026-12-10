package com.textrpg.core.engine;

import com.textrpg.core.content.catalog.AiCatalog;
import com.textrpg.core.model.capability.CapabilityDef;
import com.textrpg.core.model.capability.CapabilitySet;
import com.textrpg.core.component.Entity;
import com.textrpg.core.component.Intent;
import com.textrpg.core.expr.EvalContext;
import com.textrpg.core.expr.ExprEvaluator;
import com.textrpg.core.model.world.World;

import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.Random;

/**
 * AI 导演：决定"谁该在什么时候行动、想做什么"。
 * <p>
 * 它**只产出 Intent**，不产生任何世界变化 —— 效果永远是 rules/ 的事。
 * 这样哥布林打你和打哥布林走的是同一条规则。
 * <p>
 * 时间模型：每个行动者身上记一个 {@code next_at}。时间往前走时，
 * 谁到点谁行动，行动完按 {@code speed} 属性重新排期。
 * <p>
 * 排序是 (时刻, id)：同一时刻按 id 决定先后，保证可复现。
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
        // 能力表由 TemplateLoader 统一加载后注入；AI 不读文件。
        this.capabilityDeriver = new CapabilityDeriver(capabilities, random);
    }

    public boolean isEmpty() {
        return catalog.isEmpty();
    }

    /** 扫描世界，把所有有 AI 定义的实体登记进队列。重置世界时调用。 */
    public void register(World world) {
        nextAt.clear();
        for (Entity entity : world.getAllEntity()) {
            if (catalog.goals(entity.prototype()).isEmpty()) continue;
            nextAt.put(entity.id(), speedOf(entity));
        }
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
     * 按 goals 顺序求值，第一条成立的胜出。目标先解析再求值，
     * 所以条件里可以直接读 {@code $target}。
     */
    public Optional<Intent> decide(World world, Entity actor) {
        for (AiCatalog.Goal goal : catalog.goals(actor.prototype())) {
            Entity target = resolveTarget(world, actor, goal.target());
            Intent intent = new Intent(actor, null, goal.action(), target);

            CapabilitySet caps = capabilityDeriver.derive(world, intent);
            EvalContext ctx = new EvalContext(world, intent, caps, random);
            if (evaluator.evalBool(goal.when(), ctx)) {
                return Optional.of(intent);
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

    /**
     * 目标选择。目前只支持"视野内最近的敌对"。
     * <p>
     * 敌对 = faction 不同且有血条。玩家和怪物都靠 faction 区分，不写死名字。
     */
    private Entity resolveTarget(World world, Entity actor, AiCatalog.TargetMode mode) {
        if (mode != AiCatalog.TargetMode.NEAREST) return null;

        Entity space = world.locationOf(actor).orElse(null);
        if (space == null || !world.hasGrid(space)) return null;

        double radius = actor.attr("sight_range", 3.0);
        Object faction = actor.attr("faction");

        Entity best = null;
        double bestDistance = Double.MAX_VALUE;
        for (Entity other : world.contents(space)) {
            if (other.id() == actor.id()) continue;
            if (!other.hasAttr("hp")) continue;
            if (other.hasAttr("dead")) continue;    // 不打尸体
            if (Objects.equals(other.attr("faction"), faction)) continue;

            double distance = world.distance(actor, other);
            if (distance < 0 || distance > radius) continue;
            if (distance < bestDistance) {
                bestDistance = distance;
                best = other;
            }
        }
        return best;
    }
}
