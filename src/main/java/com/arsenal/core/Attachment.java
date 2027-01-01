package com.arsenal.core;

import java.util.List;
import java.util.Set;

/**
 * 配件（改造件）。
 *
 * <p>一个配件由两部分组成：
 * <ul>
 *   <li><b>身份/装配约束</b>：id、名称、能装进哪类槽位（kind）、适配哪些枪（fits）、
 *       限定哪种口径（caliber）、占用哪些标签（tags）、与哪些标签互斥（conflictTags）。</li>
 *   <li><b>属性效果</b>：一组 {@link Modifier}。增益和减益在数据结构上完全平等，
 *       没有"正面属性/负面属性"的字段——只是数值符号不同。配件的平衡性由策划通过
 *       同时给正负修改器来体现（例如消音器大幅降低枪声，但牺牲人机工效与初速）。</li>
 * </ul>
 *
 * <p>设计上刻意不写成类继承（Suppressor extends MuzzleAttachment...）。
 * 配件之间的差异是数据差异，不是行为差异，一旦用继承表达，每加一个品类就要改代码。
 *
 * @param kind         匹配的槽位类别，必须与 {@link Slot#kind()} 相同
 * @param fits         需要枪械同时拥有的标签（空集表示任意枪都能装）
 * @param caliber      限定口径（null 表示通用），数据库里是弹匣/枪口最常用的约束
 * @param tags         自身携带的标签，供别的配件的互斥规则或槽位解锁条件引用
 * @param conflictTags 与携带这些标签的其他配件互斥
 */
public record Attachment(
        String id,
        String name,
        String kind,
        String description,
        String caliber,
        Set<String> fits,
        Set<String> tags,
        Set<String> conflictTags,
        List<Modifier> modifiers,
        int price
) {

    public Attachment {
        if (id == null || id.isBlank()) {
            throw new IllegalArgumentException("配件 id 不能为空");
        }
        if (kind == null || kind.isBlank()) {
            throw new IllegalArgumentException("配件 " + id + " 缺少 kind");
        }
        fits = fits == null ? Set.of() : Set.copyOf(fits);
        tags = tags == null ? Set.of() : Set.copyOf(tags);
        conflictTags = conflictTags == null ? Set.of() : Set.copyOf(conflictTags);
        modifiers = modifiers == null ? List.of() : List.copyOf(modifiers);
        if (price < 0) {
            throw new IllegalArgumentException("配件 " + id + " 价格不能为负");
        }
    }

    public boolean hasTag(String tag) {
        return tags.contains(tag);
    }

    public boolean hasAnyConflictTag(Set<String> otherTags) {
        for (String t : conflictTags) {
            if (otherTags.contains(t)) {
                return true;
            }
        }
        return false;
    }
}
