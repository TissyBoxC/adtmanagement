# ADT Management

面向 Minecraft **1.21.1 / NeoForge 21.1.268** 的通用冒险整合包基础模组：
扫描整合包里的全部注册表、按模组导出清单、用模板创建可精确控制群系/结构/生物/
方块/液体/矿石的动态维度，并提供现代 GUI、完整指令、审计与规则引擎。

不针对任何具体模组。Alex's Caves、Mowzie's Mobs、Terralith、YUNG's 系列、
datapack 或你自己写的模组，只要注册进游戏，就会被扫描并出现在模板/规则候选中。

> **成品下载**：打开 [Releases](../../releases/latest) 获取 `adtmanagement-1.0.0.jar`。
> 每个通过 CI 的提交也可以在 Actions 的 `adtmanagement-mod` 产物中下载。
> 客户端需另装 **OWO Lib**；服务端不需要 OWO。

| 项目 | 版本 |
| --- | --- |
| Minecraft | 1.21.1 |
| NeoForge | 21.1.268（21.1.x） |
| Java | 21 |
| 客户端前置 | OWO Lib 0.12.15.6-beta.1+1.21 |

## 功能

### 1. 全量注册表扫描

服务器首次启动后自动扫描；也可以随时执行 `/adt scan`。
扫描在后台线程完成写盘：命令先返回 `adt.ok.scan_started`，写完后再把
`adt.ok.scan_complete` 与输出路径发回命令来源，避免全量写盘冻结服务器线程。

输出目录：`<world>/adtmanagement/scans/<scanId>/`

```text
summary.txt              人类可读总结（全部条目、分类计数、模组/命名空间计数）
manifest.json            机器可读清单（文件 SHA-256、条目元数据）
index.json               分类/模组索引
report.html              浏览器可读报告
registry/<category>.txt  按注册表分类的完整条目
mods/<modId>/*.txt       按模组分类的条目
namespaces/<ns>/*.txt    按原始命名空间分类（datapack 排查用）
```

覆盖 built-in 与动态注册表，包括方块、物品、实体、群系、维度类型、结构、
结构集、模板池、处理器、放置特征、雕刻器、噪声设置、生物群系源等；同时尽力
覆盖 loot_table / recipe / advancement 等 reloadable 数据注册表。

> 归属说明：Minecraft 注册表 API 不暴露“每个条目由哪个 datapack 提供”。因此
> `minecraft:` 命名空间下的 datapack 内容可能与原版合并；`namespaces/` 视图
> 保留原始归属，`mods/` 视图按 namespace→mod 映射归类，无法归属的进入
> `unattributed/`，并在 summary 的 WARNINGS 中说明。

### 2. 模板 → 动态维度

```text
/adt template create adt:my_template minecraft:plains
# 全虚空世界加载器：只生成空气，不跑噪声/结构/装饰
/adt template create adt:void_template minecraft:plains --generator void
# 也可以指定维度类型/种子/群系模式；VOID 高度自动跟随维度类型
/adt template create adt:end_void minecraft:plains --generator void \
    --dimension-type minecraft:the_end --seed 42 --biome-mode checkerboard
# 类地狱层状世界：上下封闭，所有方块填充/液体/矿石全部自定义
/adt template create adt:hell_template minecraft:plains --hell-preset
/adt template create adt:hell_custom minecraft:plains --generator layered \
    --dimension-type adtmanagement:custom_hell \
    --layer-fill minecraft:blackstone 1 32 \
    --layer-fill minecraft:lava 33 33 \
    --layer-fill minecraft:basalt 200 254 \
    --layer-border minecraft:bedrock \
    --layer-ore minecraft:diamond_ore 2 4 8 28
# 直接投放：忽略群系/光照/结构集等生成条件
/adt template create adt:forced_template minecraft:plains --generator void \
    --force-spawn --spawn minecraft:zombie --spawn minecraft:skeleton \
    --force-structures --structure minecraft:village_plains
# 可选：在建维度之前就把规则写进模板，出生区块第一次生成时即生效
/adt rule template set adt:my_template --mode whitelist --entity minecraft:zombie --max-per-chunk 4
/adt dimension create adt:my_dimension from adt:my_template
/adt dimension tp adt:my_dimension
```

> 顺序很重要：`dimension create` 会立即生成出生区块。若先建维度、再 `rule set`，
> 出生区块是在规则生效前生成的。想从第一块区块起就精确控制，请用
> `/adt rule template set <template> <options>`（或先 `rule set` 再
> `/adt dimension delete <id>` / 重新 `create`）。

模板可控制：

- 维度类型、种子、世界加载器（噪声 / 超平坦 / 内置全虚空 `VOID` / 层状 `LAYERED`）、噪声设置
- 群系（固定或棋盘混合）
- 结构集 / 单个结构（ALLOW / DENY / ALL）
- 生物规则（白名单 `ALLOW` / 黑名单 `DENY` / 不限制 `ALL`、实体/分类、每区块/全维度上限、来源阻断）
- 层状世界的任意方块填充层（`--layer-fill <block> <fromY> <toY>`，可多段覆盖）、
  边界方块、旧版地板/天花板/液体坐标与矿石列表
- 强制投放（`--force-spawn` / `--force-structures`）：白名单生物直接生成、
  白名单结构直接放置，不检查群系、光照、结构集或地形生成条件
- 固定时间/天气、固定出生点

维度描述保存在 `world/adtmanagement/dimensions/<ns>/<path>.json`，区块和实体由
原版存档保存；重启后自动重新构造并重新应用环境/规则。`/adt dimension delete
<id> --data` 才会删除区块数据；默认只移除动态维度描述。

内置 `VOID` 世界加载器由 `VoidChunkGenerator` 提供：整块维度从最低到最高都是
空气，不执行噪声、表面、雕刻、结构或装饰阶段；高度范围自动跟随所选维度类型
（例如主世界 -64..319、末地 0..255），适合做纯建筑/副本/空岛类维度。

内置 `LAYERED` 世界加载器由 `LayeredChunkGenerator` 提供：每个区块先生成全空气，
再按模板的 `fills` 列表从低到高覆盖任意 Y 区间，最后在最低/最高层放置边界方块；
矿石按模板种子确定性地替换任意非空气、非流体的实心填充层。配合内置
`adtmanagement:custom_hell` 维度类型，
可以得到“形状像地狱、机制完全不是地狱”的世界：`ultrawarm=false`（水不会蒸发）、
`bed_works=true`（床不会爆炸）、`piglin_safe=false`、`respawn_anchor_works=false`、
`has_ceiling=true`，且方块、液体和矿石全部由模板控制。

> `VOID` 与 `LAYERED` 不执行原版结构生成；结构列表可以保存。若模板开启
> `forcePlacement`（指令 `--force-structures`，GUI 勾选“强制放置建筑”），
> ADT 会在玩家附近直接调用原版结构放置逻辑，忽略群系/结构集/地形条件。

### 3. 现代 GUI + 完整指令

`/adt gui [dashboard|registry|templates|dimensions|rules|audit|scan]`（OP2）

- OWO 构建的深色控制台：侧边导航、搜索、分页、详情面板、危险操作二次点击
- 注册表第一行固定“生物 / 建筑 / 群系 / 地形”，其余分类和模组通过可搜索、可分页的下拉选择器筛选，条件按 AND 组合
- 扫描历史、模板编辑器（含 `NOISE/FLAT/VOID/LAYERED` 下拉、注册表 picker、可增删的方块填充层、类地狱预设、强制投放勾选框）、维度管理、规则编辑器、审计查看
- 主世界、下界、末地等内置维度也会出现在维度管理中，只能查看/传送，不能删除或清理
- 所有写操作仍然服务端鉴权（OP2）、限流、审计；客户端不能直接改文件
- 所有 GUI 操作都有对应指令，便于自动化与无头服务器

完整指令见 [`docs/COMMANDS.md`](docs/COMMANDS.md)。

### 4. 额外功能（超出基础需求）

1. **审计日志**：扫描/模板/维度/规则/传送等操作追加写入
   `world/adtmanagement/audit/events.jsonl`，记录操作者、动作、目标、结果。
2. **生成来源阻断与配额**：自然生成、刷怪笼、刷怪蛋、指令四个来源可分别阻断；
   支持每区块/全维度上限，超限返回 `DENY_MAX_PER_CHUNK` / `DENY_MAX_TOTAL`。
3. **加载时清理**：`purgeIllegalOnLoad` 在区块加载后延迟一 tick 清理违规生物，
   不阻塞区块加载。
4. **模板克隆/导入/导出/校验**：模板 JSON 可版本化、复制、导入导出、写前校验。
5. **环境锁定**：固定时间（保留绝对天数）与天气，创建和重启都生效。
6. **扫描历史**：保留每次扫描产物，可对比整合包变更前后的注册表差异。
7. **全虚空世界加载器**：模板/GUI/指令均可选 `VOID`，生成零地形；需要结构时可用
   `forcePlacement` 白名单直接投放。
8. **层状类地狱加载器**：`LAYERED` + `custom_hell`，上下封闭、液体/矿石/方块自定义，
   水可放置、床不爆炸，无下界蒸发/爆炸/重生锚机制。
9. **正向内容强制投放**：`forceSpawn` 白名单生物按间隔直接生成，`forcePlacement`
   白名单结构直接放置；不使用原版 `checkSpawnRules` / 群系 / 结构集判定。

## 安装

1. 安装 Minecraft 1.21.1 + NeoForge 21.1.268（或更高 21.1.x）。
2. 把 `adtmanagement-1.0.0.jar` 放入 `mods/`。
3. 客户端额外安装 **OWO Lib**（`io.wispforest:owo-lib-neoforge:0.12.15.6-beta.1+1.21`
   或兼容版本）。OWO 是客户端前置，dedicated server 不需要。
4. 首次进入世界后等待服务器启动完成，扫描会自动执行；也可 `/adt scan`。

## 构建

推荐使用仓库自带的 Gradle Wrapper（版本、代理配置与 CI 一致）：

```powershell
.\gradlew.bat build
```

本机也可以使用指定的 Gradle 9.4.1，并把产物放到源码树外：

```powershell
& 'D:\service\gradle-9.4.1\bin\gradle.bat' --no-daemon `
  --project-cache-dir D:\service\temp\adtmanagement-gradle-cache `
  compileJava test build
```

产物：`D:\service\temp\adtmanagement-build\libs\adtmanagement-1.0.0.jar`

可选参数（并行构建/CI 隔离）：

```text
-PadtBuildDir=<dir> -PadtTestResultsDir=<dir> -PadtRunRoot=<dir>
```

国内镜像优先：`settings.gradle` 与 `build.gradle` 先使用阿里云/腾讯云镜像，
再回退到 MinecraftForge / NeoForged Maven。首次构建需要网络下载 NeoForge
与 Minecraft 依赖。需要离线缓存时，加上 `-PadtUseLocalMaven=true` 和可选的
`-PadtLocalMavenDir=<dir>`（默认 `local-maven/`，该目录被 git 忽略）。

## CI 与发布

[`.github/workflows/build.yml`](.github/workflows/build.yml) 在每次推送和 PR 时：

1. 用 JDK 21 执行 `./gradlew test build`，失败即中断；
2. 检查成品 jar 是否内嵌 `neoforge.mods.toml`、manifest 与
   `custom_hell` 维度类型；
3. 上传测试 XML/HTML 和 `adtmanagement-mod` 产物。

推送 `v*` 标签（例如 `git tag v1.0.0 && git push origin v1.0.0`）时，
workflow 会创建 GitHub Release 并附上模组 jar。

## 已知限制

- 结构控制作用于 `StructureSet` / `Structure`，不逐个控制 placed feature、
  carver 或模板池内部 prefab；复杂结构内部的随机房间仍由原版拼图决定。
- `VOID` / `LAYERED` 不执行原版自然结构生成。模板可保存结构列表；若结构规则为
  `ALLOW` 白名单并开启 `forcePlacement`，ADT 会在真实玩家附近直接放置所选建筑。
  `DENY` 黑名单与 `forcePlacement` 同时使用时不会强制放置任何建筑。
- `maxPerChunk` 是**整区块所有生物**的上限（不是每种生物各一份）：实测
  `--max-per-chunk 1` 下自然生成每区块恰好 1 只，超出的在
  `finalize_spawn` / `entity_join` 阶段被拒并记录 `DENY_MAX_PER_CHUNK`。
- 结构模板（村庄等）在区块提升时放入的实体走 `loadedFromDisk` 路径，按设计
  只复查名单与来源、不因上限删除；因此一个含村庄的区块可能同时出现
  `Minecart with Chest` + 村民。要清理这类残留请用 `--purge-on-load`。
- `maxPerChunk/maxTotal` 统计已加载实体与本次进程内观察到的实体；未加载区块
  中的实体在区块加载后才计入。规则变更前的旧区块生物依赖 `purgeIllegalOnLoad`。
- datapack 条目归属受原版注册表 API 限制，详见扫描一节。
- 真实玩家跨维度传送需要已连接客户端；无头服务器只能验证服务端注册与命令路径。

## 开发

架构与模块边界见 [`ARCHITECTURE.md`](ARCHITECTURE.md)。
指令全集见 [`docs/COMMANDS.md`](docs/COMMANDS.md)。

发布前本地验证使用的成品（NeoForge 21.1.268 / Java 21）：

- 38 个测试套件、235 个测试，0 失败、0 错误、0 跳过；
- GUI 探针 7/7 导航可点击、滚动位置保持、弹窗不越界；
- 独立服务端加载 jar，自动扫描 10,907–10,913 个注册项；
- `custom_hell` 自定义填充维度实测：玻璃、岩浆、金块、基岩、矿石均按层生成，
  水放置 4 秒不蒸发，床可用且上下封顶。

构建产物：`build/libs/adtmanagement-1.0.0.jar`。
