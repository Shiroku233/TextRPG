package com.textrpg.component;

public record Intent(Entity actor, Entity item, String action, Entity target) {
}
