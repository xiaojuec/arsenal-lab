package com.arsenal.engine;

import com.arsenal.core.DerivedStats;
import com.arsenal.core.StatBlock;

import java.util.List;

/**
 * 一次完整评估的结果（纯计算结果，不含校验问题）。
 *
 * @param stats          最终属性
 * @param baseStats      该枪的裸枪属性（用于 UI 对比"改之前 / 改之后"）
 * @param trace          每个属性的计算流水线记录
 * @param derived        派生属性
 * @param score          综合评分 0~100
 * @param scoreBreakdown 评分明细
 * @param totalPrice     本方案配件总价
 */
public record StatResult(
        String weaponId,
        String buildKey,
        StatBlock stats,
        StatBlock baseStats,
        List<TraceRow> trace,
        DerivedStats derived,
        double score,
        List<Scoring.ScoreLine> scoreBreakdown,
        double totalPrice
) {
}
