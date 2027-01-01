package com.arsenal.engine;

import com.arsenal.core.Attribute;

/**
 * 单个属性在一次计算中的完整流水线记录，用于 UI 展示"这个数字是怎么来的"。
 *
 * <p>把中间量留下来而不是只返回最终值，有两个目的：一是让玩家/策划能追溯，
 * 二是——当数值对不上时，排查问题不需要加日志重跑，直接看 trace 就知道卡在哪个阶段。
 *
 * @param addSum      所有 ADD 修改器的累加值
 * @param pctAddSum   所有 PCT_ADD 修改器的累加百分点（10 表示 +10%）
 * @param pctMul      所有 PCT_MUL 修改器的连乘结果（无则 1.0）
 * @param overridden  是否存在 SET 修改器；存在时前三个阶段的结果不参与最终值
 * @param setValue    SET 的目标值
 * @param preClamp    钳制前的值
 * @param finalValue  钳制 + 取整后的最终值
 * @param clamped     是否被上下限截断过
 */
public record TraceRow(
        Attribute attribute,
        double base,
        double addSum,
        double pctAddSum,
        double pctMul,
        boolean overridden,
        double setValue,
        double preClamp,
        double finalValue,
        boolean clamped
) {
}
