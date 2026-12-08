package com.textrpg.engine;

import com.textrpg.component.Change;
import com.textrpg.component.Effect;
import com.textrpg.game.Entity;
import com.textrpg.rule.Rule;

public class Resolver {
    public Change resolve(Rule rule, Effect effect)
    {
        return switch(effect.op())
        {
            case Effect.MODIFY_ATTR->new Change(
                    Change.SET_ATTR,
                    (Entity) effect.params().get("target"),
                    (String) effect.params().get("key"),
                    effect.params().get("value")
            );
            default -> throw new IllegalArgumentException("unknown effect: "+effect.op());
        };
    }
}
