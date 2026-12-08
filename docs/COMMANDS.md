# ADT Management `/adt` 指令参考 / Command Reference

适用版本：Minecraft 1.21.1 + NeoForge 21.1.268（ADT Management 1.0.0）

## 权限 / Permissions

| 操作 | 权限等级 |
| --- | --- |
| 查看列表、详情、校验、审计、注册表 | 0 |
| `gui`、`template create/from-player/clone/delete/export/import`、`dimension create/delete/tp/purge`、`rule set`、`rule template set`、`scan` | 2 |

- 控制台默认权限等级为 4，因此可以执行所有子命令；但 GUI 和依赖玩家实体的操作仍要求具体玩家。
- GUI 的写操作与指令走同一服务层，并在网络入口再次校验 OP2、限流与字段长度。
- 权限不足时返回 `[adt.error.permission] 需要权限等级 2 / Requires permission level 2`。
- `/adt gui [view]` 需要权限等级 2；OP0 玩家会被拒绝。

## 完整指令树 / Full Command Tree

```text
/adt
/adt help
/adt gui [dashboard|registry|templates|dimensions|rules|audit|scan]

/adt scan [--mod <namespace>] [--category <category|registryId>] [--json]
/adt scan list

/adt template list
/adt template show <id>
/adt template create <id> <biome> [--generator noise|flat|void|layered|custom_hell|hell] \
    [--noise-settings <id>] [--dimension-type <id>] [--seed <n>] \
    [--biome-mode fixed|checkerboard] [--hell-preset] \
    [--layer-fill <block> <fromY> <toY>] [--layer-fill-clear] \
    [--layer-floor <block>] [--layer-ceiling <block>] [--layer-border <block>] \
    [--layer-fluid <fluid>] [--layer-floor-y <n>] [--layer-ceiling-y <n>] \
    [--layer-liquid-y <n>] [--layer-ore <block> <veins> <size> <minY> <maxY>] \
    [--layer-ore-clear] \
    [--force-spawn] [--no-force-spawn] [--spawn <entity>]... \
    [--force-structures] [--no-force-structures] [--structure <id>]...
/adt template from-player <id>
/adt template clone <source> <destination>
/adt template delete <id>
/adt template validate <id>
/adt template export <id> [file]
/adt template import <id> <json>

/adt dimension list
/adt dimension show <id>
/adt dimension create <id> from <template>
/adt dimension delete <id> [--data]
/adt dimension tp <id> [player]
/adt dimension purge <id>

/adt rule show <dimension>
/adt rule set <dimension> <options>

/adt registry list [filter] [page]
/adt registry show <id>

/adt audit
/adt audit tail <n>
```

`<id>`、`<biome>`、`<entity>`、`<template>`、`<dimension>` 均为 Minecraft `namespace:path` 资源 ID。
建议始终写全命名空间；省略命名空间时由 Minecraft 按 `minecraft:<path>` 解析。

## 示例 / Examples

### 扫描 / Scan

```text
/adt scan
/adt scan --mod minecraft
/adt scan --category entity_types
/adt scan --category minecraft:entity_type --json
/adt scan list
```

`--category` 可填扫描分类名（如 `entity_types`、`biomes`），也可填当前注册表 ID（如 `minecraft:entity_type`）。
扫描会写入 `world/adtmanagement/scans/<scanId>`，并记录审计项 `SCAN`。

扫描是**异步**的：命令会立即返回 `adt.ok.scan_started`，写完后再把
`adt.ok.scan_complete`（scanId / 条目数 / 注册表数 / 输出路径）发回同一命令来源；
`--json` 会在完成时输出摘要 JSON。这样全量写盘不会冻结服务器线程。

### 模板 / Templates

```text
/adt template list
/adt template show adtcmd:my_template
/adt template create adtcmd:my_template minecraft:plains
/adt template create adtcmd:void_template minecraft:plains --generator void
/adt template create adtcmd:end_void minecraft:plains --generator void \
    --dimension-type minecraft:the_end --seed 42 --biome-mode checkerboard
/adt template create adtcmd:hell_template minecraft:plains --hell-preset
/adt template create adtcmd:hell_custom minecraft:plains --generator layered \
    --dimension-type adtmanagement:custom_hell \
    --layer-fill minecraft:blackstone 1 32 \
    --layer-fill minecraft:lava 33 33 \
    --layer-fill minecraft:basalt 200 254 \
    --layer-border minecraft:bedrock \
    --layer-ore minecraft:diamond_ore 2 4 8 28
/adt template create adtcmd:forced minecraft:plains --generator void \
    --force-spawn --spawn minecraft:zombie --spawn minecraft:skeleton \
    --force-structures --structure minecraft:village_plains
/adt template from-player adtcmd:here
/adt template clone adtcmd:my_template adtcmd:my_template_copy
/adt template validate adtcmd:my_template
/adt template export adtcmd:my_template
/adt template export adtcmd:my_template exports/my_template.json
/adt template import adtcmd:imported {"id":"adtcmd:imported"}
/adt template delete adtcmd:my_template
```

- `create` 验证群系是否存在于当前生物群系注册表。
- `--generator` 选择世界加载器：`noise`（默认）、`flat`、`void`、`layered`
  （别名 `custom_hell` / `hell`）。`void` 是模组内置的全虚空加载器，不需要
  `--noise-settings`，也不会生成地形/结构/装饰。`layered` 生成上下封闭的层状世界，
  地板、天花板、边界、液体和矿石全部由参数控制。
- `--layer-fill <block> <fromY> <toY>` 可重复，定义 LAYERED 维度的任意方块填充层：
  每层覆盖闭区间 `[fromY, toY]`，后面的层覆盖前面的层；`--layer-fill-clear` 清空。
  有填充层时整个维度先填空气，再按顺序覆盖，`--layer-floor` / `--layer-ceiling` /
  `--layer-fluid` 仅作为旧模板兼容字段保留。
- `--hell-preset` 一次性套用类地狱预设：填充 `stone@1..32`、`lava@33..33`、
  `deepslate@200..254`，同时保留旧字段 `floor/ceiling/liquid` 兼容值，并写入一组默认矿石。
  可再追加 `--layer-*` 覆盖。
- `--spawn <entity>` 可重复，第一次出现时把模板生物规则切换为 `ALLOW` 白名单。
  `--force-spawn` 让该白名单中的生物每 100 tick 在真实玩家附近直接生成，忽略光照、
  群系、高度、`checkSpawnRules` 等原版条件；`FORCED` 来源不会被 `blockCommands` 拒绝。
  VOID 维度没有地表，强制生成会使用玩家当前 Y（玩家位于世界底部时使用 `minY+64`），
  不会再把生物生成在 y=0 的虚空里。
- `--structure <id>` 可重复，第一次出现时把结构规则切换为 `ALLOW` 白名单。
  `--force-structures` 让 ADT 每 400 tick 尝试直接在玩家附近调用原版结构放置逻辑，
  不依赖群系/结构集/地形生成条件。强制放置只对 `ALLOW` 白名单生效；若模式为
  `DENY` 或 `ALL`，该开关不会反向投放黑名单建筑。放置成功的位置会持久化到
  `world/adtmanagement/dimensions/<ns>/<path>-forced.json`。
- `--no-force-spawn` / `--no-force-structures` 可覆盖前面的开启状态。
- `--layer-ore` 可重复；`--layer-ore-clear` 清空已有矿石列表。矿石只会替换实心
  填充层中的方块，空气和液体不会被替换。
- `VOID` / `LAYERED` 不执行原版结构生成；模板会保存结构列表。若开启
  `forcePlacement`，ADT 会通过强制放置服务绕过这一限制。
- `--noise-settings` 仅对 `noise` 生效；缺省为 `minecraft:overworld`。噪声设置的
  `min_y` / `height` 必须与所选维度类型完全一致，否则模板校验会拒绝创建，避免
  运行时出现 `Empty height range`。
- `--dimension-type` 选择维度类型（如 `minecraft:overworld`、`minecraft:the_end`），
  `VOID` 加载器的高度范围会自动跟随该类型。
- `--seed` 指定世界种子，`--biome-mode fixed|checkerboard` 选择固定群系或棋盘混合。
- `from-player` 只能由玩家执行，读取执行者所在位置/群系。
- `export` 默认输出到模板目录旁的 `exports/<namespace>/<path>.json`。
- 所有模板变更都会写入 `[adt.ok.*]` 成功信息与审计日志。

### 动态维度 / Dimensions

```text
/adt dimension list
/adt dimension show adtcmd:my_dimension
/adt dimension create adtcmd:my_dimension from adtcmd:my_template
/adt dimension tp adtcmd:my_dimension
/adt dimension tp adtcmd:my_dimension Steve
/adt dimension purge adtcmd:my_dimension
/adt dimension delete adtcmd:my_dimension
/adt dimension delete adtcmd:my_dimension --data
```

- `create` 会立即构建并加载维度，同时注册模板中的生成规则。
- 控制台执行 `tp` 必须显式给出在线玩家：`/adt dimension tp <id> <player>`。
- 目标维度内仍有玩家时，`delete` 会以 `[adt.error.players_present]` 拒绝。
- `--data` 会同时删除维度存档数据；不加时只移除动态维度描述。
- 运行时若传送抛异常，命令返回 `[adt.error.teleport_failed]`，不会输出未捕获异常。

### 生成规则 / Spawn Rules

```text
/adt rule show adtcmd:my_dimension
/adt rule set adtcmd:my_dimension --mode ALLOW
/adt rule set adtcmd:my_dimension --mode DENY --entity minecraft:zombie --category monster
/adt rule set adtcmd:my_dimension --max-per-chunk 8 --max-total 64 --block-natural
/adt rule set adtcmd:my_dimension --block-spawners --block-spawn-eggs --block-commands
/adt rule set adtcmd:my_dimension --purge-on-load
/adt rule set adtcmd:my_dimension --mode ALL --clear-entities --clear-categories
/adt rule set adtcmd:my_dimension --remove-entity minecraft:zombie --remove-category monster
/adt rule set adtcmd:my_dimension --unblock-natural --unblock-spawners --no-purge
/adt rule set adtcmd:my_dimension --disable
/adt rule set adtcmd:my_dimension --reset

# 在创建维度之前就把规则写进模板（出生区块第一次生成时就已生效）
/adt rule template show adtcmd:my_template
/adt rule template set adtcmd:my_template --mode ALLOW --entity minecraft:zombie --max-per-chunk 4
```

可用选项 / Options：

| 选项 | 值 |
| --- | --- |
| `--mode` | `ALL`、`ALLOW`（别名 `whitelist`/`white`）或 `DENY`（别名 `blacklist`/`black`） |
| `--entity` | 实体 ID，可重复 |
| `--category` | 实体分类（如 `monster`），可重复 |
| `--remove-entity` | 从名单移除实体，可重复；不存在时静默忽略 |
| `--remove-category` | 从名单移除分类，可重复；不存在时静默忽略 |
| `--max-per-chunk` | `0..1000000` |
| `--max-total` | `0..1000000` |
| `--block-natural` | 阻止自然生成 |
| `--unblock-natural` | 取消阻止自然生成 |
| `--block-spawners` | 阻止刷怪笼生成 |
| `--unblock-spawners` | 取消阻止刷怪笼生成 |
| `--block-spawn-eggs` | 阻止刷怪蛋生成 |
| `--unblock-spawn-eggs` | 取消阻止刷怪蛋生成 |
| `--block-commands` | 阻止命令生成 |
| `--unblock-commands` | 取消阻止命令生成 |
| `--purge-on-load` | 加载时清理违规生物 |
| `--no-purge` | 取消加载时清理 |
| `--enable` / `--disable` | 启用 / 停用该规则（停用 = 完全不受限） |
| `--clear-entities` | 清空实体名单（保留其它设置） |
| `--clear-categories` | 清空分类名单（保留其它设置） |
| `--reset` | 重置为完全不受限（清除名单、上限、来源开关并停用规则） |

未提供的选项继承当前规则；目标维度必须已加载。`rule set` 会启用规则，除非显式使用 `--disable` 或 `--reset`。

规则语义（重要）：

- `--mode ALLOW` / `--whitelist` 只允许名单内的实体/分类；`--mode DENY` /
  `--blacklist` 阻止名单内的实体/分类；`--unrestricted` / `--mode ALL` 不限制名单。
- **只给上限或来源开关**（例如 `--max-per-chunk 8`、`--block-natural`）不会改动名单模式，维度继续保留原有生物，仅追加新限制。
- 只给 `--entity` / `--category` 而不给 `--mode` 时，视为 `ALLOW`（即“只允许这些”）。
- `--mode ALL` 表示不做名单限制，但**仍然**执行上限与来源阻止。
- `--remove-entity` / `--remove-category` 只做删除，不会把 `ALL` 升级成 `ALLOW`；要彻底回到不受限请用 `--reset` 或 `--disable`。
- 清空全部限制（GUI 里取消所有勾选并清空名单）等价于 `--reset`：规则会被注销（不再执行任何限制），
  但配置仍保存在维度描述符里，`/adt rule show` 会显示 `enabled: false`，随时可用 `--enable` 恢复。
- `--disable` 只停用执行，不清空配置：实体名单、分类、上限和来源开关都会保留，`--enable` 原样恢复。
- 上限统计包含已加载实体，以及本进程跟踪过但当前所在区块未加载的实体；服务器重启后计数会从当前已加载实体重新建立。

### 注册表 / Registry

```text
/adt registry list
/adt registry list all
/adt registry list mod:minecraft
/adt registry list mod:minecraft 2
/adt registry list entity_types
/adt registry list minecraft:entity_type
/adt registry show minecraft:zombie
```

`filter` 支持：`all`/`*`、扫描分类名、`mod:<namespace>`、当前命名空间、当前注册表 ID。
分页大小 20，页码从 1 开始。

### 审计 / Audit

```text
/adt audit
/adt audit tail 50
```

命令行写操作与 GUI 操作共用同一份审计日志，包含时间、结果、执行者、动作、目标与详情。
`audit tail` 单次最多输出 20 行，超出部分会提示改用更小的 `count` 或查看 GUI 审计页；
日志文件超过 2 MiB 时自动轮转为 `events.jsonl.1`。

### GUI

```text
/adt gui
/adt gui dashboard
/adt gui registry
/adt gui templates
/adt gui dimensions
/adt gui rules
/adt gui audit
/adt gui scan
```

- 需要权限等级 2。
- 只能发送给玩家；控制台返回 `[adt.error.player_required]`。
- 服务端通过 `OpenGuiPayload` 发送页面请求，并记录 `ADT_GUI_SEND` 日志。
- 注册表页第一行固定“生物 / 建筑 / 群系 / 地形”，其余分类和模组使用可搜索、
  可分页的本地选择器；不再使用长条翻页 chip。
- 模板编辑器的维度类型、噪声、群系、结构、结构集、实体、生物分类、方块、流体
  均为注册表选择器；世界加载器为 `NOISE/FLAT/VOID/LAYERED` 下拉。
- 维度页同时显示内置维度（主世界/下界/末地等），内置维度只允许查看和传送。
- `VOID` / `LAYERED` 模板会显示“原版结构不会生成”的警告；开启强制放置的白名单
  结构会由服务端直接投放。`LAYERED` 另有类地狱预设按钮，并可逐层添加/删除任意方块
  填充层。建筑/生物区域提供“强制放置/强制投放”勾选框；非 `ALLOW` 建筑模式会明确提示
  强制放置不会生效。

## Tab 补全来源 / Completion Sources

所有补全均来自当前服务端状态，不硬编码模组 ID：

| 参数 | 来源 |
| --- | --- |
| GUI 页面 | 固定页面列表 `dashboard/registry/templates/dimensions/rules/audit/scan` |
| `scan --mod` | 当前模组列表 + 注册表命名空间 |
| `scan --category` | 当前注册表 ID 列表 |
| 模板 ID / 模板来源 | `TemplateManager.list()` |
| 群系 ID | 当前 `Registries.BIOME` 注册表 |
| 维度 ID | `DynamicDimensionService`、`DimensionRuleEngine`、当前已加载维度 |
| 实体 ID | `BuiltInRegistries.ENTITY_TYPE` |
| 实体分类 | 当前实体注册表的 `MobCategory` |
| 注册表过滤条件 | 当前分类、`mod:<namespace>`、命名空间 |
| 规则选项 | 当前实体、分类、选项旗标 |

## 控制台限制 / Console Limits

- `/adt gui`：控制台权限足够，但没有玩家实体，返回 `[adt.error.player_required]`。
- `/adt template from-player`：只能由玩家执行。
- `/adt dimension tp <id>`：控制台必须追加 `<player>`。
- 其余查看与写命令均可由控制台执行。

## 运行时验证 / Runtime Verification

专用服务器探针覆盖：

- 指令树注册、帮助、扫描与扫描列表
- 模板创建/查看/校验/列表
- 维度创建/列表
- 规则设置/查看
- 注册表列表/详情
- 审计记录
- GUI 控制台拒绝、合成玩家服务端发送、OP0 GUI 拒绝
- OP0 模板删除与规则写入被拒绝
- 全部 7 组 Tab 补全
- 合成玩家维度传送返回干净的 `[adt.error.teleport_failed]`

真实客户端 GUI 探针已覆盖 7 个侧边导航、滚动位置保持、维度创建表单置顶、
世界加载器/注册表 picker、模板强制投放复选框和注册表分面筛选；服务端探针覆盖
维度创建、传送、强制生物生成和 Layer 方块回读。

`FakePlayer` 没有 Netty channel，NeoForge 换维度时的 `PlayerList.sendLevelInfo`
无法完成；命令会把该异常转换为 `[adt.error.teleport_failed]`。真实玩家传送由已连接的
NeoForge 客户端探针单独验证。
