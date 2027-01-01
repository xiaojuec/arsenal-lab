package com.arsenal.core;

import java.util.Set;

/**
 * 槽位定义。槽位是"枪身上一个可替换的装配位"，只描述规则，不持有配件。
 *
 * <p>槽位有两种复杂度：
 * <ul>
 *   <li>普通槽位：{@code gate == null}，任何时候都可用。</li>
 *   <li>依赖槽位：带 {@link Gate}，只有当"指定槽位装了带某标签的配件"时才被启用。
 *       例如前握把槽位需要护木提供下导轨——没装护木、或护木是木制无导轨，
 *       前握把槽位就处于锁定状态。这是改枪系统里最容易被做丢的真实感来源，
 *       它也意味着"可用槽位集合"是随方案动态计算的，不能写死。</li>
 * </ul>
 *
 * @param required 必装槽位。留空会在校验里报错（枪装不完整），但依然允许计算草稿数值。
 */
public record Slot(
        String id,
        String name,
        String kind,
        boolean required,
        Gate gate
) {

    /**
     * 槽位解锁条件：{@code slotId} 槽位上已装配件且该配件带有 {@code requiredTag} 标签。
     */
    public record Gate(String slotId, String requiredTag) {
        public Gate {
            if (slotId == null || slotId.isBlank() || requiredTag == null || requiredTag.isBlank()) {
                throw new IllegalArgumentException("Gate 的 slotId 与 requiredTag 均不能为空");
            }
        }
    }

    public boolean gated() {
        return gate != null;
    }
}
