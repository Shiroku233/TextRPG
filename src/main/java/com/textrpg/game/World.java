package com.textrpg.game;

import com.textrpg.component.Entity;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;

public class World
{
    private int nextId=1;  //实体id按创造顺序依次赋值
    private final Map<Integer,Entity> entities=new HashMap<>();  //存储所有实体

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
}
