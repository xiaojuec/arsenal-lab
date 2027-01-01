package com.arsenal.core;

import java.util.Objects;

/**
 * 一条属性修改器：对某个属性施加某种运算，数值是多少。
 *
 * <p>这是整个系统最小的不可变单元。配件不写"我的最终属性是多少"，而是写
 * "我对哪个属性做了什么运算"——装备之间因此可以自由组合，不需要为每种搭配写一遍数值。
 *
 * <p>约定：
 * <ul>
 *   <li>{@code PCT_ADD} 的 value 是百分点，10 表示 +10%。</li>
 *   <li>{@code PCT_MUL} 的 value 是倍率，0.4 表示乘以 0.4（衰减 60%），1.1 表示放大 10%。</li>
 * </ul>
 */
public record Modifier(Attribute attribute, Op op, double value) {

    public Modifier {
        Objects.requireNonNull(attribute, "attribute 不能为空");
        Objects.requireNonNull(op, "op 不能为空");
        if (Double.isNaN(value) || Double.isInfinite(value)) {
            throw new IllegalArgumentException("修改器数值必须有限: " + value);
        }
    }

    public static Modifier add(Attribute a, double v) {
        return new Modifier(a, Op.ADD, v);
    }

    public static Modifier pctAdd(Attribute a, double v) {
        return new Modifier(a, Op.PCT_ADD, v);
    }

    public static Modifier pctMul(Attribute a, double v) {
        return new Modifier(a, Op.PCT_MUL, v);
    }

    public static Modifier set(Attribute a, double v) {
        return new Modifier(a, Op.SET, v);
    }
}
