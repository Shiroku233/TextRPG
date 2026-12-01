package com.textrpg.rule;

import com.textrpg.component.Effect;
import com.textrpg.game.Entity;

import java.util.List;
import java.util.Map;

public class RuleTable
{
    public static List<Rule> build()
    {
        Rule attack=new Rule(
                "attack_melee",
                "attack",
                ctx -> {
                    // 条件：目标有 hp，且 actor 有 ATTACK 能力
                    return ctx.intent().target() != null
                            && ctx.intent().target().hasAttr("hp")
                            && ctx.caps().has("ATTACK");
                },
                ctx -> {
                    int dmg = (int) ctx.caps().get("ATTACK").params().get("damage");
                    Entity target = ctx.intent().target();
                    int hp = target.attr("hp", 0);
                    return new Effect("MODIFY_ATTR", Map.of(
                            "target", target,
                            "key", "hp",
                            "value", hp - dmg
                    ));
                }
        );
        return List.of(attack);
    }
}
