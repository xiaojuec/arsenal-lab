package com.arsenal.core;

import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.Objects;

/**
 * 一套改枪方案：某把枪 + 每个槽位上装了什么。
 *
 * <p>它是<b>值对象</b>：不可变，每次装配都返回新对象。这点看起来"浪费内存"，
 * 实际换来三个好处：
 * <ol>
 *   <li>计算结果可以安全缓存——只要 build 的 key 相同，结果必然相同；</li>
 *   <li>"撤销/重做"只需保存旧引用，不需要回滚逻辑；</li>
 *   <li>多线程环境下不会出现算到一半被别人改掉的竞态。</li>
 * </ol>
 *
 * <p>{@link #key()} 是稳定的缓存键：与槽位遍历顺序无关，排序后拼接，
 * 保证 {@code {a=1,b=2}} 与 {@code {b=2,a=1}} 得到同一个 key。
 */
public final class WeaponBuild {

    private final String weaponId;
    private final Map<String, String> slots;

    private WeaponBuild(String weaponId, Map<String, String> slots) {
        this.weaponId = Objects.requireNonNull(weaponId);
        this.slots = Collections.unmodifiableMap(slots);
    }

    public static WeaponBuild empty(String weaponId) {
        return new WeaponBuild(weaponId, new LinkedHashMap<>());
    }

    public static WeaponBuild of(String weaponId, Map<String, String> slots) {
        LinkedHashMap<String, String> copy = new LinkedHashMap<>();
        if (slots != null) {
            for (Map.Entry<String, String> e : slots.entrySet()) {
                if (e.getKey() != null && e.getValue() != null && !e.getValue().isBlank()) {
                    copy.put(e.getKey(), e.getValue());
                }
            }
        }
        return new WeaponBuild(weaponId, copy);
    }

    public String weaponId() {
        return weaponId;
    }

    /** 装配/更换；attachmentId 为 null 表示清空该槽位。返回新方案，原对象不变。 */
    public WeaponBuild with(String slotId, String attachmentId) {
        LinkedHashMap<String, String> copy = new LinkedHashMap<>(slots);
        if (attachmentId == null || attachmentId.isBlank()) {
            copy.remove(slotId);
        } else {
            copy.put(slotId, attachmentId);
        }
        return new WeaponBuild(weaponId, copy);
    }

    public String get(String slotId) {
        return slots.get(slotId);
    }

    public boolean has(String slotId) {
        return slots.containsKey(slotId);
    }

    public Map<String, String> asMap() {
        return slots;
    }

    /** 稳定缓存键：weaponId + 排序后的 slot=attachment。 */
    public String key() {
        StringBuilder sb = new StringBuilder(weaponId);
        slots.entrySet().stream()
                .sorted(Map.Entry.comparingByKey())
                .forEach(e -> sb.append('|').append(e.getKey()).append('=').append(e.getValue()));
        return sb.toString();
    }

    @Override
    public String toString() {
        return "WeaponBuild{" + key() + "}";
    }
}
