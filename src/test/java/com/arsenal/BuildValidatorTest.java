package com.arsenal;

import com.arsenal.core.Attachment;
import com.arsenal.core.Slot;
import com.arsenal.core.StatBlock;
import com.arsenal.core.Weapon;
import com.arsenal.core.WeaponBuild;
import com.arsenal.engine.BuildValidator;
import com.arsenal.engine.Issue;
import com.arsenal.engine.Severity;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * 兼容性规则与规范化（自动卸下）的测试。
 */
class BuildValidatorTest {

    // ------------------------------------------------------------ 测试夹具

    private static Attachment att(String id, String kind, String caliber, Set<String> tags,
                                  Set<String> conflictTags, int price) {
        return new Attachment(id, id, kind, "", caliber, Set.of(), tags, conflictTags, List.of(), price);
    }

    private static Weapon weapon() {
        List<Slot> slots = List.of(
                new Slot("handguard", "护木", "handguard", false, null),
                new Slot("grip", "前握把", "grip", false, new Slot.Gate("handguard", "rail.bottom")),
                new Slot("magazine", "弹匣", "magazine", true, null),
                new Slot("stock", "枪托", "stock", true, null)
        );
        return new Weapon("t1", "测试枪", "步枪", "5.56x45", Set.of("t1"), StatBlock.zeros(),
                slots, Map.of(), "", 0);
    }

    private static Map<String, Attachment> catalog() {
        Map<String, Attachment> m = new LinkedHashMap<>();
        m.put("hg.wood", att("hg.wood", "handguard", null, Set.of(), Set.of(), 0));
        m.put("hg.rail", att("hg.rail", "handguard", null, Set.of("rail.bottom"), Set.of(), 100));
        m.put("grip.vert", att("grip.vert", "grip", null, Set.of(), Set.of(), 50));
        m.put("grip.bipod", att("grip.bipod", "grip", null, Set.of(), Set.of("mag.drum"), 80));
        m.put("mag.30", att("mag.30", "magazine", "5.56x45", Set.of(), Set.of(), 0));
        m.put("mag.drum", att("mag.drum", "magazine", "5.56x45", Set.of("mag.drum"), Set.of(), 200));
        m.put("mag.762", att("mag.762", "magazine", "7.62x39", Set.of(), Set.of(), 0));
        m.put("stock.std", att("stock.std", "stock", null, Set.of(), Set.of(), 0));
        return m;
    }

    private static WeaponBuild build(Map<String, String> slots) {
        return WeaponBuild.of("t1", new LinkedHashMap<>(slots));
    }

    private static boolean hasCode(List<Issue> issues, String code) {
        return issues.stream().anyMatch(i -> i.code().equals(code));
    }

    // ------------------------------------------------------------ 槽位解锁

    @Test
    @DisplayName("没有护木时前握把槽位被锁")
    void gripLockedWithoutHandguard() {
        BuildValidator v = new BuildValidator(catalog());
        List<Issue> issues = v.validate(weapon(), build(Map.of(
                "grip", "grip.vert", "magazine", "mag.30", "stock", "stock.std")), 0);
        assertTrue(hasCode(issues, "SLOT_LOCKED"));
    }

    @Test
    @DisplayName("木护木没有下导轨，同样锁前握把")
    void gripLockedWithWoodHandguard() {
        BuildValidator v = new BuildValidator(catalog());
        List<Issue> issues = v.validate(weapon(), build(Map.of(
                "handguard", "hg.wood", "grip", "grip.vert",
                "magazine", "mag.30", "stock", "stock.std")), 0);
        assertTrue(hasCode(issues, "SLOT_LOCKED"));
    }

    @Test
    @DisplayName("带下导轨的护木解锁前握把")
    void gripUnlockedByRailHandguard() {
        BuildValidator v = new BuildValidator(catalog());
        List<Issue> issues = v.validate(weapon(), build(Map.of(
                "handguard", "hg.rail", "grip", "grip.vert",
                "magazine", "mag.30", "stock", "stock.std")), 0);
        assertFalse(issues.stream().anyMatch(i -> i.severity() == Severity.ERROR), "方案应完全合法: " + issues);
    }

    // ------------------------------------------------------------ 口径 / 冲突 / 必装

    @Test
    @DisplayName("口径不匹配的弹匣装不上")
    void caliberMismatch() {
        BuildValidator v = new BuildValidator(catalog());
        List<Issue> issues = v.validate(weapon(), build(Map.of(
                "magazine", "mag.762", "stock", "stock.std")), 0);
        assertTrue(hasCode(issues, "CALIBER_MISMATCH"));
    }

    @Test
    @DisplayName("两脚架与弹鼓互斥")
    void conflictBetweenBipodAndDrum() {
        BuildValidator v = new BuildValidator(catalog());
        List<Issue> issues = v.validate(weapon(), build(Map.of(
                "handguard", "hg.rail", "grip", "grip.bipod",
                "magazine", "mag.drum", "stock", "stock.std")), 0);
        assertTrue(hasCode(issues, "CONFLICT"));

        // 候选列表里也能反映出来：在已装弹鼓的情况下，两脚架应被标为不可用
        List<Issue> place = v.checkPlacement(weapon(), build(Map.of(
                "handguard", "hg.rail", "magazine", "mag.drum", "stock", "stock.std")), "grip", "grip.bipod");
        assertTrue(place.stream().anyMatch(i -> i.code().equals("CONFLICT")));
    }

    @Test
    @DisplayName("必装槽位为空要报错")
    void requiredSlotEmpty() {
        BuildValidator v = new BuildValidator(catalog());
        List<Issue> issues = v.validate(weapon(), build(Map.of("magazine", "mag.30")), 0);
        assertTrue(issues.stream().anyMatch(i -> i.code().equals("REQUIRED_EMPTY") && "stock".equals(i.slotId())));
    }

    @Test
    @DisplayName("超预算只给 WARNING，不判定方案非法")
    void budgetIsOnlyWarning() {
        BuildValidator v = new BuildValidator(catalog());
        List<Issue> issues = v.validate(weapon(), build(Map.of(
                "handguard", "hg.rail", "magazine", "mag.30", "stock", "stock.std")), 50);
        assertTrue(hasCode(issues, "BUDGET_EXCEEDED"));
        assertTrue(issues.stream().noneMatch(i -> i.severity() == Severity.ERROR));
    }

    // ------------------------------------------------------------ 规范化

    @Test
    @DisplayName("换成无导轨护木后，前握把被自动卸下")
    void normalizeDropsGripWhenHandguardChanges() {
        BuildValidator v = new BuildValidator(catalog());
        WeaponBuild b = build(Map.of(
                "handguard", "hg.wood", "grip", "grip.vert",
                "magazine", "mag.30", "stock", "stock.std"));

        BuildValidator.NormalizeResult nr = v.normalize(weapon(), b);
        assertEquals(1, nr.removed().size());
        assertEquals("grip.vert", nr.removed().get(0).attachmentId());
        assertFalse(nr.build().has("grip"));
        assertTrue(nr.build().has("handguard"), "护木本身合法，应当保留");
    }

    @Test
    @DisplayName("规范化会迭代到不动点：依赖链要清干净")
    void normalizeCascadesToFixedPoint() {
        // 故意把槽位顺序排成 s2, s1, s0：单轮扫描清不干净，必须多轮
        List<Slot> slots = List.of(
                new Slot("s2", "C", "k2", false, new Slot.Gate("s1", "tag1")),
                new Slot("s1", "B", "k1", false, new Slot.Gate("s0", "tag0")),
                new Slot("s0", "A", "k0", false, null)
        );
        Weapon w = new Weapon("chain", "链式枪", "", "", Set.of(), StatBlock.zeros(), slots, Map.of(), "", 0);

        Map<String, Attachment> atts = new LinkedHashMap<>();
        atts.put("a0", att("a0", "k0", null, Set.of("tag0"), Set.of(), 0));
        atts.put("a0b", att("a0b", "k0", null, Set.of(), Set.of(), 0));
        atts.put("a1", att("a1", "k1", null, Set.of("tag1"), Set.of(), 0));
        atts.put("a2", att("a2", "k2", null, Set.of(), Set.of(), 0));

        BuildValidator v = new BuildValidator(atts);

        WeaponBuild good = WeaponBuild.of("chain", Map.of("s0", "a0", "s1", "a1", "s2", "a2"));
        assertEquals(0, v.normalize(w, good).removed().size());
        assertEquals(0, v.validate(w, good, 0).stream().filter(i -> i.severity() == Severity.ERROR).count());

        // 把 s0 换成不带 tag0 的配件 → s1 失效 → s2 连带失效
        WeaponBuild broken = good.with("s0", "a0b");
        BuildValidator.NormalizeResult nr = v.normalize(w, broken);
        assertEquals(2, nr.removed().size());
        assertFalse(nr.build().has("s1"));
        assertFalse(nr.build().has("s2"));
        assertTrue(nr.build().has("s0"));
    }

    @Test
    @DisplayName("规范化是幂等的：再跑一遍不会删东西")
    void normalizeIsIdempotent() {
        BuildValidator v = new BuildValidator(catalog());
        WeaponBuild b = build(Map.of(
                "handguard", "hg.wood", "grip", "grip.vert",
                "magazine", "mag.30", "stock", "stock.std"));
        BuildValidator.NormalizeResult first = v.normalize(weapon(), b);
        BuildValidator.NormalizeResult second = v.normalize(weapon(), first.build());
        assertTrue(second.removed().isEmpty());
    }
}
