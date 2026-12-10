package com.textrpg.core.model.capability;

import java.util.Collections;
import java.util.HashMap;
import java.util.Map;
import java.util.Set;

public class CapList {
    //临时产出的能力表，存储 能力名称字符串:能力 的映射
    private final Map<String,Capability> caps=new HashMap<>();

    //转发特定的Map方法，避免把内部的完整接口暴露给调用方
    public void put(Capability c){caps.put(c.key(),c);}
    public Capability get(String key){return caps.get(key);}
    public boolean has(String key){return caps.containsKey(key);}

    //只读的能力名集合，供调试与遍历
    public Set<String> keySet(){ return Collections.unmodifiableSet(caps.keySet()); }
    public int size(){ return caps.size(); }
    public boolean isEmpty(){ return caps.isEmpty(); }

    @Override
    public String toString(){ return caps.toString(); }

}
