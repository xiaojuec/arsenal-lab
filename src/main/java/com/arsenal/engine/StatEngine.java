package com.arsenal.engine;

import com.arsenal.core.Attachment;
import com.arsenal.core.Modifier;
import com.arsenal.core.ScoreConfig;
import com.arsenal.core.Slot;
import com.arsenal.core.StatBlock;
import com.arsenal.core.Weapon;
import com.arsenal.core.WeaponBuild;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

/**
 * 数值引擎门面：把"收集修改器 → 跑流水线 → 算派生值 → 打分 → 记缓存"这条链路封装起来。
 *
 * <h2>缓存策略</h2>
 * 改枪界面每点一下都要重算，但玩家绝大多数操作是在几个方案之间来回横跳。
 * 由于 {@link WeaponBuild} 是不可变值对象、计算结果又是纯函数，
 * 直接用 {@code build.key()} 做键缓存整个结果即可，命中率很高。
 *
 * <p>缓存键里包含 weaponId 与全部槽位，所以不需要在配件变更时手动失效——
 * 换了个方案就是另一个 key，旧结果自然不再命中。这是"不可变 + 纯函数"带来的红利：
 * 你永远不需要写 {@code cache.invalidate()}，也就不可能忘写。
 *
 * <p>真实项目里这里还要加容量上限（LRU）和按配表版本号整体作废，避免内存无限增长。
 */
public final class StatEngine {

    private final Map<String, Attachment> attachments;
    private final ScoreConfig scoreConfig;
    private final Map<String, StatResult> cache = new ConcurrentHashMap<>();

    public StatEngine(Map<String, Attachment> attachments, ScoreConfig scoreConfig) {
        this.attachments = attachments;
        this.scoreConfig = scoreConfig;
    }

    public StatResult evaluate(Weapon weapon, WeaponBuild build) {
        return cache.computeIfAbsent(build.key(), k -> compute(weapon, build));
    }

    private StatResult compute(Weapon weapon, WeaponBuild build) {
        List<Modifier> modifiers = new ArrayList<>();
        double totalPrice = 0;

        // 按枪械槽位顺序收集修改器 —— 顺序本身不影响结果（流水线可交换），
        // 但固定顺序能让 trace 和调试输出保持稳定可读。
        for (Slot slot : weapon.slots()) {
            String attId = build.get(slot.id());
            if (attId == null) {
                continue;
            }
            Attachment att = attachments.get(attId);
            if (att == null) {
                continue;
            }
            modifiers.addAll(att.modifiers());
            totalPrice += att.price();
        }

        PipelineResult pipeline = ModifierPipeline.apply(weapon.base(), modifiers);
        StatBlock stats = pipeline.stats();
        var derived = DerivedCalculator.compute(stats);
        double score = Scoring.total(scoreConfig, stats, derived);
        List<Scoring.ScoreLine> breakdown = Scoring.breakdown(scoreConfig, stats, derived);

        return new StatResult(weapon.id(), build.key(), stats, weapon.base(), pipeline.trace(),
                derived, score, breakdown, totalPrice);
    }

    /** 清空缓存（热更新配表后调用）。 */
    public void clearCache() {
        cache.clear();
    }

    public int cacheSize() {
        return cache.size();
    }
}
