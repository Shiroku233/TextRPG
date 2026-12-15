package com.textrpg.core.model.world;

import com.textrpg.core.component.Cell;
import com.textrpg.core.component.Entity;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;

/**
 * 世界：所有实体的容器，外加"谁在哪里"的包含关系。
 * <p>
 * 位置是**树**：每个实体最多一个父。一个东西不能同时在两个地方，
 * 这条约束由"只有一个 parent"天然保证，不需要额外检查。
 * <p>
 * 为什么放在 World 而不是 Entity 上：空间是世界的拓扑，不是实体的数据。
 * 放实体身上会让"移动"绕过一致性检查（环检测、边界检查）。
 * <p>
 * <b>网格是空间的可选属性</b>：有 {@code grid_width}/{@code grid_height} 的空间
 * 才有坐标，其直接子必须有 {@link Cell}；没有网格的空间只表达包含关系。
 */
public class World
{
    /**
     * 状态到期时间的属性后缀。
     * <p>
     * 状态 {@code burning} 落地为 {@code burning = true} 与 {@code burning_until = 到期时刻}。
     * 这是内部约定，界面层应当把它隐藏起来 —— 玩家看到的是"还剩 3 分钟"。
     */
    public static final String STATUS_UNTIL_SUFFIX = "_until";

    /** 周期的下次触发时刻。只有声明了 {@code every} 的状态才有。 */
    public static final String STATUS_NEXT_SUFFIX = "_next";

    private int nextId=1;  //实体id按创造顺序依次赋值
    private int nextTerrainId=1_000_000;  //地形单独一段，避免把玩家编号顶到一千多
    private final Map<Integer,Entity> entities=new HashMap<>();  //存储所有实体

    private long now=0;    //世界时钟，单位秒；从 0 开始

    // 位置树：child -> parent，以及 parent -> children 的索引。
    // 两个索引同时维护，是为了让"这里有什么"不必全表扫描。
    private final Map<Integer,Integer> parents=new HashMap<>();
    private final Map<Integer,List<Integer>> children=new HashMap<>();

    // 只有父空间有网格时才有值
    private final Map<Integer,Cell> cells=new HashMap<>();

    // 空间 id → (格子键 → 地形实体 id)。地形是静态布景，
    // 用索引把 terrainAt 从"扫描整个空间"降到一次查表。
    private final Map<Integer,Map<Long,Integer>> terrainIndex=new HashMap<>();

    public Entity createEntity(String name, String prototype)
    {
        return createEntity(name, prototype, nextId++);
    }

    /**
     * 地形实体单独一段 id。
     * <p>
     * 地形是静态布景，50×50 就有一千多个；如果和生物、物品共用自增 id，
     * 玩家会看到 `玩家#1104` 这种编号。分成两段后，可见对象的编号仍然很小。
     */
    public Entity createTerrain(String name, String prototype)
    {
        return createEntity(name, prototype, nextTerrainId++);
    }

    private Entity createEntity(String name, String prototype, int id)
    {
        //传入 name 与 prototype 创造实体；id 由世界分配，内容数据里不写 id。
        //名字一律带上 id：重名的东西（两段断木棍）才能被分别指名。
        Entity e=new Entity(id,name + "#" + id,prototype);
        entities.put(e.id(),e);
        return e;
    }

    // ---------------- 存档还原 ----------------

    /** 读档专用：按原 id、原名恢复实体（不重新拼 #id）。 */
    public Entity restoreEntity(int id, String name, String prototype)
    {
        if (entities.containsKey(id)) {
            throw new IllegalArgumentException("重复的实体 id: " + id);
        }
        Entity e = new Entity(id, name, prototype);
        entities.put(id, e);
        return e;
    }

    /** 读档专用：恢复下一次分配的 id。 */
    public void restoreCounters(int nextId, int nextTerrainId)
    {
        this.nextId = nextId;
        this.nextTerrainId = nextTerrainId;
    }

    /** 读档专用：恢复时钟。 */
    public void restoreClock(long now)
    {
        this.now = now;
    }

    /** 读档专用：直接建立父子/坐标关系，绕开"进入地形槽"的重定向。 */
    public void restorePlacement(Entity child, Entity parent, Cell cell)
    {
        detach(child);
        if (parent == null) return;

        parents.put(child.id(), parent.id());
        children.computeIfAbsent(parent.id(), k -> new ArrayList<>()).add(child.id());
        if (cell != null) cells.put(child.id(), cell);

        if (cell != null && Boolean.TRUE.equals(child.attr("terrain"))) {
            terrainIndex.computeIfAbsent(parent.id(), k -> new HashMap<>())
                    .put(cellKey(cell), child.id());
        }
    }

    /** 当前的下一个普通实体 id（存档用）。 */
    public int nextId() { return nextId; }

    /** 当前的下一个地形实体 id（存档用）。 */
    public int nextTerrainId() { return nextTerrainId; }

    // ---------------- 读接口 ----------------
    // 写操作应经 Applicator，不要绕过 World.setEntityAttr 直接改。

    /** 按 id 查。id 唯一，所以返回 Optional。 */
    public Optional<Entity> findById(int id){return Optional.ofNullable(entities.get(id));}

    /**
     * 按名字查，支持两种写法：
     * <ul>
     *   <li>完整名 {@code 木棍#3} —— 精确匹配</li>
     *   <li>基础名 {@code 木棍} —— 匹配所有以此开头的实体（{@code 木棍#}）</li>
     * </ul>
     * 先试精确匹配，再试前缀。两者都可能返回多个，歧义由调用方处理。
     * <p>
     * 这样玩家可以一直说"木棍"，只有出现两个时才需要写 {@code 木棍#3}。
     */
    public List<Entity> findByName(String name)
    {
        List<Entity> exact=new ArrayList<>();
        for(Entity e:entities.values()) if(e.name().equals(name)) exact.add(e);
        if (!exact.isEmpty()) return exact;

        String prefix = name + "#";
        List<Entity> prefixed=new ArrayList<>();
        for(Entity e:entities.values()) if(e.name().startsWith(prefix)) prefixed.add(e);
        return prefixed;
    }

    /** 按原型查。 */
    public List<Entity> findByPrototype(String prototype)
    {
        List<Entity> hit=new ArrayList<>();
        for(Entity e:entities.values()) if(e.prototype().equals(prototype)) hit.add(e);
        return hit;
    }

    /** 返回快照，避免调用方改到内部集合。 */
    public List<Entity> getAllEntity(){ return List.copyOf(entities.values());}

    //唯一写入口。后续的事务/撤销日志会挂在这里，不要绕过它直接 setAttr
    public void setEntityAttr(Entity e,String key,Object v){e.setAttr(key,v);}

    //删除也是写操作，同样只经这里
    public void removeEntityAttr(Entity e,String key){e.removeAttr(key);}

    /**
     * 从世界上彻底移除一个实体。
     * <p>
     * 拒绝销毁"还装着东西"的实体 —— 内容物跟着消失或变成孤儿，
     * 这两种都是难查的静默错误。要销毁容器，先把里面的东西拿出来。
     * 空的本体容器（手/嘴）属于身体的一部分，会随身体一起自动消失。
     */
    public void destroyEntity(Entity e)
    {
        if (e == null) {
            throw new IllegalArgumentException("destroy: 实体为 null");
        }
        List<Entity> children = contents(e);
        if (!children.isEmpty()) {
            // 本体容器是身体的一部分：空的本体容器随身体一起消失；
            // 其它内容物必须由调用方先处理，避免静默丢失。
            for (Entity child : children) {
                if (!Containers.isIntrinsic(child) || !contents(child).isEmpty()) {
                    throw new IllegalArgumentException(
                            "不能销毁还有内容的实体: " + e.name() + "（先把里面的东西拿走）");
                }
            }
            for (Entity child : children) {
                destroyEntity(child);
            }
        }
        detach(e);
        entities.remove(e.id());
    }

    /**
     * 销毁实体，但先把所有后代（人、物品、槽里的东西）弹到它所在的格子上。
     * <p>
     * 用于"树倒了"：树下的人、树冠的果子要掉到地上，而不是跟着树一起消失。
     * 槽本身不保留（空槽没有意义），普通内容物直接落到格子。
     */
    public void destroyAndEject(Entity e)
    {
        if (e == null) {
            throw new IllegalArgumentException("destroyAndEject: 实体为 null");
        }

        Entity space = locationOf(e).orElse(null);
        Cell cell = cellOf(e).orElse(null);
        if (space == null || cell == null) {
            destroyEntity(e);
            return;
        }

        for (Entity child : new ArrayList<>(contents(e))) {
            ejectRecursive(child, space, cell);
        }
        destroyEntity(e);
    }

    /** 先递归弹出子孙，再移动自己；槽是空壳，弹出后直接销毁。 */
    private void ejectRecursive(Entity node, Entity space, Cell cell)
    {
        for (Entity child : new ArrayList<>(contents(node))) {
            ejectRecursive(child, space, cell);
        }

        // 本体容器是身体的一部分，不是可掉落物：只清出内容，容器本身销毁。
        if (Containers.isIntrinsic(node)) {
            destroyEntity(node);
            return;
        }

        if (Boolean.TRUE.equals(node.attr("slot"))) {
            destroyEntity(node);
        } else {
            // 直接落格：不能走 move 的"进入地形槽"重定向，
            // 否则树还没销毁，人会被塞回树下槽。
            placeAt(node, space, cell);
        }
    }

    /** 把实体直接放到某格，绕开"进入地形槽"的语义（只给弹出用）。 */
    private void placeAt(Entity child, Entity space, Cell cell)
    {
        detach(child);
        parents.put(child.id(), space.id());
        children.computeIfAbsent(space.id(), k -> new ArrayList<>()).add(child.id());
        cells.put(child.id(), cell);

        if (Boolean.TRUE.equals(child.attr("terrain"))) {
            terrainIndex.computeIfAbsent(space.id(), k -> new HashMap<>())
                    .put(cellKey(cell), child.id());
        }
    }

    // ---------------- 时间 ----------------

    /** 当前时刻，单位秒。 */
    public long now(){ return now; }

    /** 一个到期的状态（谁、哪个状态）。 */
    public record Expired(Entity entity, String status) {}

    /**
     * 推进时间，返回**刚刚到期**的状态。
     * <p>
     * 这里只发现、不修改：真正的删除由调用方构造 {@code Change.StatusRemove}
     * 交给 Applicator 执行。否则"定时器"就成了绕过唯一写入口的后门。
     * <p>
     * 目前是轮询所有实体。实体与状态上百之后要换成优先队列，这条记在文档里。
     */
    public List<Expired> advance(long seconds)
    {
        if (seconds <= 0) return List.of();
        now += seconds;

        List<Expired> expired = new ArrayList<>();
        for (Entity e : entities.values()) {
            for (String key : e.attrs().keySet()) {
                if (!key.endsWith(STATUS_UNTIL_SUFFIX)) continue;

                Object until = e.attr(key);
                if (until instanceof Number n && n.doubleValue() <= now) {
                    expired.add(new Expired(e, key.substring(0, key.length() - STATUS_UNTIL_SUFFIX.length())));
                }
            }
        }
        return expired;
    }

    /**
     * 改名。只换 {@code #} 之前的部分，{@code #id} 永远保留。
     * <p>
     * 名字里不允许出现 {@code #}：那是分隔符，写进去会让"基础名#id"的解析变歧义。
     */
    public void rename(Entity e, String baseName)
    {
        if (e == null) {
            throw new IllegalArgumentException("rename: 实体为 null");
        }
        if (baseName == null || baseName.isBlank()) {
            throw new IllegalArgumentException("名字不能为空");
        }
        if (baseName.contains("#")) {
            throw new IllegalArgumentException("名字里不能有 #（# 后面是 id，由系统维护）");
        }
        if (baseName.contains("-")) {
            throw new IllegalArgumentException("名字里不能有 -（- 用来分隔物品与目标）");
        }
        e.setName(baseName + "#" + e.id());
    }

    // ---------------- 位置 ----------------

    /** 这个空间有没有网格。由 {@code grid_width} / {@code grid_height} 两个属性决定。 */
    public boolean hasGrid(Entity space)
    {
        return space != null
                && space.hasAttr("grid_width")
                && space.hasAttr("grid_height");
    }

    public int gridWidth(Entity space){ return space.attr("grid_width", 0.0).intValue(); }
    public int gridHeight(Entity space){ return space.attr("grid_height", 0.0).intValue(); }

    /** 空间的地形在 {@link #terrainAt}：地形现在是实体，不再是字符表。 */

    /**
     * 这一格能不能站人：在边界内，且地形允许通行。
     * <p>
     * 普通地面（没有地形实体）一律可走；地形实体的 {@code passable} 决定其余。
     * 墙没有 passable，水有（但会带危险状态）。
     */
    public boolean canWalk(Entity space, Cell cell) {
        if (space == null || cell == null || !hasGrid(space)) return false;
        if (cell.x() < 0 || cell.y() < 0
                || cell.x() >= gridWidth(space) || cell.y() >= gridHeight(space)) {
            return false;
        }
        Entity terrain = terrainAt(space, cell).orElse(null);
        return terrain == null || Boolean.TRUE.equals(terrain.attr("passable"));
    }

    /** 移到没有网格的空间。有网格的空间必须用带格子的重载。 */
    public void move(Entity child, Entity parent) {
        move(child, parent, null);
    }

    /**
     * 移动实体。
     * <p>
     * 有网格的空间要求给出格子，且必须在边界内 —— 让"越界"在移动时就失败，
     * 而不是等到渲染或计算距离时才发现。
     * <p>
     * {@code parent} 为 null 表示"从任何地方拿出来"；{@code cell} 为 null 表示不关心坐标。
     */
    public void move(Entity child, Entity parent, Cell cell)
    {
        if (child == null) {
            throw new IllegalArgumentException("move: 要移动的实体为 null");
        }
        if (parent != null && isSelfOrDescendant(parent, child)) {
            throw new IllegalArgumentException(
                    "不能把 " + child.name() + " 放进它自己或它的子孙 " + parent.name() + " 里");
        }

        if (parent == null) {
            detach(child);
            return;
        }

        if (hasGrid(parent)) {
            if (cell == null) {
                throw new IllegalArgumentException(
                        "空间 " + parent.name() + " 有网格，移动 " + child.name() + " 必须给格子");
            }
            requireInside(parent, cell);

            // 一格一个地形：地形之间不能互相叠
            if (Boolean.TRUE.equals(child.attr("terrain"))) {
                Entity existing = terrainAt(parent, cell).orElse(null);
                if (existing != null && existing.id() != child.id()) {
                    throw new IllegalArgumentException(
                            "格子 (" + cell.x() + "," + cell.y() + ") 已经有地形 "
                                    + existing.name() + "，不能再放 " + child.name());
                }
            }

            // 生物走到有地形的格子上，实际是"进入地形的槽"
            Entity terrain = terrainAt(parent, cell).orElse(null);
            if (terrain != null && child.hasAttr("hp")) {
                if (!Boolean.TRUE.equals(terrain.attr("passable"))) return;   // 墙：不动
                // 会躲危险的生物（AI）不会主动踏进水里
                if (terrain.attr("danger", 0.0) > 0
                        && Boolean.TRUE.equals(child.attr("avoid_danger"))) {
                    return;
                }
                if (terrain.hasAttr("enter_slot")) {
                    Entity slot = slotOf(terrain, String.valueOf(terrain.attr("enter_slot")));
                    move(child, slot, null);
                    return;
                }
            }
        } else if (cell != null) {
            throw new IllegalArgumentException(
                    "空间 " + parent.name() + " 没有网格，不能给 " + child.name() + " 指定格子");
        }

        detach(child);
        parents.put(child.id(), parent.id());
        children.computeIfAbsent(parent.id(), k -> new ArrayList<>()).add(child.id());
        if (cell != null) cells.put(child.id(), cell);

        // 地形进索引，供 terrainAt 常数时间查询
        if (cell != null && Boolean.TRUE.equals(child.attr("terrain"))) {
            terrainIndex.computeIfAbsent(parent.id(), k -> new HashMap<>())
                    .put(cellKey(cell), child.id());
        }
    }

    /** 实体自己记的坐标（不沿父链解析）。 */
    public Optional<Cell> directCellOf(Entity e)
    {
        if (e == null) return Optional.empty();
        return Optional.ofNullable(cells.get(e.id()));
    }

    /** 实体所在的格子：沿父链找到第一个带坐标的祖先（通常是地形实体）。 */
    public Optional<Cell> cellOf(Entity e)
    {
        Entity current = e;
        while (current != null) {
            Cell cell = cells.get(current.id());
            if (cell != null) return Optional.of(cell);
            Integer parentId = parents.get(current.id());
            current = (parentId == null) ? null : entities.get(parentId);
        }
        return Optional.empty();
    }

    /** 实体所在的空间：沿父链找到第一个**有网格**的祖先。不在任何地方时为空。 */
    public Optional<Entity> locationOf(Entity e)
    {
        Entity current = e;
        while (current != null) {
            if (hasGrid(current)) return Optional.of(current);
            Integer parentId = parents.get(current.id());
            current = (parentId == null) ? null : entities.get(parentId);
        }
        return Optional.empty();
    }

    /**
     * 这个实体是不是"在地上"：可以出现在地图/附近列表里。
     * <p>
     * 被玩家拿着、装在背包里、放在别的容器里的，都不算 —— 它们的位置随携带者走，
     * 但视觉上不该出现在地图格子上。
     */
    public boolean isOnGround(Entity e)
    {
        Entity current = parentOf(e).orElse(null);
        while (current != null) {
            if (hasGrid(current)) return true;                       // 到达空间
            if (Boolean.TRUE.equals(current.attr("terrain"))) return true;  // 站在地形上
            if (Boolean.TRUE.equals(current.attr("slot"))) {         // 地形槽：继续往上
                current = parentOf(current).orElse(null);
                continue;
            }
            return false;   // 被别的实体装着
        }
        return false;
    }

    /** 直接父实体（容器关系），不做空间解析。 */
    public Optional<Entity> parentOf(Entity e)
    {
        if (e == null) return Optional.empty();
        Integer parentId = parents.get(e.id());
        return (parentId == null) ? Optional.empty() : Optional.ofNullable(entities.get(parentId));
    }

    /**
     * 这一格的地形实体；没有（普通地面）则为空。
     * <p>
     * 地形是空间的直接子实体，带 {@code terrain: true} 和坐标。
     */
    public Optional<Entity> terrainAt(Entity space, Cell cell)
    {
        if (space == null || cell == null) return Optional.empty();

        Map<Long, Integer> index = terrainIndex.get(space.id());
        if (index == null) return Optional.empty();

        Integer id = index.get(cellKey(cell));
        if (id == null) return Optional.empty();

        Entity terrain = entities.get(id);
        return (terrain == null) ? Optional.empty() : Optional.of(terrain);
    }

    /** 格子 → 索引键。x/y 各占 32 位，够用且没有装箱。 */
    private static long cellKey(Cell cell)
    {
        return ((long) cell.x() << 32) ^ (cell.y() & 0xffffffffL);
    }

    /** 实体此刻脚下的地形（沿父链找带 terrain 标记的祖先）；空地为空。 */
    public Optional<Entity> standingOn(Entity e)
    {
        Entity current = e;
        while (current != null) {
            if (Boolean.TRUE.equals(current.attr("terrain"))) return Optional.of(current);
            Integer parentId = parents.get(current.id());
            current = (parentId == null) ? null : entities.get(parentId);
        }
        return Optional.empty();
    }

    /** 空间里所有东西（含地形槽里的），按父链递归。 */
    public List<Entity> descendants(Entity space)
    {
        List<Entity> out = new ArrayList<>();
        collect(space, out);
        return out;
    }

    /**
     * 地形上的槽，按需创建。
     * <p>
     * 空地形不预先建槽 —— 50×50 全建会平白多出几千个实体。
     */
    public Entity slotOf(Entity terrain, String slotName)
    {
        for (Entity child : contents(terrain)) {
            if (slotName.equals(child.attr("slot_name"))) return child;
        }

        Entity slot = createEntity(terrain.name() + "的" + slotName, "place/slot");
        slot.setAttr("slot_name", slotName);
        slot.setAttr("container", true);
        slot.setAttr("slot", true);
        move(slot, terrain);
        return slot;
    }

    private void collect(Entity parent, List<Entity> out)
    {
        for (Entity child : contents(parent)) {
            out.add(child);
            collect(child, out);
        }
    }

    /** 某个空间的直接内容物。 */
    public List<Entity> contents(Entity space)
    {
        if (space == null) return List.of();
        List<Integer> ids = children.get(space.id());
        if (ids == null) return List.of();

        List<Entity> out = new ArrayList<>(ids.size());
        for (Integer id : ids) {
            Entity e = entities.get(id);
            if (e != null) out.add(e);
        }
        return out;
    }

    /** 某个空间里某个格子上的东西。 */
    public List<Entity> contentsAt(Entity space, Cell cell)
    {
        if (space == null || cell == null) return List.of();

        List<Entity> out = new ArrayList<>();
        for (Entity e : contents(space)) {
            if (cell.equals(cells.get(e.id()))) out.add(e);
        }
        return out;
    }

    /** 与实体同处一地的其它东西（含这一格地形槽里的）。没有位置时为空。 */
    public List<Entity> here(Entity e)
    {
        Optional<Entity> space = locationOf(e);
        Optional<Cell> cell = cellOf(e);
        if (space.isEmpty() || cell.isEmpty()) return List.of();

        List<Entity> out = new ArrayList<>();
        for (Entity other : descendants(space.get())) {
            if (other.id() == e.id()) continue;
            if (Boolean.TRUE.equals(other.attr("slot"))) continue;   // 槽本身不算"东西"
            if (cell.get().equals(cellOf(other).orElse(null))) out.add(other);
        }
        return out;
    }

    /**
     * 两个实体之间的距离（切比雪夫）。
     * <p>
     * 返回 <b>-1</b> 表示"不可比"：两者不在同一空间、空间没有网格、或有一方没有坐标。
     * 用 -1 而不是抛错，是为了让规则能把它当普通数值判断
     * （{@code distance(...) >= 0 and distance(...) <= 1}）。
     */
    public double distance(Entity a, Entity b)
    {
        if (a == null || b == null) return -1;
        if (a.id() == b.id()) return 0;

        Entity spaceA = locationOf(a).orElse(null);
        Entity spaceB = locationOf(b).orElse(null);
        if (spaceA == null || spaceB == null || spaceA.id() != spaceB.id()) return -1;
        if (!hasGrid(spaceA)) return -1;

        Cell ca = cellOf(a).orElse(null);
        Cell cb = cellOf(b).orElse(null);
        if (ca == null || cb == null) return -1;

        return Math.max(Math.abs(ca.x() - cb.x()), Math.abs(ca.y() - cb.y()));
    }

    private void requireInside(Entity space, Cell cell)
    {
        int w = gridWidth(space);
        int h = gridHeight(space);
        if (cell.x() < 0 || cell.y() < 0 || cell.x() >= w || cell.y() >= h) {
            throw new IllegalArgumentException(
                    "格子 (" + cell.x() + "," + cell.y() + ") 超出 " + space.name()
                            + " 的范围 " + w + "x" + h);
        }
    }

    private void detach(Entity child)
    {
        Cell oldCell = cells.remove(child.id());

        Integer oldParent = parents.remove(child.id());
        if (oldParent == null) return;

        // 地形离开原格：同步清掉索引
        if (oldCell != null && Boolean.TRUE.equals(child.attr("terrain"))) {
            Map<Long, Integer> index = terrainIndex.get(oldParent);
            if (index != null) {
                index.remove(cellKey(oldCell));
                if (index.isEmpty()) terrainIndex.remove(oldParent);
            }
        }

        List<Integer> siblings = children.get(oldParent);
        if (siblings == null) return;

        siblings.remove(Integer.valueOf(child.id()));
        if (siblings.isEmpty()) children.remove(oldParent);
    }

    private boolean isSelfOrDescendant(Entity candidate, Entity ancestor)
    {
        Integer current = candidate.id();
        while (current != null) {
            if (current.equals(ancestor.id())) return true;
            current = parents.get(current);
        }
        return false;
    }
}
