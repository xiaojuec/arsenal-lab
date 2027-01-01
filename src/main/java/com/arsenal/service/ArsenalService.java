package com.arsenal.service;

import com.arsenal.core.Attachment;
import com.arsenal.core.Slot;
import com.arsenal.core.Weapon;
import com.arsenal.core.WeaponBuild;
import com.arsenal.engine.BuildValidator;
import com.arsenal.engine.Issue;
import com.arsenal.engine.Removed;
import com.arsenal.engine.Severity;
import com.arsenal.engine.StatEngine;
import com.arsenal.engine.StatResult;
import com.arsenal.repo.DataLoader;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * 应用服务层：把领域能力编排成"用例"。
 *
 * <p>这一层只做三件事：找到对象、按顺序调用引擎/校验器、组装结果。
 * 它不写任何计算规则——规则在 {@link StatEngine} 与 {@link BuildValidator} 里，
 * 这样 Web 层、命令行工具、未来的存档迁移脚本都能复用同一套逻辑。
 */
public final class ArsenalService {

    private final Map<String, Weapon> weapons = new LinkedHashMap<>();
    private final Map<String, Attachment> attachments;
    private final DataLoader.LoadedData data;
    private final StatEngine engine;
    private final BuildValidator validator;

    public ArsenalService(DataLoader.LoadedData data) {
        this.data = data;
        data.weapons().forEach(w -> weapons.put(w.id(), w));
        this.attachments = data.attachments();
        this.engine = new StatEngine(this.attachments, data.scoreConfig());
        this.validator = new BuildValidator(this.attachments);
    }

    public DataLoader.LoadedData catalog() {
        return data;
    }

    /**
     * 评估一套方案。
     *
     * @param slots      槽位 -> 配件 id
     * @param budget     预算上限，0 表示不限
     * @param autoResolve 是否先把装不上的配件自动卸下（模拟游戏里的"自动卸下不兼容配件"）
     */
    public Evaluation evaluate(String weaponId, Map<String, String> slots, double budget, boolean autoResolve) {
        Weapon weapon = requireWeapon(weaponId);
        WeaponBuild build = WeaponBuild.of(weaponId, slots);

        List<Removed> removed = List.of();
        if (autoResolve) {
            BuildValidator.NormalizeResult nr = validator.normalize(weapon, build);
            build = nr.build();
            removed = nr.removed();
        }

        StatResult result = engine.evaluate(weapon, build);
        List<Issue> issues = validator.validate(weapon, build, budget);
        boolean valid = issues.stream().noneMatch(i -> i.severity() == Severity.ERROR);

        return new Evaluation(weaponId, new LinkedHashMap<>(build.asMap()), result,
                issues, removed, valid, budget);
    }

    /**
     * 列出某个槽位的全部候选配件，并逐一标注是否装得上、装不上的原因。
     *
     * <p>注意探针方案先把该槽位当前配件摘掉再判断——替换时旧配件不该参与冲突判定。
     */
    public List<SlotOption> options(String weaponId, Map<String, String> slots, String slotId) {
        Weapon weapon = requireWeapon(weaponId);
        Slot slot = weapon.slot(slotId);
        if (slot == null) {
            throw new IllegalArgumentException("槽位不存在: " + slotId);
        }
        WeaponBuild probe = WeaponBuild.of(weaponId, slots).with(slotId, null);

        List<SlotOption> out = new ArrayList<>();
        for (Attachment att : attachments.values()) {
            if (!att.kind().equals(slot.kind())) {
                continue;
            }
            List<Issue> issues = validator.checkPlacement(weapon, probe, slotId, att.id());
            boolean ok = issues.stream().noneMatch(i -> i.severity() == Severity.ERROR);
            out.add(new SlotOption(att.id(), ok, issues));
        }
        return out;
    }

    public Weapon weapon(String id) {
        return requireWeapon(id);
    }

    /**
     * 随机生成一套<b>合法</b>方案。
     *
     * <p>做法比"每个槽位随机抽一个"多做了一步：每放一个配件都立刻跑一次
     * {@code checkPlacement}，把不可行的候选过滤掉再抽。因为槽位是按枪械定义的顺序遍历的
     * （护木一定排在前握把之前），后面的槽位总能感知到前面已经放了什么，
     * 所以这套贪心不会自己把自己搞成非法状态。
     */
    public Map<String, String> randomBuild(String weaponId) {
        Weapon weapon = requireWeapon(weaponId);
        Map<String, String> cur = new java.util.LinkedHashMap<>();
        java.util.Random random = new java.util.Random();

        for (Slot slot : weapon.slots()) {
            if (slot.gated()) {
                String depId = cur.get(slot.gate().slotId());
                Attachment dep = depId == null ? null : attachments.get(depId);
                if (dep == null || !dep.hasTag(slot.gate().requiredTag())) {
                    continue;
                }
            }
            WeaponBuild probe = WeaponBuild.of(weaponId, cur);
            List<Attachment> candidates = new ArrayList<>();
            for (Attachment att : attachments.values()) {
                if (!att.kind().equals(slot.kind())) {
                    continue;
                }
                boolean ok = validator.checkPlacement(weapon, probe, slot.id(), att.id()).stream()
                        .noneMatch(i -> i.severity() == Severity.ERROR);
                if (ok) {
                    candidates.add(att);
                }
            }
            if (candidates.isEmpty()) {
                continue;
            }
            // 必装槽位一定要填；可选槽位有 20% 概率留空，让随机结果有多样性
            if (!slot.required() && random.nextDouble() < 0.2) {
                continue;
            }
            cur.put(slot.id(), candidates.get(random.nextInt(candidates.size())).id());
        }
        return cur;
    }

    private Weapon requireWeapon(String weaponId) {
        Weapon w = weapons.get(weaponId);
        if (w == null) {
            throw new IllegalArgumentException("未知武器: " + weaponId);
        }
        return w;
    }

    /** 一次评估的完整输出。 */
    public record Evaluation(
            String weaponId,
            Map<String, String> slots,
            StatResult result,
            List<Issue> issues,
            List<Removed> removed,
            boolean valid,
            double budget
    ) {
    }

    /** 槽位候选配件。 */
    public record SlotOption(String attachmentId, boolean ok, List<Issue> issues) {
    }
}
