package com.textrpg.core.model.capability;

import com.textrpg.core.component.Entity;

import java.util.IdentityHashMap;
import java.util.Map;
import java.util.Optional;

/**
 * 一次求值内各实体的能力快照。
 * <p>
 * 与 {@link CapList} 的区别：CapList 是"一个实体的能力"，CapabilitySet 是"这次求值里，
 * 每个参与实体的能力"。
 * <p>
 * 为什么需要按实体分开：规则要能问"这条木棍有没有 EDGE"和"玩家有没有 ATTACK"，
 * 合并成一张表就分不清能力属于谁，{@code hasCap($item, 'EDGE')} 会永远查玩家。
 * <p>
 * 用 IdentityHashMap：Entity 没有重写 equals，这里要的正是"同一个对象"，不是"值相等"。
 */
public final class CapabilitySet {

    private final Map<Entity, CapList> byEntity = new IdentityHashMap<>();

    public void put(Entity entity, CapList caps) {
        if (entity != null) byEntity.put(entity, caps);
    }

    public boolean has(Entity entity, String key) {
        CapList caps = (entity == null) ? null : byEntity.get(entity);
        return caps != null && caps.has(key);
    }

    public Optional<Capability> get(Entity entity, String key) {
        CapList caps = (entity == null) ? null : byEntity.get(entity);
        return caps == null ? Optional.empty() : Optional.ofNullable(caps.get(key));
    }

    /** 调试用：当前快照覆盖了哪些实体。 */
    public int size() {
        return byEntity.size();
    }
}
