package com.arsenal.core;

/**
 * 枪械属性元数据。
 *
 * <p>整个系统里"属性"是强类型的：配件只能修改这里声明过的属性，数值的上下限、
 * 取整精度、优劣方向也都挂在枚举上。这样做的好处是——策划在配表里写错属性名时，
 * 加载期就能直接报错，而不是运行时静默失效。
 *
 * <p>三个容易被忽略的设计点：
 * <ol>
 *   <li>{@code higherIsBetter}：同一份数值，有的越大越好（伤害），有的越小越好（后坐力）。
 *       它决定了 UI 上显示成绿色还是红色、评分时是否反转，避免每个展示位各自判断。</li>
 *   <li>{@code min/max}：所有属性都要有合法区间。后坐力不可能被配件叠成负数，
 *       人机工效也不该超过 100。钳制放在计算的最后一步统一做。</li>
 *   <li>{@code decimals}：中间过程全程用 double，只在最终输出时按属性精度取整一次。</li>
 * </ol>
 */
public enum Attribute {

    DAMAGE      ("damage",         "伤害",         "",      true,  0,    0,    5000),
    FIRE_RATE   ("fireRate",       "射速",         "RPM",   true,  0,    0,    2000),
    RECOIL_V    ("recoilV",        "垂直后坐力",   "",      false, 1,    0,    400),
    RECOIL_H    ("recoilH",        "水平后坐力",   "",      false, 1,    0,    400),
    ERGONOMICS  ("ergonomics",     "人机工效",     "",      true,  0,    0,    100),
    ACCURACY    ("accuracy",       "散布",         "MOA",   false, 2,    0,    30),
    RANGE       ("range",          "有效射程",     "m",     true,  0,    50,   2000),
    MUZZLE_VELOCITY("muzzleVelocity", "初速",      "m/s",   true,  0,    100,  1500),
    MAGAZINE    ("magazine",       "弹匣容量",     "发",    true,  0,    1,    300),
    RELOAD      ("reload",         "换弹时间",     "s",     false, 2,    0.5,  10),
    LOUDNESS    ("loudness",       "枪声传播",     "m",     false, 0,    20,   1000),
    WEIGHT      ("weight",         "空枪重量",     "kg",    false, 2,    0.5,  30);

    private final String id;
    private final String displayName;
    private final String unit;
    private final boolean higherIsBetter;
    private final int decimals;
    private final double min;
    private final double max;

    Attribute(String id, String displayName, String unit, boolean higherIsBetter,
              int decimals, double min, double max) {
        this.id = id;
        this.displayName = displayName;
        this.unit = unit;
        this.higherIsBetter = higherIsBetter;
        this.decimals = decimals;
        this.min = min;
        this.max = max;
    }

    public String id() {
        return id;
    }

    public String displayName() {
        return displayName;
    }

    public String unit() {
        return unit;
    }

    public boolean higherIsBetter() {
        return higherIsBetter;
    }

    public int decimals() {
        return decimals;
    }

    public double min() {
        return min;
    }

    public double max() {
        return max;
    }

    /** 配表里写的是 camelCase 的 id，这里做一次映射；找不到直接抛异常，让配表错误暴露在启动期。 */
    public static Attribute byId(String id) {
        for (Attribute a : values()) {
            if (a.id.equals(id)) {
                return a;
            }
        }
        throw new IllegalArgumentException("未知属性 id: " + id
                + "（合法值：" + java.util.Arrays.stream(values()).map(Attribute::id).toList() + "）");
    }
}
