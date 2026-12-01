package com.textrpg.game;

import java.util.HashMap;
import java.util.Map;

public class Entity
{
    private final int id;
    private final String name;
    private final String model;
    private final Map<String,Object> attrs=new HashMap<>();

    public Entity(int id,String name,String model)
    {
        this.id=id;
        this.name=name;  //实体名称
        this.model=model;  //实体模型，如stick，goblin，是初步判定属性的字段
    }
    public int id(){return this.id;}
    public String name(){return this.name;}
    public String model(){return this.model;}

    //获取属性
    public Object attr(String key){return attrs.get(key);}
    @SuppressWarnings("unchecked")
    public <T> T attr(String key,T def)
    {
        if(attrs.containsKey(key))
            return (T) attrs.get(key);
        return def;
    }

    public void setAttr(String key,Object value){attrs.put(key,value);}
    public boolean hasAttr(String key){return attrs.containsKey(key);}
}
