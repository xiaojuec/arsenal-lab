package com.arsenal.engine;

import com.arsenal.core.Attachment;
import com.arsenal.core.Slot;
import com.arsenal.core.Weapon;
import com.arsenal.core.WeaponBuild;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * 方案校验器与规范化器。
 *
 * <h2>为什么校验和计算要分开</h2>
 * 计算引擎只关心"数值怎么算"，它假定输入是合法的（不然每个属性都要处理"配件不存在"）；
 * 校验器负责回答"这个方案合不合法"。两者独立之后：
 * <ul>
 *   <li>草稿方案（装了一半、甚至装错了）依然能算出数值给玩家看；</li>
 *   <li>非法状态有明确的问题清单，而不是算出一个 NaN 才被发现；</li>
 *   <li>换一套规则（比如某个模式禁用消音器）只需要换校验器，不碰计算。</li>
 * </ul>
 *
 * <h2>规则一览</h2>
 * <ol>
 *   <li><b>槽位存在</b>：槽位必须属于该枪；</li>
 *   <li><b>槽位解锁</b>：带 Gate 的槽位要求"依赖槽位装了带指定标签的配件"；</li>
 *   <li><b>类别匹配</b>：配件 kind 必须等于槽位 kind；</li>
 *   <li><b>枪型适配</b>：配件的 fits 标签必须全部被枪械拥有；</li>
 *   <li><b>口径匹配</b>：配件声明了 caliber 时必须与枪械口径一致；</li>
 *   <li><b>互斥</b>：两个配件不能同时携带对方声明的 conflictTags；</li>
 *   <li><b>必装槽位</b>：required 槽位为空 → ERROR；</li>
 *   <li><b>预算</b>：总价超预算 → WARNING（不阻止，只是提醒）。</li>
 * </ol>
 *
 * <h2>规范化（autoResolve）</h2>
 * 当玩家换了上游配件（例如把长护木换成短护木），下游槽位上的配件可能瞬间变得非法。
 * 与其让玩家手动一个个拆，不如提供一个"清到合法为止"的规范化流程：
 * 反复扫描，把装不上的配件移除，直到没有变化——因为移除可能触发新的解锁/互斥关系变化，
 * 所以必须迭代到<b>不动点</b>，一次扫描是不够的。移除记录会返回给调用方提示玩家。
 */
public final class BuildValidator {

    private final Map<String, Attachment> attachments;

    public BuildValidator(Map<String, Attachment> attachments) {
        this.attachments = attachments;
    }

    /**
     * 全量校验。返回的问题按"槽位顺序 + 全局问题"排列，ERROR 在前。
     *
     * @param budget 预算上限；<= 0 表示不限制
     */
    public List<Issue> validate(Weapon w, WeaponBuild build, double budget) {
        List<Issue> issues = new ArrayList<>();
        Map<String, String> slots = build.asMap();

        // 方案里出现了不属于该枪的槽位
        for (String slotId : slots.keySet()) {
            if (w.slot(slotId) == null) {
                issues.add(Issue.error("UNKNOWN_SLOT", slotId, "槽位「" + slotId + "」不属于 " + w.name()));
            }
        }

        for (Slot slot : w.slots()) {
            String attId = slots.get(slot.id());
            if (attId == null) {
                if (slot.required()) {
                    issues.add(Issue.error("REQUIRED_EMPTY", slot.id(),
                            "必装槽位「" + slot.name() + "」为空，武器无法正常使用"));
                }
                continue;
            }
            Attachment att = attachments.get(attId);
            if (att == null) {
                issues.add(Issue.error("UNKNOWN_ATTACHMENT", slot.id(), "配件「" + attId + "」不存在"));
                continue;
            }
            Issue gate = checkGate(w, slot, slots);
            if (gate != null) {
                issues.add(gate);
                continue;
            }
            Issue bad = checkAttachment(w, slot, att, slots, slot.id());
            if (bad != null) {
                issues.add(bad);
            }
        }

        if (budget > 0) {
            double total = totalPrice(build);
            if (total > budget) {
                issues.add(Issue.warn("BUDGET_EXCEEDED", null,
                        String.format("方案总价 %.0f 超出预算 %.0f", total, budget)));
            }
        }
        return issues;
    }

    /**
     * 规范化：反复移除装不上的配件直到不动点。返回清理后的方案与被卸下的配件清单。
     */
    public NormalizeResult normalize(Weapon w, WeaponBuild build) {
        LinkedHashMap<String, String> cur = new LinkedHashMap<>(build.asMap());
        List<Removed> removed = new ArrayList<>();

        boolean changed = true;
        int guard = 0;
        while (changed && guard++ < 64) {   // guard 防御性设上限，正常数据 2~3 轮即收敛
            changed = false;
            for (Slot slot : w.slots()) {
                String attId = cur.get(slot.id());
                if (attId == null) {
                    continue;
                }
                Attachment att = attachments.get(attId);
                if (att == null) {
                    cur.remove(slot.id());
                    removed.add(new Removed(slot.id(), attId, "UNKNOWN_ATTACHMENT", "配件「" + attId + "」不存在"));
                    changed = true;
                    continue;
                }
                Issue gate = checkGate(w, slot, cur);
                if (gate != null) {
                    cur.remove(slot.id());
                    removed.add(new Removed(slot.id(), attId, gate.code(), gate.message()));
                    changed = true;
                    continue;
                }
                Issue bad = checkAttachment(w, slot, att, cur, slot.id());
                if (bad != null) {
                    cur.remove(slot.id());
                    removed.add(new Removed(slot.id(), attId, bad.code(), bad.message()));
                    changed = true;
                }
            }
        }
        return new NormalizeResult(WeaponBuild.of(w.id(), cur), removed);
    }

    /**
     * 判断"把某个配件装进某个槽位"是否可行（不改动原方案）。
     * 用于配件列表：不可行的置灰并给出原因，而不是点下去才报错。
     */
    public List<Issue> checkPlacement(Weapon w, WeaponBuild build, String slotId, String attachmentId) {
        List<Issue> out = new ArrayList<>();
        Slot slot = w.slot(slotId);
        if (slot == null) {
            out.add(Issue.error("UNKNOWN_SLOT", slotId, "槽位「" + slotId + "」不存在"));
            return out;
        }
        Attachment att = attachments.get(attachmentId);
        if (att == null) {
            out.add(Issue.error("UNKNOWN_ATTACHMENT", slotId, "配件「" + attachmentId + "」不存在"));
            return out;
        }
        Map<String, String> slots = build.asMap();
        Issue gate = checkGate(w, slot, slots);
        if (gate != null) {
            out.add(gate);
        }
        Issue bad = checkAttachment(w, slot, att, slots, slotId);
        if (bad != null) {
            out.add(bad);
        }
        return out;
    }

    // ---------------------------------------------------------------- 规则实现

    /** 槽位解锁条件：依赖槽位是否装了带指定标签的配件。 */
    private Issue checkGate(Weapon w, Slot slot, Map<String, String> slots) {
        if (!slot.gated()) {
            return null;
        }
        Slot.Gate gate = slot.gate();
        String depAttId = slots.get(gate.slotId());
        Slot depSlot = w.slot(gate.slotId());
        String depSlotName = depSlot == null ? gate.slotId() : depSlot.name();

        if (depAttId == null) {
            return Issue.error("SLOT_LOCKED", slot.id(),
                    "「" + slot.name() + "」槽位未解锁：需要先在「" + depSlotName + "」上安装提供「"
                            + gate.requiredTag() + "」的配件");
        }
        Attachment dep = attachments.get(depAttId);
        if (dep == null || !dep.hasTag(gate.requiredTag())) {
            return Issue.error("SLOT_LOCKED", slot.id(),
                    "「" + slot.name() + "」槽位未解锁：当前" + depSlotName + "「"
                            + (dep == null ? depAttId : dep.name()) + "」不提供「" + gate.requiredTag() + "」");
        }
        return null;
    }

    /** 配件自身与枪械、以及与其他已装配件的兼容性。 */
    private Issue checkAttachment(Weapon w, Slot slot, Attachment att, Map<String, String> slots, String selfSlotId) {
        if (!slot.kind().equals(att.kind())) {
            return Issue.error("KIND_MISMATCH", slot.id(),
                    "「" + att.name() + "」属于「" + att.kind() + "」类，不能装进「" + slot.name() + "」");
        }
        if (!w.tags().containsAll(att.fits())) {
            return Issue.error("FITS_MISMATCH", slot.id(),
                    "「" + att.name() + "」不适配 " + w.name());
        }
        if (att.caliber() != null && !att.caliber().equals(w.caliber())) {
            return Issue.error("CALIBER_MISMATCH", slot.id(),
                    "「" + att.name() + "」口径为 " + att.caliber() + "，" + w.name() + " 为 " + w.caliber());
        }
        for (Map.Entry<String, String> e : slots.entrySet()) {
            if (e.getKey().equals(selfSlotId)) {
                continue;
            }
            Attachment other = attachments.get(e.getValue());
            if (other == null) {
                continue;
            }
            if (att.hasAnyConflictTag(other.tags()) || other.hasAnyConflictTag(att.tags())) {
                return Issue.error("CONFLICT", slot.id(),
                        "「" + att.name() + "」与「" + other.name() + "」互斥，不能同时安装");
            }
        }
        return null;
    }

    /** 当前方案中所有配件的总价（不含枪械本体）。 */
    public double totalPrice(WeaponBuild build) {
        double sum = 0;
        for (String attId : build.asMap().values()) {
            Attachment a = attachments.get(attId);
            if (a != null) {
                sum += a.price();
            }
        }
        return sum;
    }

    /** 规范化结果：清理后的方案 + 被卸下的配件。 */
    public record NormalizeResult(WeaponBuild build, List<Removed> removed) {
    }
}
