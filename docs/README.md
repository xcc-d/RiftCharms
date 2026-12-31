# 文档中心

本仓库的文档全部为**通用内容**（面向新环境、新 Agent 可直接使用）。不包含本机路径、代理、开发进度等本地信息。

## 文档一览

| 文档 | 作用 | 维护者 | 更新时机 |
|---|---|---|---|
| [../AGENTS.md](../AGENTS.md) | Agent 入口：索引、命令、代码地图、红线 | Agent | 结构/流程变化时 |
| [design.md](design.md) | 机制设计与数据约定（编号 D1–D8） | 人工 + Agent | 机制变更时 |
| [conventions.md](conventions.md) | 代码/命名/数据/提交/确认节点/自测清单 | 人工 + Agent | 规范调整时 |
| [roadmap.md](roadmap.md) | 里程碑、任务分解、验收标准 | Agent | 任务拆分调整时 |
| [decisions.md](decisions.md) | 人工裁决记录（为什么选 A 不选 B） | 人工 | 每次裁决后 |
| [../CHANGELOG.md](../CHANGELOG.md) | 玩家可见机制变化（按 MINOR 记录） | Agent | 每次 MINOR 变更 |
| [../README.md](../README.md) | 项目简介、环境要求、常用命令 | Agent | 对外信息变化时 |

## 阅读路径

- **第一次接触项目**：`AGENTS.md` → `design.md` §1–§2 → `roadmap.md` 优先级
- **要写某个机制的代码**：`design.md` 对应 D 编号章节 → `conventions.md` → `roadmap.md` 对应任务行
- **要写数据/资源**：`design.md` §D8（数据驱动定义）+ `conventions.md` §4–§5
- **纠结某个设计选择**：`decisions.md`

## 引用约定

- 设计条目引用写作「design D2.3」，任务引用写作「P0-T03」，便于在代码注释、提交信息、汇报中交叉检索
- `design.md` 中的编号稳定：新增条目使用新编号，不重排旧编号
