package com.textrpg.app;

import com.textrpg.core.engine.AiDirector;
import com.textrpg.console.ConsoleGame;
import com.textrpg.core.model.world.Containers;
import com.textrpg.core.model.world.World;
import com.textrpg.core.component.Cell;
import com.textrpg.core.component.Change;
import com.textrpg.core.component.Entity;
import com.textrpg.core.component.Intent;
import com.textrpg.core.content.catalog.ActionCatalog;
import com.textrpg.core.model.action.ActionDef;
import com.textrpg.core.model.action.IntentParser;
import com.textrpg.core.model.world.Stacks;
import com.textrpg.core.content.catalog.AiCatalog;
import com.textrpg.core.content.catalog.GoalCatalog;
import com.textrpg.core.content.catalog.LootCatalog;
import com.textrpg.core.expr.EvalContext;
import com.textrpg.core.expr.ExprEvaluator;
import com.textrpg.core.model.capability.CapabilitySet;
import com.textrpg.core.content.load.BodyContainers;
import com.textrpg.core.content.load.InstanceLoader;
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
import java.util.LinkedHashMap;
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

    /** 标记：这个存档/世界已经做过一次堆叠初始整理；之后显式拆堆不会被读档合并。 */
    private static final String STACK_LAYOUT_ATTR = "stack_layout_v1";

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
    private final GoalCatalog goals;
    private final LootCatalog loot;
    private final ChangeRenderer renderer;
    private final ExprEvaluator goalEvaluator = new ExprEvaluator();
    private final Random goalRandom = new Random(0);
    private final List<GoalState> newlyCompleted = new ArrayList<>();
    /** 为 null 表示这个会话不让 NPC 行动（单元测试用）。 */
    private final AiDirector director;

    private World world;
    private Entity player;
    private RuleEngine engine;
    private Applicator applicator;
    /** 掉落随机流的根种子；随存档保存。 */
    private long worldSeed;

    /** 玩家"正在路上"的移动：到 arriveAt 才真正落位。 */
    private PendingMove pendingMove;

    private record PendingMove(long arriveAt, Intent intent) {}

    /**
     * @param aiEnabled 是否让 NPC 按行动队列行动。
     *                  单元测试默认关（只关心自己触发的那一步），游戏入口传 true。
     */
    public Session(boolean aiEnabled) {
        this(aiEnabled, new Random().nextLong());
    }

    /** 固定世界种子，供测试与可复现回放使用。 */
    public Session(boolean aiEnabled, long worldSeed) {
        // 模板只在这里读一次：Session 是模板的唯一入口。
        TemplateLoader.Templates templates = TemplateLoader.load();
        this.actions = templates.actions();
        this.statuses = templates.statuses();
        this.prototypes = templates.prototypes();
        this.labels = templates.labels();
        this.symbols = templates.symbols();
        this.ai = templates.ai();
        this.capabilities = templates.capabilities();
        this.goals = templates.goals();
        this.loot = templates.loot();
        this.worldSeed = worldSeed;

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

    public long worldSeed() {
        return worldSeed;
    }

    // ---------------- 里程碑 ----------------

    /** 界面用的里程碑状态。done 来自玩家身上的 {@code goal_<id>} 属性。 */
    public record GoalState(String id, String title, String hint, boolean done) {}

    /** 当前全部里程碑（含未完成）。 */
    public List<GoalState> goalStates() {
        List<GoalState> out = new ArrayList<>();
        for (GoalCatalog.Goal goal : goals.all()) {
            boolean done = Boolean.TRUE.equals(player.attr("goal_" + goal.id()));
            out.add(new GoalState(goal.id(), goal.title(), goal.hint(), done));
        }
        return out;
    }

    /** 取出"自上次调用以来新达成"的里程碑；Web/控制台用它补一行提示。 */
    public List<GoalState> drainNewlyCompletedGoals() {
        List<GoalState> out = List.copyOf(newlyCompleted);
        newlyCompleted.clear();
        return out;
    }

    /** 每次命令后检查里程碑；条件成立就永久打勾（写入玩家属性，自动进存档）。 */
    private void updateGoals() {
        if (player == null || goals.isEmpty()) return;

        Intent intent = new Intent(player, null, "goal", null);
        EvalContext ctx = new EvalContext(world, intent, new CapabilitySet(), goalRandom, player);

        for (GoalCatalog.Goal goal : goals.all()) {
            String key = "goal_" + goal.id();
            if (Boolean.TRUE.equals(player.attr(key))) continue;

            if (goalEvaluator.evalBool(goal.when(), ctx)) {
                applicator.apply(List.of(new Change.SetAttr(player, key, true)));
                newlyCompleted.add(new GoalState(goal.id(), goal.title(), goal.hint(), true));
            }
        }
    }

    // ---------------- 存档 / 读档 ----------------

    /** 把当前世界打包成存档（只含运行时状态，不含模板与规则）。 */
    public SaveGame snapshot() {
        if (world == null) {
            throw new SaveException("世界还没准备好");
        }

        List<SaveGame.SavedEntity> entities = new ArrayList<>();
        List<SaveGame.SavedLink> parents = new ArrayList<>();
        List<SaveGame.SavedCell> cells = new ArrayList<>();

        for (Entity e : world.getAllEntity()) {
            entities.add(new SaveGame.SavedEntity(
                    e.id(), e.prototype(), e.name(), new LinkedHashMap<>(e.attrs())));

            world.parentOf(e).ifPresent(parent ->
                    parents.add(new SaveGame.SavedLink(e.id(), parent.id())));
            world.directCellOf(e).ifPresent(cell ->
                    cells.add(new SaveGame.SavedCell(e.id(), cell.x(), cell.y())));
        }

        Map<Integer, Long> nextAt = (director == null)
                ? Map.of()
                : director.snapshotSchedule();

        return new SaveGame(SaveService.SCHEMA_VERSION, SaveService.GAME_VERSION,
                world.now(), player.id(), world.nextId(), world.nextTerrainId(),
                nextAt, entities, parents, cells, worldSeed);
    }

    /** 用存档替换当前世界。任何校验失败都在替换字段之前抛出。 */
    public void restore(SaveGame save) {
        if (save == null) {
            throw new SaveException("存档是空的");
        }
        if (save.entities() == null || save.entities().isEmpty()) {
            throw new SaveException("存档里没有实体");
        }

        World fresh = new World();
        int maxNormal = 0;
        int maxTerrain = 0;
        for (SaveGame.SavedEntity saved : save.entities()) {
            if (saved.id() >= 1_000_000) maxTerrain = Math.max(maxTerrain, saved.id());
            else maxNormal = Math.max(maxNormal, saved.id());
        }
        fresh.restoreCounters(Math.max(save.nextId(), maxNormal + 1),
                Math.max(save.nextTerrainId(), maxTerrain + 1));
        fresh.restoreClock(save.time());

        Map<Integer, Entity> byId = new HashMap<>();
        for (SaveGame.SavedEntity saved : save.entities()) {
            if (saved.prototype() == null || !prototypes.has(saved.prototype())) {
                throw new SaveException("存档里的原型不存在: " + saved.prototype()
                        + "（" + saved.name() + "）");
            }
            Entity e = fresh.restoreEntity(saved.id(), migrateLegacyName(saved.name()), saved.prototype());
            if (saved.attrs() != null) {
                for (Map.Entry<String, Object> entry : saved.attrs().entrySet()) {
                    e.setAttr(entry.getKey(), normalizeAttr(entry.getValue()));
                }
            }
            // 模板新增的属性（如 body_container / loot_table / equippable）对旧存档补默认值；
            // 存档里已有的值永远优先。
            for (Map.Entry<String, Object> entry : prototypes.defaults(saved.prototype()).entrySet()) {
                if (!e.hasAttr(entry.getKey())) {
                    e.setAttr(entry.getKey(), normalizeAttr(entry.getValue()));
                }
            }
            byId.put(e.id(), e);
        }

        Map<Integer, Integer> parentIds = new HashMap<>();
        if (save.parents() != null) {
            for (SaveGame.SavedLink link : save.parents()) {
                parentIds.put(link.child(), link.parent());
            }
        }
        Map<Integer, Cell> cellMap = new HashMap<>();
        if (save.cells() != null) {
            for (SaveGame.SavedCell cell : save.cells()) {
                cellMap.put(cell.entity(), new Cell(cell.x(), cell.y()));
            }
        }

        for (Entity e : fresh.getAllEntity()) {
            Integer parentId = parentIds.get(e.id());
            Entity parent = null;
            if (parentId != null) {
                parent = byId.get(parentId);
                if (parent == null) {
                    throw new SaveException("存档损坏：实体 " + e.id()
                            + " 的父实体 " + parentId + " 不存在");
                }
            }

            Cell cell = cellMap.get(e.id());
            if (parent == null && cell != null) {
                throw new SaveException("存档损坏：实体 " + e.id() + " 有坐标却没有父实体");
            }
            fresh.restorePlacement(e, parent, cell);
        }

        Entity freshPlayer = fresh.findById(save.playerId())
                .orElseThrow(() -> new SaveException(
                        "存档损坏：找不到玩家实体 " + save.playerId()));

        // 旧存档（schema v1）没有本体容器、装备标记和尸体容器。
        // 先补本体容器，再把旧的 slot: hand / worn 语义搬进新模型。
        try {
            for (Entity entity : new ArrayList<>(fresh.getAllEntity())) {
                BodyContainers.ensure(fresh, entity, prototypes);
            }
        } catch (IllegalArgumentException ex) {
            throw new SaveException("存档内容与当前本体容器原型不兼容: " + ex.getMessage(), ex);
        }
        migrateLegacyContainers(fresh);

        try {
            boolean layoutReady = Boolean.TRUE.equals(freshPlayer.attr(STACK_LAYOUT_ATTR));
            if (!layoutReady) {
                // 旧存档没有堆叠体：只整理散落物品；如果已有堆叠体则视为
                // 已完成整理，保留显式拆堆后的散落单件。
                if (!Stacks.hasAnyStack(fresh)) {
                    Stacks.groupLooseItems(fresh);
                }
                fresh.setEntityAttr(freshPlayer, STACK_LAYOUT_ATTR, true);
            }
            Stacks.validate(fresh);
        } catch (IllegalArgumentException ex) {
            throw new SaveException("存档堆叠数据损坏: " + ex.getMessage(), ex);
        }

        List<Rule> rules = RuleLoader.loadSet(RULES_RESOURCE);
        actions.requireKnown(rules.stream().map(Rule::action).distinct().toList());

        RuleEngine freshEngine = new RuleEngine(rules, capabilities);
        Applicator freshApplicator = new Applicator(fresh, prototypes);

        // 全部校验通过，才替换字段
        this.world = fresh;
        this.player = freshPlayer;
        this.engine = freshEngine;
        this.applicator = freshApplicator;
        this.worldSeed = save.worldSeed();
        this.pendingMove = null;

        if (director != null) {
            director.register(fresh);
            if (save.aiNextAt() != null && !save.aiNextAt().isEmpty()) {
                director.restoreSchedule(save.aiNextAt());
            }
        }

        // 旧存档可能还没有里程碑状态：读档时按当前世界补算一次，
        // 但不把"读档时的补算"当成新达成来提示。
        updateGoals();
        newlyCompleted.clear();
    }

    /**
     * 旧档语义迁移：
     * <ul>
     *   <li>直接挂在生物身上的 {@code slot: hand} 物品移入手部容器；</li>
     *   <li>{@code slot: worn} 的容器转为已装备（equipped: true）；</li>
     *   <li>没有容器标记的旧尸体补成可搜刮尸体容器。</li>
     * </ul>
     * 对已经是新格式的存档，这些操作是幂等的。
     */
    private void migrateLegacyContainers(World world) {
        for (Entity entity : new ArrayList<>(world.getAllEntity())) {
            Object slotAttr = entity.attr("slot");
            if ("hand".equals(slotAttr)) {
                Entity parent = world.parentOf(entity).orElse(null);
                if (parent != null) {
                    Entity hand = Containers.handOf(world, parent);
                    if (hand != null && hand.id() != parent.id()) {
                        world.move(entity, hand);
                    } else if (hand != null) {
                        // 没有本体容器的旧夹具/旧世界：保持直接挂在生物身上，
                        // Containers.inHand 的兼容分支会把它视为手持。
                    }
                }
                world.removeEntityAttr(entity, "slot");
            } else if ("worn".equals(slotAttr) && Containers.isContainer(entity)) {
                world.setEntityAttr(entity, "equipped", true);
                world.removeEntityAttr(entity, "slot");
            }
        }

        for (Entity entity : world.getAllEntity()) {
            if (!entity.hasAttr("dead") || !entity.hasAttr("hp")) continue;
            if (!Containers.isContainer(entity)) {
                world.setEntityAttr(entity, "container", true);
            }
            world.setEntityAttr(entity, "lootable", true);
            if (!entity.hasAttr("capacity")) {
                world.setEntityAttr(entity,
                        "capacity", entity.attr("corpse_capacity", 10.0));
            }
            if (!entity.hasAttr("capacity_mode")) {
                world.setEntityAttr(entity, "capacity_mode", "mass");
            }
        }
    }

    /** JSON 里的数字一律是 Number，读档时统一回 Double。 */
    private static Object normalizeAttr(Object value) {
        return (value instanceof Number n) ? (Object) n.doubleValue() : value;
    }

    /**
     * 旧存档允许名字里带 "-"（例如 "哥布林-尸体"）。
     * 名字规则仍保留“基础名不含 ASCII 连字符”，所以读档时把旧名字迁移掉：
     * "-尸体" → "（尸体）"，其余 "-" → 全角 "－"。
     */
    private static String migrateLegacyName(String name) {
        if (name == null || !name.contains("-")) return name;
        int hash = name.lastIndexOf('#');
        String base = hash > 0 ? name.substring(0, hash) : name;
        String suffix = hash > 0 ? name.substring(hash) : "";
        base = base.replace("-尸体", "（尸体）").replace('-', '－');
        return base + suffix;
    }

    /** 重建世界与引擎。界面上的"重置"按钮调这个。 */
    public void reset() {
        pendingMove = null;
        newlyCompleted.clear();
        World freshWorld = new World();
        // 顺序：地形（连带地区）→ 实体。地形是底子，实体放上去时就能落进正确的槽。
        TerrainLoader.load(freshWorld, TERRAIN_RESOURCE, prototypes);
        InstanceLoader.load(freshWorld, ENTITIES_RESOURCE, prototypes);

        Entity freshPlayer = freshWorld.findByPrototype("player").stream().findFirst()
                .orElseThrow(() -> new IllegalStateException("世界里没有 prototype=player 的实体"));

        // 初始化时把散落的可堆叠物品整理成堆叠体；此后只做针对性整理，
        // 显式拆出来的堆叠关系不会被下一次读档或动作合并。
        Stacks.groupLooseItems(freshWorld);
        Stacks.validate(freshWorld);
        freshWorld.setEntityAttr(freshPlayer, STACK_LAYOUT_ATTR, true);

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
        List<String> lines = new ArrayList<>(executeInternal(raw));
        updateGoals();
        return lines;
    }

    private List<String> executeInternal(String raw) {
        String line = (raw == null) ? "" : raw.trim();
        if (line.isEmpty()) {
            return List.of();
        }

        // 玩家倒下之后不再接受命令。死亡是终局，不提供"死了还能走"的半个状态。
        if (player.hasAttr("dead")) {
            return hint("你已经倒下了");
        }

        IntentParser.Parsed parsed;
        try {
            parsed = IntentParser.parse(actions, line, false);
        } catch (IntentParser.CommandSyntaxException ex) {
            return hint(ex.getMessage());
        }
        ActionDef def = parsed.action();

        // inspect 是开发者模式能力：没有 dev_mode 时先拒绝，不解析目标。
        if ("inspect".equals(def.key())
                && !Boolean.TRUE.equals(player.attr("dev_mode"))) {
            return hint("条件不满足");
        }

        Map<String, Object> values;
        Integer amount;
        try {
            values = resolveParsed(def, parsed);
            amount = resolveQuantity(parsed.quantity());
            validateAmount(def, values, amount);
        } catch (PlayerInputException ex) {
            return hint(ex.getMessage());
        }

        // look / inspect 是只读观察，不产生世界变化。
        if ("look".equals(def.key())) {
            Entity target = (Entity) values.get("theme");
            List<String> lines;
            if (target == null) {
                lines = lookAround();
            } else {
                int view = player.attr("view_range", 6.0).intValue();
                double distance = world.distance(player, target);
                if (distance >= 0 && distance > view) {
                    lines = hint("太远了（视距 " + view + "）");
                } else {
                    lines = describe(target);
                }
            }
            return withTime(new ArrayList<>(lines), def);
        }
        if ("inspect".equals(def.key())) {
            return withTime(new ArrayList<>(describe((Entity) values.get("theme"))), def);
        }

        // 命名和移动仍是执行器层的特殊动作，但入参已经从通用语法解析出来，
        // 不再在这里拆字符串或猜每个动作的命令形状。
        if ("rename".equals(def.key())) {
            return withTime(new ArrayList<>(rename((Entity) values.get("theme"),
                    (String) values.get("to"))), def);
        }
        if ("move".equals(def.key())) {
            String directionName = (String) values.get("theme");
            int[] direction = (directionName == null) ? null : DIRECTIONS.get(directionName);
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

        // 搜刮是引擎层的组合动作：遍历容器的直接内容物，实际转移仍走
        // take / bag 的规则，所以容量与访问判断只有一份。
        if ("loot".equals(def.key())) {
            return withTime(new ArrayList<>(lootContainer((Entity) values.get("theme"))), def);
        }
        if ("split".equals(def.key())) {
            return withTime(new ArrayList<>(splitStack((Entity) values.get("theme"), amount)), def);
        }

        Intent intent = def.createIntent(player, values, amount);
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

            if (statuses.spillsOnExpire(expired.status())) {
                // 尸体化作尘土：直接内容物掉到地面，内层容器保持原样；
                // 本体容器（手/嘴）随尸体一起消失。
                if (spillAndDestroy(entity)) {
                    lines.add(TAG_EVENT + " " + name + " 里的东西落在了地上");
                }
            } else if (statuses.destroysOnExpire(expired.status())) {
                // 气味等实体：整个实体连同内容物消失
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
     * 尸体到期：直接内容物落到尸体所在的地面（嵌套容器保持完整），
     * 本体容器随尸体一起销毁。返回是否真的有东西落地。
     */
    private boolean spillAndDestroy(Entity corpse) {
        Entity space = world.locationOf(corpse).orElse(null);
        Cell cell = world.cellOf(corpse).orElse(null);
        boolean canSpill = space != null && (!world.hasGrid(space) || cell != null);
        boolean spilled = false;

        for (Entity child : new ArrayList<>(world.contents(corpse))) {
            if (Containers.isIntrinsic(child)) {
                // 本体容器不是战利品；清空后随尸体销毁（正常情况下它早已为空）。
                destroyWithContents(child);
            } else if (canSpill) {
                applicator.apply(List.of(new Change.Move(child, space, cell)));
                spilled = true;
            } else {
                // 无法确定落点的极端情况：维持旧的"随尸体消失"行为，避免留下孤儿。
                destroyWithContents(child);
            }
        }
        applicator.apply(List.of(new Change.Destroy(corpse)));
        return spilled;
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
        StackPrep prep = prepareStacks(intent);
        HandleResult result = engine.handle(world, prep.intent());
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

        // 转移/单件动作执行后做一次针对性整理：成功了在新位置合并，
        // 失败或被条件挡住时把临时拆出的物品归回原堆叠体。
        if (prep.mergeTarget() != null) {
            world.findById(prep.mergeTarget().id())
                    .ifPresent(entity -> Stacks.mergeEntity(world, entity));
        }
        return lines;
    }

    private record StackPrep(Intent intent, Entity mergeTarget) {}

    /**
     * 在规则匹配前处理堆叠：
     * <ul>
     *   <li>带数量的转移动作：按数量拆出临时组，规则只处理这一组；</li>
     *   <li>单件动作：从堆叠体取 1 件真实物品，规则只看到单件；</li>
     *   <li>规则执行后由调用方对 mergeTarget 做一次合并整理。</li>
     * </ul>
     * 拆堆动作由 Session 的 splitStack 处理，不走规则管线。
     */
    private StackPrep prepareStacks(Intent intent) {
        ActionDef def = actions.find(intent.action()).orElse(null);
        if (def == null) return new StackPrep(intent, null);
        String themeParam = def.themeParam();
        if (themeParam == null) return new StackPrep(intent, null);
        Object rawTheme = intent.param(themeParam);
        if (!(rawTheme instanceof Entity theme)) return new StackPrep(intent, null);

        Entity mergeTarget = theme;

        if (def.quantity() != ActionDef.QuantityMode.NONE && !"split".equals(def.key())) {
            Object rawAmount = intent.arg("amount");
            if (rawAmount instanceof Number n && Stacks.isStack(theme)) {
                int amount = n.intValue();
                int current = Stacks.count(theme);
                if (amount < current) {
                    Entity part = Stacks.splitOff(world, theme, amount);
                    intent = intent.withParam(themeParam, part);
                    mergeTarget = part;
                }
            }
        }

        if (def.unit() == ActionDef.UnitMode.THEME && Stacks.isStack(theme)) {
            Entity one = Stacks.extractOne(world, theme);
            intent = intent.withParam(themeParam, one);
            mergeTarget = one;
        }

        return new StackPrep(intent, mergeTarget);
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

            boolean dropped = dropCarriedOnDeath(entity);

            if (entity.id() == player.id()) {
                lines.add(TAG_EVENT + " 你倒下了");
                if (dropped) {
                    lines.add(TAG_EVENT + " 你身上的东西掉在了地上");
                }
                lines.addAll(respawn());
            } else {
                // 先说后改：叙述用生前的名字
                lines.add(TAG_EVENT + " " + entity.name() + " 倒下了");
                applicator.apply(List.of(
                        // 名字规则不允许 ASCII 连字符；尸体名沿用全角括号写法
                        new Change.SetName(entity, baseNameOf(entity) + "（尸体）")));

                // 尸体是战利品容器；战利品表的内容直接生成在尸体内部。
                applicator.apply(List.of(
                        new Change.SetAttr(entity, "container", true),
                        new Change.SetAttr(entity, "lootable", true),
                        new Change.SetAttr(entity, "capacity",
                                attrOrDefault(entity, "corpse_capacity", 10.0)),
                        new Change.SetAttr(entity, "capacity_mode", "mass")));
                int generated = generateLoot(entity);
                if (generated > 0) {
                    lines.add(TAG_EVENT + " 战利品留在了它的尸体里");
                }
                if (dropped) {
                    lines.add(TAG_EVENT + " 它身上的东西掉在了地上");
                }
                // 3600 秒后尸体化为尘土，未取走的东西落地
                applicator.apply(List.of(new Change.StatusAdd(entity, "corpse", 3600)));
            }
        }
        return lines;
    }

    /** 属性优先读实体身上，没有再回落到原型的默认值。 */
    private Object attrOrDefault(Entity entity, String key, Object fallback) {
        if (entity.hasAttr(key)) return entity.attr(key);
        Object defaultValue = prototypes.defaults(entity.prototype()).get(key);
        return defaultValue == null ? fallback : defaultValue;
    }

    /**
     * 把死者身上的东西放到死亡格：
     * 本体容器内容逐件落地，装备（背包）整件落地并清除装备标记。
     * 本体容器本身不落地，留在尸体（或玩家身体）上。
     */
    private boolean dropCarriedOnDeath(Entity dead) {
        Entity space = world.locationOf(dead).orElse(null);
        Cell cell = world.cellOf(dead).orElse(null);
        if (space == null || (world.hasGrid(space) && cell == null)) {
            return false;
        }

        boolean dropped = false;
        for (Entity body : Containers.bodyContainersOf(world, dead)) {
            for (Entity child : new ArrayList<>(world.contents(body))) {
                applicator.apply(List.of(new Change.Move(child, space, cell)));
                dropped = true;
            }
        }
        for (Entity child : new ArrayList<>(world.contents(dead))) {
            if (!Containers.isEquipped(child)) continue;
            applicator.apply(List.of(new Change.Move(child, space, cell)));
            applicator.apply(List.of(new Change.RemoveAttr(child, "equipped")));
            dropped = true;
        }
        return dropped;
    }

    /**
     * 按尸体身上的 loot_table 生成战利品，直接放进尸体容器内部。
     * 随机流由世界种子、实体 id 和死亡时刻派生，因此可复现、独立于规则随机数。
     */
    private int generateLoot(Entity corpse) {
        Object raw = attrOrDefault(corpse, "loot_table", null);
        if (!(raw instanceof String tableId) || tableId.isBlank()) return 0;
        LootCatalog.Table table = loot.table(tableId);
        if (table == null) return 0;

        Random random = new Random(lootSeedFor(corpse));
        int created = 0;
        for (LootCatalog.Entry entry : table.entries()) {
            if (random.nextDouble() >= entry.chance()) continue;
            int count = entry.min();
            if (entry.max() > entry.min()) {
                count = entry.min() + random.nextInt(entry.max() - entry.min() + 1);
            }
            for (int i = 0; i < count; i++) {
                applicator.apply(List.of(new Change.CreateEntity(
                        entry.item(), entry.name(), null, corpse, null, entry.attrs())));
                created++;
            }
        }
        applicator.apply(List.of(new Change.SetAttr(corpse, "loot_generated", true)));
        return created;
    }

    private long lootSeedFor(Entity corpse) {
        long z = worldSeed ^ (0x9E3779B97F4A7C15L * corpse.id());
        z ^= 0xBF58476D1CE4E5B9L * (world.now() + 0x9E3779B97F4A7C15L);
        z = (z ^ (z >>> 30)) * 0xBF58476D1CE4E5B9L;
        z = (z ^ (z >>> 27)) * 0x94D049BB133111EBL;
        return z ^ (z >>> 31);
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
                List<Change> cleared = new ArrayList<>(List.of(
                        new Change.StatusRemove(hunter, "hunting"),
                        new Change.StatusRemove(hunter, "alert"),
                        new Change.RemoveAttr(hunter, "prey_id"),
                        new Change.RemoveAttr(hunter, "alert_x"),
                        new Change.RemoveAttr(hunter, "alert_y")));
                // 警惕中的狼丢了猎物：清掉警惕与记忆，恢复"会被气味吸引"
                if (hunter.hasAttr("scent_attracted")) {
                    cleared.add(new Change.SetAttr(hunter, "scent_attracted", true));
                }
                applicator.apply(cleared);
            }
        }
    }

    /**
     * 玩家在重生点复活。
     * <p>
     * 现在没有身份系统，所以不做"死了换一个角色"：直接回重生点、回满血、去掉 dead 标记。
     * 手部物品和装备背包已经在死亡结算时掉落到死亡格；这里只负责复活本身。
     */
    private List<String> respawn() {
        pendingMove = null;
        applicator.apply(List.of(new Change.RemoveAttr(player, "dead")));
        applicator.apply(List.of(new Change.SetAttr(
                player, "hp", player.attr("max_hp", 20.0))));

        // 复活是"重新醒来"：不再带着烧、湿、溺水这些身上的负面状态
        applicator.apply(List.of(
                new Change.StatusRemove(player, "burning"),
                new Change.StatusRemove(player, "wet"),
                new Change.StatusRemove(player, "drowning")));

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

        List<Entity> hand = handItems(player);
        Entity bag = Containers.equippedContainerOf(world, player);

        if (!hand.isEmpty()) {
            lines.add("身上: " + names(hand));
        }
        if (bag != null && !world.contents(bag).isEmpty()) {
            lines.add(bag.name() + " 里: " + names(world.contents(bag)));
        }
        return lines;
    }

    /** 玩家手上直接拿着的物品（手部容器的内容；兼容旧夹具的直接子实体）。 */
    private List<Entity> handItems(Entity actor) {
        Entity hand = Containers.handOf(world, actor);
        if (hand == null) return List.of();
        if (hand.id() != actor.id()) {
            return world.contents(hand);
        }
        List<Entity> legacy = new ArrayList<>();
        for (Entity child : world.contents(actor)) {
            if (Containers.isContainer(child) || Containers.isEquipped(child)
                    || Containers.isIntrinsic(child)) {
                continue;
            }
            legacy.add(child);
        }
        return legacy;
    }

    private List<String> describe(Entity entity) {
        if (Stacks.isStack(entity)) {
            return describeStack(entity);
        }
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
                String left = remaining(entity, key);
                lines.add("  状态: " + statuses.label(key)
                        + (left == null ? "" : "（还剩 " + left + "）"));
            }
        }

        // 其他生物装备着的背包内容不可见；自己的、卸下的、尸体/箱子里的可见。
        boolean hiddenEquipped = Containers.isEquipped(entity)
                && world.parentOf(entity).map(owner ->
                        owner.id() != player.id() && Containers.isLiving(owner)).orElse(false);
        if (!hiddenEquipped) {
            List<Entity> inside = new ArrayList<>();
            for (Entity child : world.contents(entity)) {
                if (Containers.isIntrinsic(child)) continue;
                inside.add(child);
            }
            if (!inside.isEmpty()) {
                lines.add("  里面: " + names(inside));
            }
        }

        // 本体容器（手/嘴）不是可拿取的东西；只把里面的内容说给玩家听。
        for (Entity body : Containers.bodyContainersOf(world, entity)) {
            List<Entity> held = world.contents(body);
            if (held.isEmpty()) continue;
            String label = String.valueOf(body.attr("body_label", "身体"));
            lines.add("  " + label + "里: " + names(held));
        }

        if (entity.hasAttr("dead")) {
            lines.add("  （已经倒下了）");
        }
        return lines;
    }

    /** 堆叠体只展示数量和参考物品的可见属性，不把内部真实物品逐件展开。 */
    private List<String> describeStack(Entity stack) {
        List<String> lines = new ArrayList<>();
        List<Entity> children = new ArrayList<>(world.contents(stack));
        children.sort(java.util.Comparator.comparingInt(Entity::id));
        Entity first = children.isEmpty() ? null : children.get(0);

        lines.add(Stacks.displayName(stack)
                + "（" + (first == null ? Stacks.ref(stack) : first.prototype()) + "）");
        lines.add("  数量: " + Stacks.count(stack));
        lines.add("  总质量: " + ChangeRenderer.format(Containers.grossMass(world, stack)));

        if (first != null) {
            List<String> keys = new ArrayList<>(first.attrs().keySet());
            keys.sort(String::compareTo);
            for (String key : keys) {
                if (key.endsWith(World.STATUS_UNTIL_SUFFIX)) continue;
                if (statuses.isKnown(key) && Boolean.TRUE.equals(first.attr(key))) continue;
                if (labels.attr(key).equals(key)) continue;
                lines.add("  " + labels.attr(key) + " = " + ChangeRenderer.format(first.attr(key)));
            }
        }
        return lines;
    }

    private String remaining(Entity entity, String status) {
        Object until = entity.attr(status + World.STATUS_UNTIL_SUFFIX);
        if (!(until instanceof Number n)) return null;

        long left = Math.max(0, n.longValue() - world.now());
        long minutes = left / 60;
        long seconds = left % 60;
        return minutes > 0 ? minutes + " 分 " + seconds + " 秒" : seconds + " 秒";
    }

    private List<String> rename(Entity entity, String baseName) {
        if (baseName == null || baseName.isBlank()) {
            return hint("名字不能为空");
        }
        if (baseName.contains("#")) {
            return hint("名字里不能有 #（# 后面是 id，由系统维护）");
        }
        if (baseName.contains("-")) {
            return hint("名字里不能有 -");
        }
        if (baseName.chars().anyMatch(Character::isWhitespace)) {
            return hint("名字里不能有空格");
        }

        // 对物品/容器要求真正的访问权（不能越过别的活物）；对活体本身沿用"够得着"。
        boolean reachable = Containers.isLiving(entity)
                ? isReachable(entity)
                : Containers.canAccess(world, player, entity);
        if (!reachable) {
            return hint("太远了，够不着");
        }
        String before = entity.name();
        List<Change> changes = new ArrayList<>();
        changes.add(new Change.SetName(entity, baseName));
        if (Stacks.isStack(entity)) {
            // 堆叠体改名时内部真实物品同步改名，保持同质组的身份一致。
            for (Entity child : world.contents(entity)) {
                changes.add(new Change.SetName(child, baseName));
            }
        }
        applicator.apply(changes);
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
        return entities.stream().map(Stacks::displayName).collect(Collectors.joining("、"));
    }

    private record Lookup(Entity entity, String error) {}

    private static final class PlayerInputException extends Exception {
        private PlayerInputException(String message) {
            super(message);
        }
    }

    private Map<String, Object> resolveParsed(ActionDef def, IntentParser.Parsed parsed)
            throws PlayerInputException {
        Map<String, Object> values = new LinkedHashMap<>();
        if (parsed.theme() != null) {
            values.put("theme", resolveSlot(def, def.theme(), parsed.theme()));
        }
        for (Map.Entry<String, IntentParser.Arg> entry : parsed.roles().entrySet()) {
            ActionDef.Slot slot = def.role(entry.getKey());
            values.put(entry.getKey(), resolveSlot(def, slot, entry.getValue()));
        }
        validateSource(def, values);
        return values;
    }

    private void validateSource(ActionDef def, Map<String, Object> values)
            throws PlayerInputException {
        if (!def.hasRole("from")) return;
        if (!(values.get("from") instanceof Entity source)) return;
        if (!(values.get("theme") instanceof Entity target)) return;

        Entity cursor = target;
        while (true) {
            Entity parent = world.parentOf(cursor).orElse(null);
            if (parent == null) break;
            if (parent.id() == source.id()) return;
            cursor = parent;
        }
        throw new PlayerInputException(target.name() + " 不在 " + source.name() + " 里");
    }

    private Object resolveSlot(ActionDef def, ActionDef.Slot slot, IntentParser.Arg arg)
            throws PlayerInputException {
        if (arg.variable()) {
            throw new PlayerInputException("玩家输入不能使用变量");
        }

        if (slot.type() == ActionDef.ValueType.TEXT) {
            return arg.raw();
        }
        if (slot.type() == ActionDef.ValueType.DIRECTION) {
            if (arg.quoted() || !DIRECTIONS.containsKey(arg.raw())) {
                throw new PlayerInputException("方向只能是 北 / 南 / 东 / 西 / 东北 / 西北 / 东南 / 西南");
            }
            return arg.raw();
        }

        if (arg.quoted()) {
            throw new PlayerInputException("用法: " + def.usage());
        }

        String what = switch (slot.type()) {
            case ITEM -> "物品";
            case CONTAINER -> "容器";
            case CREATURE, ENTITY -> "目标";
            default -> "目标";
        };
        Lookup lookup = resolve(arg.raw(), what);
        if (lookup.error() != null) {
            throw new PlayerInputException(lookup.error());
        }
        Entity entity = lookup.entity();
        boolean accepted = switch (slot.type()) {
            case ITEM -> Stacks.isItemLike(entity);
            case CONTAINER -> Containers.isContainer(entity) && !Stacks.isStack(entity);
            case CREATURE -> entity.hasAttr("hp");
            case ENTITY -> true;
            default -> true;
        };
        if (!accepted) {
            throw new PlayerInputException(entity.name() + " 不是" + what);
        }
        return entity;
    }

    private Integer resolveQuantity(IntentParser.Arg arg) throws PlayerInputException {
        if (arg == null) return null;
        if (arg.variable()) {
            throw new PlayerInputException("玩家输入不能使用变量");
        }
        int n = Integer.parseInt(arg.raw());
        if (n <= 0) {
            throw new PlayerInputException("数量必须是正整数");
        }
        return n;
    }

    private void validateAmount(ActionDef def, Map<String, Object> values, Integer amount)
            throws PlayerInputException {
        if (amount == null) return;
        Object rawTheme = values.get("theme");
        if (!(rawTheme instanceof Entity entity)) return;

        boolean split = "split".equals(def.key());
        if (split) {
            if (!Stacks.isStack(entity)) {
                throw new PlayerInputException("只能拆分堆叠体");
            }
            if (amount >= Stacks.count(entity)) {
                throw new PlayerInputException("拆分数量必须小于当前数量");
            }
            return;
        }

        if (Stacks.isStack(entity)) {
            if (amount > Stacks.count(entity)) {
                throw new PlayerInputException("数量超过现有数量");
            }
        } else if (amount != 1) {
            throw new PlayerInputException("这个物品只有 1 件");
        }
    }

    private List<String> splitStack(Entity target, Integer amount) {
        if (target == null) return hint("找不到要拆的堆叠体");
        if (!Stacks.isStack(target)) return hint("只能拆分堆叠体");
        if (amount == null) return hint("拆堆需要指定数量");
        if (!Containers.canAccess(world, player, target)) return hint("太远了，够不着");

        int current = Stacks.count(target);
        if (amount <= 0 || amount >= current) {
            return hint("拆分数量必须大于 0 且小于当前数量");
        }

        // 玩家手里的堆叠体拆开会多出一个直接内容物，需要额外的件数容量。
        Entity hand = Containers.handOf(world, player);
        if (hand != null && Containers.inHand(world, player, target)
                && "count".equalsIgnoreCase(Containers.capacityMode(hand))
                && hand.hasAttr("capacity")
                && Containers.contentsCount(world, hand) + 1 > hand.attr("capacity", 0.0)) {
            return hint("手部放不下");
        }

        String label = Stacks.baseName(target);
        Stacks.splitOff(world, target, amount);
        return List.of(label + " 拆出了 " + amount + " 件");
    }

    /**
     * 搜刮：把可搜刮容器的直接内容物依次尝试拿在手上、再收进背包。
     * 只搬直接内容物，不递归；拿不走的留在原容器里。
     * 这是一个组合动作：实际转移仍走 take / bag 的规则，所以容量与访问判断只有一份。
     */
    private List<String> lootContainer(Entity container) {
        if (container == null) return hint("找不到要搜刮的容器");
        if (!Containers.isLootable(container)) return hint("这东西不能搜刮");
        if (Containers.isEquipped(container)) return hint("装备着的背包要放下后才能搜刮");
        if (!Containers.canAccess(world, player, container)) return hint("太远了，够不着");

        List<String> lines = new ArrayList<>();
        int seen = 0;
        int moved = 0;
        int skipped = 0;

        for (Entity child : new ArrayList<>(world.contents(container))) {
            if (Containers.isIntrinsic(child)) continue;
            seen++;
            if (!Containers.canAccess(world, player, child)) {
                skipped++;
                continue;
            }

            boolean ok = false;
            Entity hand = Containers.handOf(world, player);
            if (hand != null && Containers.canFit(world, hand, child)) {
                List<String> out = runIntent(
                        new Intent(player, null, "take", child), false);
                // 合并后原堆叠体可能被销毁；只要它已到手里（或在手里的某个堆中），就算成功。
                if (isInsideOrGone(world, child, hand)) {
                    lines.addAll(out);
                    ok = true;
                }
            }
            if (!ok) {
                Entity bag = Containers.equippedContainerOf(world, player);
                if (bag != null && Containers.canFit(world, bag, child)) {
                    List<String> out = runIntent(
                            new Intent(player, null, "bag", child), false);
                    if (isInsideOrGone(world, child, bag)) {
                        lines.addAll(out);
                        ok = true;
                    }
                }
            }
            if (ok) moved++; else skipped++;
        }

        if (seen == 0) {
            lines.add(hint("里面没有东西").get(0));
        } else if (skipped > 0) {
            lines.add(hint("有些东西拿不走，留在了" + container.name()).get(0));
        }
        return lines;
    }

    /**
     * 物品是否已经进入 container 的携带链，或在转移合并中作为旧堆叠体被销毁。
     * 合并会把真实物品重新装进新的堆叠体，旧的包装 id 会消失；对搜刮这种组合动作来说，
     * “旧包装消失了”同样代表内容物已经转移成功。
     */
    private boolean isInsideOrGone(World world, Entity child, Entity container) {
        if (child == null || container == null) return false;
        if (world.findById(child.id()).isEmpty()) return true;
        Entity current = world.parentOf(child).orElse(null);
        while (current != null) {
            if (current.id() == container.id()) return true;
            current = world.parentOf(current).orElse(null);
        }
        return false;
    }

    /** 够得着：自己、相邻/同格，或在你的携带链里（手、背包、手里的箱子）。 */
    private boolean isReachable(Entity target) {
        if (target.id() == player.id()) return true;

        double distance = world.distance(player, target);
        if (distance >= 0 && distance <= 1) return true;

        Entity current = world.parentOf(target).orElse(null);
        while (current != null) {
            if (current.id() == player.id()) return true;
            current = world.parentOf(current).orElse(null);
        }
        return false;
    }

    private boolean isInHand(Entity item) {
        return Containers.inHand(world, player, item);
    }

    private Lookup resolve(String name, String what) {
        // 本体容器（手/嘴）属于身体，堆叠体内部真实物品被外层堆叠体代表，
        // 两者都不是玩家可以直接选中的目标。
        List<Entity> found = world.findByName(name).stream()
                .filter(entity -> !Containers.isIntrinsic(entity))
                .filter(entity -> !Stacks.isStackChild(world, entity))
                .toList();
        if (found.isEmpty()) {
            return new Lookup(null, "找不到" + what + ": " + name);
        }
        if (found.size() > 1) {
            return new Lookup(null, "有多样东西叫 " + name + "，请说得更具体");
        }
        return new Lookup(found.get(0), null);
    }
}
