package com.textrpg.app;

import com.textrpg.core.engine.AiDirector;
import com.textrpg.console.ConsoleGame;
import com.textrpg.core.model.world.World;
import com.textrpg.core.component.Cell;
import com.textrpg.core.component.Change;
import com.textrpg.core.component.Entity;
import com.textrpg.core.component.Intent;
import com.textrpg.core.content.catalog.ActionCatalog;
import com.textrpg.core.model.action.ActionDef;
import com.textrpg.core.content.catalog.AiCatalog;
import com.textrpg.core.content.load.InstanceLoader;
import com.textrpg.core.model.action.ItemMode;
import com.textrpg.core.content.catalog.LabelCatalog;
import com.textrpg.core.content.catalog.SymbolCatalog;
import com.textrpg.core.content.catalog.StatusCatalog;
import com.textrpg.core.content.catalog.PrototypeCatalog;
import com.textrpg.core.content.load.TemplateLoader;
import com.textrpg.core.content.load.TerrainLoader;
import com.textrpg.core.model.capability.CapabilityDef;
import com.textrpg.core.engine.Applicator;
import com.textrpg.core.engine.ChangeRenderer;
import com.textrpg.core.engine.HandleResult;
import com.textrpg.core.model.rule.Rule;
import com.textrpg.core.engine.RuleEngine;
import com.textrpg.core.model.rule.RuleLoader;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Random;
import java.util.stream.Collectors;

/**
 * 一次游戏会话：世界 + 玩家 + 引擎 + 动作词表 + 状态表。
 * <p>
 * 这一层是"命令语义"的唯一实现。控制台（{@link ConsoleGame}）和 Web 壳都只负责
 * 把玩家输入转成 {@link #execute(String)}，再把返回的行显示出去。
 * <p>
 * 时间也只在这里推进：引擎保持"输入 Intent → 变更"的纯函数形状，
 * 由调用方决定"这一次花了多少时间"。
 */
public final class Session {

    private static final String ENTITIES_RESOURCE = "/content/world/district1/instance.yaml";
    private static final String RULES_RESOURCE = "/rules/index.yaml";
    private static final String TERRAIN_RESOURCE = "/content/world/district1/terrain.yaml";

    /** 提示类输出的统一前缀。玩家要能一眼分清"结果"和"提示"。 */
    private static final String TAG_HINT = "[提示]";
    private static final String TAG_EVENT = "[事件]";
    private static final String TAG_TIME = "[时间]";

    /** 气味实体在"有源"时每次推进都续到这个时长；源没了就让它自然到期。 */
    private static final int SCENT_SECONDS = 100;

    /** 八方向：dx, dy。格子原点在左上，y 向下。 */
    private static final Map<String, int[]> DIRECTIONS = Map.of(
            "北", new int[]{0, -1},
            "南", new int[]{0, 1},
            "西", new int[]{-1, 0},
            "东", new int[]{1, 0},
            "西北", new int[]{-1, -1},
            "东北", new int[]{1, -1},
            "西南", new int[]{-1, 1},
            "东南", new int[]{1, 1});

    private final ActionCatalog actions;
    private final StatusCatalog statuses;
    private final PrototypeCatalog prototypes;
    private final LabelCatalog labels;
    private final SymbolCatalog symbols;
    private final AiCatalog ai;
    private final List<CapabilityDef> capabilities;
    private final ChangeRenderer renderer;
    /** 为 null 表示这个会话不让 NPC 行动（单元测试用）。 */
    private final AiDirector director;

    private World world;
    private Entity player;
    private RuleEngine engine;
    private Applicator applicator;

    /** 玩家"正在路上"的移动：到 arriveAt 才真正落位。 */
    private PendingMove pendingMove;

    private record PendingMove(long arriveAt, Intent intent) {}

    /**
     * @param aiEnabled 是否让 NPC 按行动队列行动。
     *                  单元测试默认关（只关心自己触发的那一步），游戏入口传 true。
     */
    public Session(boolean aiEnabled) {
        // 模板只在这里读一次：Session 是模板的唯一入口。
        TemplateLoader.Templates templates = TemplateLoader.load();
        this.actions = templates.actions();
        this.statuses = templates.statuses();
        this.prototypes = templates.prototypes();
        this.labels = templates.labels();
        this.symbols = templates.symbols();
        this.ai = templates.ai();
        this.capabilities = templates.capabilities();

        this.renderer = new ChangeRenderer(this.labels);
        this.director = aiEnabled
                ? new AiDirector(ai, capabilities, new Random())
                : null;
        reset();
    }

    /** 默认不带 AI。 */
    public Session() {
        this(false);
    }

    /** 重建世界与引擎。界面上的"重置"按钮调这个。 */
    public void reset() {
        pendingMove = null;
        World freshWorld = new World();
        // 顺序：地形（连带地区）→ 实体。地形是底子，实体放上去时就能落进正确的槽。
        TerrainLoader.load(freshWorld, TERRAIN_RESOURCE, prototypes);
        InstanceLoader.load(freshWorld, ENTITIES_RESOURCE, prototypes);

        Entity freshPlayer = freshWorld.findByPrototype("player").stream().findFirst()
                .orElseThrow(() -> new IllegalStateException("世界里没有 prototype=player 的实体"));

        // 加载期不会走"移动"这条路径，所以在场状态要单独补一次。
        primeTerrainStatuses(freshWorld, freshWorld.locationOf(freshPlayer).orElse(null));

        List<Rule> rules = RuleLoader.loadSet(RULES_RESOURCE);
        // 词表与规则必须一致：规则用了没登记的动词，玩家会看到"没反应"，很难查。
        actions.requireKnown(rules.stream().map(Rule::action).distinct().toList());

        this.world = freshWorld;
        this.player = freshPlayer;
        this.engine = new RuleEngine(rules, capabilities);
        this.applicator = new Applicator(freshWorld, prototypes);
        if (director != null) {
            director.register(freshWorld);
        }
    }

    /**
     * 加载完成后给生物补上在场状态（在树下/在草丛里）。
     * <p>
     * 位置是对的（地形先于实体加载），但"进入地形"时的状态钩子只在移动时触发，
     * 加载期没有移动，所以这里只补状态、不动位置。
     */
    private void primeTerrainStatuses(World world, Entity district) {
        if (district == null) return;

        for (Entity entity : world.descendants(district)) {
            if (!entity.hasAttr("hp")) continue;

            Entity terrain = world.standingOn(entity).orElse(null);
            if (terrain == null) continue;

            for (String raw : String.valueOf(terrain.attr("enter_status", "")).split(",")) {
                String status = raw.trim();
                if (status.isEmpty()) continue;
                if (statuses.presence(status)) {
                    world.setEntityAttr(entity, status, true);
                }
            }
        }
    }

    /** 控制台/网页的提示行，由词表生成。 */
    public String help() {
        return "可用命令: " + actions.help();
    }

    /** 玩家可见的动作，供界面展示（含中文名与用法）。 */
    public List<ActionDef> commandDefs() {
        return actions.visible();
    }

    /**
     * 执行一条命令，返回要显示的行。
     * <p>
     * 不抛业务异常：未知动作、格式不对、找不到目标都变成一行提示文本。
     * <p>
     * 时间规则：**做成了事就花时间，什么都没做成就不会**。
     * 未知动作、找不到目标、参数不对都在推进之前返回。
     */
    public List<String> execute(String raw) {
        String line = (raw == null) ? "" : raw.trim();
        if (line.isEmpty()) {
            return List.of();
        }

        // 玩家倒下之后不再接受命令。死亡是终局，不提供"死了还能走"的半个状态。
        if (player.hasAttr("dead")) {
            return hint("你已经倒下了");
        }

        String[] parts = line.split("\\s+");

        ActionDef def = actions.find(parts[0]).orElse(null);
        if (def == null) {
            return hint("未知动作: " + parts[0] + "（可用: " + actions.keys() + "）");
        }

        // look 是只读的感知命令：它不产生任何 Change，所以不走规则管线。
        // rename 要带一个自由文本（新名字），Intent 没有装它的位置 ——
        // 为一个命令扩 Intent 不值得，所以也在这一层处理，但改变仍经 Applicator。
        if ("look".equals(def.key())) {
            return withTime(new ArrayList<>(look(parts)), def);
        }
        if ("inspect".equals(def.key())) {
            return withTime(new ArrayList<>(inspect(parts, Integer.MAX_VALUE)), def);
        }
        if ("rename".equals(def.key())) {
            return withTime(new ArrayList<>(rename(parts, def)), def);
        }

        int expected = def.tokenCount();
        int min = (def.itemMode() == ItemMode.OPTIONAL) ? expected - 1 : expected;
        if (parts.length < min || parts.length > expected) {
            return hint("用法: " + def.usage());
        }
        boolean hasItem = def.itemMode() != ItemMode.NONE && parts.length == expected;

        // 移动改为"预约"：现在只登记目的地与到达时刻，途中 AI 仍按旧位置判断。
        if ("move".equals(def.key())) {
            int[] direction = DIRECTIONS.get(parts[1]);
            if (direction == null) {
                return hint("方向只能是 北 / 南 / 东 / 西 / 东北 / 西北 / 东南 / 西南");
            }

            long cost = Math.max(1, Math.round(player.attr("speed", 5.0)));
            Intent move = new Intent(player, null, "move", null, Map.of(
                    "dx", (double) direction[0],
                    "dy", (double) direction[1]));
            pendingMove = new PendingMove(world.now() + cost, move);

            List<String> lines = new ArrayList<>(advanceTime((int) cost));
            if (pendingMove != null) {
                lines.addAll(finishPendingMove());
            }
            return lines;
        }

        int index = 1;
        Entity item = null;
        if (hasItem) {
            Lookup lookup = resolve(parts[index++], "物品");
            if (lookup.error() != null) return List.of(lookup.error());
            item = lookup.entity();

            // 指定的东西必须真的在手上：不然"attack 匕首 哥布林"就能用地上的匕首，
            // 甚至用背包里的 —— 动作说得越具体，越该检查前提。
            if (!isInHand(item)) {
                return List.of(item.name() + " 不在你手上");
            }
        }

        Entity target = null;
        if (def.needsTarget()) {
            Lookup lookup = resolve(parts[index], "目标");
            if (lookup.error() != null) return List.of(lookup.error());
            target = lookup.entity();
        }

        Intent intent = new Intent(player, item, def.key(), target);
        return withTime(runIntent(intent, true), def);
    }

    public World world() {
        return world;
    }

    public Entity player() {
        return player;
    }

    public StatusCatalog statuses() {
        return statuses;
    }

    /** 显示符号表；Web 视窗用它把原型画成字符。 */
    public SymbolCatalog symbols() {
        return symbols;
    }

    // ---------------- 时间 ----------------

    private List<String> withTime(List<String> lines, ActionDef def) {
        lines.addAll(advanceTime(def.cost()));
        return lines;
    }

    /**
     * 气味实体的生命周期：
     * <ul>
     *   <li>带 smell 的东西直接在地上 → 该格生成一个 scent（同格去重）；</li>
     *   <li>源还在 → 每次时间推进都续到 100 秒；</li>
     *   <li>源没了 → 不再续，让 scent 自然到期（到期由状态系统销毁）。</li>
     * </ul>
     * 每一格的气味互相独立：在不同格拿起放下会留下一片气味。
     */
    private void syncSmells() {
        if (world == null || applicator == null) return;

        Map<Long, Entity> scents = new HashMap<>();
        for (Entity e : world.getAllEntity()) {
            if (!"scent".equals(e.prototype())) continue;
            Entity space = world.locationOf(e).orElse(null);
            Cell cell = world.cellOf(e).orElse(null);
            if (space == null || cell == null) continue;
            scents.put(scentKey(space.id(), cell), e);
        }

        for (Entity source : world.getAllEntity()) {
            if (!source.hasAttr("smell")) continue;
            if (!world.isOnGround(source)) continue;

            Entity space = world.locationOf(source).orElse(null);
            Cell cell = world.cellOf(source).orElse(null);
            if (space == null || cell == null) continue;

            long key = scentKey(space.id(), cell);
            Entity scent = scents.get(key);

            if (scent == null) {
                applicator.apply(List.of(new Change.CreateEntity(
                        "scent", "气味", null, space, cell, Map.of())));
                scent = world.contents(space).stream()
                        .filter(e -> "scent".equals(e.prototype()))
                        .filter(e -> cell.equals(world.cellOf(e).orElse(null)))
                        .findFirst().orElse(null);
                if (scent == null) continue;
                scents.put(key, scent);
            }

            applicator.apply(List.of(new Change.StatusAdd(scent, "scent", SCENT_SECONDS)));
        }
    }

    /** (空间, 格) → 键；空间与坐标各占一段，避免碰撞。 */
    private static long scentKey(int spaceId, Cell cell) {
        return ((long) spaceId << 40) ^ ((long) cell.x() << 20) ^ cell.y();
    }

    /**
     * 推进时间，把刚到期的东西收拾掉；期间按行动队列让 NPC 行动。
     * <p>
     * 顺序：先走到"下一个 NPC 该行动的時刻"→ 让它行动 → 继续。
     * 所以玩家做一件 60 秒的事时，哥布林会在这 60 秒里动 12 次。
     * <p>
     * World 只负责"发现"谁过期了，真正的删除经由 Applicator ——
     * 定时器不能成为绕过唯一写入口的后门。
     */
    private List<String> advanceTime(int seconds) {
        if (seconds <= 0) return List.of();

        long deadline = world.now() + seconds;
        List<String> lines = new ArrayList<>();

        while (true) {
            Optional<AiDirector.Due> due = (director == null)
                    ? Optional.empty()
                    : director.due(world, deadline);

            long nextAi = due.map(AiDirector.Due::at).orElse(Long.MAX_VALUE);
            long nextMove = (pendingMove == null) ? Long.MAX_VALUE : pendingMove.arriveAt();
            long next = Math.min(nextAi, nextMove);

            if (next > deadline) {
                lines.addAll(advanceTo(deadline));
                break;
            }
            if (next > world.now()) {
                lines.addAll(advanceTo(next));
            }

            // 到达优先：同一时刻既到达又有 AI 行动时，玩家先落位
            if (pendingMove != null && pendingMove.arriveAt() <= world.now()) {
                lines.addAll(finishPendingMove());
                continue;
            }

            if (due.isPresent() && due.get().at() <= world.now()) {
                AiDirector.Due action = due.get();
                director.decide(world, action.actor())
                        .ifPresent(intent -> lines.addAll(
                                runIntent(intent, false, action.actor().name() + ":")));
                director.reschedule(action.actor(), world.now());
                continue;
            }

            if (next == Long.MAX_VALUE) {
                lines.addAll(advanceTo(deadline));
                break;
            }
        }

        // 动作完成后才结算气味：cook 的 30 秒里还没有"烤好的鱼"，
        // 所以狼不能在烹饪途中就闻到。
        syncSmells();
        return lines;
    }

    /** 到点了：执行预留的移动；死了或已被移出世界就放弃。 */
    private List<String> finishPendingMove() {
        PendingMove pending = pendingMove;
        pendingMove = null;
        if (pending == null) return List.of();

        Entity actor = pending.intent().actor();
        if (actor == null || world.findById(actor.id()).isEmpty() || actor.hasAttr("dead")) {
            return List.of();
        }
        return runIntent(pending.intent(), true);
    }

    /**
     * 把时钟推到 target，途中处理状态到期与周期触发。
     * <p>
     * 不能一次性 advance(delta) 了事：周期触发有自己的时刻，跳过去就漏了。
     * 所以按"下一个事件时刻"分段推进。
     */
    private List<String> advanceTo(long target) {
        List<String> lines = new ArrayList<>();

        while (true) {
            lines.addAll(runDueTicks());

            long now = world.now();
            if (now >= target) break;

            long next = earliestTickAt(target);
            long step = Math.min(target, next);
            if (step <= now) break;   // 防御：不应发生，发生就停止推进

            lines.addAll(stepClockTo(step));
        }
        return lines;
    }

    /** 推进到某个时刻，处理期间到期的状态。 */
    private List<String> stepClockTo(long target) {
        long delta = target - world.now();
        if (delta <= 0) return List.of();

        List<String> lines = new ArrayList<>();
        for (World.Expired expired : world.advance(delta)) {
            Entity entity = expired.entity();
            String name = entity.name();

            if (statuses.destroysOnExpire(expired.status())) {
                // 尸体到期：整个实体消失，而不是只去掉标记
                destroyWithContents(entity);
            } else {
                applicator.apply(List.of(
                        new Change.StatusRemove(entity, expired.status())));

                // 到期不只是"删标记"：内容可以挂一个动作来收拾残局
                String expireAction = statuses.expireAction(expired.status());
                if (expireAction != null) {
                    lines.addAll(runIntent(
                            new Intent(entity, null, expireAction, entity), false));
                }
            }
            lines.add(TAG_TIME + " " + name + " " + statuses.expiredText(expired.status()));
        }
        return lines;
    }

    /** 不晚于 limit 的最早周期时刻；没有则返回 limit。 */
    private long earliestTickAt(long limit) {
        long best = limit;
        for (Entity entity : world.getAllEntity()) {
            for (Map.Entry<String, Object> entry : entity.attrs().entrySet()) {
                if (!entry.getKey().endsWith(World.STATUS_NEXT_SUFFIX)) continue;
                if (!(entry.getValue() instanceof Number n)) continue;

                long at = n.longValue();
                if (at <= limit && at < best) best = at;
            }
        }
        return best;
    }

    /**
     * 跑所有到点的周期效果。
     * <p>
     * 周期由引擎调度，内容只提供一个动作名（statuses.yaml 的 tickAction）——
     * 这样"燃烧每 60 秒掉 1 血"是数据，不是 Java 分支。
     */
    private List<String> runDueTicks() {
        List<String> lines = new ArrayList<>();
        long now = world.now();

        for (Entity entity : world.getAllEntity()) {
            for (String key : new ArrayList<>(entity.attrs().keySet())) {
                if (!key.endsWith(World.STATUS_NEXT_SUFFIX)) continue;

                Object value = entity.attr(key);
                if (!(value instanceof Number n) || n.longValue() > now) continue;

                String status = key.substring(0, key.length() - World.STATUS_NEXT_SUFFIX.length());
                String action = statuses.tickAction(status);
                if (action != null) {
                    lines.addAll(runIntent(
                            new Intent(entity, null, action, entity), false, entity.name() + ":"));
                }

                // 触发过程中状态可能被移除（例如这一下打死了），那就不要再排期
                if (!entity.hasAttr(key)) continue;

                long every = statuses.every(status);
                if (every > 0) {
                    applicator.apply(List.of(
                            new Change.SetAttr(entity, key, (double) (now + every))));
                } else {
                    applicator.apply(List.of(new Change.RemoveAttr(entity, key)));
                }
            }
        }
        return lines;
    }

    /** 先清内容物再销毁：World 拒绝销毁还有东西的实体。 */
    private void destroyWithContents(Entity entity) {
        for (Entity child : world.contents(entity)) {
            destroyWithContents(child);
        }
        applicator.apply(List.of(new Change.Destroy(entity)));
    }

    /**
     * 跑一条 Intent：规则引擎算变更 → 逐条应用 → 逐条渲染。
     * <p>
     * 逐条而不是批量，是因为同一属性上的多条增量都显示最终值的话，
     * "→" 就不再是"这一条之后的结果"了。
     */
    private List<String> runIntent(Intent intent, boolean reportFailure) {
        return runIntent(intent, reportFailure, null);
    }

    /**
     * @param prefix 非空时给每一行加上前缀。NPC 的行动需要它，
     *               否则"玩家#2.hp -4"看不出是谁打的。
     */
    private List<String> runIntent(Intent intent, boolean reportFailure, String prefix) {
        HandleResult result = engine.handle(world, intent);
        String head = (prefix == null) ? "" : prefix + " ";

        List<String> lines = new ArrayList<>();
        if (!result.isOk() && reportFailure) {
            lines.add(head + TAG_HINT + " " + result.message());
        }
        for (Change change : result.changes()) {
            Spot before = (change instanceof Change.Move m) ? spotOf(m.target()) : null;

            applicator.apply(List.of(change));

            // 被地形挡住的移动会原地不动；别报一条"假装走了"的行
            if (change instanceof Change.Move m && before != null
                    && before.equals(spotOf(m.target()))) {
                continue;
            }

            // 带周期的状态要记下"下次什么时候触发"
            if (change instanceof Change.StatusAdd add) {
                long every = statuses.every(add.status());
                if (every > 0) {
                    applicator.apply(List.of(new Change.SetAttr(add.target(),
                            add.status() + World.STATUS_NEXT_SUFFIX,
                            (double) (world.now() + every))));
                }
            }

            for (String line : renderer.render(List.of(change))) {
                lines.add(head + line);
            }

            // 走进地形（草丛/水/树下）时，按地形给的状态上状态。
            // 放在渲染之后：先让玩家看到"你到了 (x,y)"，再说"在草丛里"。
            if (change instanceof Change.Move m && m.target().hasAttr("hp")) {
                lines.addAll(applyTerrainStatus(head, m.target()));
            }
        }
        // 任何一次伤害之后都要结算死亡：这是世界法则，不该由每条伤害规则各自处理
        for (String line : settleDeaths()) {
            lines.add(head + line);
        }
        return lines;
    }

    /**
     * 死亡结算：血量归零的实体标记为 {@code dead}，并钉住血量 0。
     * <p>
     * 为什么放在这里而不是写成规则：规则是"动作 → 效果"，而死亡是**任何**伤害
     * 都可能触发的后果。让每条伤害规则自己判断"这一下会不会打死"，既重复又容易漏。
     */
    private List<String> settleDeaths() {
        List<String> lines = new ArrayList<>();

        for (Entity entity : world.getAllEntity()) {
            if (entity.hasAttr("dead")) continue;
            if (!entity.hasAttr("hp")) continue;
            if (entity.attr("hp", 0.0) > 0) continue;

            applicator.apply(List.of(new Change.SetAttr(entity, "hp", 0.0)));
            applicator.apply(List.of(new Change.SetAttr(entity, "dead", true)));

            // 谁锁定了它，谁就立刻失去目标；否则复活后狼还在追同一个人
            clearHunters(entity);

            // 死者自己的狩猎状态也要收掉：尸体不该还挂着"狩猎"
            applicator.apply(List.of(
                    new Change.StatusRemove(entity, "hunting"),
                    new Change.StatusRemove(entity, "alert"),
                    new Change.RemoveAttr(entity, "prey_id"),
                    new Change.RemoveAttr(entity, "alert_x"),
                    new Change.RemoveAttr(entity, "alert_y")));

            if (entity.id() == player.id()) {
                lines.add(TAG_EVENT + " 你倒下了");
                lines.addAll(respawn());
            } else {
                // 先说后改：叙述用生前的名字
                lines.add(TAG_EVENT + " " + entity.name() + " 倒下了");
                applicator.apply(List.of(
                        new Change.SetName(entity, baseNameOf(entity) + "-尸体")));
                // 3600 秒后湮灭（"腐烂"的临时替代）
                applicator.apply(List.of(new Change.StatusAdd(entity, "corpse", 3600)));
            }
        }
        return lines;
    }

    /** 实体死亡时，所有锁定它的猎手立即处理：狼转警惕，其他猎手清空。 */
    private void clearHunters(Entity dead) {
        for (Entity hunter : new ArrayList<>(world.getAllEntity())) {
            if (hunter.id() == dead.id()) continue;

            Object raw = hunter.attr("prey_id");
            if (!(raw instanceof Number n) || n.intValue() != dead.id()) continue;

            boolean wolf = Boolean.TRUE.equals(hunter.attr("scent_attracted"))
                    && hunter.hasAttr("hunting");
            Cell cell = world.cellOf(hunter).orElse(null);

            if (wolf && cell != null) {
                // 猎物没了：先记住它，在附近警惕地找 300 秒
                applicator.apply(List.of(
                        new Change.StatusRemove(hunter, "hunting"),
                        new Change.StatusAdd(hunter, "alert", 300),
                        new Change.SetAttr(hunter, "scent_attracted", false),
                        new Change.SetAttr(hunter, "alert_x", (double) cell.x()),
                        new Change.SetAttr(hunter, "alert_y", (double) cell.y())));
            } else {
                applicator.apply(List.of(
                        new Change.StatusRemove(hunter, "hunting"),
                        new Change.StatusRemove(hunter, "alert"),
                        new Change.RemoveAttr(hunter, "prey_id")));
            }
        }
    }

    /**
     * 玩家在重生点复活。
     * <p>
     * 现在没有身份系统，所以不做"死了换一个角色"：直接回重生点、回满血、去掉 dead 标记。
     * 掉落的物品、丢失的记忆这些都等身份系统再说。
     */
    private List<String> respawn() {
        pendingMove = null;
        applicator.apply(List.of(new Change.RemoveAttr(player, "dead")));
        applicator.apply(List.of(new Change.SetAttr(
                player, "hp", player.attr("max_hp", 20.0))));

        List<String> lines = new ArrayList<>();
        Entity point = world.getAllEntity().stream()
                .filter(e -> Boolean.TRUE.equals(e.attr("respawn_point")))
                .findFirst()
                .orElse(null);

        if (point == null) {
            lines.add(TAG_EVENT + " 你醒了过来");
            return lines;
        }

        Entity space = world.locationOf(point).orElse(null);
        if (space != null) {
            Cell cell = world.cellOf(point).orElse(null);
            applicator.apply(List.of(new Change.Move(player, space, cell)));
            lines.add(TAG_EVENT + " 你在 " + point.name() + " 旁醒来");
        }
        return lines;
    }

    /** 去掉名字里的 #id 后缀。 */
    private static String baseNameOf(Entity entity) {
        String name = entity.name();
        int hash = name.lastIndexOf('#');
        return hash > 0 ? name.substring(0, hash) : name;
    }

    /**
     * 站在有 {@code enter_status} 的地形上时，把状态挂上去。
     * <p>
     * 这是数据驱动的：地形原型写 {@code enter_status: 在草丛里}，引擎照做，
     * 不用为每种地形写一条规则。
     */
    private List<String> applyTerrainStatus(String head, Entity entity) {
        Entity terrain = world.standingOn(entity).orElse(null);
        long seconds = terrain == null ? 0
                : terrain.attr("enter_status_seconds", 600.0).longValue();
        List<String> current = terrain == null
                ? List.of()
                : List.of(String.valueOf(terrain.attr("enter_status", "")).split(","))
                        .stream().map(String::trim).filter(s -> !s.isEmpty()).toList();

        List<String> lines = new ArrayList<>();

        // 先摘掉"已经不在此地"的在场状态。
        // 在场状态是位置事实，不是事件 —— 进出草丛/树下不需要提示，静默处理。
        for (String status : statuses.presenceKeys()) {
            if (current.contains(status)) continue;
            if (!Boolean.TRUE.equals(entity.attr(status))) continue;

            applicator.apply(List.of(new Change.StatusRemove(entity, status)));
        }

        // 再加上当前地形给的状态
        for (String status : current) {
            boolean presence = statuses.presence(status);
            if (presence && Boolean.TRUE.equals(entity.attr(status))) continue;

            long duration = presence ? 0 : seconds;
            Change add = new Change.StatusAdd(entity, status, duration);
            applicator.apply(List.of(add));

            long every = statuses.every(status);
            if (every > 0) {
                applicator.apply(List.of(new Change.SetAttr(entity,
                        status + World.STATUS_NEXT_SUFFIX, (double) (world.now() + every))));
            }

            // 在场状态不提示；限时状态（潮湿）照常报出来
            if (presence) continue;
            for (String line : renderer.render(List.of(add))) {
                lines.add(head + line);
            }
        }
        return lines;
    }

    /** 组成带 dx/dy 的 Intent。 */
    // ---------------- 感知 ----------------

    private List<String> look(String[] parts) {
        if (parts.length == 1) {
            return lookAround();
        }
        return inspect(parts, player.attr("view_range", 6.0).intValue());
    }

    /**
     * look 与 inspect 的唯一区别是距离：look 受视距限制，inspect 不限。
     * inspect 是开发者调试动作，正常游玩以后会禁用（现在先开放）。
     */
    private List<String> inspect(String[] parts, int maxDistance) {
        if (parts.length != 2) {
            return hint("用法: look [目标] / inspect <目标>");
        }

        Lookup lookup = resolve(parts[1], "目标");
        if (lookup.error() != null) {
            return List.of(lookup.error());
        }

        Entity target = lookup.entity();
        double distance = world.distance(player, target);
        if (maxDistance != Integer.MAX_VALUE && distance >= 0 && distance > maxDistance) {
            return hint("太远了（视距 " + maxDistance + "）");
        }
        return describe(target);
    }

    private List<String> lookAround() {
        List<String> lines = new ArrayList<>();

        Optional<Entity> location = world.locationOf(player);
        if (location.isEmpty()) {
            lines.add("你不在任何地方");
        } else {
            Entity space = location.get();
            lines.add("你在 " + space.name() + world.cellOf(player)
                    .map(c -> " (" + c.x() + "," + c.y() + ")")
                    .orElse(""));
        }

        int sight = player.attr("sight_range", 1.0).intValue();
        int view = player.attr("view_range", 4.0).intValue();

        List<Entity> near = new ArrayList<>();
        List<Entity> far = new ArrayList<>();
        Entity space = world.locationOf(player).orElse(null);
        for (Entity other : space == null ? List.<Entity>of() : world.descendants(space)) {
            if (other.id() == player.id()) continue;
            if (Boolean.TRUE.equals(other.attr("slot"))) continue;   // 槽不算"东西"
            if (Boolean.TRUE.equals(other.attr("terrain"))) continue; // 地形不列进附近/远处
            if (!world.isOnGround(other)) continue;                  // 身上带着的不在地图上

            double d = world.distance(player, other);
            if (d < 0 || d > Math.max(sight, view)) continue;   // 窗外的东西不列出来
            if (d <= sight) {
                near.add(other);
            } else {
                far.add(other);
            }
        }

        lines.add(near.isEmpty() ? "附近没有别的东西" : "附近: " + names(near));
        if (!far.isEmpty()) {
            lines.add("远处: " + far.stream()
                    .map(e -> e.name() + "(" + Math.round(world.distance(player, e)) + ")")
                    .collect(Collectors.joining("、")));
        }

        List<Entity> hand = new ArrayList<>();
        Entity bag = null;
        for (Entity carried : world.contents(player)) {
            if (Boolean.TRUE.equals(carried.attr("container"))) {
                bag = carried;
            } else {
                hand.add(carried);
            }
        }

        if (!hand.isEmpty()) {
            lines.add("身上: " + names(hand));
        }
        if (bag != null && !world.contents(bag).isEmpty()) {
            lines.add(bag.name() + " 里: " + names(world.contents(bag)));
        }
        return lines;
    }

    private List<String> describe(Entity entity) {
        List<String> lines = new ArrayList<>();
        lines.add(entity.name() + "（" + entity.prototype() + "）");

        // 狩猎锁定：让玩家能看出这只狼在追谁
        Object preyId = entity.attr("prey_id");
        if (preyId instanceof Number n) {
            Entity prey = world.findById(n.intValue()).orElse(null);
            if (prey != null) {
                double distance = world.distance(entity, prey);
                lines.add("  狩猎目标: " + prey.name()
                        + (distance >= 0 ? "（距离 " + (int) distance + "）" : ""));
            }
        }

        // 按属性名排序，输出稳定，方便测试和肉眼比对
        List<String> keys = new ArrayList<>(entity.attrs().keySet());
        keys.sort(String::compareTo);
        for (String key : keys) {
            // "_until" 是内部约定，玩家不该看到
            if (key.endsWith(World.STATUS_UNTIL_SUFFIX)) continue;
            // 状态单独成行，写得像人话
            if (statuses.isKnown(key) && Boolean.TRUE.equals(entity.attr(key))) continue;
            // 没有中文标签的字段是规则内部用的（break_*、grid_* 之类），不往玩家眼前摆
            if (labels.attr(key).equals(key)) continue;

            lines.add("  " + labels.attr(key) + " = " + ChangeRenderer.format(entity.attr(key)));
        }

        for (String key : keys) {
            if (statuses.isKnown(key) && Boolean.TRUE.equals(entity.attr(key))) {
                lines.add("  状态: " + statuses.label(key) + "（还剩 " + remaining(entity, key) + "）");
            }
        }

        List<Entity> inside = world.contents(entity);
        if (!inside.isEmpty()) {
            lines.add("  里面: " + names(inside));
        }

        if (entity.hasAttr("dead")) {
            lines.add("  （已经倒下了）");
        }
        return lines;
    }

    private String remaining(Entity entity, String status) {
        Object until = entity.attr(status + World.STATUS_UNTIL_SUFFIX);
        if (!(until instanceof Number n)) return "时长未知";

        long left = Math.max(0, n.longValue() - world.now());
        long minutes = left / 60;
        long seconds = left % 60;
        return minutes > 0 ? minutes + " 分 " + seconds + " 秒" : seconds + " 秒";
    }

    private List<String> rename(String[] parts, ActionDef def) {
        if (parts.length != 3) {
            return hint("用法: " + def.usage());
        }

        Lookup lookup = resolve(parts[1], "目标");
        if (lookup.error() != null) {
            return List.of(lookup.error());
        }

        String baseName = parts[2];
        if (baseName.contains("#")) {
            return hint("名字里不能有 #（# 后面是 id，由系统维护）");
        }

        Entity entity = lookup.entity();
        String before = entity.name();
        applicator.apply(List.of(new Change.SetName(entity, baseName)));
        // 旧名字要在 apply 之前记下来，否则渲染时读到的已经是新名字
        return List.of(before + " 改名为 " + entity.name());
    }

    private static List<String> hint(String message) {
        return List.of(TAG_HINT + " " + message);
    }

    /** 实体此刻在哪：空间 id + 格子。用来判断一次 MOVE 有没有真的动。 */
    private record Spot(int spaceId, Cell cell) {}

    private Spot spotOf(Entity entity) {
        return new Spot(world.locationOf(entity).map(Entity::id).orElse(-1),
                world.cellOf(entity).orElse(null));
    }

    private static String names(List<Entity> entities) {
        return entities.stream().map(Entity::name).collect(Collectors.joining("、"));
    }

    private record Lookup(Entity entity, String error) {}

    /** 拿在手上：被玩家直接带着，不是背包也不是塞在别处。 */
    private boolean isInHand(Entity item) {
        boolean carried = world.parentOf(item)
                .map(parent -> parent.id() == player.id())
                .orElse(false);
        return carried
                && !"bag".equals(item.attr("slot"))
                && !Boolean.TRUE.equals(item.attr("container"));
    }

    private Lookup resolve(String name, String what) {
        List<Entity> found = world.findByName(name);
        if (found.isEmpty()) {
            return new Lookup(null, TAG_HINT + " 找不到" + what + ": " + name);
        }
        if (found.size() > 1) {
            return new Lookup(null, TAG_HINT + " 有多样东西叫 " + name + "，请说得更具体");
        }
        return new Lookup(found.get(0), null);
    }
}
