package com.arsenal.core;

/**
 * 派生属性：不是任何配件直接修改的，而是由最终基础属性换算出来的"体感指标"。
 *
 * <p>把它们和基础属性分开，是为了避免概念污染：如果允许配件"直接 +DPS"，
 * 就会出现"改了伤害但 DPS 没变"的荒谬结果。派生值永远只由基础属性推导，
 * 所以它一定自洽。
 *
 * @param burstDps     爆发 DPS = 单发伤害 × 射速 / 60
 * @param sustainedDps 持续 DPS = 弹匣总伤害 / (打空弹匣的时间 + 换弹时间)
 * @param recoilTotal  综合后坐力 = 垂直 × 0.65 + 水平 × 0.35（权重是示例配平值）
 */
public record DerivedStats(double burstDps, double sustainedDps, double recoilTotal) {
}
