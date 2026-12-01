package com.textrpg.component;

import com.textrpg.game.Entity;

public record Intent(Entity actor, Entity item, String action, Entity target) {
}
