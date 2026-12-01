package com.textrpg.engine;

import com.textrpg.rule.Rule;

import java.util.ArrayList;
import java.util.List;

public class Inspector {
    public List<Rule> inspect(Rule.Ctx ctx, List<Rule> candidates)
    {
        List<Rule> passed=new ArrayList<>();
        for(Rule r:candidates)
        {
            if(r.condition.test(ctx)) passed.add(r);
        }
        return passed;
    }
}
