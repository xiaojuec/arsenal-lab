package com.arsenal.core;

import java.util.Arrays;
import java.util.EnumMap;
import java.util.Map;

/**
 * 一组属性数值。
 *
 * <p>性能上做了一个刻意的取舍：内部用 {@code double[]} 按枚举 ordinal 索引，
 * 而不是 {@code HashMap<Attribute, Double>}。属性系统每帧可能被查询很多次，
 * 数组索引是 O(1) 且没有装箱；同时用固定的 ordinal 顺序保证遍历顺序稳定，
 * 这对"计算结果必须与遍历顺序无关"的确定性要求是种保护。
 *
 * <p>对象本身不可变：任何修改都返回新实例，因此可以放心地跨缓存、跨线程共享。
 */
public final class StatBlock {

    private static final int N = Attribute.values().length;

    private final double[] values;

    private StatBlock(double[] values) {
        this.values = values;
    }

    public static StatBlock zeros() {
        return new StatBlock(new double[N]);
    }

    /** 用数组构造；调用方需保证长度等于属性个数。 */
    public static StatBlock ofArray(double[] values) {
        if (values.length != N) {
            throw new IllegalArgumentException("属性数组长度必须是 " + N + "，实际 " + values.length);
        }
        return new StatBlock(values.clone());
    }

    public static StatBlock of(Map<Attribute, Double> map) {
        double[] v = new double[N];
        for (Map.Entry<Attribute, Double> e : map.entrySet()) {
            v[e.getKey().ordinal()] = e.getValue() == null ? 0 : e.getValue();
        }
        return new StatBlock(v);
    }

    public double get(Attribute a) {
        return values[a.ordinal()];
    }

    /** 返回副本，防止外部改到内部数组。热路径（计算引擎内部）用 {@link #raw()} 避免复制。 */
    public double[] toArray() {
        return values.clone();
    }

    /** 包内/引擎内部使用：直接暴露底层数组，调用方不得修改。 */
    public double[] raw() {
        return values;
    }

    public Map<Attribute, Double> toMap() {
        Map<Attribute, Double> m = new EnumMap<>(Attribute.class);
        for (Attribute a : Attribute.values()) {
            m.put(a, values[a.ordinal()]);
        }
        return m;
    }

    @Override
    public String toString() {
        StringBuilder sb = new StringBuilder("StatBlock{");
        for (Attribute a : Attribute.values()) {
            sb.append(a.id()).append('=').append(values[a.ordinal()]).append(", ");
        }
        sb.setLength(sb.length() - 2);
        return sb.append('}').toString();
    }

    @Override
    public boolean equals(Object o) {
        return o instanceof StatBlock other && Arrays.equals(values, other.values);
    }

    @Override
    public int hashCode() {
        return Arrays.hashCode(values);
    }
}
