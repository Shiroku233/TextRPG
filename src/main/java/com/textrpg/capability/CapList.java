package com.textrpg.capability;

import java.util.HashMap;
import java.util.Map;

public class CapList {
    //临时产出的能力表，存储 能力名称字符串:能力 的映射
    private final Map<String,Capability> caps=new HashMap<>();

    //转发特定的Map方法，避免把内部的完整接口暴露给调用方
    public void put(Capability c){caps.put(c.key(),c);}
    public Capability get(String key){return caps.get(key);}
    public boolean has(String key){return caps.containsKey(key);}
}
