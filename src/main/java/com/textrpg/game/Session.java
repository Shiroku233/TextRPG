package com.textrpg.game;

import com.textrpg.component.Change;
import com.textrpg.component.Entity;
import com.textrpg.component.Intent;
import com.textrpg.content.ActionCatalog;
import com.textrpg.content.ActionDef;
import com.textrpg.content.ContentLoader;
import com.textrpg.engine.Applicator;
import com.textrpg.engine.ChangeRenderer;
import com.textrpg.engine.HandleResult;
import com.textrpg.rule.Rule;
import com.textrpg.rule.RuleEngine;
import com.textrpg.rule.RuleLoader;

import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.stream.Collectors;

/**
 * 一次游戏会话：世界 + 玩家 + 引擎 + 动作词表。
 * <p>
 * 这一层是"命令语义"的唯一实现。控制台（{@link Game}）和 Web 壳都只负责
 * 把玩家输入转成 {@link #execute(String)}，再把返回的行显示出去。
 * <p>
 * 输入形状由词表决定：
 * <ul>
 *   <li>{@code attack 哥布林} —— 徒手</li>
 *   <li>{@code attack 匕首 哥布林} —— 持械（itemMode: optional）</li>
 *   <li>{@code break 木棍} —— 不需要物品</li>
 * </ul>
 */
public final class Session {

    private static final String ENTITIES_RESOURCE = "/content/entities.yaml";
    private static final String RULES_RESOURCE = "/rules/combat.yaml";
    private static final String ACTIONS_RESOURCE = "/content/actions.yaml";

    private final ActionCatalog actions;

    private World world;
    private Entity player;
    private RuleEngine engine;
    private Applicator applicator;

    public Session() {
        this.actions = ActionCatalog.load(ACTIONS_RESOURCE);
        reset();
    }

    /** 重建世界与引擎。界面上的"重置"按钮调这个。 */
    public void reset() {
        World freshWorld = new World();
        ContentLoader.loadEntities(freshWorld, ENTITIES_RESOURCE);

        Entity freshPlayer = freshWorld.findByPrototype("player").stream().findFirst()
                .orElseThrow(() -> new IllegalStateException("世界里没有 prototype=player 的实体"));

        List<Rule> rules = RuleLoader.load(RULES_RESOURCE);
        // 词表与规则必须一致：规则用了没登记的动词，玩家会看到"没反应"，很难查。
        actions.requireKnown(rules.stream().map(Rule::action).distinct().toList());

        this.world = freshWorld;
        this.player = freshPlayer;
        this.engine = new RuleEngine(rules);
        this.applicator = new Applicator(freshWorld);
    }

    /** 控制台/网页的提示行，由词表生成。 */
    public String help() {
        return "可用命令: " + actions.help();
    }

    /**
     * 执行一条命令，返回要显示的行。
     * <p>
     * 不抛业务异常：未知动作、格式不对、找不到目标都变成一行提示文本。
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
        // 这是有意为之的例外，文档里叫"感知层"；将来有事件系统后可以再谈。
        if ("look".equals(def.key())) {
            return look(parts);
        }

        int base = def.needsTarget() ? 2 : 1;
        boolean hasItem = switch (def.itemMode()) {
            case NONE -> false;
            case OPTIONAL -> parts.length == base + 1;
            case REQUIRED -> true;
        };
        if (parts.length != base + (hasItem ? 1 : 0)) {
            return List.of("用法: " + def.usage());
        }

        int index = 1;
        Entity item = null;
        if (hasItem) {
            Lookup lookup = resolve(parts[index++], "物品");
            if (lookup.error() != null) return List.of(lookup.error());
            item = lookup.entity();
        }

        Entity target = null;
        if (def.needsTarget()) {
            Lookup lookup = resolve(parts[index], "目标");
            if (lookup.error() != null) return List.of(lookup.error());
            target = lookup.entity();
        } else {
            // 不及物动作还没实现（look 之类的后续补）
            return List.of("动作 " + def.key() + " 还没有实现");
        }

        Intent intent = new Intent(player, item, def.key(), target);
        HandleResult result = engine.handle(world, intent);

        List<String> lines = new ArrayList<>();
        if (!result.isOk()) {
            lines.add(result.message());
        }
        // 逐条应用、逐条渲染：否则同一属性上的多条增量都会显示成最终值，
        // "→" 就不再是"这一条之后的结果"了。
        for (Change change : result.changes()) {
            applicator.apply(List.of(change));
            lines.addAll(ChangeRenderer.render(List.of(change)));
        }
        return lines;
    }

    public World world() {
        return world;
    }

    public Entity player() {
        return player;
    }

    // ---------------- 感知 ----------------
    // 只读，不产生 Change，所以不进规则管线。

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
        lines.add(world.locationOf(player)
                .map(space -> "你在 " + space.name())
                .orElse("你不在任何地方"));

        List<Entity> around = world.here(player);
        lines.add(around.isEmpty() ? "附近没有别的东西" : "附近: " + names(around));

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
            lines.add("  " + key + " = " + ChangeRenderer.format(entity.attr(key)));
        }

        List<Entity> inside = world.contents(entity);
        if (!inside.isEmpty()) {
            lines.add("  里面: " + names(inside));
        }
        return lines;
    }

    private static String names(List<Entity> entities) {
        return entities.stream().map(Entity::name).collect(Collectors.joining("、"));
    }

    private record Lookup(Entity entity, String error) {}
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
