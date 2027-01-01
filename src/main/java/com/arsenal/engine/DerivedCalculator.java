package com.arsenal.engine;

import com.arsenal.core.Attribute;
import com.arsenal.core.DerivedStats;
import com.arsenal.core.StatBlock;

/**
 * 派生属性计算。
 *
 * <p>这些指标玩家天天在说（"这枪 DPS 多少"），但没有任何配件会直接修改它们。
 * 它们永远是最终基础属性的函数，因此想改 DPS 只能通过改伤害、射速、弹匣、换弹。
 */
public final class DerivedCalculator {

    private DerivedCalculator() {
    }

    public static DerivedStats compute(StatBlock s) {
        double damage = s.get(Attribute.DAMAGE);
        double fireRate = s.get(Attribute.FIRE_RATE);   // 发/分钟
        double magazine = s.get(Attribute.MAGAZINE);
        double reload = s.get(Attribute.RELOAD);

        // 射速为 0 的枪（异常数据）也不能除零：退化为 0 DPS
        double burstDps = fireRate > 0 ? damage * fireRate / 60.0 : 0.0;

        // 打空一个弹匣所需秒数 + 换弹秒数 = 一个循环；循环总伤害 / 循环耗时 = 持续输出
        double sustainedDps = 0.0;
        if (fireRate > 0 && magazine > 0) {
            double timeToEmpty = magazine / fireRate * 60.0;
            double cycle = timeToEmpty + reload;
            sustainedDps = cycle > 0 ? (magazine * damage) / cycle : 0.0;
        }

        double recoilTotal = s.get(Attribute.RECOIL_V) * 0.65 + s.get(Attribute.RECOIL_H) * 0.35;

        return new DerivedStats(
                round2(burstDps),
                round2(sustainedDps),
                round2(recoilTotal)
        );
    }

    private static double round2(double v) {
        return Math.round(v * 100.0) / 100.0;
    }
}
