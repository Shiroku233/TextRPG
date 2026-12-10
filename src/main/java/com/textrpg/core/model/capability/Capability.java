package com.textrpg.core.model.capability;

import java.util.Map;

public record Capability(String key, Map<String,Object> params) {
    public static Capability of(String key,Map<String,Object> p){return new Capability(key,p);}
}
