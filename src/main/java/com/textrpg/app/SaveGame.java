package com.textrpg.app;

import java.util.List;
import java.util.Map;

/**
 * 存档的数据形状（JSON 一一对应）。
 * <p>
 * 只存"世界状态"：模板、规则不存，读档时重新从资源加载。
 */
public record SaveGame(int schemaVersion,
                       String gameVersion,
                       long time,
                       int playerId,
                       int nextId,
                       int nextTerrainId,
                       Map<Integer, Long> aiNextAt,
                       List<SavedEntity> entities,
                       List<SavedLink> parents,
                       List<SavedCell> cells,
                       long worldSeed) {

    /** 兼容旧构造：没有世界种子的存档（schema v1）。 */
    public SaveGame(int schemaVersion, String gameVersion, long time, int playerId,
                    int nextId, int nextTerrainId, Map<Integer, Long> aiNextAt,
                    List<SavedEntity> entities, List<SavedLink> parents, List<SavedCell> cells) {
        this(schemaVersion, gameVersion, time, playerId, nextId, nextTerrainId,
                aiNextAt, entities, parents, cells, 0L);
    }

    /** 一个实体的全部持久状态。attrs 里的数值由读档方归一化为 Double。 */
    public record SavedEntity(int id, String prototype, String name, Map<String, Object> attrs) {}

    /** 父子关系：child 挂在 parent 下。 */
    public record SavedLink(int child, int parent) {}

    /** 实体直接所在的格子。 */
    public record SavedCell(int entity, int x, int y) {}
}
