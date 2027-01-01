# Arsenal Lab · 枪械改装系统

一个用于学习**游戏装备系统底层设计**的完整示例：类《暗区突围 / 逃离塔科夫》的改枪器。
每把枪有基础属性，每个配件带一组增益与减益修改器，装上去之后所有数值实时重算，
并且能看到**每个数字是怎么算出来的**。

核心代码 100% Java（零框架，仅用 JDK 内置 HttpServer + Jackson 读配表），
前端是一个无构建步骤的原生 JS 单页应用。

![界面总览](docs/images/overview.png)

---

## 快速开始

```bash
# 1. 跑单元测试（26 个，覆盖运算顺序、确定性、兼容性规则、自动规范化）
mvn test

# 2. 打包成可执行 fat jar
mvn package

# 3. 启动（默认 8080 端口）
./run.sh
# 等价于：java -jar target/arsenal-lab.jar --port 8080

# 4. 浏览器打开
open http://localhost:8080
```

启动参数：

| 参数 | 说明 |
| --- | --- |
| `--port <端口>` | 监听端口，默认 8080，传 0 表示随机端口 |
| `--data <目录>` | 从外部目录读 `config.json / weapons.json / attachments.json`，改数值不用重新打包 |
| `--web <目录>` | 从外部目录读前端资源，改完刷新即可（开发用） |

---

## 这个系统包含什么

| 维度 | 内容 |
| --- | --- |
| 武器 | 4 把：M4A1(5.56) / AKM(7.62×39) / MP7A2(4.6×30) / SVD(7.62×54R) |
| 配件 | 48 个，覆盖 8 类槽位：枪口、枪管、护木、前握把、战术附件、瞄具、弹匣、枪托 |
| 属性 | 12 项基础属性 + 3 项派生指标（爆发 DPS / 持续 DPS / 综合后坐力）+ 综合评分 |
| 规则 | 槽位解锁（导轨依赖）、枪型适配、口径匹配、标签互斥、必装槽位、预算告警 |
| 可观测 | 每个属性的四段计算流水线、修改器来源清单、校验问题清单、被自动卸下的配件清单 |

界面里可以做到的事：

- 点左侧槽位或蓝图上的标注点 → 中间列出该槽位全部候选配件，**装不上的直接置灰并写明原因**
- 每个配件卡片上直接标出增益（绿）/ 减益（红），不用点进去才知道
- 右侧属性面板实时对比"裸枪 vs 当前"，点击任意属性展开**计算过程**
- 换护木导致前握把失效时，自动卸下并弹出提示（模拟游戏里的自动卸下行为）
- "随机方案"会生成一套**保证合法**的随机搭配

![槽位未解锁](docs/images/locked-slot.png)

> AKM 的原木护木没有下导轨，所以前握把槽位整条被锁死——配件列表全部置灰，
> 并提示"需要护木提供 rail.bottom"。这是改枪系统里最容易被做丢的真实感来源。

---

## 目录结构

```
arsenal-lab/
├── pom.xml
├── run.sh
├── docs/                          # 设计文档（建议按顺序阅读）
│   ├── 01-架构与领域模型.md
│   ├── 02-属性计算引擎.md
│   ├── 03-槽位依赖与兼容性.md
│   ├── 04-配表与扩展指南.md
│   └── 05-生产化演进.md
└── src/
    ├── main/java/com/arsenal/
    │   ├── App.java               # 启动入口
    │   ├── core/                  # 领域模型（纯数据，零依赖）
    │   │   ├── Attribute.java     #   属性枚举：方向、上下限、精度
    │   │   ├── Op.java            #   四种运算：ADD / PCT_ADD / PCT_MUL / SET
    │   │   ├── Modifier.java      #   一条修改器
    │   │   ├── StatBlock.java     #   属性块（double[] 按 ordinal 索引）
    │   │   ├── Attachment.java    #   配件：约束 + 修改器列表
    │   │   ├── Slot.java          #   槽位 + 解锁条件 Gate
    │   │   ├── Weapon.java        #   枪械：基础属性 + 槽位布局
    │   │   ├── WeaponBuild.java   #   改枪方案（不可变值对象）
    │   │   ├── DerivedStats.java  #   派生属性
    │   │   └── ScoreConfig.java   #   评分配置
    │   ├── engine/                # 规则与算法（纯函数，可单测）
    │   │   ├── ModifierPipeline.java  # ★ 四段计算流水线
    │   │   ├── StatEngine.java        #   门面 + 缓存
    │   │   ├── DerivedCalculator.java #   派生属性
    │   │   ├── Scoring.java           #   综合评分
    │   │   ├── BuildValidator.java    #   ★ 校验 + 自动规范化
    │   │   ├── Issue.java / Removed.java / TraceRow.java
    │   ├── repo/                  # 配表加载
    │   │   ├── Dtos.java          #   JSON 结构 DTO
    │   │   └── DataLoader.java    #   ★ 加载 + 启动期完整性校验
    │   ├── service/               # 用例编排
    │   │   └── ArsenalService.java
    │   └── web/                   # 接口与静态资源
    │       ├── ApiServer.java
    │       └── Views.java         #   领域对象 → JSON 视图
    ├── main/resources/
    │   ├── data/                  # 配表：config / weapons / attachments
    │   └── web/                   # 前端：index.html / style.css / app.js
    └── test/java/com/arsenal/     # 单元测试
```

---

## 五个核心概念

整个系统其实只围绕五个概念转，理解了它们就看懂了全部代码。

| 概念 | 代码 | 一句话解释 |
| --- | --- | --- |
| **属性** `Attribute` | 枚举 | 带方向的数值：后坐力越小越好，伤害越大越好。方向、上下限、保留几位小数都挂在枚举上 |
| **修改器** `Modifier` | `(属性, 运算, 数值)` | 配件不说"我最后是多少"，只说"我对哪个属性做了什么运算" |
| **方案** `WeaponBuild` | 槽位 → 配件 | 不可变值对象；同一个 key 必然算出同一个结果，所以可以放心缓存 |
| **流水线** `ModifierPipeline` | 四段公式 | 固定顺序地把全部修改器叠到基础值上，结果与装配顺序无关 |
| **校验** `BuildValidator` | 规则列表 | 回答"这个方案合不合法"；不合法的配件会被自动卸下并留下记录 |

### 计算流水线（最重要的一页）

```
v1 = base + Σ ADD                      ① 绝对值累加
v2 = v1 × (1 + Σ PCT_ADD / 100)        ② 百分比叠加（基于 ① 的结果）
v3 = v2 × Π (1 + PCT_MUL)              ③ 倍率连乘
v4 = clamp(v3, min, max)               ④ 钳制到属性合法区间
v5 = round(v4, decimals)               ⑤ 最后按精度取整一次
```

三条铁律：

1. **同类运算先聚合，再进下一段**——绝不能"算一个配件乘一次"，那会让结果随装配顺序漂移。
2. **百分比加法和百分比乘法是两回事**——两个 `+10%` 是 `+20%`，两个 `×1.1` 是 `×1.21`。
3. **只在最后取整一次**——中间每一步都取整会让误差累积，同样的配件换个顺序就差 1 点。

---

## 接口

| 方法 | 路径 | 说明 |
| --- | --- | --- |
| `GET` | `/api/catalog` | 全量目录：属性元数据、枪械、配件、评分配置 |
| `POST` | `/api/build/evaluate` | 评估方案：最终属性、流水线、派生值、评分、校验问题、被卸下的配件 |
| `POST` | `/api/build/options` | 某个槽位的全部候选配件，以及每个配件能不能装、不能装的原因 |
| `GET` | `/api/build/random?weaponId=` | 随机生成一套合法方案 |

评估一套方案：

```bash
curl -s -X POST http://localhost:8080/api/build/evaluate \
  -H 'Content-Type: application/json' \
  -d '{
    "weaponId": "m4a1",
    "slots": {
      "muzzle": "muzzle.brake",
      "barrel": "barrel.m4.long",
      "handguard": "hg.m4.long",
      "grip": "grip.vert",
      "magazine": "mag.m4.45",
      "stock": "stock.m4.heavy"
    },
    "autoResolve": true
  }'
```

返回片段（节选）：

```json
{
  "valid": true,
  "totalPrice": 6430.0,
  "stats": { "recoilV": 19.0, "recoilH": 25.0, "ergonomics": 28.0, "magazine": 45.0 },
  "derived": { "burstDps": 560.0, "sustainedDps": 316.32, "recoilTotal": 21.1 },
  "score": 69.2,
  "trace": [
    {
      "attribute": "recoilV", "base": 68.0, "addSum": -49.0,
      "pctAddSum": 0.0, "pctMul": 1.0, "overridden": false,
      "preClamp": 19.0, "finalValue": 19.0, "clamped": false
    }
  ],
  "issues": [],
  "removed": []
}
```

`trace` 是给"想弄明白数字怎么来的"人准备的——前端就是拿它渲染计算过程面板的。

---

## 文档

| 文档 | 讲什么 |
| --- | --- |
| [00 · 开发者阅读文档](docs/00-开发者阅读文档.md) | **要读代码/改代码先看这篇**：工程分层与依赖规则、启动与请求生命周期、逐模块精读地图、扩展入口、测试与排障手册 |
| [00 · 通俗阅读指南](docs/00-通俗阅读指南.md) | **第一次读先看这篇**：大白话讲清五个核心概念，跟着一套真实方案走完计算全程，并给出代码阅读顺序 |
| [01 · 架构与领域模型](docs/01-架构与领域模型.md) | 分层怎么分、为什么领域层不依赖框架、值对象与缓存键 |
| [02 · 属性计算引擎](docs/02-属性计算引擎.md) | 四种运算的语义、为什么顺序必须固定、钳制与取整、常见数值 bug 对照表 |
| [03 · 槽位依赖与兼容性](docs/03-槽位依赖与兼容性.md) | 标签体系、槽位解锁的依赖图、校验规则表、自动规范化的不动点算法 |
| [04 · 配表与扩展指南](docs/04-配表与扩展指南.md) | 配表字段说明、启动期校验、如何加一把枪 / 一个配件 / 一项属性 |
| [05 · 生产化演进](docs/05-生产化演进.md) | 缓存与失效、服务器权威、存档迁移、物品实例、性能与 ECS 化 |

---

## 想改数值？改配表就行

所有玩法数值都在 `src/main/resources/data/` 下，代码里没有任何硬编码的枪械或配件数据：

| 文件 | 内容 |
| --- | --- |
| `config.json` | 槽位模板（名称、是否必装、解锁条件）、评分权重与曲线 |
| `weapons.json` | 枪械基础属性、槽位顺序、出厂默认方案 |
| `attachments.json` | 配件身份、装配约束、修改器列表、价格 |

加一个配件只需要在 `attachments.json` 里追加一段，重启即可：

```json
{
  "id": "muzzle.tank", "name": "坦克制退器", "kind": "muzzle", "price": 1500,
  "description": "把枪口跳动按死的极端选择。",
  "mods": [
    { "attr": "recoilV", "op": "ADD", "value": -24 },
    { "attr": "ergonomics", "op": "ADD", "value": -14 },
    { "attr": "weight", "op": "ADD", "value": 0.6 }
  ]
}
```

配表写错（属性名拼错、引用了不存在的配件、默认方案装不上……）不会等到玩家点那个配件才炸，
**服务启动时就会把全部问题列出来并拒绝启动**。

---

## 设计要点速览（想直接看结论的人）

1. **数据驱动**：配件是"数据 + 修改器列表"，不是类继承；加品类不改代码。
2. **计算与校验分离**：引擎只算数、假定输入合法；校验器单独回答"合不合法"。草稿方案照样能出数值。
3. **不可变值对象**：`WeaponBuild` 每次装配返回新对象，结果缓存不需要写失效逻辑。
4. **同类运算先聚合**：保证结果与遍历顺序无关，为缓存、回放、联机同步打底。
5. **只在最后取整**：避免多处舍入的误差累积。
6. **属性带元数据**：方向、上下限、精度挂在枚举上，UI 和评分不需要各自判断"越大越好还是越小越好"。
7. **启动期配表校验**：把配表错误挡在服务启动之前。
8. **规范化到不动点**：换上游配件导致下游失效时，迭代清理到没有变化为止，并返回"被卸下清单"。
9. **状态放进 URL**：`?weapon=akm&slot=grip&stat=recoilV` 可以直接复现某个界面状态，方便分享和排查。
10. **接口视图与领域模型解耦**：领域类上没有一行 JSON 注解，改接口不会牵动核心模型。

更深入的取舍与踩坑分析，见 `docs/` 下五篇文档。
