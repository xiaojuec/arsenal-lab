package com.arsenal.core;

import java.util.List;

/**
 * 综合评分配置。
 *
 * <p>评分不是物理量，是策划的"口味"。因此权重刻意做成数据而非硬编码：
 * 换一套权重就是换一套版本平衡，不需要改代码、不需要重新发版。
 *
 * <p>每个评分项用"0 分点 start → 100 分点 end"的线性映射，{@code start > end} 时自动反转
 * （用于"越小越好"的指标，比如后坐力、散布）。
 */
public record ScoreConfig(List<ScoreItem> items) {

    public ScoreConfig {
        items = List.copyOf(items);
    }

    public record ScoreItem(String key, String label, double weight, double start, double end) {

        /** 把指标原始值映射为 0~100 的子分。 */
        public double subScore(double value) {
            if (start == end) {
                return 100;
            }
            double t = (value - start) / (end - start);
            t = Math.max(0, Math.min(1, t));
            return t * 100.0;
        }

        public boolean inverted() {
            return start > end;
        }
    }
}
