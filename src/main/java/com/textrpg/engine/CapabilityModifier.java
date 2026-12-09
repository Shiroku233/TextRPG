package com.textrpg.engine;

import com.textrpg.capability.CapList;
import com.textrpg.capability.Capability;
import com.textrpg.capability.CapabilitySet;
import com.textrpg.component.Intent;
import com.textrpg.component.Entity;

import java.util.Map;

/**
 * 从实体属性推导能力。
 * <p>
 * 目前仍是硬编码的两条（strength → ATTACK、sharpness → EDGE）。
 * 把它变成数据驱动属于不完备项 I-5，不在本批范围。
 * <p>
 * 本批只改了一件事：返回值从"一张合并的能力表"变成"按实体分开的能力快照"，
 * 否则规则无法区分"玩家的 ATTACK"和"物品的 EDGE"。
 */
public class CapabilityModifier {

    public CapabilitySet modify(Intent intent) {
        CapabilitySet set = new CapabilitySet();
        set.put(intent.actor(), derive(intent.actor()));
        set.put(intent.item(), derive(intent.item()));
        return set;
    }

    private CapList derive(Entity entity) {
        CapList caps = new CapList();
        if (entity == null) return caps;

        if (entity.hasAttr("strength")) {
            double strength = entity.attr("strength", 0.0);
            caps.put(Capability.of("ATTACK", Map.of("damage", strength)));
        }
        if (entity.hasAttr("sharpness")) {
            double sharpness = entity.attr("sharpness", 0.0);
            if (sharpness > 0) {
                caps.put(Capability.of("EDGE", Map.of("damage", sharpness * 0.8)));
            }
        }
        return caps;
    }
}
