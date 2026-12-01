package com.textrpg.component;

import com.textrpg.game.Entity;

public record Change(String op, Entity target,String key,Object value) {
}
