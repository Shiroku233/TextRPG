package com.textrpg.engine;

import com.textrpg.capability.CapList;
import com.textrpg.capability.Capability;
import com.textrpg.component.Intent;
import com.textrpg.game.Entity;

import java.util.Map;

public class CapabilityModifier {
    public CapList modify(Intent intent)
    {
        CapList list =new CapList();

        Entity actor=intent.actor();

        if(actor!=null&&actor.hasAttr("strength"))
        {
            double s=actor.attr("strength",0.0);
            list.put(Capability.of("ATTACK", Map.of("damage",s)));
        }
        Entity item=intent.item();
        if(item!=null)
        {
            double sharp=item.attr("sharpness",0.0);
            if(sharp>0)
            {
                list.put(Capability.of("STAB",Map.of("damage",sharp/2)));
            }
        }
        return list;
    }
}
