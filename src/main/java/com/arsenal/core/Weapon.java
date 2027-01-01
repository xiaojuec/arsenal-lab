package com.arsenal.core;

import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * 枪械基础定义。
 *
 * <p>枪械只拥有"基础属性"和"槽位布局"，不拥有任何配件带来的数值。
 * 最终属性永远是 {@code 基础属性 + 当前方案的修改器}，由计算引擎算出。
 *
 * @param caliber  口径，弹匣与枪口装置会按它做兼容性校验
 * @param tags     枪械标签，配件用 {@code fits} 与之匹配（例如 m4 / akm / mp7 / svd）
 * @param base     裸枪基础属性
 * @param slots    槽位布局（决定槽位顺序与规则）
 * @param defaultBuild 出厂默认装配，新方案从这里起步
 */
public record Weapon(
        String id,
        String name,
        String category,
        String caliber,
        Set<String> tags,
        StatBlock base,
        List<Slot> slots,
        Map<String, String> defaultBuild,
        String description,
        int price
) {

    public Weapon {
        tags = tags == null ? Set.of() : Set.copyOf(tags);
        slots = List.copyOf(slots);
        defaultBuild = Map.copyOf(defaultBuild == null ? Map.of() : defaultBuild);
    }

    public Slot slot(String slotId) {
        for (Slot s : slots) {
            if (s.id().equals(slotId)) {
                return s;
            }
        }
        return null;
    }

    public boolean hasTag(String tag) {
        return tags.contains(tag);
    }
}
