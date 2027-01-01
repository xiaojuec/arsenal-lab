package com.arsenal;

import com.arsenal.core.Attribute;
import com.arsenal.core.Modifier;
import com.arsenal.core.StatBlock;
import com.arsenal.engine.ModifierPipeline;
import com.arsenal.engine.PipelineResult;
import com.arsenal.engine.TraceRow;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Random;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * 计算流水线的核心不变量测试。
 * 这些断言对应文档《02-属性计算引擎》里讲的每一条规则。
 */
class ModifierPipelineTest {

    private static StatBlock single(Attribute attr, double v) {
        return StatBlock.of(java.util.Map.of(attr, v));
    }

    @Test
    @DisplayName("四段顺序：先加绝对值，再乘百分比，最后乘倍率")
    void orderIsAddThenPercentThenMultiplier() {
        StatBlock base = single(Attribute.RECOIL_V, 100);
        List<Modifier> mods = List.of(
                Modifier.add(Attribute.RECOIL_V, 20),      // 100 + 20 = 120
                Modifier.pctAdd(Attribute.RECOIL_V, 10),   // × 1.10 = 132
                Modifier.pctMul(Attribute.RECOIL_V, 0.5)   // × 0.50 = 66
        );
        PipelineResult r = ModifierPipeline.apply(base, mods);
        assertEquals(66.0, r.stats().get(Attribute.RECOIL_V), 1e-9);

        // 顺序若写错（先加后乘百分比）会得到 130，这里明确断言不是那个值
        assertFalse(Math.abs(r.stats().get(Attribute.RECOIL_V) - 130.0) < 1e-9);
    }

    @Test
    @DisplayName("百分比加法先聚合再乘：两个 +10% 是 +20%，不是复利")
    void percentAddAggregatesBeforeMultiplying() {
        StatBlock base = single(Attribute.DAMAGE, 100);
        List<Modifier> mods = List.of(
                Modifier.pctAdd(Attribute.DAMAGE, 10),
                Modifier.pctAdd(Attribute.DAMAGE, 10)
        );
        assertEquals(120.0, ModifierPipeline.apply(base, mods).stats().get(Attribute.DAMAGE), 1e-9);
    }

    @Test
    @DisplayName("百分比乘法连乘：两个 ×1.1 是 1.21 倍（乘区会滚雪球）")
    void percentMulCompounds() {
        StatBlock base = single(Attribute.DAMAGE, 100);
        List<Modifier> mods = List.of(
                Modifier.pctMul(Attribute.DAMAGE, 1.1),
                Modifier.pctMul(Attribute.DAMAGE, 1.1)
        );
        assertEquals(121.0, ModifierPipeline.apply(base, mods).stats().get(Attribute.DAMAGE), 1e-9);
    }

    @Test
    @DisplayName("SET 覆盖其余一切运算")
    void setOverridesEverything() {
        StatBlock base = single(Attribute.MAGAZINE, 10);
        List<Modifier> mods = List.of(
                Modifier.add(Attribute.MAGAZINE, 5),
                Modifier.pctAdd(Attribute.MAGAZINE, 100),
                Modifier.set(Attribute.MAGAZINE, 45)
        );
        PipelineResult r = ModifierPipeline.apply(base, mods);
        assertEquals(45.0, r.stats().get(Attribute.MAGAZINE), 1e-9);

        TraceRow row = r.trace().stream().filter(t -> t.attribute() == Attribute.MAGAZINE).findFirst().orElseThrow();
        assertTrue(row.overridden());
        assertEquals(45.0, row.setValue(), 1e-9);
    }

    @Test
    @DisplayName("钳制：超过上限/低于下限会被截断并打上标记")
    void clampingMarksTrace() {
        StatBlock base = StatBlock.of(java.util.Map.of(
                Attribute.ERGONOMICS, 95.0,
                Attribute.RECOIL_V, 5.0));

        PipelineResult r = ModifierPipeline.apply(base, List.of(
                Modifier.add(Attribute.ERGONOMICS, 10),   // 105 → 100
                Modifier.add(Attribute.RECOIL_V, -20)     // -15 → 0
        ));

        assertEquals(100.0, r.stats().get(Attribute.ERGONOMICS), 1e-9);
        assertEquals(0.0, r.stats().get(Attribute.RECOIL_V), 1e-9);

        TraceRow ergo = r.trace().stream().filter(t -> t.attribute() == Attribute.ERGONOMICS).findFirst().orElseThrow();
        assertTrue(ergo.clamped());
        assertEquals(105.0, ergo.preClamp(), 1e-9);
    }

    @Test
    @DisplayName("取整只在最后做一次，且按属性精度")
    void roundingHappensOnceAtTheEnd() {
        StatBlock base = single(Attribute.ACCURACY, 1.85);
        List<Modifier> mods = List.of(
                Modifier.add(Attribute.ACCURACY, 0.044),
                Modifier.pctAdd(Attribute.ACCURACY, 0)
        );
        // 1.85 + 0.044 = 1.894 → 保留 2 位 → 1.89
        assertEquals(1.89, ModifierPipeline.apply(base, mods).stats().get(Attribute.ACCURACY), 1e-9);
    }

    @Test
    @DisplayName("与遍历顺序无关：任意打乱修改器顺序，结果逐位一致")
    void resultIsIndependentOfModifierOrder() {
        StatBlock base = StatBlock.of(java.util.Map.of(
                Attribute.RECOIL_V, 68.0, Attribute.ERGONOMICS, 62.0, Attribute.LOUDNESS, 400.0));

        List<Modifier> mods = new ArrayList<>(List.of(
                Modifier.add(Attribute.RECOIL_V, -15),
                Modifier.pctAdd(Attribute.RECOIL_V, -5),
                Modifier.pctMul(Attribute.RECOIL_V, 0.9),
                Modifier.add(Attribute.ERGONOMICS, -8),
                Modifier.pctMul(Attribute.LOUDNESS, 0.4),
                Modifier.add(Attribute.LOUDNESS, -70),
                Modifier.pctAdd(Attribute.ERGONOMICS, 12.5)
        ));

        PipelineResult reference = ModifierPipeline.apply(base, mods);
        Random random = new Random(42);
        for (int i = 0; i < 50; i++) {
            Collections.shuffle(mods, random);
            PipelineResult shuffled = ModifierPipeline.apply(base, mods);
            assertEquals(reference.stats(), shuffled.stats(), "打乱顺序后结果必须完全一致");
        }
    }

    @Test
    @DisplayName("没有任何修改器时，结果等于基础值（且不越界）")
    void emptyModifiersKeepBase() {
        StatBlock base = StatBlock.of(java.util.Map.of(Attribute.DAMAGE, 42.0, Attribute.RECOIL_V, 68.0));
        PipelineResult r = ModifierPipeline.apply(base, List.of());
        assertEquals(42.0, r.stats().get(Attribute.DAMAGE), 1e-9);
        assertEquals(68.0, r.stats().get(Attribute.RECOIL_V), 1e-9);
        assertFalse(r.trace().stream()
                .filter(t -> t.attribute() == Attribute.DAMAGE || t.attribute() == Attribute.RECOIL_V)
                .anyMatch(TraceRow::clamped));
    }
}
