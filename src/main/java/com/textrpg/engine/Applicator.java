package com.textrpg.engine;

import com.textrpg.component.Change;
import com.textrpg.game.World;

import java.util.List;

public class Applicator {

    private final World world;
    public Applicator(World world){this.world=world;}

    public void apply(List<Change> changes)
    {
        for(Change c:changes)
        {
            switch (c.op())
            {
                case Change.SET_ATTR ->world.setEntityAttr(c.target(),c.key(),c.value());
                default -> throw new IllegalArgumentException("unknown change: "+c.op());
            }
        }
    }
}
