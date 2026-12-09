package com.textrpg.web;

import com.textrpg.component.Cell;
import com.textrpg.component.Entity;
import com.textrpg.content.StatusCatalog;
import com.textrpg.engine.ChangeRenderer;
import com.textrpg.game.World;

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
 *   <li>持有物在 {@code hand} / {@code bag} 两个列表里，由物品的 {@code slot} 属性区分</li>
 * </ul>
 */
public final class Viewport {

    private Viewport() {}

    public static Map<String, Object> build(World world, Entity player,
                                            List<String> commands, StatusCatalog statuses) {
        Map<String, Object> out = new LinkedHashMap<>();

        Entity space = world.locationOf(player).orElse(null);
        out.put("space", space == null ? null : space.name());

        boolean grid = world.hasGrid(space);
        out.put("width", grid ? world.gridWidth(space) : 0);
        out.put("height", grid ? world.gridHeight(space) : 0);

        out.put("actor", position(world, player));

        int sight = (player == null) ? 3 : player.attr("sight_range", 3.0).intValue();
        out.put("sight", sight);
        out.put("time", world.now());

        List<Map<String, Object>> entities = new ArrayList<>();
        if (space != null) {
            for (Entity e : world.contents(space)) {
                if (sameEntity(e, player)) continue;

                Map<String, Object> item = summary(world, statuses, e);
                item.put("x", cellX(world, e));
                item.put("y", cellY(world, e));
                item.put("distance", world.distance(player, e));
                entities.add(item);
            }
        }
        out.put("entities", entities);

        List<Map<String, Object>> hand = new ArrayList<>();
        List<Map<String, Object>> bag = new ArrayList<>();
        if (player != null) {
            for (Entity e : world.contents(player)) {
                if ("bag".equals(e.attr("slot"))) {
                    bag.add(summary(world, statuses, e));
                } else {
                    hand.add(summary(world, statuses, e));
                }
            }
        }
        out.put("hand", hand);
        out.put("bag", bag);

        out.put("commands", commands);
        return out;
    }

    /** 单格预览：这一格有什么，离玩家多远。 */
    public static Map<String, Object> cell(World world, Entity player, int x, int y,
                                           StatusCatalog statuses) {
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
        int sight = (player == null) ? 0 : player.attr("sight_range", 3.0).intValue();
        boolean visible = distance >= 0 && distance <= sight;
        out.put("visible", visible);

        List<Map<String, Object>> entities = new ArrayList<>();
        if (space != null && visible) {
            for (Entity e : world.contentsAt(space, new Cell(x, y))) {
                if (sameEntity(e, player)) continue;

                Map<String, Object> item = summary(world, statuses, e);
                item.put("distance", world.distance(player, e));
                entities.add(item);
            }
        }
        out.put("entities", entities);
        return out;
    }

    /** 名字、类别、一行摘要。 */
    private static Map<String, Object> summary(World world, StatusCatalog statuses, Entity entity) {
        Map<String, Object> out = new LinkedHashMap<>();
        out.put("name", entity.name());
        out.put("prototype", entity.prototype());
        out.put("kind", kindOf(entity));
        out.put("summary", summarize(world, statuses, entity));
        return out;
    }

    /** 只挑几个对玩家有意义的属性，不是把整个属性表倒出来。 */
    private static String summarize(World world, StatusCatalog statuses, Entity entity) {
        List<String> parts = new ArrayList<>();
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
            parts.add(statuses.label(key) + "（还剩 " + remaining(world, entity, key) + "）");
        }
        return String.join(" · ", parts);
    }

    private static String remaining(World world, Entity entity, String status) {
        Object until = entity.attr(status + World.STATUS_UNTIL_SUFFIX);
        if (!(until instanceof Number n)) return "时长未知";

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
        if (entity.prototype() != null && entity.prototype().startsWith("item/")) return "item";
        return "thing";
    }
}
