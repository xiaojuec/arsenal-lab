package com.arsenal;

import com.arsenal.core.Attribute;
import com.arsenal.core.StatBlock;
import com.arsenal.core.WeaponBuild;
import com.arsenal.engine.Issue;
import com.arsenal.engine.Severity;
import com.arsenal.repo.DataLoader;
import com.arsenal.service.ArsenalService;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * 端到端测试：用真实配表跑一遍"加载 → 评估 → 候选 → 规范化"。
 */
class ArsenalServiceTest {

    private static DataLoader.LoadedData data;
    private static ArsenalService service;

    @BeforeAll
    static void setUp() {
        data = DataLoader.load(null);
        service = new ArsenalService(data);
    }

    @Test
    @DisplayName("配表能加载，且每把枪的出厂默认方案都合法")
    void catalogIsConsistent() {
        assertTrue(data.weapons().size() >= 4);
        assertTrue(data.attachments().size() >= 40);

        for (var w : data.weapons()) {
            ArsenalService.Evaluation e = service.evaluate(w.id(), w.defaultBuild(), 0, false);
            assertTrue(e.valid(), w.name() + " 的默认方案应当合法，实际 issues: " + e.issues());
            long errors = e.issues().stream().filter(i -> i.severity() == Severity.ERROR).count();
            assertEquals(0, errors);
        }
    }

    @Test
    @DisplayName("M4A1 出厂配置：消焰器把枪声从 400 压到 330")
    void m4DefaultStats() {
        var w = service.weapon("m4a1");
        var e = service.evaluate("m4a1", w.defaultBuild(), 0, false);

        StatBlock s = e.result().stats();
        assertEquals(42.0, s.get(Attribute.DAMAGE), 1e-9);
        assertEquals(68.0, s.get(Attribute.RECOIL_V), 1e-9);
        assertEquals(330.0, s.get(Attribute.LOUDNESS), 1e-9);
        assertEquals(30.0, s.get(Attribute.MAGAZINE), 1e-9);
        assertEquals(120.0, e.result().totalPrice(), 1e-9, "出厂配置里只有消焰器计价");
    }

    @Test
    @DisplayName("M4A1 全装方案：手算的每个属性都要对上")
    void fullyModdedM4() {
        Map<String, String> slots = new LinkedHashMap<>();
        slots.put("muzzle", "muzzle.brake");
        slots.put("barrel", "barrel.m4.long");
        slots.put("handguard", "hg.m4.long");
        slots.put("grip", "grip.vert");
        slots.put("optic", "optic.reddot");
        slots.put("magazine", "mag.m4.45");
        slots.put("stock", "stock.m4.heavy");

        var e = service.evaluate("m4a1", slots, 0, false);
        assertTrue(e.valid(), "方案应合法: " + e.issues());
        assertTrue(e.removed().isEmpty(), "不应有配件被自动卸下");

        StatBlock s = e.result().stats();
        assertEquals(42.0, s.get(Attribute.DAMAGE), 1e-9);
        assertEquals(19.0, s.get(Attribute.RECOIL_V), 1e-9);   // 68 -15 -7 -5 -10 -12
        assertEquals(25.0, s.get(Attribute.RECOIL_H), 1e-9);   // 42 -6 -4 -7
        assertEquals(28.0, s.get(Attribute.ERGONOMICS), 1e-9); // 62 -8 -7 -4 -3 -2 -2(弹匣) -8
        assertEquals(1.67, s.get(Attribute.ACCURACY), 1e-9);   // 1.85 - 0.18
        assertEquals(390.0, s.get(Attribute.RANGE), 1e-9);     // 320 + 70
        assertEquals(955.0, s.get(Attribute.MUZZLE_VELOCITY), 1e-9);
        assertEquals(45.0, s.get(Attribute.MAGAZINE), 1e-9);   // SET 45
        assertEquals(510.0, s.get(Attribute.LOUDNESS), 1e-9);  // 400 + 110
        assertEquals(4.74, s.get(Attribute.WEIGHT), 1e-9); // 3.1 +0.25 +0.35 +0.30 +0.15 +0.12 +0.15(弹匣) +0.32

        assertEquals(6430.0, e.result().totalPrice(), 1e-9);
    }

    @Test
    @DisplayName("换长护木之前，前握把槽位的所有候选都不可用")
    void gripOptionsLockedBeforeHandguardSwap() {
        var w = service.weapon("m4a1");
        Map<String, String> base = new LinkedHashMap<>(w.defaultBuild());

        List<ArsenalService.SlotOption> locked = service.options("m4a1", base, "grip");
        assertFalse(locked.isEmpty());
        assertTrue(locked.stream().noneMatch(ArsenalService.SlotOption::ok));
        assertTrue(locked.get(0).issues().stream().anyMatch(i -> i.code().equals("SLOT_LOCKED")));

        // 换上长护木后解锁
        base.put("handguard", "hg.m4.long");
        List<ArsenalService.SlotOption> unlocked = service.options("m4a1", base, "grip");
        assertTrue(unlocked.stream().allMatch(ArsenalService.SlotOption::ok));
    }

    @Test
    @DisplayName("护木换回短款时，已装的前握把会被自动卸下并留下记录")
    void autoResolveReportsRemovedGrip() {
        Map<String, String> slots = new LinkedHashMap<>();
        slots.put("muzzle", "muzzle.flash");
        slots.put("barrel", "barrel.m4.std");
        slots.put("handguard", "hg.m4.short");  // 没有下导轨
        slots.put("grip", "grip.vert");         // 因此装不上
        slots.put("magazine", "mag.m4.30");
        slots.put("stock", "stock.m4.std");

        var e = service.evaluate("m4a1", slots, 0, true);
        assertEquals(1, e.removed().size());
        assertEquals("grip.vert", e.removed().get(0).attachmentId());
        assertFalse(e.slots().containsKey("grip"));
        assertTrue(e.valid(), "自动卸下后方案应当合法");

        // 关掉自动卸下时，应作为 ERROR 报出来
        var raw = service.evaluate("m4a1", slots, 0, false);
        assertFalse(raw.valid());
        assertTrue(raw.issues().stream().anyMatch(i -> i.code().equals("SLOT_LOCKED")));
    }

    @Test
    @DisplayName("同一方案的评估结果会被缓存复用")
    void evaluationIsCached() {
        var w = service.weapon("m4a1");
        WeaponBuild build = WeaponBuild.of("m4a1", w.defaultBuild());
        var first = service.evaluate("m4a1", w.defaultBuild(), 0, false).result();
        var second = service.evaluate("m4a1", w.defaultBuild(), 0, false).result();
        assertSame(first, second, "相同 build key 应命中同一份缓存结果");
        assertNotNull(build.key());
    }

    @Test
    @DisplayName("随机方案始终合法（每把枪各抽 20 套）")
    void randomBuildIsAlwaysValid() {
        for (var w : data.weapons()) {
            for (int i = 0; i < 20; i++) {
                Map<String, String> slots = service.randomBuild(w.id());
                var e = service.evaluate(w.id(), slots, 0, false);
                assertTrue(e.valid(), w.name() + " 的随机方案应当合法，实际: " + slots + " -> " + e.issues());
            }
        }
    }

    @Test
    @DisplayName("口径不匹配的消音器装不到别的枪上")
    void suppressorCaliberChecked() {
        Map<String, String> slots = new LinkedHashMap<>();
        slots.put("muzzle", "muzzle.supp_556");   // 5.56 消音器
        slots.put("barrel", "barrel.akm.std");
        slots.put("magazine", "mag.akm.30");
        slots.put("stock", "stock.akm.std");

        var e = service.evaluate("akm", slots, 0, false);
        assertFalse(e.valid());
        List<Issue> found = e.issues().stream().filter(i -> i.code().equals("CALIBER_MISMATCH")).toList();
        assertEquals(1, found.size());
        assertTrue(found.get(0).message().contains("5.56x45"));
    }
}
