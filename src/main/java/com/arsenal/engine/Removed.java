package com.arsenal.engine;

/**
 * 自动规范化时被卸下的配件记录。
 *
 * <p>"换了个护木，结果上面的握把和镭射全掉了"——这在真实游戏里必须发生，
 * 但玩家需要知道发生了什么。所以规范化不是静默删除，而是返回这张"被卸下的清单"，
 * 由 UI 提示给玩家。
 */
public record Removed(String slotId, String attachmentId, String code, String message) {
}
