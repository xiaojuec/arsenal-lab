package com.arsenal.engine;

import com.arsenal.core.StatBlock;

import java.util.List;

/**
 * 计算引擎的返回值：最终属性 + 逐步追踪记录。
 */
public record PipelineResult(StatBlock stats, List<TraceRow> trace) {
}
