# ADT Management Architecture

ADT Management is a universal NeoForge 1.21.1 adventure-management mod. It never
hard-codes a biome/structure/entity mod. Every candidate comes from the live
registry of the running instance.

## Entry point and lifecycle

- `ADTManagement` — single `@Mod` entry point. Builds an `AdtContext`, registers
  `ScannerModule` and `DimensionModule`, wires the NeoForge game bus
  (`ServerStarting/Started/Stopping`), payload registration and
  `RegisterCommandsEvent`.
- `core.AdtServices` — typed service locator shared by commands, network and GUI.
- `core.AdtModule` / `core.AdtModuleManager` — module lifecycle with failure
  isolation (`onServerStarting`, `onServerStarted`, `onServerStopping`).
- `core.AdtContext` — config/game roots, mod event bus and service registry.
- `core.AdtResult` — explicit success/failure values at all boundaries.
- `util.Ids` — namespaced-id validation also used by JSON import and filenames.
- `util.Hashes` — SHA-256 fingerprints for scan manifests/templates.

## Feature packages

Each package owns one `AdtModule` and one service. Cross-feature calls go through
`AdtServices`; no static GUI/command state.

### `scanner`

- `RegistryCollector` enumerates `BuiltInRegistries.REGISTRY`, the server's
  `RegistryAccess`, and (best effort) reloadable server data registries.
- `ScanServiceImpl` builds a `ScanSnapshot`; `ScanWriter` emits `summary.txt`,
  `manifest.json`, `index.json`, `report.html`, `registry/<category>.txt`,
  `mods/<modId>/*.txt` and `namespaces/<ns>/*.txt`.
- `NamespaceOwnership` maps namespaces to mod ids. Unknown namespaces are kept
  under `unattributed/`; the original namespace view is always preserved.
- Scans are retained under `<world>/adtmanagement/scans/<timestamp>-<hash>/`;
  `ScanService.latest()` powers the GUI/commands.
- Collection runs on the server thread (registries are not thread-safe), but the
  multi-megabyte write runs on a dedicated `ADTManagement-Scan-Writer` thread.
  `ScanService` exposes only `scanAsync(...)`; commands report completion via
  `server.execute(...)` so a full scan never stalls a tick.

### `template`

- Immutable, versioned `DimensionTemplate` record (`CURRENT_SCHEMA_VERSION`).
- `TemplateValidator` validates ids, biomes, generator/settings, structure sets,
  spawn rules, caps, fixed time and spawn point against the live registry.
- `TemplateManager` persists atomic JSON under
  `<config>/adtmanagement/templates/<ns>/<path>.json`, supports clone, import,
  export and `createFromPlayer` snapshots.
- `GeneratorKind` has `NOISE`, `FLAT` and `VOID`; `VOID` is the mod's own
  all-air `VoidChunkGenerator` and never touches noise settings.
- A template carries its own `SpawnRule`, and `dimension create` copies it. That
  is why `/adt rule template set` exists: it is the only way to have caps/list
  restrictions in force for the very first chunk a new dimension generates.
- `TemplateDraft` is the bounded, data-only GUI/command input DTO.

### `dimension`

- `DynamicDimensionService` owns the runtime registry of managed levels.
- NeoForge 21.1 has no `RegisterDimensionsEvent`; new levels are constructed as
  `ServerLevel` and registered via `server.forgeGetWorldMap().put(...)`,
  `markWorldsDirty()` and `PlayerList.addWorldborderListener(...)`.
- `DimensionBuildService` resolves `DimensionType`, biomes, noise/flat/void
  generator and wraps the `StructureSet` lookup with `StructureFilter`.
- `VoidChunkGenerator` returns an empty chunk from `fillFromNoise` and overrides
  surface/carver/structure/decoration hooks as no-ops, so a void level is air at
  every Y level while still supporting normal block placement.
- `IsolatedLevelData` keeps each dynamic level's time/weather/spawn state
  independent from the overworld.
- Descriptors live under `<world>/adtmanagement/dimensions/<ns>/<path>.json`
  and are reloaded on startup; chunks/entities are saved by vanilla.
- `accesstransformer.cfg` exposes `MinecraftServer.storageSource` (minimum
  required AT) so `ServerLevel` can be constructed for the managed level.

### `rules`

- `DimensionRuleEngine` evaluates `ALLOW` / `DENY` / `ALL`, entity ids and
  categories, per-chunk/per-level caps, and source blocking
  (`NATURAL`, `SPAWNER`, `SPAWN_EGG`, `COMMAND`, structure/chunk generation).
- Events: `LevelEvent.PotentialSpawns`, `MobSpawnEvent.SpawnPlacementCheck`,
  `MobSpawnEvent.PositionCheck`, `FinalizeSpawnEvent`, `EntityJoinLevelEvent`.
  `loadedFromDisk` entities are counted and optionally purged one tick later,
  avoiding chunk-load deadlocks.
- Caps use visible entities plus a tracked set for entities that are not yet
  visible to `level.getEntities`; counts are reconciled on removal.
- `maxPerChunk` counts **every** `Mob` in the chunk (not per species), and caps
  are evaluated at `FinalizeSpawnEvent` (worldgen, using the event's x/z) and
  again at `EntityJoinLevelEvent` (authoritative, after packs/structures join).
- Entities arriving through `loadedFromDisk` (structure templates promoted with
  a chunk) deliberately skip cap evaluation: applying caps there would delete
  saved population on every restart. They still get the list/source re-check
  and the explicit `purgeIllegalOnLoad` cleanup.
- `rebuildTracking(ServerLevel)` re-indexes loaded mobs after a restart so
  `maxTotal` does not silently reset; unloaded chunks are counted when they load.

### `gui`, `net`, `client`

- `GuiService` is the server-authoritative facade. It builds paged `GuiRow`
  snapshots and applies `ActionRequestPayload` actions with OP2 checks.
- `GuiRegistryIndex` is a live, TTL-cached catalogue of all registries; it never
  leaks registry objects to the client.
- `GuiRegistryIndex` understands `cat:<category>` and `mod:<namespace>` filters
  (joined with `|` = AND) and emits `GuiOption` facet rows for the screen.
- `AdtNetwork` registers `OpenGuiPayload`, page/detail/action payloads.
  `AdtNetworkHandlers` enforces OP2 for reads and writes, separate read/write
  rate buckets, payload length limits, and returns typed errors
  (`permission`, `rate_limited`, `invalid_request`).
- `AdtManagementScreen` is an OWO `BaseOwoScreen<FlowLayout>`: sidebar, search,
  pagination, detail panel, template/rule editors and double-click confirmation
  for destructive actions. OWO is a client-only required dependency.
- Registry facets are paged chip rows above the list; the template editor exposes
  generator choice chips and a custom spawn point. Selection is rendered by
  button colors only — never `ButtonComponent#active(false)`, which disables
  input in OWO.
- `OpenGuiPayload` is the only way the client opens the screen; it is sent by
  `GuiService.open(...)` from `/adt gui`.

### `command`

- `AdtCommands` registers `/adt` with `RegisterCommandsEvent`.
- Resource ids use `ResourceLocationArgument.id()`; `StringArgumentType.word()`
  is only used for enums/namespaces/numbers (Brigadier `word()` rejects `:`).
- Every command calls the same service layer as the GUI. Writes require OP2;
  console has permission 4. Tab completion is generated from live services.
- `rule set <dimension>` and `rule template set <template>` share the same
  `RuleOptions` parser; every additive flag has a negated counterpart plus
  `--remove-entity` / `--remove-category` / `--reset`, so a rule can always be
  loosened again (not just tightened).
- Teleport is wrapped so FakePlayer/no-channel callers get
  `adt.error.teleport_failed` instead of an uncaught Netty exception.

### `audit`

- `GuiAuditLog` appends JSONL to `world/adtmanagement/audit/events.jsonl`.
- Actions include scan, template create/clone/delete/validate, dimension
  create/delete/teleport, rule updates and command failures.

## Persistence

- Templates: `<config>/adtmanagement/templates/<id>.json`
- Scans: `<world>/adtmanagement/scans/<scanId>/...`
- Dimensions: `<world>/adtmanagement/dimensions/<id>.json` + vanilla chunk data
- Audit: `<world>/adtmanagement/audit/events.jsonl`

## Security model

- Client payloads are untrusted. Reads and writes require OP2; writes are also
  rate-limited per player. Lengths are bounded in every record codec
  (`GuiRow` 256/320, `GuiField` 4096, `DetailResponse` 64 fields).
- `TemplateManager` normalizes and confines every id under the template root;
  `Ids` rejects `..`, leading/trailing separators and invalid characters.
- No client code loads on a dedicated server: `FMLEnvironment.dist.isClient()`
  guards all OWO/Screen references, and OWO is declared `side="CLIENT"`.

## Build contract

- Local development uses Gradle 9.4.1 with all compiler/test/run output
  redirected under `D:/service/temp/adtmanagement-*` (`adtBuildDir`,
  `adtTestResultsDir`, `adtRunRoot` Gradle properties). CI uses the checked-in
  wrapper and the default `build/` directory.
- Chinese mirrors are registered before MinecraftForge/NeoForged Maven.
- `local-maven/` is a generated, git-ignored offline cache used only with
  `-PadtUseLocalMaven=true`; a clean clone builds through the mirrors.
- Tests cover scanner categorization/grouping/writing, template
  validation/persistence, dimension policy and id/hash utilities. Runtime
  probes cover dedicated-server scans, commands, dimensions, spawn rules,
  caps, weather/time locks, structure filtering and restart persistence.

## Git

Published to GitHub as `TissyBoxC/adtmanagement`. `master` is the release
branch; CI (`.github/workflows/build.yml`) runs tests and builds the mod jar on
every push/PR, and `v*` tags create a GitHub Release with the jar attached.
