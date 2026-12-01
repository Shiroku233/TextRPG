package com.textrpg.component;

import java.util.Map;

public record Effect(String op, Map<String,Object> params) {
}
