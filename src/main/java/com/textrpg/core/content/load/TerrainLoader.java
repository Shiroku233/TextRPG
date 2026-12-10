package com.textrpg.core.content.load;

import com.fasterxml.jackson.core.JsonLocation;
import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.core.type.TypeReference;
import com.textrpg.core.component.Cell;
import com.textrpg.core.component.Entity;
import com.textrpg.core.content.base.ContentException;
import com.textrpg.core.content.base.Yaml;
import com.textrpg.core.content.catalog.PrototypeCatalog;
import com.textrpg.core.model.world.World;

import java.io.IOException;
import java.io.InputStream;
import java.io.UncheckedIOException;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;

/**
 * 地区地形加载器：把字符地图变成**地形实体**。
 * <p>
 * 作者写地图（好写），引擎按图例建实体（一格一个）。
 * 图例里没有的字符直接报错 —— 不再"未知字符默认可走"。
 * <p>
 * 只有会装东西/挡路/有语义的格子才建实体；普通地面（不在图例里）保持为空，
 * 这样 50×50 也不会凭空多出两千多个实体。
 */
public final class TerrainLoader {

    private static final TypeReference<Raw> SHAPE = new TypeReference<>() {};

    private TerrainLoader() {}

    public static List<Entity> load(World world, String resource, PrototypeCatalog prototypes) {
        Raw raw = read(resource);

        List<String> rows = rows(raw.map());
        if (rows.isEmpty()) {
            throw new ContentException(resource, 0, "地图是空的");
        }
        int width = rows.get(0).length();
        int height = rows.size();

        // 地区由地形数据创建：地形是底子，实体后放上去。
        // 地区是"空间"，不是布景：用普通 id 段，名字里不会出现 1000000
        Entity district = world.createEntity(raw.district().name(), raw.district().prototype());
        for (Map.Entry<String, Object> entry : prototypes.defaults(raw.district().prototype()).entrySet()) {
            district.setAttr(entry.getKey(), entry.getValue());
        }
        district.setAttr("grid_width", (double) width);
        district.setAttr("grid_height", (double) height);
        if (raw.district().description() != null) {
            district.setAttr("description", raw.district().description());
        }

        List<Entity> created = new ArrayList<>();
        for (int y = 0; y < rows.size(); y++) {
            String row = rows.get(y);
            if (row.length() != width) {
                throw new ContentException(resource, 0,
                        "地图第 " + (y + 1) + " 行有 " + row.length()
                                + " 格，但地区宽度是 " + width);
            }
            for (int x = 0; x < row.length(); x++) {
                char symbol = row.charAt(x);
                if (symbol == ' ' || symbol == '.') continue;   // 普通地面不建实体

                String prototype = raw.legend().get(String.valueOf(symbol));
                if (prototype == null) {
                    throw new ContentException(resource, 0,
                            "地图第 " + (y + 1) + " 行第 " + (x + 1)
                                    + " 列的字符 '" + symbol + "' 没有登记在 legend 里");
                }

                Entity terrain = world.createTerrain(nameOf(prototypes, prototype), prototype);
                for (Map.Entry<String, Object> entry : prototypes.defaults(prototype).entrySet()) {
                    terrain.setAttr(entry.getKey(), entry.getValue());
                }

                // 个别格子可以覆盖属性（比如给某扇门指定成对的门）
                Map<String, Object> override = overrides(raw, x, y);
                if (override != null) {
                    applyOverride(terrain, override);
                }

                world.move(terrain, district, new Cell(x, y));
                created.add(terrain);
            }
        }
        return created;
    }

    private static Map<String, Object> overrides(Raw raw, int x, int y) {
        if (raw.tiles() == null) return null;
        return raw.tiles().get(x + "," + y);
    }

    private static void applyOverride(Entity terrain, Map<String, Object> override) {
        for (Map.Entry<String, Object> entry : override.entrySet()) {
            if ("name".equals(entry.getKey())) {
                terrain.setName(String.valueOf(entry.getValue()));
            } else {
                terrain.setAttr(entry.getKey(), entry.getValue());
            }
        }
    }

    private static String nameOf(PrototypeCatalog prototypes, String prototype) {
        Object display = prototypes.defaults(prototype).get("display_name");
        return display == null ? prototype : String.valueOf(display);
    }

    private static List<String> rows(String map) {
        List<String> rows = new ArrayList<>();
        for (String line : map.split("\n", -1)) {
            String row = line.stripTrailing();
            if (!row.isEmpty()) rows.add(row);
        }
        return rows;
    }

    private static Raw read(String resource) {
        try (InputStream in = TerrainLoader.class.getResourceAsStream(resource)) {
            if (in == null) {
                throw new ContentException(resource, 0, "资源不存在（检查路径与 resources 目录）");
            }
            Raw raw = Yaml.MAPPER.readValue(in, SHAPE);
            if (raw == null || raw.district() == null || raw.legend() == null || raw.map() == null) {
                throw new ContentException(resource, 0,
                        "需要 district / legend / map 三个字段");
            }
            return raw;
        } catch (JsonProcessingException ex) {
            JsonLocation loc = ex.getLocation();
            throw new ContentException(resource,
                    loc == null ? 0 : loc.getLineNr(),
                    ex.getOriginalMessage(), ex);
        } catch (IOException ex) {
            throw new UncheckedIOException(ex);
        }
    }

    record Raw(District district, Map<String, String> legend, String map,
               Map<String, Map<String, Object>> tiles) {}

    record District(String name, String prototype, String description) {}
}
