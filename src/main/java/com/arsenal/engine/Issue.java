package com.arsenal.engine;

/**
 * 一条校验问题。
 *
 * <p>{@code code} 是给程序看的（前端据此做灰色不可点、错误分组），
 * {@code message} 是给玩家看的（"前握把槽位未解锁：需要护木提供下导轨"）。
 * 两者都要有——只给文案，前端没法按类型处理；只给 code，玩家看不懂。
 */
public record Issue(Severity severity, String code, String slotId, String message) {

    public static Issue error(String code, String slotId, String message) {
        return new Issue(Severity.ERROR, code, slotId, message);
    }

    public static Issue warn(String code, String slotId, String message) {
        return new Issue(Severity.WARNING, code, slotId, message);
    }
}
