# Rift Charms（裂隙饰品）

Roguelike 地牢模组：独立裂隙地牢、饰品标签羁绊、行为熟练度与技能搭配。

- 开发协作入口（Agent 优先阅读）：`AGENTS.md`
- 文档索引：`docs/README.md`
- 机制设计：`docs/design.md`
- 开发规范：`docs/conventions.md`
- 功能排期：`docs/roadmap.md`
- 决策记录：`docs/decisions.md`
- 变更记录：`CHANGELOG.md`

## 环境要求

| 项目 | 要求 |
|---|---|
| Minecraft | 1.20.1 |
| 模组加载器 | Forge 47.x |
| JDK | 17 |
| 构建工具 | Gradle Wrapper（项目自带） |
| 运行依赖 | Curios、GeckoLib 4.x |

## 常用命令

```bash
./gradlew compileJava   # 编译检查
./gradlew runData       # 数据生成
./gradlew runClient     # 客户端自测
./gradlew runServer     # 服务端自测
./gradlew build         # 产出 jar（build/libs/riftcharms-<version>.jar）
```

Windows 下使用 `gradlew.bat`。需要 Java 17 作为 Gradle 运行环境，并配置好 Forge 开发所需的 ForgeGradle 工具链。

## 包结构

```
com.xcc.riftcharms
├── tag/      标签定义、计数 Tracker、阈值判定
├── affix/    行为熟练度、被动/主动技能与预设装配
├── skill/    主动技能扩展（预留）
├── dungeon/  维度、房间生成、门控
├── loot/     掉落池、词缀权重
├── curio/    饰品物品、Curios 槽位适配
├── data/     DataGen 生成器、Codec 定义
├── client/   仅客户端渲染/UI
└── config/   配置项
```
