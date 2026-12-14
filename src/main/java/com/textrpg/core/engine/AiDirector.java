package com.textrpg.core.engine;

import com.textrpg.core.content.catalog.AiCatalog;
import com.textrpg.core.model.capability.CapabilityDef;
import com.textrpg.core.model.capability.CapabilitySet;
import com.textrpg.core.component.Cell;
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
        if (mode == AiCatalog.TargetMode.PREY) {
            return lockedPrey(world, actor);
        }
        if (mode == AiCatalog.TargetMode.SMELL_PREY) {
            return smellPrey(world, actor);
        }
        if (mode == AiCatalog.TargetMode.AREA_NEAREST) {
            return areaNearest(world, actor);
        }
        if (mode != AiCatalog.TargetMode.NEAREST) return null;

        Entity space = world.locationOf(actor).orElse(null);
        if (space == null || !world.hasGrid(space)) return null;

        double radius = actor.attr("sight_range", 3.0);
        Object faction = actor.attr("faction");

        Entity best = null;
        double bestDistance = Double.MAX_VALUE;
        for (Entity other : world.descendants(space)) {
            if (other.id() == actor.id()) continue;
            if (!other.hasAttr("hp")) continue;
            if (other.hasAttr("dead")) continue;    // 不打尸体
            if (concealed(world, other)) continue;  // 躲在树洞里看不见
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

    /** 狩猎锁定的猎物：按 prey_id 查，死了或不在同一空间就视为没有。 */
    private Entity lockedPrey(World world, Entity actor) {
        Object raw = actor.attr("prey_id");
        if (!(raw instanceof Number n)) return null;

        Entity prey = world.findById(n.intValue()).orElse(null);
        if (prey == null) return null;
        if (!prey.hasAttr("hp") || prey.hasAttr("dead")) return null;
        if (concealed(world, prey)) return null;
        if (!Objects.equals(world.locationOf(prey).orElse(null),
                world.locationOf(actor).orElse(null))) {
            return null;
        }
        return prey;
    }

    /**
     * 闻到气味后的猎物选择：最近的 scent → 离它最近的生物（排除自己、同类、尸体）。
     */
    private Entity smellPrey(World world, Entity actor) {
        Entity space = world.locationOf(actor).orElse(null);
        if (space == null || !world.hasGrid(space)) return null;

        double radius = actor.attr("smell_radius", 10.0);

        Entity scent = null;
        Cell scentCell = null;
        double bestScent = Double.MAX_VALUE;
        for (Entity other : world.descendants(space)) {
            if (!Boolean.TRUE.equals(other.attr("scent"))) continue;
            double distance = world.distance(actor, other);
            if (distance < 0 || distance > radius) continue;
            if (distance < bestScent) {
                bestScent = distance;
                scent = other;
                scentCell = world.cellOf(other).orElse(null);
            }
        }
        if (scent == null || scentCell == null) return null;

        Entity best = null;
        double bestDistance = Double.MAX_VALUE;
        for (Entity other : world.descendants(space)) {
            if (other.id() == actor.id()) continue;
            if (!other.hasAttr("hp") || other.hasAttr("dead")) continue;
            if (concealed(world, other)) continue;
            if (Objects.equals(other.prototype(), actor.prototype())) continue;

            Cell cell = world.cellOf(other).orElse(null);
            if (cell == null) continue;

            double distance = Math.max(Math.abs(cell.x() - scentCell.x()),
                    Math.abs(cell.y() - scentCell.y()));
            if (distance < bestDistance) {
                bestDistance = distance;
                best = other;
            }
        }
        return best;
    }

    /** 警惕区域内的目标：锚点 11×11（距离 ≤ 5）内最近的 human / animal。 */
    private Entity areaNearest(World world, Entity actor) {
        Entity space = world.locationOf(actor).orElse(null);
        Cell center = alertCenter(actor);
        if (space == null || center == null) return null;

        Entity best = null;
        double bestDistance = Double.MAX_VALUE;
        for (Entity other : world.descendants(space)) {
            if (other.id() == actor.id()) continue;
            if (!other.hasAttr("hp") || other.hasAttr("dead")) continue;
            if (concealed(world, other)) continue;

            String faction = String.valueOf(other.attr("faction"));
            if (!"human".equals(faction) && !"animal".equals(faction)) continue;

            Cell cell = world.cellOf(other).orElse(null);
            if (cell == null) continue;
            if (Math.max(Math.abs(cell.x() - center.x()), Math.abs(cell.y() - center.y())) > 5) {
                continue;
            }

            double distance = world.distance(actor, other);
            if (distance >= 0 && distance < bestDistance) {
                bestDistance = distance;
                best = other;
            }
        }
        return best;
    }

    private static Cell alertCenter(Entity actor) {
        Object x = actor.attr("alert_x");
        Object y = actor.attr("alert_y");
        if (!(x instanceof Number nx) || !(y instanceof Number ny)) return null;
        return new Cell(nx.intValue(), ny.intValue());
    }

    /** 躲在"树洞"槽里：AI 看不见，也不能隔着洞打。 */
    private static boolean concealed(World world, Entity entity) {
        Entity parent = world.parentOf(entity).orElse(null);
        return parent != null
                && Boolean.TRUE.equals(parent.attr("slot"))
                && "树洞".equals(parent.attr("slot_name"));
    }
}
