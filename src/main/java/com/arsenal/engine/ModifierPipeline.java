package com.arsenal.engine;

import com.arsenal.core.Attribute;
import com.arsenal.core.Modifier;
import com.arsenal.core.Op;
import com.arsenal.core.StatBlock;

import java.util.ArrayList;
import java.util.List;

/**
 * 属性计算流水线 —— 整个改枪系统的心脏。
 *
 * <h2>计算顺序（固定四段 + 钳制）</h2>
 * <pre>
 *   v1 = base + Σ ADD                        // 第一段：绝对值累加
 *   v2 = v1 × (1 + Σ PCT_ADD / 100)          // 第二段：百分比叠加，基于 v1
 *   v3 = v2 × Π (1 + PCT_MUL)                // 第三段：倍率连乘
 *   v4 = clamp(v3, attr.min, attr.max)       // 第四段：钳制
 *   v5 = round(v4, attr.decimals)            // 最后：按属性精度取整一次
 * </pre>
 *
 * <h2>为什么要固定这个顺序</h2>
 * 只要配件组合相同，无论遍历顺序如何、无论是谁在算，结果必须逐位一致——
 * 这是缓存、回放、以及将来做联机同步的前提。做到这一点的关键：
 * <ul>
 *   <li>同类运算的聚合是<b>可交换</b>的：加法累加、百分比相加、倍率相乘，都不依赖顺序；</li>
 *   <li>同类运算全部聚合完再进入下一段，而不是"算一个配件乘一次"。
 *       后者会导致 {@code (100 + 5) × 1.1} 与 {@code 100 × 1.1 + 5} 的差别，
 *       结果随装配顺序漂移，这是最经典的数值 bug。</li>
 * </ul>
 *
 * <h2>SET 的语义</h2>
 * SET 是"独占覆盖"：存在 SET 时，基础值与其余三类运算全部不参与，
 * 直接把属性设为目标值（之后仍然要经过钳制）。多个 SET 同时出现时后写入者生效，
 * 写入顺序由槽位顺序决定，因此依旧是确定的；但配表上应保证同一属性只有一个 SET 来源。
 *
 * <h2>取整</h2>
 * 中间全部用 double 保留精度，只在最后按 {@link Attribute#decimals()} 取整一次。
 * 千万不要在每一步取整——多次舍入会让误差逐步累积，两个相同配件换个顺序就可能差 1 点。
 *
 * <p>该类是无状态纯函数：给定相同输入必得相同输出，可安全并发调用。
 */
public final class ModifierPipeline {

    private static final Attribute[] ALL = Attribute.values();
    private static final int N = ALL.length;

    private ModifierPipeline() {
    }

    public static PipelineResult apply(StatBlock base, List<Modifier> modifiers) {
        // 每个属性各攒一条独立的数据通道，一次遍历把所有修改器归位
        double[] add = new double[N];
        double[] pctAdd = new double[N];
        double[] pctMul = new double[N];
        double[] set = new double[N];
        boolean[] hasSet = new boolean[N];
        java.util.Arrays.fill(pctMul, 1.0);

        if (modifiers != null) {
            for (Modifier m : modifiers) {
                int i = m.attribute().ordinal();
                switch (m.op()) {
                    case ADD -> add[i] += m.value();
                    case PCT_ADD -> pctAdd[i] += m.value();
                    case PCT_MUL -> pctMul[i] *= m.value();
                    case SET -> {
                        set[i] = m.value();
                        hasSet[i] = true;
                    }
                }
            }
        }

        double[] out = new double[N];
        List<TraceRow> trace = new ArrayList<>(N);

        for (int i = 0; i < N; i++) {
            Attribute a = ALL[i];
            double baseValue = base.get(a);

            double preClamp;
            if (hasSet[i]) {
                preClamp = set[i];
            } else {
                preClamp = (baseValue + add[i]) * (1.0 + pctAdd[i] / 100.0) * pctMul[i];
            }

            double clamped = clamp(preClamp, a.min(), a.max());
            boolean wasClamped = clamped != preClamp;
            double rounded = round(clamped, a.decimals());

            out[i] = rounded;

            trace.add(new TraceRow(a, baseValue, add[i], pctAdd[i], pctMul[i],
                    hasSet[i], hasSet[i] ? set[i] : 0.0, preClamp, rounded, wasClamped));
        }

        return new PipelineResult(StatBlock.ofArray(out), List.copyOf(trace));
    }

    /** 把值限制在属性合法区间内。 */
    public static double clamp(double v, double min, double max) {
        if (v < min) {
            return min;
        }
        return Math.min(v, max);
    }

    /**
     * 按小数位数四舍五入，并消掉 -0.0（否则 UI 上会显示 "-0.0"）。
     */
    public static double round(double v, int decimals) {
        double factor = Math.pow(10, decimals);
        double r = Math.round(v * factor) / factor;
        return r == 0.0 ? 0.0 : r;
    }
}
