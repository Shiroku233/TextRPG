package com.textrpg.game;

import java.util.*;

public class World
{
    private int nextId=1;  //实体id按创造顺序依次赋值
    private final Map<Integer,Entity> entities=new HashMap<>();  //存储所有实体

    public Entity createEntity(String name,String model)
    {
        //传入name和model创造实体
        Entity e=new Entity(nextId++,name,model);
        entities.put(e.id(),e);
        return e;
    }
    public Entity getEntityById(int id){return entities.get(id);}
    public Collection<Entity> getAllEntity(){ return entities.values();}

    public List<Entity> getEntitiesByModel(String model)
    {
        List<Entity> results=new ArrayList<>();
        for(Entity e:entities.values())
        {
            if(e.model().equals(model)) results.add(e);
        }
        return results;
    }

    //读接口，写操作应经 Applicator
    public void setEntityAttr(Entity e,String key,Object v){e.setAttr(key,v);}
}
