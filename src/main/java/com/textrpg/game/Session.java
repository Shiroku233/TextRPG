package com.textrpg.game;

import com.textrpg.component.Change;
import com.textrpg.component.Entity;
import com.textrpg.component.Intent;
import com.textrpg.content.ActionCatalog;
import com.textrpg.content.ActionDef;
import com.textrpg.content.AiCatalog;
import com.textrpg.content.ContentLoader;
import com.textrpg.content.ItemMode;
import com.textrpg.content.StatusCatalog;
import com.textrpg.content.PrototypeCatalog;
import com.textrpg.engine.Applicator;
import com.textrpg.engine.ChangeRenderer;
import com.textrpg.engine.HandleResult;
import com.textrpg.rule.Rule;
import com.textrpg.rule.RuleEngine;
import com.textrpg.rule.RuleLoader;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Random;
import java.util.stream.Collectors;

/**
 * 一次游戏会话：世界 + 玩家 + 引擎 + 动作词表 + 状态表。
 * <p>
 * 这一层是"命令语义"的唯一实现。控制台（{@link Game}）和 Web 壳都只负责
 * 把玩家输入转成 {@link #execute(String)}，再把返回的行显示出去。
 * <p>
 * 时间也只在这里推进：引擎保持"输入 Intent → 变更"的纯函数形状，
 * 由调用方决定"这一次花了多少时间"。
 */
public final class Session {

    private static final String ENTITIES_RESOURCE = "/content/entities.yaml";
    private static final String PROTOTYPES_RESOURCE = "/content/prototypes.yaml";
    private static final String RULES_RESOURCE = "/rules/index.yaml";
    private static final String ACTIONS_RESOURCE = "/content/actions.yaml";
    private static final String STATUSES_RESOURCE = "/content/statuses.yaml";
    private static final String AI_RESOURCE = "/content/ai.yaml";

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
    /** 为 null 表示这个会话不让 NPC 行动（单元测试用）。 */
    private final AiDirector director;

    private World world;
    private Entity player;
    private RuleEngine engine;
    private Applicator applicator;

    /**
     * @param aiEnabled 是否让 NPC 按行动队列行动。
     *                  单元测试默认关（只关心自己触发的那一步），游戏入口传 true。
     */
    public Session(boolean aiEnabled) {
        this.actions = ActionCatalog.load(ACTIONS_RESOURCE);
        this.statuses = StatusCatalog.load(STATUSES_RESOURCE);
        this.prototypes = PrototypeCatalog.load(PROTOTYPES_RESOURCE);
        this.director = aiEnabled
                ? new AiDirector(AiCatalog.load(AI_RESOURCE), new Random())
                : null;
        reset();
    }

    /** 默认不带 AI。 */
    public Session() {
        this(false);
    }

    /** 重建世界与引擎。界面上的"重置"按钮调这个。 */
    public void reset() {
        World freshWorld = new World();
        ContentLoader.loadEntities(freshWorld, ENTITIES_RESOURCE, prototypes);

        Entity freshPlayer = freshWorld.findByPrototype("player").stream().findFirst()
                .orElseThrow(() -> new IllegalStateException("世界里没有 prototype=player 的实体"));

        List<Rule> rules = RuleLoader.loadSet(RULES_RESOURCE);
        // 词表与规则必须一致：规则用了没登记的动词，玩家会看到"没反应"，很难查。
        actions.requireKnown(rules.stream().map(Rule::action).distinct().toList());

        this.world = freshWorld;
        this.player = freshPlayer;
        this.engine = new RuleEngine(rules);
        this.applicator = new Applicator(freshWorld, prototypes);
        if (director != null) {
            director.register(freshWorld);
        }
    }

    /** 控制台/网页的提示行，由词表生成。 */
    public String help() {
        return "可用命令: " + actions.help();
    }

    /** 所有已知动作的用法，供界面展示。 */
    public List<String> commands() {
        return actions.all().stream().map(ActionDef::usage).toList();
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

        String[] parts = line.split("\\s+");

        ActionDef def = actions.find(parts[0]).orElse(null);
        if (def == null) {
            return List.of("未知动作: " + parts[0] + "（可用: " + actions.keys() + "）");
        }

        // look 是只读的感知命令：它不产生任何 Change，所以不走规则管线。
        // rename 要带一个自由文本（新名字），Intent 没有装它的位置 ——
        // 为一个命令扩 Intent 不值得，所以也在这一层处理，但改变仍经 Applicator。
        if ("look".equals(def.key())) {
            return withTime(new ArrayList<>(look(parts)), def);
        }
        if ("rename".equals(def.key())) {
            return withTime(new ArrayList<>(rename(parts, def)), def);
        }

        int expected = def.tokenCount();
        int min = (def.itemMode() == ItemMode.OPTIONAL) ? expected - 1 : expected;
        if (parts.length < min || parts.length > expected) {
            return List.of("用法: " + def.usage());
        }
        boolean hasItem = def.itemMode() != ItemMode.NONE && parts.length == expected;

        // 移动的方向不是实体，走 Intent.args；规则读 arg('dx') / arg('dy')
        if ("move".equals(def.key())) {
            int[] direction = DIRECTIONS.get(parts[1]);
            if (direction == null) {
                return List.of("方向只能是 北 / 南 / 东 / 西 / 东北 / 西北 / 东南 / 西南");
            }
            return withTime(move(direction), def);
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

    // ---------------- 时间 ----------------

    private List<String> withTime(List<String> lines, ActionDef def) {
        lines.addAll(advanceTime(def.cost()));
        return lines;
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

        while (director != null) {
            Optional<AiDirector.Due> due = director.due(world, deadline);
            if (due.isEmpty()) break;

            AiDirector.Due next = due.get();
            if (next.at() > world.now()) {
                lines.addAll(advanceTo(next.at()));
            }

            // NPC 的"条件不满足"不该刷屏，所以 reportFailure 传 false
            director.decide(world, next.actor())
                    .ifPresent(intent -> lines.addAll(
                            runIntent(intent, false, next.actor().name() + ":")));
            director.reschedule(next.actor(), world.now());
        }

        lines.addAll(advanceTo(deadline));
        return lines;
    }

    /** 把时钟推到 target，返回期间到期的状态叙述。 */
    private List<String> advanceTo(long target) {
        long delta = target - world.now();
        if (delta <= 0) return List.of();

        List<String> lines = new ArrayList<>();
        for (World.Expired expired : world.advance(delta)) {
            applicator.apply(List.of(new Change.StatusRemove(expired.entity(), expired.status())));
            lines.add(expired.entity().name() + " " + statuses.expiredText(expired.status()));
        }
        return lines;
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
            lines.add(head + result.message());
        }
        for (Change change : result.changes()) {
            applicator.apply(List.of(change));
            for (String line : ChangeRenderer.render(List.of(change))) {
                lines.add(head + line);
            }
        }
        return lines;
    }

    /** 组成带 dx/dy 的 Intent。 */
    private List<String> move(int[] direction) {
        Map<String, Object> args = Map.of(
                "dx", (double) direction[0],
                "dy", (double) direction[1]);
        return runIntent(new Intent(player, null, "move", null, args), true);
    }

    // ---------------- 感知 ----------------

    private List<String> look(String[] parts) {
        if (parts.length == 1) {
            return lookAround();
        }
        if (parts.length != 2) {
            return List.of("用法: look [目标]");
        }

        Lookup lookup = resolve(parts[1], "目标");
        if (lookup.error() != null) {
            return List.of(lookup.error());
        }
        return describe(lookup.entity());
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

        List<Entity> near = new ArrayList<>();
        List<Entity> far = new ArrayList<>();
        for (Entity other : world.here(player)) {
            double d = world.distance(player, other);
            if (d >= 0 && d <= 1) {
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

        List<Entity> carried = world.contents(player);
        if (!carried.isEmpty()) {
            lines.add("身上: " + names(carried));
        }
        return lines;
    }

    private List<String> describe(Entity entity) {
        List<String> lines = new ArrayList<>();
        lines.add(entity.name() + "（" + entity.prototype() + "）");

        // 按属性名排序，输出稳定，方便测试和肉眼比对
        List<String> keys = new ArrayList<>(entity.attrs().keySet());
        keys.sort(String::compareTo);
        for (String key : keys) {
            // "_until" 是内部约定，玩家不该看到
            if (key.endsWith(World.STATUS_UNTIL_SUFFIX)) continue;
            // 状态单独成行，写得像人话
            if (statuses.isKnown(key) && Boolean.TRUE.equals(entity.attr(key))) continue;

            lines.add("  " + key + " = " + ChangeRenderer.format(entity.attr(key)));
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
            return List.of("用法: " + def.usage());
        }

        Lookup lookup = resolve(parts[1], "目标");
        if (lookup.error() != null) {
            return List.of(lookup.error());
        }

        String baseName = parts[2];
        if (baseName.contains("#")) {
            return List.of("名字里不能有 #（# 后面是 id，由系统维护）");
        }

        Entity entity = lookup.entity();
        String before = entity.name();
        applicator.apply(List.of(new Change.SetName(entity, baseName)));
        // 旧名字要在 apply 之前记下来，否则渲染时读到的已经是新名字
        return List.of(before + " 改名为 " + entity.name());
    }

    private static String names(List<Entity> entities) {
        return entities.stream().map(Entity::name).collect(Collectors.joining("、"));
    }

    private record Lookup(Entity entity, String error) {}

    /** 拿在手上：被玩家带着，且不是塞在背包里。 */
    private boolean isInHand(Entity item) {
        boolean carried = world.locationOf(item)
                .map(location -> location.id() == player.id())
                .orElse(false);
        return carried && !"bag".equals(item.attr("slot"));
    }

    private Lookup resolve(String name, String what) {
        List<Entity> found = world.findByName(name);
        if (found.isEmpty()) {
            return new Lookup(null, "找不到" + what + ": " + name);
        }
        if (found.size() > 1) {
            return new Lookup(null, "有多样东西叫 " + name + "，请说得更具体");
        }
        return new Lookup(found.get(0), null);
    }
}
