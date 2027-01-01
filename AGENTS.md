# AGENTS.md

面向 Agent 的项目入口。先读这一页，再按下方索引进入具体文档。本文只放**索引与硬约束**，细节以链接文档为准。

## 1. 项目速览

- **Rift Charms（裂隙饰品）**：Minecraft 1.20.1 / Forge 47.x / Java 17 的 Roguelike 地牢模组
- **核心玩法**：独立裂隙地牢 + 纯标签载体饰品（初始 4 栏位、上限占位 7，2/4/6 阈值）+ 熟练度驱动的被动搭配与少量主动技能 + 局内临时祝福
- **id**：`mod_id=riftcharms`，包根 `com.xcc.riftcharms`，许可证 MIT

## 2. 文档索引（必读顺序）

| 顺序 | 文档 | 内容 | 何时看 |
|---|---|---|---|
| 1 | 本文件 | 入口、命令、地图、红线 | 每次任务开始 |
| 2 | [docs/README.md](docs/README.md) | 全部文档的目录与用途 | 找资料 |
| 3 | [docs/design.md](docs/design.md) | 机制设计（编号 D1–D13，稳定引用） | 实现/修改机制前 |
| 4 | [docs/conventions.md](docs/conventions.md) | 代码、命名、数据、提交、确认节点 | 写代码/资源前 |
| 5 | [docs/roadmap.md](docs/roadmap.md) | 里程碑、任务分解、验收标准 | 选题/判断优先级 |
| — | [docs/decisions.md](docs/decisions.md) | 人工裁决记录（只读） | 遇到「为什么选 A」 |
| — | [CHANGELOG.md](CHANGELOG.md) | 玩家可见机制变化 | 每次 MINOR 变更 |

任务状态维护在仓库外的本地进度文件，**提交/汇报时不要往仓库写进度**。

## 3. 常用命令

```bash
./gradlew compileJava   # 编译检查（改完必跑）
./gradlew runData       # 数据生成（改 DataGen 后必跑）
./gradlew build         # 产出 jar：build/libs/riftcharms-<version>.jar
./gradlew runClient     # 客户端自测
./gradlew runServer     # 服务端自测
```

Windows 用 `gradlew.bat`。环境要求：JDK 17 + Forge 47.x 工具链（具体机器配置不进仓库）。

## 4. 代码地图

```
com.xcc.riftcharms
├── RiftCharms.java   入口：DeferredRegister（物品、创造标签页）
├── tag/      标签定义、计数 Tracker、阈值判定           → design D2/D3
├── affix/    流派公式、熟练度、被动搭配                 → design D4
├── skill/    主动技能、技能槽                           → design D5
├── dungeon/  维度、房间生成、门控、局内流程             → design D6
├── loot/     掉落池、词缀权重、重复处理                 → design D7
├── curio/    饰品物品、Curios 槽位适配                  → design D2
├── data/     DataGen 生成器、Codec 定义                 → design D8
├── client/   仅客户端渲染/UI（选择卡片等）              → design D4/D6
└── config/   配置项（含调试模式开关）                   → conventions §5
```

资源位置：
- 代码生成数据：`src/generated/resources/`（由 `runData` 产出，不手写）
- 手写资源：`src/main/resources/`（`META-INF/mods.toml`、`pack.mcmeta`、`assets/riftcharms/lang/*.json`）

## 5. 阶段定位

- 主线目标：roadmap 的 **M1 垂直切片**（建议从 P0-T01 开始）
- 实际完成情况与阻塞点记录在仓库外的本地进度文件，不进版本库、不写入任何跟踪文档
- 仓库当前仅包含工程骨架（入口类、依赖、基础资源、文档），玩法机制尚未实现

## 6. Agent 工作流

```
读 AGENTS.md → 读相关文档/代码 → 提出方案（含不确定点）→ 【人工确认节点】→ 实现 → 构建验证 → 自测 → 提交 → 按模板汇报
```

**必须停下等人工确认**（详见 conventions §8）：
- 方案分叉且影响扩展性；涉及数据 schema；涉及公开 API；涉及平衡数值；需要新增依赖；触及不可逆操作（发布/push/版本号变更）

**可直接执行**：修编译错误、按已确认方案实现、已确认 schema 下的资源 JSON、构建/自测、feat 分支提交、更新文档

## 7. 红线

- 饰品物品类**不得持有任何属性字段**（纯标签载体；专属效果由 `data/riftcharms/item_effects/<item_id>.json` 数据驱动）
- 标签计数只允许集中在单一 Tracker 类，禁止散落在物品类/监听器
- 阈值效果数据驱动（注册表/数据文件），禁止在代码里 if-else 硬编码标签名
- 跨局状态必须显式持久化（AttachmentType 或 SavedData），禁止依赖内存缓存
- 不猜测数值：无明确指示的阈值/权重/曲线用占位值并标注「待定」
- 禁用/拦截类规则优先级最高，须经统一规则门控判定，任何效果不得绕过或覆盖
- 不扩大范围、不隐藏失败（构建失败/未自测必须明说）、不留死代码

## 8. 改完代码后请同步文档

| 改动 | 同步位置 |
|---|---|
| 机制/规则变化 | `docs/design.md` 对应章节 |
| 新增/调整任务 | `docs/roadmap.md` |
| 玩家可见机制变化（MINOR） | `CHANGELOG.md` |
| 人工裁决 | `docs/decisions.md`（只由人工写） |
