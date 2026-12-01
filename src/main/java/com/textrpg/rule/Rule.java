package com.textrpg.rule;

import com.textrpg.capability.CapList;
import com.textrpg.component.Effect;
import com.textrpg.component.Intent;
import com.textrpg.game.World;

import java.util.function.Function;
import java.util.function.Predicate;

public class Rule {
    public final String id;
    public final String action;  //适配的action
    public final Predicate<Ctx> condition;
    public final Function<Ctx, Effect> effectMaker;

    public Rule(String id,String action,
                Predicate<Ctx> condition,
                Function<Ctx,Effect> effectMaker){
        this.id=id;
        this.action=action;
        this.condition=condition;
        this.effectMaker=effectMaker;
    }

    //求值上下文
    public record Ctx(World world, Intent intent, CapList caps){}
}
