package com.arsenal.engine;

import com.arsenal.core.Attribute;
import com.arsenal.core.DerivedStats;
import com.arsenal.core.ScoreConfig;
import com.arsenal.core.StatBlock;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * 综合评分：把一堆不同量纲的属性压成一个 0~100 的数字，方便玩家横向比较方案。
 *
 * <p>它的价值不在于"精确"，而在于"把策划的取舍显式化"——权重表就是设计意图：
 * 这个版本更看重压枪（后坐力权重 0.22）还是机动（人机工效 0.16）。
 * 评分权重放在配表里，改版本只需要换数据。
 */
public final class Scoring {

    /** 已注册的评分指标 key，配表校验时用来发现拼写错误。 */
    public static final java.util.Set<String> KNOWN_METRICS =
            java.util.Set.of("burstDps", "sustainedDps", "recoilTotal", "ergonomics",
                    "accuracy", "range", "magazine", "weight", "loudness");

    private Scoring() {
    }

    /** 评分指标注册表：key -> 实际取值。配表里出现未注册的 key 会被忽略（并在加载期告警）。 */
    public static Map<String, Double> metrics(StatBlock s, DerivedStats d) {
        Map<String, Double> m = new LinkedHashMap<>();
        m.put("burstDps", d.burstDps());
        m.put("sustainedDps", d.sustainedDps());
        m.put("recoilTotal", d.recoilTotal());
        m.put("ergonomics", s.get(Attribute.ERGONOMICS));
        m.put("accuracy", s.get(Attribute.ACCURACY));
        m.put("range", s.get(Attribute.RANGE));
        m.put("magazine", s.get(Attribute.MAGAZINE));
        m.put("weight", s.get(Attribute.WEIGHT));
        m.put("loudness", s.get(Attribute.LOUDNESS));
        return m;
    }

    public static List<ScoreLine> breakdown(ScoreConfig config, StatBlock s, DerivedStats d) {
        Map<String, Double> metrics = metrics(s, d);
        double weightSum = 0;
        for (ScoreConfig.ScoreItem item : config.items()) {
            if (metrics.containsKey(item.key())) {
                weightSum += item.weight();
            }
        }

        List<ScoreLine> lines = new ArrayList<>();
        for (ScoreConfig.ScoreItem item : config.items()) {
            Double v = metrics.get(item.key());
            if (v == null) {
                continue;
            }
            double sub = item.subScore(v);
            double contribution = weightSum <= 0 ? 0 : item.weight() / weightSum * sub;
            lines.add(new ScoreLine(item.key(), item.label(), v, round2(sub), item.weight(), round2(contribution)));
        }
        return lines;
    }

    public static double total(ScoreConfig config, StatBlock s, DerivedStats d) {
        Map<String, Double> metrics = metrics(s, d);
        double weightSum = 0;
        double acc = 0;
        for (ScoreConfig.ScoreItem item : config.items()) {
            Double v = metrics.get(item.key());
            if (v == null) {
                continue;
            }
            weightSum += item.weight();
            acc += item.weight() * item.subScore(v);
        }
        if (weightSum <= 0) {
            return 0;
        }
        return Math.round(acc / weightSum * 10.0) / 10.0;
    }

    private static double round2(double v) {
        return Math.round(v * 100.0) / 100.0;
    }

    /** 单项评分明细，用于 UI 的评分拆解。 */
    public record ScoreLine(String key, String label, double value, double subScore,
                            double weight, double contribution) {
    }
}
