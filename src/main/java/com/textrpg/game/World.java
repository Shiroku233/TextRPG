package com.textrpg.game;

import com.textrpg.component.Entity;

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
 * 放实体身上会让"移动"绕过一致性检查（环检测）。
 * <p>
 * 现在还没有坐标（网格是 W2 的事）：位置只有"属于哪个空间"。
 */
public class World
{
    private int nextId=1;  //实体id按创造顺序依次赋值
    private final Map<Integer,Entity> entities=new HashMap<>();  //存储所有实体

    // 位置树：child -> parent，以及 parent -> children 的索引。
    // 两个索引同时维护，是为了让"这里有什么"不必全表扫描。
    private final Map<Integer,Integer> parents=new HashMap<>();
    private final Map<Integer,List<Integer>> children=new HashMap<>();

    public Entity createEntity(String name, String prototype)
    {
        //传入 name 与 prototype 创造实体；id 由世界分配，内容数据里不写 id
        Entity e=new Entity(nextId++,name,prototype);
        entities.put(e.id(),e);
        return e;
    }

    // ---------------- 读接口 ----------------
    // 写操作应经 Applicator，不要绕过 World.setEntityAttr 直接改。

    /** 按 id 查。id 唯一，所以返回 Optional。 */
    public Optional<Entity> findById(int id){return Optional.ofNullable(entities.get(id));}

    /** 按显示名查。允许重名，返回列表；歧义由调用方处理。 */
    public List<Entity> findByName(String name)
    {
        List<Entity> hit=new ArrayList<>();
        for(Entity e:entities.values()) if(e.name().equals(name)) hit.add(e);
        return hit;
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

    // ---------------- 位置 ----------------

    /**
     * 移动实体。{@code parent} 为 null 表示"从任何地方拿出来"。
     * <p>
     * 会拒绝把实体移进它自己的后代 —— 那会让包含关系成环，
     * 之后所有"往上找父"的遍历都会死循环。
     */
    public void move(Entity child, Entity parent)
    {
        if (child == null) {
            throw new IllegalArgumentException("move: 要移动的实体为 null");
        }
        if (parent != null && isSelfOrDescendant(parent, child)) {
            throw new IllegalArgumentException(
                    "不能把 " + child.name() + " 放进它自己或它的子孙 " + parent.name() + " 里");
        }

        detach(child);
        if (parent != null) {
            parents.put(child.id(), parent.id());
            children.computeIfAbsent(parent.id(), k -> new ArrayList<>()).add(child.id());
        }
    }

    /** 实体所在的空间。不在任何地方时为空。 */
    public Optional<Entity> locationOf(Entity e)
    {
        if (e == null) return Optional.empty();
        Integer parentId = parents.get(e.id());
        return (parentId == null) ? Optional.empty() : Optional.ofNullable(entities.get(parentId));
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

    /** 与实体同处一地的其它东西（不含它自己）。没有位置时为空。 */
    public List<Entity> here(Entity e)
    {
        Optional<Entity> location = locationOf(e);
        if (location.isEmpty()) return List.of();

        List<Entity> out = new ArrayList<>();
        for (Entity other : contents(location.get())) {
            if (other.id() != e.id()) out.add(other);
        }
        return out;
    }

    private void detach(Entity child)
    {
        Integer oldParent = parents.remove(child.id());
        if (oldParent == null) return;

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
