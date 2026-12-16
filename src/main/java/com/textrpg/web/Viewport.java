package com.textrpg.web;

import com.textrpg.app.BuildInfo;
import com.textrpg.app.Session;
import com.textrpg.core.component.Cell;
import com.textrpg.core.component.Entity;
import com.textrpg.core.model.action.ActionDef;
import com.textrpg.core.content.catalog.SymbolCatalog;
import com.textrpg.core.content.catalog.StatusCatalog;
import com.textrpg.core.engine.ChangeRenderer;
import com.textrpg.core.model.world.Containers;
import com.textrpg.core.model.world.Stacks;
import com.textrpg.core.model.world.World;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * 把"玩家眼前的世界"整理成前端能直接画的结构。
 * <p>
 * 这是只读快照，不是世界本身：前端拿到的都是拷贝，改不动世界。
 * <p>
 * 三个视图：
 * <ul>
 *   <li>{@link #build} —— 全景：所在空间、网格、玩家坐标、各处实体、持有物、命令表</li>
 *   <li>{@link #cell} —— 单格预览：这一格有什么，以及离你多远</li>
 *   <li>持有物在 {@code hand} / {@code bag} 两个列表里：手部本体容器的内容，
 *       以及已装备背包的内容</li>
 * </ul>
 */
public final class Viewport {

    private Viewport() {}

    public static Map<String, Object> build(World world, Entity player,
                                            List<ActionDef> commands, StatusCatalog statuses,
                                            SymbolCatalog symbols) {
        return build(world, player, commands, statuses, symbols, List.of());
    }

    public static Map<String, Object> build(World world, Entity player,
                                            List<ActionDef> commands, StatusCatalog statuses,
                                            SymbolCatalog symbols, List<Session.GoalState> goals) {
        Map<String, Object> out = new LinkedHashMap<>();
        out.put("version", BuildInfo.VERSION);

        Entity space = world.locationOf(player).orElse(null);
        out.put("space", space == null ? null : space.name());
        out.put("playerName", player == null ? null : player.name());

        boolean grid = world.hasGrid(space);
        int gridWidth = grid ? world.gridWidth(space) : 0;
        int gridHeight = grid ? world.gridHeight(space) : 0;
        out.put("width", gridWidth);
        out.put("height", gridHeight);
        out.put("actor", position(world, player));

        // 3×3 可交互，13×13 可视 —— 都是"以玩家为中心的方块"，所以半径是 1 和 6
        int sight = (player == null) ? 1 : player.attr("sight_range", 1.0).intValue();
        int view = (player == null) ? 6 : player.attr("view_range", 6.0).intValue();
        view = Math.max(sight, view);
        out.put("sight", sight);
        out.put("view", view);

        // 相机：地图固定，窗口始终保持 (2*view+1) 见方并以玩家为中心，
        // 走到地图边缘时窗口外面就是"虚无"，而不是把窗口压扁或平移。
        int windowW = 2 * view + 1;
        int windowH = 2 * view + 1;
        Cell actorCell = (player == null) ? null : world.cellOf(player).orElse(null);
        int originX = (actorCell == null || !grid) ? 0 : actorCell.x() - view;
        int originY = (actorCell == null || !grid) ? 0 : actorCell.y() - view;
        out.put("viewWidth", windowW);
        out.put("viewHeight", windowH);
        out.put("viewOriginX", originX);
        out.put("viewOriginY", originY);

        out.put("time", world.now());

        // 地形从实体来：一格一个地形实体；没有就是普通地面 '.'。
        List<String> terrainRows = null;
        if (grid) {
            terrainRows = new ArrayList<>();
            for (int j = 0; j < windowH; j++) {
                StringBuilder row = new StringBuilder(windowW);
                for (int i = 0; i < windowW; i++) {
                    int x = originX + i;
                    int y = originY + j;
                    if (x < 0 || y < 0 || x >= gridWidth || y >= gridHeight) {
                        row.append(' ');
                        continue;
                    }
                    Entity terrain = world.terrainAt(space, new Cell(x, y)).orElse(null);
                    row.append(terrain == null ? '.' : symbols.of(terrain.prototype()));
                }
                terrainRows.add(row.toString());
            }
        }
        out.put("terrain", terrainRows);

        List<Map<String, Object>> entities = new ArrayList<>();
        if (space != null) {
            for (Entity e : world.descendants(space)) {
                if (sameEntity(e, player)) continue;
                if (Boolean.TRUE.equals(e.attr("slot"))) continue;       // 槽不渲染
                if (Boolean.TRUE.equals(e.attr("terrain"))) continue;    // 地形走 terrain 网格
                if (!world.isOnGround(e)) continue;                      // 身上带着的不上地图

                double distance = world.distance(player, e);
                if (distance < 0 || distance > view) continue;

                Map<String, Object> item = summary(world, statuses, symbols, e);
                item.put("x", cellX(world, e));
                item.put("y", cellY(world, e));
                item.put("distance", distance);
                entities.add(item);
            }
        }
        out.put("entities", entities);

        List<Map<String, Object>> hand = new ArrayList<>();
        List<Map<String, Object>> bag = new ArrayList<>();
        if (player != null) {
            Entity handEntity = Containers.handOf(world, player);
            if (handEntity != null) {
                if (handEntity.id() != player.id()) {
                    for (Entity e : world.contents(handEntity)) {
                        hand.add(summary(world, statuses, symbols, e));
                    }
                } else {
                    // 兼容没有本体容器的旧夹具：直接挂在玩家身上、
                    // 不是容器/装备的物品仍算手上。
                    for (Entity e : world.contents(player)) {
                        if (Containers.isContainer(e) || Containers.isEquipped(e)
                                || Containers.isIntrinsic(e)) {
                            continue;
                        }
                        hand.add(summary(world, statuses, symbols, e));
                    }
                }
            }
            Entity bagEntity = Containers.equippedContainerOf(world, player);
            if (bagEntity != null) {
                for (Entity e : world.contents(bagEntity)) {
                    bag.add(summary(world, statuses, symbols, e));
                }
            }
            out.put("bagName", bagEntity == null ? null : bagEntity.name());
        }
        out.put("hand", hand);
        out.put("bag", bag);

        out.put("commands", commands.stream()
                .map(action -> Map.<String, Object>of(
                        "usage", action.usage(),
                        "label", action.label(),
                        "key", action.key()))
                .toList());

        out.put("player", playerInfo(world, statuses, player));

        List<Map<String, Object>> goalViews = new ArrayList<>();
        for (Session.GoalState goal : goals) {
            Map<String, Object> item = new LinkedHashMap<>();
            item.put("id", goal.id());
            item.put("title", goal.title());
            item.put("hint", goal.hint());
            item.put("done", goal.done());
            goalViews.add(item);
        }
        out.put("goals", goalViews);

        return out;
    }

    /** 左下角玩家面板：名字、生命、限时状态。 */
    private static Map<String, Object> playerInfo(World world, StatusCatalog statuses, Entity player) {
        Map<String, Object> out = new LinkedHashMap<>();
        if (player == null) return out;

        out.put("name", player.name());
        out.put("hp", player.attr("hp", 0.0));
        if (player.hasAttr("max_hp")) {
            out.put("hpMax", player.attr("max_hp", 0.0));
        } else if (player.hasAttr("hp_max")) {
            out.put("hpMax", player.attr("hp_max", 0.0));
        }

        List<Map<String, Object>> list = new ArrayList<>();
        for (String key : player.attrs().keySet()) {
            if (!statuses.isKnown(key)) continue;
            if (!Boolean.TRUE.equals(player.attr(key))) continue;

            Map<String, Object> status = new LinkedHashMap<>();
            status.put("key", key);
            status.put("label", statuses.label(key));
            if (statuses.presence(key) || !player.hasAttr(key + World.STATUS_UNTIL_SUFFIX)) {
                status.put("remaining", -1);                 // 在场/永久状态：没有倒计时
            } else {
                double until = player.attr(key + "_until", 0.0);
                status.put("remaining", Math.max(0L, (long) until - world.now()));
            }
            list.add(status);
        }
        out.put("statuses", list);
        return out;
    }

    /** 单格预览：这一格有什么，离玩家多远。 */
    public static Map<String, Object> cell(World world, Entity player, int x, int y,
                                           StatusCatalog statuses, SymbolCatalog symbols) {
        Map<String, Object> out = new LinkedHashMap<>();

        Entity space = world.locationOf(player).orElse(null);
        out.put("space", space == null ? null : space.name());
        out.put("x", x);
        out.put("y", y);

        Cell actorCell = (player == null) ? null : world.cellOf(player).orElse(null);
        double distance = (actorCell == null)
                ? -1
                : Math.max(Math.abs(actorCell.x() - x), Math.abs(actorCell.y() - y));
        out.put("distance", distance);

        // 视距之外不给内容：预览不能变成透视挂
        int sight = (player == null) ? 0 : player.attr("sight_range", 1.0).intValue();
        int view = (player == null) ? 0 : player.attr("view_range", 6.0).intValue();
        boolean visible = distance >= 0 && distance <= Math.max(sight, view);
        out.put("visible", visible);
        out.put("interactive", distance >= 0 && distance <= sight);

        List<Map<String, Object>> entities = new ArrayList<>();
        if (space != null && visible) {
            for (Entity e : world.descendants(space)) {
                if (sameEntity(e, player)) continue;
                if (Boolean.TRUE.equals(e.attr("slot"))) continue;
                if (!world.isOnGround(e)) continue;
                if (!new Cell(x, y).equals(world.cellOf(e).orElse(null))) continue;

                Map<String, Object> item = summary(world, statuses, symbols, e);
                item.put("distance", world.distance(player, e));
                entities.add(item);
            }
        }
        out.put("entities", entities);
        return out;
    }

    /** 名字、类别、显示符号、一行摘要。 */
    private static Map<String, Object> summary(World world, StatusCatalog statuses,
                                               SymbolCatalog symbols, Entity entity) {
        Map<String, Object> out = new LinkedHashMap<>();
        out.put("name", entity.name());
        out.put("prototype", entity.prototype());
        out.put("symbol", symbols.of(entity.prototype()));
        out.put("kind", kindOf(entity));
        out.put("summary", summarize(world, statuses, entity));
        out.put("lootable", Containers.isLootable(entity));
        out.put("equippable", Boolean.TRUE.equals(entity.attr("equippable")));
        return out;
    }

    /** 只挑几个对玩家有意义的属性，不是把整个属性表倒出来。 */
    private static String summarize(World world, StatusCatalog statuses, Entity entity) {
        List<String> parts = new ArrayList<>();
        if (Stacks.isStack(entity)) {
            parts.add("×" + Stacks.count(entity));
            parts.add("总质量 " + ChangeRenderer.format(Containers.grossMass(world, entity)));
        }
        if (entity.hasAttr("hp")) {
            parts.add("生命 " + ChangeRenderer.format(entity.attr("hp")));
        }
        if (entity.hasAttr("mass")) {
            parts.add("质量 " + ChangeRenderer.format(entity.attr("mass")));
        }
        if (entity.hasAttr("sharpness")) {
            parts.add("锋利 " + ChangeRenderer.format(entity.attr("sharpness")));
        }

        // 状态也是摘要的一部分：看到"燃烧（还剩 9 分）"比看到 burning=true 有用
        for (String key : entity.attrs().keySet()) {
            if (!statuses.isKnown(key) || !Boolean.TRUE.equals(entity.attr(key))) continue;
            String left = remaining(world, entity, key);
            parts.add(statuses.label(key) + (left.isEmpty() ? "" : "（还剩 " + left + "）"));
        }
        if (entity.hasAttr("dead")) parts.add("已倒下");
        return String.join(" · ", parts);
    }

    private static String remaining(World world, Entity entity, String status) {
        Object until = entity.attr(status + World.STATUS_UNTIL_SUFFIX);
        if (!(until instanceof Number n)) return "";

        long left = Math.max(0, n.longValue() - world.now());
        long minutes = left / 60;
        long seconds = left % 60;
        return minutes > 0 ? minutes + " 分 " + seconds + " 秒" : seconds + " 秒";
    }

    private static Map<String, Object> position(World world, Entity entity) {
        Map<String, Object> out = new LinkedHashMap<>();
        out.put("x", cellX(world, entity));
        out.put("y", cellY(world, entity));
        return out;
    }

    private static Object cellX(World world, Entity entity) {
        if (entity == null) return null;
        Cell cell = world.cellOf(entity).orElse(null);
        return cell == null ? null : cell.x();
    }

    private static Object cellY(World world, Entity entity) {
        if (entity == null) return null;
        Cell cell = world.cellOf(entity).orElse(null);
        return cell == null ? null : cell.y();
    }

    private static boolean sameEntity(Entity a, Entity b) {
        return a != null && b != null && a.id() == b.id();
    }

    /** 只影响前端配色，不影响任何规则。 */
    private static String kindOf(Entity entity) {
        if (entity.hasAttr("hp")) return "creature";
        if (Stacks.isStack(entity)) return "item";
        if (entity.prototype() != null && entity.prototype().startsWith("item/")) return "item";
        return "thing";
    }
}
