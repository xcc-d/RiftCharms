# 开发规范（conventions）

适用于本仓库所有代码、数据、提交与协作。编号 C1–C11 供引用。

## C1 角色与职责

- **Agent**：写代码/重构、构建与自测、生成资源 JSON、运行 Gradle 任务、更新文档、提出方案并标注不确定点
- **人工**：方向决策、确认节点把关、数值平衡与命名裁决、最终游戏内验收、不可逆操作授权

**Agent 禁止自主执行**（须人工确认）：
- 修改 MC/Forge/JDK 版本（`gradle.properties` 版本参数）
- 修改 `mod_id`、包根路径
- 删除/重命名已有公开 API 类或方法
- `git push`、发布、打 tag
- 涉及付费服务/外部密钥的操作

## C2 包结构（强制）

```
com.xcc.riftcharms
├── tag/      标签定义、计数 Tracker、阈值判定
├── affix/    流派公式、熟练度、被动搭配
├── skill/    主动技能、技能槽
├── dungeon/  维度、房间生成、门控
├── loot/     掉落池、词缀权重
├── curio/    饰品物品、Curios 槽位适配
├── data/     DataGen 生成器、Codec 定义
├── client/   仅客户端渲染/UI
└── config/   配置项
```

## C3 命名规约

| 对象 | 格式 | 示例 |
|---|---|---|
| 标签 ID | `<modid>:tag_<name>` | `riftcharms:tag_berserker` |
| 流派公式 ID | `<modid>:affix_<name>` | `riftcharms:affix_bloodrage` |
| 饰品 ID | `<modid>:charm_<name>` | `riftcharms:charm_emberfang` |
| 房间 tag（计分板） | `room_<n>` | `room_1` |
| DataGen 类 | `Mod<Type>Provider` | `ModItemTagsProvider` |

## C4 硬性代码规则（红线）

1. 饰品物品类**不得持有任何属性字段**；属性逻辑全部在 `tag/` 与 `affix/`
2. 标签计数逻辑**集中单一 Tracker 类**，禁止在物品类/监听器散落计数代码
3. 阈值效果通过注册表/数据驱动定义，**禁止 if-else 硬编码具体标签名**
4. 被动/技能解锁条件以数据定义为准，代码只做通用判定
5. 所有跨局状态（熟练度、收藏、被动配置）必须显式持久化（AttachmentType 或 SavedData），禁止内存缓存
6. 维度切换、死亡、饰品穿戴变化时强制重算标签计数，并用定期校验（每 N tick）兜底
7. 不留死代码；实验性代码合入前清理或明确标注 `// EXP:` 并汇报

## C5 日志与调试

- 开发期用 `LOGGER.debug` 输出标签计数变化，发布前降级为 trace 或移除
- 命令统一挂在 `/riftcharms` 下，分为三层（design D16）：
  - 玩家级：任意玩家可用，仅作用于自身（如 `status`、`tagcount` 查询自身）
  - 管理级：权限等级 2，可指定在线目标玩家改调试数据（如 `bond`、`proficiency`、`skill`、`slots`、`data`）
  - 调试级：权限等级 2 且 `debugMode=true`（如 `effects`、`rules`、`state reset ... confirm`、`tagcount` 基础形式）
- 命令提示文本使用 `command.riftcharms.*`，`en_us.json` 与 `zh_cn.json` 同步维护

## C6 数据与资源规约

- 所有标签 JSON 定义在 `data/<modid>/tags/items/` 下，**由 DataGen 生成，不手写**
- 多标签通过多个 tag 文件引用同一物品 ID 实现，不引入自定义 JSON 字段
- 标签强度/组合写在数据驱动文件 `data/<modid>/affix_items/<id>.json`，由 Codec 解析
- 每标签 2/4/6 档效果定义在 `data/<modid>/tag_thresholds/<tag>.json`；效果用枚举+参数描述（attribute/condition/rule），不写 Java 类名，便于数据包覆盖
- 玩家可见文本同时维护 `lang/en_us.json` 与 `lang/zh_cn.json`；标签名、流派名、被动名、技能名必须有对应 key，key 与 ID 一致
- 生成数据放 `src/generated/resources/`，手写资源放 `src/main/resources/`

## C7 提交与分支

- 分支：`main`（稳定线，合并需人工确认）、`feat/<name>`、`fix/<name>`、`exp/<name>`
- 提交格式：

```
<type>(<scope>): <subject>

<body 可选：为什么这么做>

<footer 可选：BREAKING CHANGE / Refs #issue>
```

- `type`：feat、fix、refactor、data、docs、test、chore、exp
- `scope`：tag、affix、branch、skill、dungeon、room、loot、curios、build
- 一次提交只做一件事；机制代码与资源文件分开提交（`feat(tag): …` 与 `data(tag): …`）
- 实验性代码只放 `exp/` 分支

## C8 确认节点（必须停下问人工）

- 方案分叉：两种以上合理实现且影响扩展性
- 涉及数据 schema：标签 JSON 结构、饰品标签组合、阈值表
- 涉及公开 API：新增 public 类/方法、改已有签名
- 涉及平衡数值：阈值档位、标签强度、掉落权重、熟练度曲线
- 构建失败且原因不明：连续两次修复失败后停止汇报
- 新增依赖：任何 `implementation`/`compileOnly` 变更
- 不可逆操作（见 C1）

**无需确认可直接做**：修编译错误/格式化/import、按已确认方案实现、已确认 schema 下写资源 JSON、跑 build/runData/runClient、更新文档、feat 分支提交

## C9 自测清单（每次功能提交前）

- [ ] `compileJava` 通过
- [ ] `runData` 通过，生成 JSON 无异常 diff
- [ ] `runClient` 启动无崩溃、进世界无报错
- [ ] 手动链路：装备饰品 → 计数变化 → 阈值触发 → 卸下后效果移除
- [ ] 死亡/维度切换后计数重算正确
- [ ] 重复装备同一 ID 不重复计数

## C10 汇报模板（完成后）

```
## 做了什么
- 变更文件列表（路径 + 一句话说明）

## 验证结果
- ./gradlew build：通过/失败（失败附关键日志）
- runClient 自测：通过/未执行（说明原因）

## 不确定点 / 待确认
- ...

## 下一步建议
- 1–3 条，标注优先级
```

## C11 玩家视角审视（设计规范）

所有新内容与修复在实现前、提交前都必须以「第一次进入的玩家」视角完整走一遍，确认体验合理且不会卡住：

- **可到达性**：玩家从落点出发，沿正常移动路线能看清、走到并使用每个交互点/传送点/机关；不能出现被墙、立柱、家具挡住或与落点重叠导致无法触发的位置。
- **位置合理**：房间核心交互（如祭坛、Boss 机制）放在视觉中心；返回/离开/普通传送点靠入口一侧或靠墙布置，不得占用中心区域或唯一通道中央，避免误触与挡路。
- **不会产生意外掉落**：光源、装饰等方块必须使用稳定支撑或完整方块（优先嵌入式光源方块），禁止使用可能因缺少支撑而变成掉落物的灯笼类挂件；生成后不得出现漂浮或掉落物。
- **结束/失败流程有明确反馈**：死亡、团灭、放弃、结算等流程不得无提示直接传送或退出；必须先用聊天提示与界面说明当前状态、结算结果（如经验数值）和下一步操作，由玩家主动点击按钮确认后再执行。
- **界面可读**：文案与按钮清晰说明结果与操作，关键提示不能被其他 HUD 遮挡，默认键盘操作不能误关必须确认的界面。
