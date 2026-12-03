# SC4J mod author guide

**English** | [한국어](mod-guide.ko.md)

How to make a game (a mod) for the SC4J engine. Each chapter names the demo classes ([`mods/demo/`](../mods/demo/)) that implement its part.

## 1. What a mod is

A mod is **one jar** with the manifest `sc4j-mod.json` at its root (id, name, version, engine API version, entry class). The runtime of an SC4J install provides the engine and its libraries.

- One mod runs per runtime session, in its own class loader.
- The **mod id** names the mod's storage folder `userdata/mods/<id>/` (`ModFiles`: pre-run settings `settings.json`, in-game options `options.json`, replays, saves, maps) and log folder `userdata/logs/<id>/`.
- The **mod identity** (`ModIdentity`, the engine's `SessionIdentity` of a mod run) is the engine API version, the mod id and version, the digest of the jar's content and the digest of the identity data the mod adds. Machines play together, and replays play back, only with equal identities.
- The engine's mod host (`ModHost`) creates the entry class (public no-argument constructor), calls `Mod.load(ModContext, ModRegistration)`, runs what was registered, and calls `Mod.close()`. The runtime boots a mod jar through it; tests and tools boot a mod instance through it in their own process.
- A mod can build on other mods (`requires`, chapter 3): their jars stay separate and the mod uses their classes.

You need JDK 25 and this repository (its Gradle wrapper and development install).

## 2. Your first mod

The [mod template](https://github.com/fogofwarlabs/sc4j-mod-template) holds the files of this chapter, ready to build: use it on GitHub with "Use this template".

To build a mod from another mod's sources, see the [SC:R Crossover clone guide](https://github.com/fogofwarlabs/sc4j-scr-crossover/blob/main/docs/scr-crossover.md).

### 2.1 An SC4J install

Mods go into `mods/` of an install. `.\gradlew.bat devInstall` makes the development install `build/dev-install/`; any install holds `launcher/`, `runtime/`, `mods/` and, once used, `userdata/`.

### 2.2 The mod's files

A mod is its own Gradle project, here `my-mod` next to the repository folder:

| File | Content |
|---|---|
| `settings.gradle` | repositories and project name (section 7.1) |
| `build.gradle` | mod plugin (section 7.1) |
| `gradle.properties` | `version=0.1.0` (mod version) and `sc4j.install=<install>` (Windows path with forward slashes) |
| `src/main/resources/sc4j-mod.json` | manifest (chapter 3) |
| `src/main/java/com/example/mymod/` | `MyMod` (entry) and `FirstScene` (screen) |

A mod id is lower-case letters and digits in groups joined by single hyphens (`my-mod`), unique. The manifest:

```json
{
  "format": 1,
  "id": "my-mod",
  "name": {"en": "My Mod"},
  "entry": "com.example.mymod.MyMod"
}
```

The mod plugin adds `version` and `engine` (chapter 3).

The entry registers a headless task that logs one line and the client whose first screen the window run opens:

```java
package com.example.mymod;

import org.fogofwarlabs.sc4j.base.log.Logger;
import org.fogofwarlabs.sc4j.engine.mod.HeadlessTask;
import org.fogofwarlabs.sc4j.engine.mod.LaunchRequest;
import org.fogofwarlabs.sc4j.engine.mod.Mod;
import org.fogofwarlabs.sc4j.engine.mod.ModContext;
import org.fogofwarlabs.sc4j.engine.mod.ModRegistration;
import org.fogofwarlabs.sc4j.engine.mod.ModRun;

public final class MyMod implements Mod {
    @Override
    public void load(ModContext context, ModRegistration registration) {
        Logger log = context.getLogger();

        registration.registerHeadlessTask(new HeadlessTask() {
            @Override
            public String getName() {
                return "hello";
            }

            @Override
            public void run(ModRun run, LaunchRequest request) {
                log.info("MOD: headless run of {0}", run.getIdentity());
            }
        });
        registration.registerClient(FirstScene::new);
    }

    @Override
    public void close() {
    }
}
```

The screen fills the window with one colour (`0xAARRGGBB`) and ends the run on Escape:

```java
package com.example.mymod;

import org.fogofwarlabs.sc4j.engine.app.ClientScene;
import org.fogofwarlabs.sc4j.engine.app.SceneClient;
import org.fogofwarlabs.sc4j.engine.client.input.InputEvent;
import org.fogofwarlabs.sc4j.engine.client.input.Key;
import org.fogofwarlabs.sc4j.engine.client.render.Canvas;

final class FirstScene implements ClientScene {
    private static final int BACKGROUND = 0xFF204060;

    private final SceneClient client;

    FirstScene(SceneClient client) {
        this.client = client;
    }

    @Override
    public void open(SceneClient context) {
    }

    @Override
    public void update(long time) {
    }

    @Override
    public void draw(Canvas surface) {
        surface.fillRectangle(0, 0, surface.getWidth(), surface.getHeight(), BACKGROUND);
    }

    @Override
    public boolean handleInput(InputEvent event) {
        if (event.getType() == InputEvent.Type.KEY_PRESSED && event.getKey() == Key.ESCAPE) {
            this.client.requestQuit();

            return true;
        }

        return false;
    }

    @Override
    public void close() {
    }
}
```

### 2.3 Build and install

```powershell
.\gradlew.bat -p ..\my-mod installMod
```

builds `..\my-mod\build\libs\my-mod.jar` and copies it into `<install>/mods/`; `jar` only builds it.

### 2.4 Run headless

```text
<install>\runtime\bin\sc4j-runtime.bat --mod <install>\mods\my-mod.jar --task hello
```

ends with exit code 0; the last log lines are:

```text
... INFO  [main] ModHost - IDENTITY: my-mod 0.1.0 (engine 0.1, content ..., data ...)
... INFO  [main] MyMod - MOD: headless run of my-mod 0.1.0 (engine 0.1, content ..., data ...)
... INFO  [main] RuntimeSession - RUNTIME END: exit code 0 (SUCCESS)
```

The start scripts use the install's Java runtime `<install>/java` when it exists, otherwise the JDK of `JAVA_HOME` (or `java` on the `PATH`), JDK 25. Mod arguments follow `--` (`ModContext.getArguments()`).

### 2.5 Run from the launcher

`<install>\launcher\bin\sc4j-launcher.bat --list` prints the mods and their status:

```text
Mods in <install>\mods
READY   my-mod               my-mod.jar
```

`<install>\launcher\bin\sc4j-launcher.bat` opens the launcher; starting "My Mod" shows `FirstScene`.

Players install a released mod from the launcher: the latest GitHub release of the mod's repository carries `<id>.jar` and `<id>.jar.sha256`. The catalog [`fogofwarlabs/sc4j-mods`](https://github.com/fogofwarlabs/sc4j-mods) lists mods in its `mods.json` (`"format": 1`): each entry has `name`, `repository` (`owner/name`) and an optional `description`, with `name` and `description` in the manifest's localized form (`{"en": "My Mod", "ko": "내 모드"}`, chapter 3). The launcher shows them in the player's language.

### 2.6 Make it a game

1. **Content** (chapter 5): a standard data pack in `src/main/resources/<id>/pack/` (`pack.json`, `content.json`). `load` opens it with `PackAssets.openResources(MyMod.class.getClassLoader(), "my-mod/pack")`, reads its content with `PackContentReader.read(pack, registration.getContent())`, calls `PackContent.register(registration.getContent())` and registers the pack as resource provider.
2. **Rules** (chapter 6): one call of the engine's standard ruleset defines a complete game in `registration.getGameDefinition()`: `new StandardRuleset(new StandardRulesetSettings.Builder(StandardOrders.find(content, "my-mod")).setRequirements(pack.getRequirements()).setStartResources(ResourceCost.of(gold, 50)).build()).define(builder)`; the mod's games use `ruleset.getCommands().getRegistry()` as their commands.
3. **Map** (chapter 8): a map in `src/main/resources/<id>/seed/maps/`, copied into the storage at the first run, with `"victory": "annihilation"` (no units loses) or `"elimination"` (no buildings loses).
4. **Units** in `content.json`: a building has `"tags": ["structure"]`, a `footprint` in cells (`{"width": 2, "height": 2}`) and a `collision` box in world units (`{"left": 31, "up": 31, "right": 31, "down": 31}`); a faction's `townHall` is placed at each of its players' start locations, its `startUnits` beside it. Fighters get `weapons` (weapon ids, each a mount), `targetAcquisitionRange`, `buildTime` (ticks) and `"idleOrder": "guard"`; a weapon's `targets` filter names the movement layers it hits (`{"layers": ["ground"]}`). A `cost` needs `resourceKinds` and a start amount (`StandardRulesetSettings.Builder.setStartResources`, set before the map's units are placed); a `capacityUsed` (`{"supply": 2}`) needs a `capacityKinds` section and a unit with `capacityProvided`. `requirements` such as `"spearman": [{"actor": "keep"}]` let a building train a unit. A `sightRange` is in world units.
5. **Orders**: the standard order types (`idle`, `guard`, `move`, `stop`, `attack`, `attack-move`, `patrol`, `hold-position`, `gather`, `return-resources`, `build`) are declared in the `orders` section of `content.json` with their `targetKind` (`none`, `point`, `unit`, `point-or-unit`), or created and registered with `StandardOrders.create("my-mod").register(content)`; the ruleset gives them their engine behaviors.
6. **Training**: the standard commands (`StandardCommands`) hold training, construction, cancel, rally point, research, upgrade, research cancel and surrender at fixed ids; send `commands.getTrainCommand().create(game, building, type)` through a `CommandSink`. The ruleset's production, construction, research and rally point systems run them.
7. **Winning**: the ruleset's trigger system runs the triggers of the game's map (`StandardMapData`) after the settings' own (`addTriggers`); it decides in the game's outcome, and `game.getOutcome().isGameOver()` and `game.getOutcome().getOutcome(player)` (`VICTORY`, `DEFEAT`) end the loops.
8. **Screens and headless tasks** (chapters 9, 10); `registerGames` gives every mod the engine's default tasks.
9. **Check** (chapter 12): two `simulate` runs and `play-replay` of the replay give the same state hash after every tick.

## 3. Manifest and identity

`sc4j-mod.json` at the jar root ([demo](../mods/demo/src/main/resources/sc4j-mod.json)), read without loading a class (`ModManifestReader`); a problem makes the mod `ERROR` in the launcher.

| Field | Required | Value |
|---|---|---|
| `format` | yes | `1` |
| `id` | yes | mod id |
| `name` | yes | per language: `{"en": "My Mod", "ko": "...", "zh": "..."}`; the launcher shows `en`, `ko` or `zh` (Simplified Chinese), English when the display language is missing |
| `version` | written by the mod plugin | mod version: the Gradle project's `version`; part of the identity |
| `engine` | written by the mod plugin | engine API version `MAJOR.MINOR` of the plugin's SC4J version; runs when the majors are equal and, at major 0, the minors are equal, or from 1.0 on the mod's minor is not higher ([API policy 3.1](api-policy.md#31-the-sc4j-version-and-the-engine-api-version)) |
| `entry` | yes | fully qualified entry class |
| `requires` | no | mods this mod builds on: `[{"id": "base-game", "version": "0.3.0"}]`; each must be installed once in a version with the same major, at major 0 also the same minor, and not lower; the runtime loads each required jar in its own class loader below the mod's, so the mod uses its classes without bundling them (the required mod's entry is not created) and the required jars are part of the run's identity |
| `description`, `authors`, `website`, `license` | no | launcher mod details; `license` holds the notation your asset licences ask for |
| `notices` | no | short legal notices per language like `name`: `[{"en": "Example Game is a trademark of Example Company.", "ko": "..."}]`; the About box lists them under the mod name, in the display language or English |
| `images` | no | `icon`, `banner`, `screenshots`: PNG paths in the jar |
| `settings` | no | pre-run settings (below) |
| `engineDefaults` | no | the mod's defaults of engine settings: `{"gameFrameLimit": 300, "menuFrameLimit": 100, "musicVolume": 70}`; each key an engine setting, each value one that passes the setting's checks; the launcher's form and the run use them while the player saved no value (`ModManifest.getEngineSettings()`) |
| `tools` | no | command line tools: `[{"id": "check", "description": {"en": "Checks the data."}}]`; `id` like the mod id and unique in the mod, `description` per language like `name`; the mod registers each tool's code under its id (`ModRegistration.registerTool`, section 15) |
| `folders` | no | storage folders the mod page offers to open, in listed order: `[{"id": "maps", "path": "maps", "label": {"en": "Open maps folder", "ko": "..."}}]`; `id` like a setting key and unique in the mod, `path` relative to `userdata/mods/<id>/` with `/` (no absolute path, drive, `..` or empty path), `label` per language like `name`; a missing folder is created when it is opened |

The mod plugin writes `version` and `engine` into the manifest of the jar. A source manifest with either field, or without a `format` that the plugin's engine reads, fails the build.

**Pre-run settings**: entries with `key`, `type` (`directory`, `file`, `choice`, `integer`, `string`, `boolean`), `label`, `description`, `required`, `default`, `message` and type fields (`SettingsSchema` of `SettingDefinition<T>`). The engine's settings follow them in every mod (`EngineSettings`: `uiScale`, `vsync`, `windowMode`, `windowWidth`, `windowHeight`, `gameFrameLimit`, `menuFrameLimit`, `doublePressInterval`, `soundVolume`, `musicVolume`; `ModManifest.getRunSettings()`); a manifest may not use their keys. The launcher shows and validates both and saves `userdata/mods/<id>/settings.json`, without the values equal to their defaults (a shared setting keeps its value), so a setting follows its default, also a mod's `engineDefaults`; the run reads them by typed key: `ModContext.getSettings().get(SettingKey.of("dataDirectory", Path.class))`, `get(EngineSettings.UI_SCALE)`. A locale `choice` with `"systemDefault": true` defaults to the operating system's locale option (`koKR` for Korean in Korea), else `default`. Missing required settings make the mod `WARNING`.

**In-game options**: settings of the same model that the mod's options screen changes, registered in code with `registerOptions(SettingsSchema)` (every option with a default) and kept in `userdata/mods/<id>/options.json` (`ModRun.getOptions()`). A screen may also change the engine settings (`SettingValues.set`); the client applies them at once, and the engine saves what changed (settings file, options file) after each client frame and when the run ends (`ModRun.saveChangedSettings()`, `hasUnsavedSettings()`), so a mod only sets values; `ModRun.saveSettings()` writes both files at once. A value equal to its default is not saved. Options declared in code may also take the types a manifest cannot declare, so a game keeps its whole client settings file in the options: `EnumSetting` (a constant of an enumeration, saved in lower case), `DecimalSetting` (a number with optional bounds), `KeyBindingSetting` (`KeyBindings` of the game's actions, each a `KeyStroke` such as `control+S`, whose key name is the engine `Key` constant and whose modifier mask has the bits of `KeyModifier`, or the key of a character such as `'a'` or `shift+'?'` (`KeyStroke.ofCharacter`), for games whose bindings name typed characters; a setting created with `sharingStrokes` binds one key to several actions, for example the command cards of different units), `ListSetting` (a list of an element setting's values, key `SettingKey.ofList(name, elementType)`) and `PairSetting` (two integers as one text with the setting's separator, such as a size `640x480` or a position `12,34`, with optional bounds of either integer; the value is an `IntegerPair`).

**Directory settings** have a folder picker and three optional fields:

- `check.contains`: relative paths the folder must hold all of; `check.containsAny`: relative paths it must hold at least one of (for example the program of each platform's build). Else `message` is shown.
- `detect`: uninstall entry names (`uninstallEntries`) and folder names below the program folders (`programFolders`); while the setting is empty, the launcher and the runtime look there read-only and save the first folder that passes `check`. The program folders are those of Windows; on macOS `/Applications` and `~/Applications`; on Linux and macOS also `drive_c/Program Files (x86)` and `drive_c/Program Files` of the Wine prefixes at their default places (`WINEPREFIX`, `~/.wine`, Steam Proton `steamapps/compatdata/<app>/pfx`, Lutris `~/Games/<game>`, Bottles, CrossOver). Uninstall entries are read on Windows only.
- `shared`: a name under which mods share one value, saved in `userdata/shared-settings.json`.

The mod reads it with `ModContext.getSettings().get(SettingKey.of(key, Path.class))`.

**Identity data**: a mod that reads external data adds its version or digest with `ModRegistration.addIdentityData`.

## 4. The entry: load, close

[`DemoMod`](../mods/demo/src/main/java/org/fogofwarlabs/sc4j/demo/DemoMod.java).

- `load(ModContext, ModRegistration)`: open and check what the mod needs, then register; `ModException` refuses the run (release what was opened before throwing). `ModContext` gives the manifest, settings (`SettingValues`), the mod's files (`ModFiles`: storage, options file, maps, replays, saves, cache), the player's locale (`getLocale()`: the launcher's language, else the system's), mod arguments, logger and translator (`getIssuer()`: translates texts shown to the player with the translation model the user installed in the launcher; without one every request answers `UNAVAILABLE`. A request may carry a `TranslationContext`: the kind of text, a description and a glossary per target language, which models such as Index-Translate-2B use and NLLB ignores; build it once and reuse it). Read resources through the mod's class loader.
- The registration closes when `load` returns. Keep what the run needs in the objects you register; the run reaches the context through `ModRun.getContext()`.
- `close()`: release in reverse order; called only when `load` returned.

| Registration | What | Demo |
|---|---|---|
| `getGameDefinition()` | game definition (chapter 6) | `DemoRules.define` |
| `getContent()` | content registry (chapter 5) | `DemoContent.register` |
| `registerResourceProvider` | client resources | the pack |
| `registerReplayFormat`, `registerSaveFormat` | chapter 13 | engine formats |
| `registerGames` | the mod's games for the engine's default tasks (chapter 9) | `DemoModGames` |
| `registerPlaybackGames` | only the games of the mod's replays, for `play-replay` (chapter 9) | - |
| `registerHeadlessTask` | an own `--task` (chapter 9) | `DemoNetworkTask` |
| `registerClient` | the client's first screen (chapter 10) | `MainMenuScene` |
| `registerOptions` | in-game options (chapter 3) | `DemoOptions.SCHEMA` |
| `registerTool` | code of a manifest tool (chapter 15) | the `maps` tool |
| `addIdentityData` | identity data | - |

## 5. Content: the standard data pack

JSON definitions, PNG pictures and WAV sounds under one jar folder. A pack has four parts: `PackSource` reads its files (folder, zip archive or class loader resources), `PackAssets` is the resource provider over them (`PackAssets.openResources(loader, root)`), `PackContentReader` reads its content file through the content schema and `PackAnimationReader` (inside the content reader) its animations. The resource formats (`pack.json`, sprite sheets, tilesets, fonts, pictures, files) are the Javadoc of package `org.fogofwarlabs.sc4j.engine.resource.pack` ([package-info](../sc4j-engine-asset/src/main/java/org/fogofwarlabs/sc4j/engine/resource/pack/package-info.java)), the content and animation format that of package `org.fogofwarlabs.sc4j.engine.pack` ([package-info](../sc4j-engine-sim/src/main/java/org/fogofwarlabs/sc4j/engine/pack/package-info.java)).

**Resources**: the client reads every picture, sound, font and file through the registered `ResourceProvider`: `provider.load(ResourceTypes.SPRITE_SHEET, ResourceKey.of("footman"))`. A `ResourceType<T>` is an open key with the model class of its resources; the engine types (`ResourceTypes`: sprite sheet, texture sheet, palette, tile graphics, tileset legend, picture, sound, string table, font, raw file) load the models of `sc4j-engine-asset`. In `pack.json` each type reads one section (`spriteSheets`, `tilesets`, `pictures`, `sounds`, `fonts`, `files`, ...) from resource ids to pack paths. A mod with a format of its own declares a type and a `ResourceLoader` and adds them to the pack, `pack.addType(PORTRAIT_ANIMATION, "portraitAnimations", PortraitLoader::read)`, then loads it like an engine type; a mod with its own storage implements `ResourceProvider` over its own files (`ResourceFiles`) with the same loaders. Files the engine does not read, such as dialog definitions, are raw files (`ResourceTypes.FILE`) that the client reads itself.

`content.json` has one section per content kind (`units`, `weapons`, `motionProfiles`, `upgrades`, `techs`, `orders`, `sounds`, `visuals`, `factions`, `resourceKinds`, ... and the mod's own kinds), the animation sections `animationKinds` and `animationSets`, and `requirements`. A section maps each type name to its property values, by property name (`"hitPoints": 40`), or is an array of names for types with default values. `PackContentReader.read(pack, schema)` reads it through the content schema, usually the mod's `ContentRegistry`, into a `PackContent`; `PackContent.register` adds its types and its animation library.

**Animations**: an animation set is declared in `animationSets` and takes its animations from a sprite sheet of the pack (`"guard": {"spriteSheet": "footman"}`, by default the sheet of its own name). An animation named `idle`, `walk`, `attack`, `construct` or `death` is the animation of the engine kind of that name; `animationKinds` lists the kinds a pack adds (`["collapse"]`). A visual type (`visuals`) names its sprite sheet (`spriteSheet`, by default its own name), the facing rows of the sheet (`facings`, default `1`) and its set (`"animationSet": "footman"`); a unit type names its visual (`"visual": "footman"`), and so does the motion profile of a projectile. An animation plays sound types by content id (`{"sound": "sword_hit"}`), so they are declared in `sounds` like any other type. One instruction is one object with one keyword: `frame` (a column of the sheet; the client picks the facing row from the heading), `wait`, `waitRandom`, `jump`, `randomJump` with `chance`, `call`, `return`, `end`, `sound`, `attack` (the index of a weapon mount of the unit) and `move` (world units). A mod adds instruction keywords with `PackContentReader.read(pack, schema, instructionTypes)`.

**Kinds and properties**: a content kind is an open key, `ContentKind<T>` (the engine kinds are `UnitType.KIND`, `WeaponType.KIND`, ...). Each field of a kind is a `TypeProperty` declared once with its JSON name, default and column: `IntProperty`, `BooleanProperty`, `ReferenceProperty` (a type of another kind), `CostProperty` (an amount per resource kind), `AmountsProperty` (an amount per type of another kind), `TypeSetProperty` (a set of types of another kind, such as tags), `FootprintProperty`, `CollisionShapeProperty`, `ReferenceListProperty` and `ConstantProperty` (constant values without a column). The registry gives a property its position in its kind as its index, through which a table finds its column without a search; a property belongs to one kind and has the same position in every content. The engine registers its properties (`UnitProperties`, `WeaponProperties`, `MotionProperties`, ..., `PlayerProperties` for per-player values). A mod uses the same API: `registry.addKind(Portrait.KIND)`, `registry.addProperty(UnitType.KIND, PORTRAIT)`, `registry.addPlayerProperty(UnitType.KIND, RANK)`; its pack sections and fields are then read like the engine's. A type's initial values are a `TypeDefinition` (`new TypeDefinition.Builder<>(UnitType.KIND).set(UnitProperties.HIT_POINTS, 40).build()`, `registry.register(type, definition)`).

**Tables**: each game has a `TypeTable` and a `PlayerTable` per kind (`game.getContent().getTable(UnitType.KIND)`, `getPlayerTable(UnitType.KIND)`). Code that reads a few values names the property and the type (`units.get(UnitProperties.HIT_POINTS, type)`, `players.get(PlayerProperties.UNIT_COUNT, player, type)`); a system that reads many resolves the column once when attached (`IntColumn hitPoints = units.getColumn(UnitProperties.HIT_POINTS)`) and reads it by index.

**General fields**: the engine content describes any RTS without engine changes.
- `unitTags` (`UnitTag`): any number of tags per unit type (`tags`); the engine registers `worker`, `structure`, `resource-depot`, `resource-container` and `detector`, which its systems read. A structure on a layer with collision is an obstacle: units path around it, nobody pushes it, nothing is placed over it.
- `movementLayers` (`MovementLayer`): each unit type moves on one layer (`movementLayer`, `ground` by default); a layer says whether its units path around terrain and structures (`pathing`) and collide (`collision`). The engine registers `ground` and `air` (no pathing, no collision); a mod adds its own, such as a naval layer.
- `weapons` of a unit type: a list of mounts, a weapon id or `{"weapon": "bow", "targets": {...}}`; each mount has its own cooldown, and a unit attacks with the first mount whose filters select the target. A weapon's `targets` filter (`TargetFilter`) names `layers`, required `tags` and `excludedTags`; `splash` is a list of rings (`[{"radius": 6, "percent": 100}, ...]`). A filter may also name `anyTags` (at least one of them), `relations` (`own`, `ally`, `neutral`, `enemy` of the attacker's owner; enemies only when none is listed) and `positions` (the weapon may target a ground position). `weapons`, `targets`, `splash` and the upgrade `cost` and `time` are per-game values (`ValueProperty` with a `ValueCodec`): a game changes them in its own tables (`table.set(UnitProperties.WEAPONS, type, mounts)`), they are hashed and snapshotted, and the systems see the change; a mod declares its own value properties the same way.
- `capacityKinds` (`CapacityKind`: supply, power, population ...), optionally counted per faction (`perFaction`); unit types provide and use amounts of them (`capacityProvided`, `capacityUsed`).
- harvest rates on the resource kind (`gatherAmount`, `gatherTime`), a worker type may carry other amounts (`gatherAmounts`), a resource depot may accept only some kinds (`acceptedResources`).
- upgrades cost a `LevelCurve` per level: `"cost": {"gold": {"first": 100, "increment": 50}}`, `"time": {"first": 1000, "increment": 300}`; a curve is a number, a linear `first`/`increment` object or an array with one value per level. What a level changes is a stat modifier (chapter 6), not a field of the upgrade.
- `idleOrder`: one order per unit type for every owner; a controller that idles its units otherwise issues its own orders.

A bare id that the pack's namespace does not have names the engine's (`"structure"`, `"ground"`). Value objects without a column (weapon mounts, filters, splash, level curves) are constant properties (`ConstantProperty`): every game of the content has the same value. The engine has no energy or mana pool; an ability system declares its own pools.

**Content ids**: every content element (unit type, weapon, faction, resource kind, order, stat, sound, visual, animation kind, program and set) has a `ContentId`, `namespace:name`, usually `my-mod:name` (lower-case letters, digits, `_`, `-`, `.`, and `/` in the name). Data files, maps, saves and diagnostics name elements by it; `pack.json` declares the pack's `namespace`, and the files of the pack write bare names inside it. Declare identities with `new UnitType(ContentId.of("my-mod", "tiller"))`; the engine's own (the engine stats) use the namespace `sc4j`.

**Indices**: an identity has no index of its own. The registry it is registered in (`ContentRegistry`, frozen into the `ContentDefinition`) gives it the index of its registration position, so the same identity may sit at different indices in two definitions. Per-game tables and systems resolve the index once (`TypeTable.indexOf`, `ContentDefinition.getTypes(UnitType.KIND).indexOf`) and then use arrays; commands carry these indices, state snapshots write them. Animation kinds, programs and sets are content of the `AnimationLibrary` of the content (`ContentRegistry.setAnimations`, which `PackContent.register` calls with the library of the content file; the engine animation kinds come first in every library); a visual type names its set by content id.

Demo: [pack](../mods/demo/src/main/resources/demo/pack/), [`DemoContent`](../mods/demo/src/main/java/org/fogofwarlabs/sc4j/demo/content/DemoContent.java).

## 6. Rules: the game definition, systems, orders and commands

**Standard ruleset**: `StandardRuleset.define(builder)` registers the engine's standard systems in their canonical order (spatial index, path finding, movement, collision, visibility, economy, requirements, combat, projectiles, rally points, production, research, construction, harvest, orders, triggers, computer players, animations), the harvest blocking hook, the tick phases (computer players, orders, construction, production, research, movement, collision, projectiles, visibility, triggers, animations), the pool capacities, the engine behaviors of the `StandardOrders` and an initializer of the start resources. `StandardRulesetSettings` gives what several parts share (pools, motion model, requirements, build reach, arrival and group arrival, resource search range, computer settings and decision interval, trigger interval and timers, extra triggers, how a map's triggers are found, start resources) and the mod's own behaviors (`addBehaviors`) and commands (`StandardCommands.Builder.addCommand`, ids from `StandardCommands.FIRST_MOD_ID`). The mod replaces any part after the call by key: `useSystem(CombatSystem.KEY, ...)` keeps the position, and phases and hooks name keys. Demo: [`DemoRules`](../mods/demo/src/main/java/org/fogofwarlabs/sc4j/demo/rules/DemoRules.java).

**Game definition**: `ModRegistration.getGameDefinition()` is a `GameDefinition.Builder`: the nominal tick duration (`setTickRate(TickRate.ofMilliseconds(...))`, default `TickRate.DEFAULT`; clients pace ticks and show game time by it), the entity kinds and their pool capacities (`setPoolCapacity(Unit.KIND, 400)`, `setPoolCapacity(StandardOrderSystem.QUEUED_ORDERS, 800)`; see **Entities** below), one system per slot with `useSystem(KEY, factory)` (the engine's are the `Standard*` classes: spatial index, path finding, movement, collision, visibility, economy, harvest, requirements, combat, projectiles, production, research, construction, rally points, orders, triggers, computer players, animations; any can be replaced by a class of the same interface), hooks (`addHook`) and tick phases in order (`addTickPhase`), the maps the games are played on (`setMaps(MapSource)`, for example a `MapCatalog`), how a map is put into a new game (`setMapPopulator`, default `StandardMapPopulator`) and the unit bounds every system shares (`setUnitBounds(game -> ...)`, created once the game's systems exist, default `TableUnitBounds` over the unit table, read with `game.getUnitBounds()`). A factory runs per game; it sees the game's map (`SystemContext.findMap()`), and a system reads it in `attach` (`game.getMap()`, `game.findMap()`). A `MapSource` gets the whole setup (`require(GameSetup)`), so a game can build its map from the setup's options; a game whose map needs its own systems sets no maps and attaches the map while the game is created (`game.attachMap(map)` in a system's `attach`, or in an initializer whose own world initialization builds the terrain and map objects the map needs): the game then has its terrain with the definition's layers, its terrain listeners and its map populator (after the last initializer), and the systems attached and the initializers run before see no map. A system reaches another by its key (`game.getSystem(MovementSystem.KEY)`); the lookup is one array read. A system the mod leaves out gets its default when the definition is built, after the mod's systems: requirements (the declarative system without declared requirements), `UnlimitedEconomy`, `ScanningSpatialIndex`, `OmniscientVisibility`, `StraightLinePathfinding`, `NoCollision`, `NoOrders`, `InstantHitProjectiles`, `NoProduction`, `NoResearch`, `NoConstruction`, `NoRallyPoints`. So every system takes the ones it uses with `getSystem` in its `attach` and never checks whether they exist; movement, combat, harvest, triggers, computer players and animations have no default: a system that needs one of them fails its `attach` without it, and one that only uses it when it is there asks `findSystem`.

The defaults are neutral; the mod sets its values: `new MotionModel.Builder(directionCount)` for movement and projectiles (directions per turn, instant stop speed, braking before a turn), `new StandardProductionSystem.Builder(capacity)` (without a share: full refunds), `new StandardConstructionSystem.Builder()` (without shares: full refunds, buildings start at full hit points), `new StandardComputerPlayerSystem(factory, interval)` (the ticks between two decisions; without one, every tick), `StandardCombatSystem.Builder` (without minimum damage a hit may deal nothing; it declares one ready tick column with a value per weapon mount, for the largest mount count of the unit types). A system's own numbers (minimum damage, flight time, queue capacity, refunds, construction start, harvest reach, free-position distance) are set by registering the system again after `StandardRuleset.define`: `builder.useSystem(CombatSystem.KEY, context -> new StandardCombatSystem.Builder().setMinimumDamage(FixedPointUtils.ONE / 2).build())`.

**Entities**: every game has one pool per registered `EntityKind` (an open key: `Unit.KIND`, `Projectile.KIND` are pre-registered; a mod adds its own with `addEntityKind`, for example the images of an overlay hierarchy). Each kind has a pool capacity (`setPoolCapacity(kind, n)`, its slot count, not a capacity kind of the content such as supply; a setup may replace it with `GameSetup.Builder.setPoolCapacities`), a slot policy (`setSlotPolicy`) and a factory: a mod whose units need fields of their own sets `setEntityFactory(Unit.KIND, MyUnit::new)` and the engine systems see its units as units. Every system reads a pool (`game.getPool(kind)`); only the owner of a kind allocates and frees, through the allocator it claims once (`game.claimAllocator(kind)`; the unit lifecycle owns the units, the projectile system the projectiles). A unit in the game is put elsewhere with `MovementSystem.place(unit, x, y)`, which moves its spatial index entry and exact position with it. A `Unit` holds its identity (slot and generation), owner, type (with its index in the content, `getTypeIndex()`), position and lifecycle state (`getLifecycleState()`: `SPAWNED`, `UNDER_CONSTRUCTION`, `COMPLETE`, `REMOVED`); they change only through the unit lifecycle (below). Everything a system keeps per entity is a column the system declares (`GameSystem.declareColumns(ColumnRegistrar)`): the motion state of the movement system (`MovementSystem.getMotionState()`: speeds, headings as `Direction`s, `MovementFlags`, destination), the orders of the order system (`OrderSystem.getOrderType(unit)`, `getOrderTargetUnit(unit)`), the hit points of the combat system (`CombatSystem.getHitPoints(unit)`), the paths, the spatial index nodes, production and harvest. A reference to another entity is an `EntityRefColumn` (`EntityRefColumn.key(name, Unit.KIND, reset)`): stored as one 64-bit value (slot index and generation, 32 bits each, `EntityRef.encode`), hashed and snapshotted with the pool, read as `null` once the entity is freed. A mod's own per-entity state is a column it declares the same way in its own system, or one it adds with `GameDefinition.Builder.addColumn(kind, key)`. A game whose memory rules fix the slot order of a kind sets a pool layout (`setPoolLayout(kind, PoolLayout)`): it creates the factory and the slot policy of each game (`createFactory`, `createPolicy`, given the game's `SystemContext`), so its entities may point to a system of their game and its policy may keep the free list it is given and write its raw links; `onPoolCreated` hands it the allocator. The units stay `Unit.KIND` units that the lifecycle, the player actions and the visual state see. The three calls of one game get the same `SystemContext`, so the layout hands the per-game pool state (policy, allocator, lists) to a system of its game it takes from the context; that is how the game's systems reach it. A layout may also make the pool zero-based (`getIndexBase()`: entity indices `0` up to the capacity minus one) and growable (`createGrowth(context)`, per game, for example `PoolGrowth.ofStep(step, maximum)`, `PoolGrowth.ON_REQUEST` or a growth that reads a system of its game): the pool grows when an allocation finds no free slot, by one growth with `EntityAllocator.grow()` for an allocation in two steps, or at once to a capacity the game computes with `grow(capacity)`; the slot policy links the added slots (`SlotPolicy.append`, which may make them the head of the free list), the capacity is hashed and snapshotted, and a restore takes the capacity of the snapshot; a part of the game that sizes arrays of its own by the capacity hears each growth and each restore that changed it (`EntityPool.addCapacityListener`), as the standard spatial index, pathfinding, visibility and combat splash list do, while the client's views compare their sizes with the pool capacity when they read and grow then; the state of a growable kind lives in its columns and entity fields. Link fields that the game's own memory writes reach (the next and previous entity of a native list) live in columns its systems declare: the per-game policy keeps them from `SlotPolicy.onColumnsCreated(columns)` and reads and writes them in its calls, and the pool hashes, snapshots and grows them; a pool outside a game (a system's private pool, a test) declares such columns with the column keys of its `EntityAllocator`. The free list and its links belong to the policy (link contract on `SlotPolicy`): of the free list the pool reads only the first index and the next index of a free slot a caller names (`getFirstFree`, `getNextFree`), and writes it only through the policy's calls, `EntityAllocator.clear()` and `restoreFree`; commit, free, retire and release leave the free-list links of their slot to the policy, so a policy may keep another list of its own (an active list) in the links of the allocated slots, and the hash and snapshot take every link as it is. A temporary stand-in entity (a unit to ask a type question or to preview a placement) is no game state and stays outside the pool: the game creates it with the kind's factory under an index no slot has or gets (`0` in a one-based pool, or above the largest capacity of a growable one) and keeps it; no iteration, reference, hash or snapshot sees it, and it uses no column.

Units that are placed, see, find paths and move need the spatial index, path finding, movement, collision and visibility, with the phases orders, movement, collision, visibility. They read the topology and terrain of the game's map and the game's unit bounds; none of them is given a terrain or a grid:

```java
registration.getGameDefinition()
        .useSystem(MovementSystem.KEY, context -> new StandardMovementSystem(new MotionModel.Builder(64).build()))
        .addTickPhase(MovementSystem.KEY);
```

**Systems, roles and phases**: everything one engine part asks of another is on the system interface, so a mod's own system serves the engine behaviors, commands, computer players and client. Combat has a targeting role (`Targeting`: `canAttack`, `isInRange`, `getTargetMount`, `findTarget`) and a weapon role (`WeaponFire`: mounts, `getRemainingCooldown`, `fireWeapon(unit, target)` and `fireWeapon(unit, mountIndex, target)` for an animation that names its mount); projectiles tell their weapon (`ProjectileSystem.getWeapon`) and end through the `ProjectileSystem.PROJECTILE_ENDED` hooks (hit or vanished); harvest has the gather and deliver steps of the worker behaviors (`isInReach`, `gather`, `deliver`, `findDropOff`, `get/setGatherTarget`); construction has the steps of `BuildBehavior` (`isNearSite`, `placeBuilding`, `setConstructedBuilding`, `clearConstruction`) and its `PlacementRules` (footprint, `checkSite` with a `PlacementVerdict`, placement blockers, the site step of searches). The interfaces carry the read-only queries the client and computer players read (queue length and capacity, remaining and total time of a queue entry, a research and a construction, waiting for capacity, costs, cooldowns, kill counts, maximum hit points) and the checks they share with the systems: `checkTraining`, `checkWaiting`, `checkResearch`, `checkUpgrade`, `checkConstruction` and `checkRallyPoint` return an `ActionVerdict` (allowed, or why not: owner, completion, requirement, resource, capacity, full queue, busy, target, site), and the actions apply the same check. The standard systems share their requirement, cost and capacity rules in `ProductionRules`.

**Player actions**: `game.getPlayerActions()` (`PlayerActions`) is what a player does: `issueOrder`, `train`, `research`, `upgrade`, `build`, `cancel`, `cancelResearch`, `setRallyPoint`, `surrender`, each returning the `ActionVerdict` of what it did, and the `check*` methods without action. It checks that the player owns the acting unit and lets the system check the rest, so the engine commands and the computer players are validated once, by the same rules.

**Phases**: a system interface that runs per tick is a `TickPhase` (orders, production, research, construction, movement, collision, projectiles, visibility, triggers, computer players), only by its standard implementation: the interfaces do not force a phase, `addTickPhase(KEY)` lists a system whose instance is a `TickPhase` (checked when a game is created), and a game that runs these steps inside its own sequence implements the interface alone; a system with several points of the tick offers each as a phase on its interface, which a selector picks (`addTickPhase(KEY, selector)`). A `PhaseSchedule` names the tick kinds (running, paused, setup) and a period: `PhaseSchedule.RUNNING.withPeriod(8, 0)` runs in the ticks whose game time is a multiple of 8, which is how the computer players' decision interval and the trigger interval work. `MovementSystem.getMotionState()` is `null` for a system with its own motion model; the standard behaviors use `requireMotionState()`.

**Hooks**: a hook point declared on a system interface is called by every implementation; a point only one implementation calls (`StandardCombatSystem.DAMAGE_SCALE`, `MISS`, `StandardTriggerSystem.MESSAGE`) is declared on it. A system that implements a hook interface is registered by its key: `addHook(CollisionSystem.BLOCKING, HarvestSystem.KEY)`.

Demo: [`DemoRules`](../mods/demo/src/main/java/org/fogofwarlabs/sc4j/demo/rules/DemoRules.java).

**Unit lifecycle**: `game.getUnitLifecycle()` is the only way a unit enters or leaves the game: `spawn(owner, type, x, y)` (or with a `UnitPlacement`, such as the collision system, for the free position nearest to the point), `complete(unit)`, `beginConstruction(unit)`, `restartConstruction(unit)` (a complete unit under construction again, such as a unit that morphs into a building: it leaves the completed counts and provided capacity until it is completed again; the standard construction system builds it for its type's build time), `remove(unit, RemovalCause)` (`DEATH`, `CANCELLED`, `DEPLETED`, `REMOVED`, or a cause of the mod's own), `transfer(unit, newOwner)` (`null` for an owner the game has no player for, such as a neutral or raw owner slot: the unit then counts towards no player) and `setType(unit, type)`. A unit that dies stays `DYING` for its type's `dyingTime` (or the dying time of `remove(unit, cause, ticks)`) to play its death: every listener heard its removal, its slot is retired (`EntityAllocator.retire`), so no gameplay iteration and no reference sees it, while the animation system plays `AnimationKind.DEATH` and the client draws it (`GameView.getDyingUnits()`); the slot is freed at the end of the tick its release time is reached, or by `release(unit)`. A unit removed with `removeUntilReleased(unit, cause)` has no release time and stays dying until the game calls `release(unit)`, for example when the death animation it runs ends. A game whose own sequence allocates units in two steps (with the allocator its pool layout gets) announces each one with `announceSpawn(unit, owner, type)` (`null` owner for an owner the game has no player for) and then completes it or begins its construction; the listeners and the player actions see it like a spawned unit. Every system that implements `UnitLifecycleListener` (`onSpawned`, `onCompleted`, `onConstructionRestarted`, `onRemoved`, `onOwnerChanged` with a previous owner that may be `null`, `onTypeChanged`) hears each place in registration order and keeps its own per-unit state: the economy counts the capacity a unit uses and provides, the spatial index inserts and removes the unit, the orders give the idle order, production clears its queue; the unit counts of the players (`PlayerProperties.UNIT_COUNT`, `COMPLETED_UNIT_COUNT`) are kept by the lifecycle itself, unless the game keeps them under its own rules (`GameDefinition.Builder.setCountingUnits(false)`) and writes the two columns itself. Triggers, map placement and production spawn through it, so a mod that replaces a default system keeps spawning, removal, counts and victory, and its own system listens the same way.

**Players**: `game.getRelations()` (`PlayerRelations`) says how players treat each other: `isAlly`, `isEnemy`, `sharesVision`, `getAllies`/`getEnemies`/`getVisionRecipients` as `PlayerSet`s; the game sets them from the setup (one team: allies sharing vision; other teams: enemies; neutral slots: neutral) and triggers or the mod's rules change them with `setRelation` and `setSharedVision`. Combat, visibility, triggers and computer players read them; no system keeps a copy. `game.getOutcome()` (`GameOutcome`) holds each player's `PlayerOutcome`, `decide(player, outcome)` and `isGameOver()`; its `GameOutcome.PLAYER_DECIDED` hooks hear each decision.

**Animations**: every entity of an animated kind has the visual component (`VisualState`, columns the animation system declares): the visual type it shows, its frame and its running animation, hashed and snapshotted with the pool. The engine default `StandardAnimationSystem` is built with `new StandardAnimationSystem.Builder().addBinding(new UnitVisualBinding()).addBinding(new ProjectileVisualBinding()).setServices(services).build()` and runs as its own tick phase (`addTickPhase(AnimationSystem.KEY)`, usually last). A `VisualBinding` names a kind and tells the system which visual an entity shows and which animation it plays: units show their type's `visual` and play `death` while dying, `construct` under construction, `attack` while their order target is in range, `walk` while they move and `idle` otherwise; projectiles show the `visual` of their motion profile. The client draws each entity from `UnitView.getVisualType()`/`getVisualFrame()` (`UnitSpriteLayer` over `VisualSprites.load(resources, definition)`); it picks only the facing row. A sprite's anchor goes on the projected world position of its entity; the anchor and the frame offsets are pixels of the picture. The programs run on the system's interpreter (`AnimationInterpreter`), the engine `AnimationRunner` unless `StandardAnimationSystem.Builder.setInterpreter(factory)` gives a game's own. `VisualState` is the contract an interpreter runs on: public reads and writes of every animation value (program, set, kind, position, wait, call depth and entries, running), raw values for a game's own program identity and byte offsets (`getRawProgram`/`setRawProgram`, the set and kind alike), a start that keeps the call stack (`startKeepingCallStack`) and a visual type change that keeps the animation (`setVisualTypeKeepingAnimation`). A binding chooses per kind whether the visual columns reset when a slot is allocated or keep their values until the game initializes the slot (`VisualBinding.getColumnReset()`), and whether a visual type change keeps the animation (`isAnimationKeptOnVisualChange()`).

Instructions act on the animated entity through the context (`context.getAnimated()`, an `Animated`: entity, visual type, frame, `showFrame`; `context.getCallStack()`) and reach the rest of the game through effect services they look up by interface (`context.require(SoundEffects.class)`). The engine services are `SoundEffects`, `MovementEffects`, and `WeaponEffects` (`FireWeapon` takes a weapon mount index of the unit), with the defaults `StandardSoundEffects` (played on the client through the tick effect journal by `simulation.addTickListener(new SoundEffectListener(simulation.getEffects(), player))`), `StandardMovementEffects(motionModel)` and `StandardWeaponEffects` (fires the named mount through the combat system, `fireWeapon(unit, mountIndex, target)`, which checks its cooldown and range). Overlays and other child visuals are entities of a game's own kind, with its own instruction and service. A game adds an effect by declaring its own `AnimationService` interface, registering an implementation in `new AnimationServices.Builder().add(TorchEffects.class, torches)`, and calling it from its own instruction; no engine interface changes. Gameplay operations take no instruction limit: the runner owns the budget of an update (`StandardAnimationSystem.Builder.setInstructionLimit`, `AnimationSystem.getInstructionLimit()`), and a nested update an instruction starts shares it.

**New games**: `GameSetup` (map `MapReference`, `PlayerSlot`s with slot, controller kind, team, colour, faction, seed; the player count, the size of the per-player tables, is the highest slot plus one or a fixed `setPlayerCount` for rules with fixed slots); `Game.create(definition, setup)` resolves the map, creates and attaches the systems, runs the initializers (start resources, available units) and then the map populator: the map's content settings, its preplaced units (resource containers with their resources) and each faction's town hall and start units at the start locations, all through the unit lifecycle. Demo: [`DemoGames`](../mods/demo/src/main/java/org/fogofwarlabs/sc4j/demo/game/DemoGames.java).

**Orders**: an `OrderType` is content with `interruptible`, `queueable` (both default `true`) and a `targetKind` (`OrderTargetKind`: `NONE`, `POINT`, `UNIT`, `POINT_OR_UNIT`, the default); its `OrderBehavior` (`MoveBehavior`, `AttackBehavior`, `GatherBehavior`, `BuildBehavior`, ...) is registered per game: `new StandardOrderSystem((game, behaviors) -> behaviors.register(move, new MoveBehavior(16)))` (arrival distance 16 world units), or by the ruleset. An order is aimed at an `OrderTarget` (`NONE`, `ofPoint`, `ofUnit`, `of(x, y, unit)`; a `MutableOrderTarget` kept for hot paths, and `OrderContext.getScratchTarget()` in behaviors). `OrderSystem.issue(unit, type, target, queued)` runs the system's `OrderValidator` (default `StandardOrderValidator`: target kind, queueable, interruptible, the `ISSUE_ORDER` requirement) and returns the `ActionVerdict`; commands and computer players reach it through `PlayerActions.issueOrder`, which checks the owner first. A behavior or system moves a unit to its next order unchecked with `assignOrder`. A game adds an order type with its behavior through `StandardRulesetSettings.Builder.addBehaviors` and validates its own rules with `new StandardOrderSystem(registration, MyValidator::new)`. Demo: [`DemoOrders`](../mods/demo/src/main/java/org/fogofwarlabs/sc4j/demo/order/DemoOrders.java).

**Triggers**: a `Trigger` holds its players, `TriggerCondition` and `TriggerAction` objects with their own typed fields and whether it repeats. Engine conditions (`engine.trigger.condition`): `ConstantCondition`, `ElapsedTimeCondition`, `UnitCountCondition` (a `TriggerUnitFilter` of player, unit type, tag and `WorldRegion`; with a region it tells whether units are in it), `OpponentsDefeatedCondition`, `TimerCondition`, `ResourceAmountCondition`. Engine actions (`engine.trigger.action`): `OutcomeAction` (victory or defeat in `GameOutcome`), `DisplayTextAction`, `SetTimerAction`, `WaitAction`, `RepeatTriggerAction`, `CreateUnitsAction`, `RemoveUnitsAction`, `GiveUnitsAction` (all through `UnitLifecycle`) and `SetRelationAction` (`PlayerRelations`). A condition reads a `TriggerContext`: game and current player, plus the optional services `findTimers` (`TriggerTimers`) and `findMessages` (`TriggerMessages`), which return `null` by default; a game's own trigger system implements only `getGame` and `getCurrentPlayer`, and the engine timer and message conditions and actions (`requireTimers`, `requireMessages`) fail on a context without them. The standard trigger system has `setTimerCount` standard timers (`StandardTriggerTimers`, in ticks) or the game's own `TriggerTimers` (`setTimers`, for example timers in the game's own memory, hashed and snapshotted with it), and `setInterval`. Timers count in their own time unit, such as game seconds: they convert the ticks of `countDown(ticks)` and give the elapsed time in that unit (`getElapsedTime(game)`, game ticks by default), which `ElapsedTimeCondition` compares; `TimerCondition` and `SetTimerAction` use the same unit. Waits count in the game's wait unit (`setWaitUnit`, a `TriggerWaitUnit` that converts the ticks of the interval, ticks by default): the system counts every wait down once per update by `TriggerContext.getWaitCountdown()`, and `WaitAction` waits in that unit; a wait of `TriggerWait.WITHOUT_EXPIRY` runs until the game ends it. The conditions and actions of a trigger are its `TriggerRecords`, read on every run: a fixed list (`addCondition`, `addAction`) or records the game changes while it runs (`Trigger.Builder.setRecords`). The execution state of a trigger for a player (whether its actions run, action index, wait, repeating, done) is a `RunningTrigger`, an interface; the standard system tests the conditions only while the actions do not run (`isRunningActions()`), so a trigger whose action does not finish resumes at it, also at the first action, without its conditions: the standard system creates `StandardRunningTrigger`s, hashed and snapshotted, or the game's own over that state in its memory (`StandardTriggerSystem.Builder.setRunningTriggerFactory((trigger, triggerIndex, player) -> ...)`), which it reads and writes on every run, so memory writes take effect at once; a game that walks its triggers itself passes its own running triggers to the engine actions. The wait of a running trigger is a `TriggerWait` (`getWait()`): its own in `StandardRunningTrigger`, or in the game's own running triggers one that an owner wider than the trigger shares, such as all triggers of a player; `canStartWait()` tells whether a wait action can start a wait now, so the owner's wait blocks the wait actions of its other triggers, and the system counts a shared wait down once (it takes each wait once at attach, by identity). A game's own condition or action is a class implementing the interface; its map format builds it by name (`JsonTriggerTypes.createStandardBuilder().addCondition("switch", fields -> new SwitchCondition(fields.getInt("switch", 0)))`, `new JsonMapLoader(schema, types)`). Areas are `WorldRegion`s (`RectangleRegion` by default, world units).

**Commands**: every player action is a command of a `CommandRegistry` of `CommandType`s with fixed ids (`StandardCommands` holds the engine ones at ids 0 to 8: `IssueOrderCommandType`, `TrainUnitCommandType`, `ConstructBuildingCommandType`, `CancelProductionCommandType`, `SetRallyPointCommandType`, `ResearchTechCommandType`, `ResearchUpgradeCommandType`, `CancelResearchCommandType`, `SurrenderCommandType`, own types; the engine ones act through the player actions), sent through a `CommandSink` and applied by the game's `Simulation` from its `TickInputs` before the tick phases. A command names units by `EntityRef` (`EntityPool.createRef`, `resolve`: a reference to a freed or reused slot resolves to nothing; commands, columns, hashes and snapshots carry it as one 64-bit value) and content by its index in the definition. Replays and network turns carry them: change ids or encoding only with a new mod version. A received or recorded command is decoded before any tick runs it (`CommandRegistry.readCommand`): `read` refuses a malformed payload with an `IOException` and the session refuses the turn, so it never executes; `execute` ignores a well-formed command that names what the game no longer has, and a command that throws from `execute` fails the game.

**Mechanics of your own** plug in here:

- values changed by upgrades or effects: a `Stat<S>` of a subject kind registered after the engine stats (`ContentRegistry.register(new Stat<>(ContentId.of("my-mod", "..."), UnitType.KIND))`) with `StatModifier`s (`ContentRegistry.addModifier`, for example `new UpgradeLevelModifier<>(armorUpgrade, 1, soldier)`); a modifier reads a `StatQuery` (game, player, subject, unit type, unit; `query.getGame()` reaches any game state, such as a system's). The content's `ContentRules` (`ContentDefinition.getRules()`) holds the modifiers and the damage layers; systems apply it (`rules.apply(stat, query, value)`);
- requirements: a `RequirementAction<T>` is an open key with the content kind of its types and an optional built-in condition (the engine declares `BUILD_UNIT`, `RESEARCH_UPGRADE`, `RESEARCH_TECH`, `USE_TECH`, `ISSUE_ORDER`); a `RequirementCondition` tests a `RequirementContext` (player, acting unit, type, content); `DeclarativeRequirements.Builder.require(action, type, Requirement.allOf(...))`;
- per-type and per-player values: a `TypeProperty` added to a kind (`ContentRegistry.addProperty`, `addPlayerProperty`), or a whole kind of the mod's own (`addKind`); per-unit values: a column the mod's system declares for `Unit.KIND` (package `engine.column`, references in `EntityRefColumn`s) or a field of an own `Unit` subclass set with `setEntityFactory`; a whole entity kind of the mod's own (`addEntityKind`) with its columns and systems; systems read the used slots in allocation order with `EntityPool.getFirstUsed`/`getNextUsed`;
- damage layers before hit points (shields, armour plates): a `DamageLayer` added per unit type with `ContentRegistry.addDamageLayer`, shared by every game and given the game at each call; the standard combat system asks layers in chain order, the HUD shows a bar per layer;
- terrain kinds: a `MovementLayer` of the mod's own (`content.register(naval)`, `MovementLayerProperties.PATHING`, `COLLISION`) whose units pass the walk cells the map names in its legend (`"passable": ["my-mod:naval"]`); the path finding keeps one clearance per layer with pathing, so a naval unit paths over water only;
- movement: own code over `MotionModel` and a `MotionState` (the motion columns of a kind, `MotionState.declareColumns`), an own algorithm over the same state that may move the prospective `MotionStep`, or an own movement system.

## 7. The build and the jar

### 7.1 The mod's own build

The mod plugin `org.fogofwarlabs.sc4j.mod` is on Maven Central with the engine, same version. `settings.gradle`:

```groovy
pluginManagement {
    repositories {
        mavenCentral()
    }
}

dependencyResolutionManagement {
    repositories {
        mavenCentral()
    }
}

rootProject.name = 'my-mod'
```

`build.gradle`:

```groovy
plugins {
    id 'org.fogofwarlabs.sc4j.mod' version '<sc4j version>'
}
```

The mod id is the `id` of `src/main/resources/sc4j-mod.json`; the mod version is the project version (`version` in `gradle.properties` or `build.gradle`). A missing manifest or `id` fails the build.

| Task or setting | Effect |
|---|---|
| compile | every source set of the mod, in whichever project of the build owns it, against the SC4J mod API of the plugin's version: the engine modules the runtime provides; not packed |
| `processResources` | writes `version` and `engine` into `sc4j-mod.json` (chapter 3) |
| `jar` | `build/libs/<id>.jar`, reproducible (no timestamps, fixed order, duplicates fail), `LICENSE` and `NOTICE` in `META-INF/`; fails when `sc4j-mod.json` names another id, other versions or a missing entry class |
| `run` | runs the jar in the plugin's engine runtime with the install's user data (or `build/sc4j-run`); `--args='--task simulate'`, `--debug-jvm` |
| `installMod` | copies the jar into `<install>/mods/` (Gradle property `sc4j.install`) |
| `sc4jMod` | `id` (optional, must equal the manifest `id`; needed when a build task writes the manifest), `sourceSets` (more source sets in the jar), `install`, `licenses` (files of `META-INF/`) |

The catalog reader `sc4j-catalog` reads what is published: SC4J releases (`ReleaseCheck`, `catalog.github`, tags read as `SemanticVersion` of `sc4j-base`) and the mod catalog (`catalog.mods`). `ReleaseCheck.read(new ReleaseClient(ReleaseClient.GITHUB_API), ReleaseCheck.DEFAULT_REPOSITORY, Sc4jVersion.CURRENT)` reads the latest SC4J release over the network; call it off the frame thread.

The tasks form the group `sc4j`; `tasks.named('jar') { from(...) }` adds files. A run-time library goes into the jar unless the runtime's `lib/` has it (LWJGL, FFmpeg, ...); check its licence (chapter 17).

### 7.2 A mod inside this repository

The demo uses the same plugin ([`mods/demo/build.gradle`](../mods/demo/build.gradle)); inside the repository the engine dependency is the engine projects and the install is `build/dev-install/`. Its checks: `checkDemoNames` (names no other game), `determinismCheck` (chapter 12); its tests run the jar (`DemoModTest`) and the client offscreen (`DemoClientScenario`).

## 8. Maps and first-run content

**Map model**: a `MapModel` holds the map's name, its grid topology (`getTopology()`, the tile grid of its terrain), its terrain, start locations, preplaced units, content settings and typed extensions (`MapDataKey<T>`: `map.get(StandardMapData.KEY)`; a mod keeps its own map data under its own key). A loaded map is shared by every game of it and does not change.

**Grids**: a `GridTopology` lays cells over the world plane: `SquareGridTopology` (square cells) or `IsometricGridTopology` (diamond cells, for example 64 by 32 world units). It gives the cell of a world position, cell centres and corners, neighbours and rings of cells (`getRingColumn`, `getRingCount(worldDistance)`); `CellRange` finds the cells under a world rectangle. Positions are world units everywhere in the simulation, and every cell conversion goes through the topology, so square and isometric maps run on the same systems.

**Terrain**: a `TerrainGrid` has the tile grid and a finer walk grid (`subdivide(walkDivisions)`) of the same world plane, and layers over them (`TerrainLayer`): buildability per tile, elevation per walk cell (a higher level hides the lower ones from sight) and passability per walk cell for each `MovementLayer` the map names (ground over land, naval over water). A layer without pathing (the air) ignores the terrain. Building the map model seals its terrain; a game changes its own copy while it runs (`Game.getTerrain()`, `GameTerrain.setBuildable`/`setPassable`/`setElevation`, hashed and snapshotted), and every system reads that copy. A map names its neutral slots (`MapModel.Builder.addNeutralSlot`, `getNeutralSlots()`), which a setup gives neutral players. Layers have keys (`TerrainLayerKey`: grid and largest value); the engine layers are `BUILDABILITY`, `ELEVATION`, `TILE` (the tile a cell shows, so a game changes the look of the map; the engine map format fills it with the tile codes of its rows) and one passability per movement layer, and a mod adds its own (`GameDefinition.Builder.addTerrainLayer`, such as creep). A game changes a cell, a rectangle, a cell set or a whole layer (`set`, `fill`, `setCells`, `fillLayer`); a `TerrainChangeListener` (a system of the game, or `addListener` for the presentation) hears each change with its layer and cell rectangle; the standard pathfinding (walk clearance) and visibility recompute only the rectangles they hear. The hash and the snapshot cover the changed chunks of 256 cells only, so a restore costs what changed. A layer may live in storage the game supplies (`GameDefinition.Builder.setTerrainStorage(key, (context, grid) -> storage)`, a `TerrainStorage` with `read(cell)`/`write(cell, value)`, such as game memory that the game's own code writes as well): the layer reads and writes it, so it never goes stale; the game reports the writes of its own code (`GameTerrain.reportChange(key, firstColumn, firstRow, lastColumn, lastRow)`) so the listeners, the hash and the snapshot cover them, and a storage that is game state of its own (`isGameState()`) is left out of the terrain's hash and snapshot. The client draws the game's terrain (`GameView.getTerrain()`): `TilesetLayer` the pictures of the `TILE` codes, `TerrainLayer` the colours of the elevations and the ground passability (`TerrainColors.getColorLayers`), both through a `TerrainTileCache` that hears the terrain from its first read and computes the tiles of a heard rectangle again (a walk-cell rectangle marks the tiles that hold its cells), so a change in game shows at the next frame.

**Map format**: one JSON file (`"format": "sc4j-map"`, version 1): name, tileset, `grid` (`shape` `square` or `isometric`, `cellWidth`, `cellHeight`, `columns`, `rows`, `walkDivisions`), terrain rows of one-character codes with a legend (`passable` movement layers, `buildable`, `elevation`), neutral slot, start locations, units, resource containers, locations, victory rule, triggers (condition and action types by name). Fields: Javadoc of [`JsonMapLoader`](../sc4j-engine-sim/src/main/java/org/fogofwarlabs/sc4j/engine/map/format/json/JsonMapLoader.java). A map names unit types and resource kinds by content id (`"type": "my-mod:gold-mine"`). A map may also replace initial table values: `content` (kind, type id, property name, value) and `playerContent` (per slot). Read maps with `new JsonMapLoader(schema)` (the built `ContentDefinition`, or the mod's `ContentRegistry` once its types are registered) into a `MapCatalog` (gives each map its `MapReference`: name and digest) and set it as the definition's maps (`setMaps(catalog)`). The victory rule and triggers run in the standard ruleset's trigger system (or `new StandardTriggerSystem.Builder().addTriggers(data.getTriggers()).build()` with the map's `StandardMapData`, `context.findMap()` in the factory), victory rule first. The map builds its trigger objects by type name from the loader's `JsonTriggerTypes` (`JsonTriggerTypes.STANDARD` lists the types and fields); a `create-units` action names its `unitType` and `location`, a `set-relation` action its `otherPlayer` and `relation` (`ally`, `neutral`, `enemy`).

**Projection**: the client shows the world plane with `SquareProjection` (as it is; an isometric map's diamonds show as diamonds) or `IsometricProjection` (a square map turned into diamonds; its cell size is the map topology's cell width) and outlines cells by the topology's corners (demo: [`DemoWorldUtils`](../mods/demo/src/main/java/org/fogofwarlabs/sc4j/demo/client/DemoWorldUtils.java)).

**First-run content**: a new install's storage is empty. A mod that keeps maps in the storage ships them under `<id>/seed/` and copies each listed file in `load` **only when the storage has no file of that path**:

```java
for (String file : List.of("maps/first-field.json")) {
    Path target = context.getFiles().resolve(file);

    if (Files.exists(target)) {
        continue;
    }

    try (InputStream input = MyMod.class.getClassLoader().getResourceAsStream("my-mod/seed/" + file)) {
        if (input == null) {
            throw new IOException("The mod jar has no seed file " + file);
        }

        Files.createDirectories(target.getParent());
        Files.copy(input, target);
    }
}
```

Changed maps are never overwritten; deleted ones come back. Then read every `*.json` of `maps/` in file name order, skipping invalid maps with a warning. A new map gets a unique `name`, goes under `src/main/resources/<id>/seed/maps/` and into the list (`"maps/second-field.json"`). A changed seed does not replace an existing copy: delete it or run with another `--storage`. The demo reads its maps from the jar ([`DemoMaps`](../mods/demo/src/main/java/org/fogofwarlabs/sc4j/demo/map/DemoMaps.java)) and keeps received maps beside them.

## 9. Headless tasks

The runtime's `--task <name>` runs a `HeadlessTask` (no window, audio or input): `getName()`, `run(ModRun, LaunchRequest)`. Its arguments are the mod arguments after `--` (`TaskArguments` reads them and refuses unknown ones). `ModRun` is what the run is given: the context, identity, game definition, games (`findGames()`, `findPlaybackGames()`), resource provider, formats, options and services (`getServices().findBeaconLink()`); `LaunchRequest` is what to start: the task (`getTask()`), the requested replay (`getReplay()`, a `ReplayRequest` with the file and the mod's format it is in) or game to join (`getJoin()`, a `JoinTarget`: an address `host:port` or a Beacon.Link room `beaconlink:<room id>`), and the values of the client's launch options (`getOptions()`). A mod declares the launch options of its client with `ModRegistration.registerLaunchOptions(SettingsSchema)` (typed settings, for example a screenshot file or a frame count); a client run then takes the mod arguments after `--` as those options (`--<key> <value>`, a `boolean` option as a flag, a list option once per element, a `PairSetting` as its text such as `--window 640x480`; `SettingArgumentsUtils.parse` and `toArguments`; there are no positional arguments). `registerLaunchOptions(schema, aliases)` adds aliases, short or alternative names that start with `-` and stand for an option (`Map.of("-h", "help")`; checked with `SettingArgumentsUtils.checkAliases`); the runtime checks the arguments with `ModHost.readLaunchOptions` (unknown options or invalid values end the run with exit code 2) and the launch request carries them; a mod without launch options reads `ModContext.getArguments()` itself.

A mod that registers its games (`registerGames(definition -> new MyGames(...))`, a `ModGames`: maps, a setup of computer players, a game of a setup, its end and outcome, setup codec, commands, lobby maps) has the engine's default tasks (`engine.mod.task`); a task of its own with the same name replaces one. A mod whose maps, lobby and network games are its own registers only what playback needs (`registerPlaybackGames(definition -> setup -> ...)`, a `ModPlaybackGames`: a game of a setup) and has `play-replay` alone:

| Task | Arguments | Does |
|---|---|---|
| `simulate` | `--map`, `--seed`, `--ticks`, `--tick-hashes <file>`, `--outcome <file>`, `--record <file>` | a game of computer players until it ends or reaches the ticks |
| `play-replay` | runtime `--replay`; `--tick-hashes`, `--outcome` | plays a replay back through its format (`readPlayback`) with the player the replay creates (`createPlayer`); fails on a differing checkpoint |
| `network-test` | `--map`, `--seed`, `--ticks`, `--rollback`, `--tick-hashes` | host (`LobbyHost`) and guest (`LobbyGuest`) as two `NetworkGame`s in one process over two loopback LAN networks (`NetworkTestTask.play` on any `GameNetwork`); fails when their hashes differ |

Demo: [`DemoNetworkTask`](../mods/demo/src/main/java/org/fogofwarlabs/sc4j/demo/DemoNetworkTask.java) (`network-game`): `--host` with the runtime's `--join`, and `--beaconlink-host`, `--beaconlink-join` with `--seed <host:port>`, play the demo's network game of two runtimes.

## 10. Client screens

The engine's `ClientShell` opens window, audio and input on the client platform at the size and display mode of the engine settings, creates the first scene with the mod's `ClientFactory` and runs frames on a `SceneClient` (`getRun()`, `getLaunchRequest()`, `getPlatform()`, `getDisplay()`, `Canvas`, `AudioMixer`, cursor surface). `ClientDisplay` gives the window (`getWindow()`) and changes display mode, windowed size, vertical sync and the frame limits of menus and games (`setDisplayMode`, `setWindowSize`, `setVsync`, `setFrameLimit(FrameContext, limit)`); these and the interface scale, the volumes and the double-press interval are engine settings, applied as soon as they change. The frame limit in effect is the one of the current scene's `getFrameContext()` (`MENU` by default, `GAME` for a game or replay scene). A scene overrides the vertical sync and the frame limit for a while without changing the saved settings (`setVsyncOverride`, `setFrameLimitOverride`; `null` lifts them; `getAppliedVsync`, `getAppliedFrameLimit`). A scene that renders with its own render passes returns a `FrameRenderer` from `findFrameRenderer()`: it renders into the window's target (`client.getGraphicsDevice()`) before the canvas drawing, and the client draws no background under it. A scene that loads for longer than a frame calls `client.presentFrame()` between its steps to show its progress. A scene with a draw throttle of its own calls `client.skipFrame()` in its update: that frame is neither drawn nor presented nor paced, and the next frame polls the window events and runs at once (the last frame is always drawn). The window input pairs presses with `client.getDoublePresses()` and stamps them with `client.readInputTime()` (`setInputClock` sets another clock, for example the platform's tick clock). A screen is a `ClientScene` (`open`, `update`, `draw`, `handleInput`, `close`); switch with `client.getScenes().replace(...)` (the `SceneSwitcher`), put popups, dialogs and overlays on `client.getLayers()` (the `UiLayerStack`), end with `client.requestQuit()`. A mod with games and no client gets the engine default client (`StandardClientFactory`, `engine.app.scene`): main menu, skirmish setup, game, replay and options scenes in the look of a `ClientLook`, with the session commands `/speed`, `/pause`, `/resume` and `/leave` (`SessionCommands`); it records replays in the first replay format and plays any replay format that plays back.

**Interface (UI toolkit)**:

- The toolkit is built in code first. One widget base: `Widget` (id, name, bounds, shown, enabled, hover, press, focus, text, alignment, hotkey, default and cancel flags) and `Container` with a `Layout` (`GridLayout`, `LinearLayout`, or own bounds). Controls: `Panel`, `Label`, `Button` (press-activated, selected, latched, unavailable, icon), `CheckBox`, `ListBox`, `ComboBox`, `TextInput`, `ScrollBar`, over the models of `ui.model`. Widgets have only this code API; they know no dialog file.
- A `UiLayer` is the root of a widget tree (a dialog, a popup, the HUD): pointer, focus, Tab, Enter, Escape, hotkeys; placement `FIXED`, `CENTERED` or `FILL`. The `UiLayerStack` is the one place of layering and modality and holds the `PointerCapture` of drags: modal layers take all input; the client draws the layers over the scene and routes input to them first. A layer may live in a coordinate space of its own (`layer.setSpace(space)`, a `UiSpace` such as `ScaledUiSpace` of a fixed-size compose target the scene's renderer scales into the window, `setPlacement(left, top, scaleX, scaleY)`): the stack places it in the space's size, maps the pointer into the space and keeps it in its order and modality, and the scene's renderer draws it into its target with `client.getLayers().draw(canvas, space)`. A client that runs its own input procedures asks the stack where a pointer event goes without dispatching it (`findPointerTarget(type, x, y)`: the layer, the widget it reaches and the point in the layer's coordinates, by the same routing and modality) and moves the hover as a pointer move does (`hover(target)`). Its layers are routed by query only (`layer.setDispatched(false)`): they keep their place in the order, their space and their modality on the client's stack, but the stack hands them no event, so a press, a move or a key the routing gives them reaches the scene, where the client's procedures take it (`layer.press`, `release`); a modal one still keeps pointer and keys from the layers under it. A layer hovers what `findHoverAt(x, y)` finds (by default the widget a press would take; a game's layer may hover disabled widgets), and with `setHoveringWhilePressed(true)` its hover follows the pointer while a press is held.
- Behaviour: each layer has a `LayerController` (`layer.getController()`), the same for layers built in code and from files. `bind(widget)`, `bind(id)`, `bind(name)` (typed: `bind(id, ComboBox.class)`) or `bindAll()` return a binding with `onActivated`, `onChanged` (a value the user changed: check box, list, combo box, scroll bar, text input) and `onHovered` handlers; `onCancelled` hears Escape without a cancel widget. `get(id, Button.class)` and `get(name, Button.class)` give typed access. Id and name bindings hold for a widget that `replaceWidget` puts in place; a widget binding ends when the widget leaves the layer.
- Building in code: `UiLayer layer = new UiLayer("menu", theme, false)`, add widgets with `setBounds`, `setId`/`setName`, `setText`, `setDefault`/`setCancel`/`setHotkey`, then bind their handlers (engine: `GameFileListScene`, `WaitingDialog`; the demo menus bind handlers to the widgets of their dialog files).
- Dialog files are an option over the same widgets. The pack lists them as raw files (`files`, for example `dialogs/<id>`); a `DialogFormatRegistry` (`createStandard()`: the engine's `JsonDialogFormat`, `.json`) reads one in the format its file name suffix chooses (the longest suffix wins) or by format name, resolving control kinds through a `ControlKindRegistry` (`createStandard()`: `ControlKinds.PANEL`, `LABEL`, `BUTTON`, `CHECK_BOX`, `OPTION_BUTTON`, `LIST_BOX`, `COMBO_BOX`, `TEXT_INPUT`, `SCROLL_BAR`); `new DialogBuilder([pictures])` or `new DialogBuilder(context, factories, pictures)`, then `.build(definition, theme, modal)` or `fill(layer, definition)` sets the widgets up through their code API. A JSON control has `kind`, bounds, optional `id`, `name`, `text`, `align`, `properties` and `children`; `properties` are typed (`ControlProperties`: `hotkey` "s", `default`, `cancel`, `hidden`, `disabled` on every kind; `selected` on buttons, `group` on option buttons, `maximumLength` on text inputs, `image` on panels); a property its kind does not declare is an error.
- A control kind of a game: declare its properties as `ControlProperty` constants (`ofBoolean`, `ofInt`, `ofText`, `ofCharacter`, or `of(name, type, codec)`), then `new ControlKind("animation", List.of(SEQUENCE), (definition, builder) -> new AnimationWidget(definition.get(SEQUENCE, "")))` and `kinds.register(kind)`. The factory reads the kind's own properties; the builder applies the rest.
- A control that carries a text and children without being a `TextWidget` or a `Container` (for example a game's native control with part records) gets a factory class that takes them itself: `appliesText()` (text, alignment, hotkey, default and cancel flags) and `buildsChildren()` (it builds the children, for example with `builder.buildWidget(child)`); a factory whose widgets follow a shown or enabled flag of their own returns `true` from `appliesState()`, and the builder leaves the `hidden` and `disabled` properties to it.
- A control kind without widgets, for a data module that reads dialog files: declare it as a constant with name and properties only (`new ControlKind("animation", List.of(SEQUENCE))`). The client binds its factory at start in a `WidgetFactoryRegistry` (`factories.bind(kind, factory)`, which also replaces the factory of an engine kind) and passes it with its context to `new DialogBuilder(context, factories, pictures)`; a factory reads the context with `builder.requireContext(GameClient.class)` (`findContext` for an optional one). Building a control whose kind has no factory fails with `IllegalStateException`.
- A dialog format of a game: implement `DialogFormat` (`getName`, `getFileSuffix`, `read(file, name, kinds)`) and build `ControlDefinition`s with `ControlDefinition.builder(kind)` (`setId`, `setName`, `setBounds`, `setText`, `set(property, value)`, `addChild`; `toBuilder()` for overlays), then `formats.register(format)`.
- Look is data: a `Theme` holds values by `StyleKey` (font, colours, sizes, boxes, `ButtonStyle`s and the `WidgetSkin` of each widget class); keys a theme does not set give the plain engine look. A game's native look is its theme and skins, never a widget subclass. `ThemeTable` chooses a theme per faction. Content pictures live in an `IconCatalog` (`IconKind`, `HudIcons`; a faction's theme holds its faction's icons, for example its capacity icons).
- The HUD has roles, each a contract (`HudPart` with `getWidget()`): `ResourceDisplay`, `MinimapDisplay` (also the target picker of the map), `SelectionDisplay`, `CommandDisplay`, `QueueDisplay`, `ReplayControls` and `MessageDisplay` (message lines and a status line), plus the console plate. The engine widgets fill them by default (`ResourceBar`, `Minimap`, `SelectionPanel`, `CommandCard`, `ProductionQueuePanel`, `ReplayPanel`, `MessagePanel` over a `Console`, `ConsolePlate`); a game puts a widget of its own in a role (`hud.setMinimapDisplay(part)`, `setResourceDisplay`, `setSelectionDisplay`, `setCommandDisplay`, `setQueueDisplay`, `setReplayControls`, `setMessageDisplay`, `setConsolePlate`; a role may stay empty) or extends `HudLayer` for a HUD of its own. The `HudLayout` places whatever fills the roles (`StandardHudLayout` by default); the HUD draws the roles in a fixed order, closes a part it replaces and every part when it closes. The screen works the part that fills a role at the time, so a part set later gets the command buttons and the viewed player.
- HUD widgets (`ResourceBar`, `Minimap`, `SelectionPanel`, `CommandCard`, `ProductionQueuePanel`, `ReplayPanel`, `WaitingDialog`) read the `HudStyles` keys; their buttons are toolkit buttons, and the panels that rebuild buttons bind them through their layer's `LayerController`. The content drawing of `SelectionPanel`, `ResourceBar` and `Minimap` is a `WidgetSkin` under their `SKIN` key, so a game draws its own portraits or minimap terrain in its theme. Command card hotkeys come from `CommandHotkeys` (`setKey(type, key)` for unit types, techs and upgrades, from the game's key bindings); minimap ping counts are constructor values.
- Engine HUD texts are translation keys (`HudText`, catalog `hud.properties` with `hud_ko.properties`), read once per locale through the `TextCatalog` (`base.text`) into `HudTexts`, which `GameScreen` creates for the run's locale and hands to its widgets; content names come from the game's `ContentNames`. List rows take the theme's `Widget.ROW_HEIGHT` (else the font's line height), the queue region the theme's `HudStyles.QUEUE_PANEL_WIDTH`.

**Showing a game**:

- `SessionFactory.createLocal`, `createReplay`, `createNetwork` (headless `GameSession`, also around a game's own `SimulationDriver`; paced by `SimulationPacer`, whose tick rate may change at run time with `setTickRate`; a game's own schedule sets its `OwedTimePolicy` (`ONE_TICK` by default, `withinLagLimit` keeps owed time), `setUnpaced`, `setMaximumTicksPerUpdate` and `reset`); draw from a `GameView` of the game, send commands to the session's `CommandSink`.
- `camera`: the `Camera` keeps its view in one `ViewTransform` (`getTransform()`, world to screen and back); `CameraScroll` scrolls it (`ContinuousScrollRate`; stepped and scripted moves in `camera.scripted`), `ViewJumps`, `CameraCommands`.
- `world.layer`: `WorldView` of `WorldLayer`s drawn through the camera's transform: `TerrainLayer` and `UnitLayer` without art; `TilesetLayer` and `UnitSpriteLayer` with the pack's art (detail versions `<id>-2x` to `<id>-4x` on scaled displays, `DetailUtils`). The terrain layers hear the game's terrain from their first draw until they are closed (`TerrainTileCache`, which a mod's own terrain layer uses the same way); the game screen creates the colour layer only for its own world view without a terrain layer.
- `world.sprite` (`VisualSprite`, `VisualSprites`, `ImpactSprite`) and `world.pick` (`WorldPicker`, `SelectionBox`); team colours follow one rule, `TeamColorTextures`, for every drawer: through the mask on a canvas that draws masks (`Canvas.supportsTeamColorMask()`, `drawTexture(texture, mask, teamColor, ...)`), composed once per colour otherwise.
- `GameView` reads the game through its system interfaces and spatial index (`StandardGameView.Builder(game)`: local player, resource kinds, team colours, facets). `getPlayerView(player)` gives faction, team, colour and controller; `getRelations()` gives allies and enemies; `findPlacementRules()` the construction rules, or `null`. Placement rules and facets are optional: a game whose construction and unit state are its own implements `GameView` and `UnitView` itself with its own `PlacementRules` or none and with its own facets or none (`UnitView.find` gives none by default); without rules the client shows no footprint and the build command takes the picked target. A `UnitView` has the core of every unit (type, owner, position, bounds, order, heading as the simulation's `Direction`, motion, visual) and facets found with `find(UnitFacets.COMBAT)`, `PRODUCTION`, `RESEARCH`, `CONSTRUCTION`, `RALLY_POINT`, `RESOURCES` while the unit has them; a game adds its own `ViewFacet` or replaces an engine facet's factory with `setFacet(facet, factory)`. `getUnits()` gives the units in the game and `getDyingUnits()` the dying ones; the unit layers draw both in one depth order (`UnitDrawOrder`), a dying unit at the frame of its death animation, and selection, picking and targets never see a dying unit.
- Rules stay in the simulation: actions (`OrderAction`, `TrainAction`, `ConstructAction`, `ResearchAction`, `RallyAction`, `CancelAction`) refuse with the `ActionVerdict` of `PlayerActions.check*`; `OrderAction` checks each unit's order with its target (`checkOrder(player, unit, type, target, queued)`), and before a target is known (the command card, a refusal) with the unit and its own position, a target every target kind takes; `StandardCommandCardSource` (`Builder`) offers what the selected unit's type lists (`PlayerActions.getConstructionOffers`, `getTrainingOffers`, `getResearchOffers`, `getUpgradeOffers`, from `UnitProperties.BUILDS`, `TRAINS`, `RESEARCHES`, `UPGRADES`) and the game's requirements make attainable for it (`RequirementResult.isAttainable`, `ProductionOffers`); the placement footprint shows `PlacementRules.checkSite` and `checkCell` per cell of the site grid (squares or isometric diamonds) as the local player knows the site. `HudTexts.describe(verdict, names)` gives a refusal's line.
- `GameScreen`: default in-game screen and composition root of parts, built with `new GameScreen.Builder(session, view, canvas, layers, font, projection, names, locale)` (`setTerrainColors`, `setTerrainLayer`, `setUnitLayer`, then `build()`). Each part is a contract with an engine default a game swaps by a factory that receives a `GameScreen.PartContext` (the screen's context, its target picker and input steps, and the parts made before, in the order camera driver, selection, issuer, placement layer, world view, HUD, notices, input route; asking for a later part throws): `setCameraDriver` (`CameraDriver`, default `StandardCameraDriver`: keys and edges over the screen's `Camera`), `setSelection` (`ScreenSelection`, default `StandardScreenSelection`: an `EditableSelection`, which the engine selection panel shows and asks for the player's changes, and a `SelectionDrag`, which the engine selection layer outlines; `screen.setSelectionCapacity(n)` limits the engine selection), `setIssuer` (`CommandIssuer`, default `StandardCommandIssuer` with the screen as its `TargetPicker`; the engine command card and the actions work through the contract), `setWorldView` (`WorldView`; the context's `getPlacement()` is there to include; world layers and the placement layer take the theme through `WorldLayer.setTheme`), `setHud` (a game's own `HudLayer`), `setNotices` (`ScreenNotices`, default `StandardScreenNotices`, the `HudListener`'s source; producers that start waiting come from the simulation's `ProductionWaitListener`) and `setInput` (`ScreenInput`; the context's `getIssuerStep()` and `getHudStep()` are the screen's steps for a route of the game's own). The screen works every part through its contract at each update, frame and input event. A game also replaces the HUD layout, a part's look and the unit facets without subclassing the screen. Its waiting dialog goes on the client's layer stack; it needs a pack font.
- Slash commands and key bindings: `ConsoleCommandRegistry`, `KeyBindingTable`.

Demo: [client package](../mods/demo/src/main/java/org/fogofwarlabs/sc4j/demo/client/) (`MainMenuScene`, `GameSetupScene`, `DemoGameScene`, `DemoGameScreen`, `ReplayViewerScene` over `GameFileListScene`, `NetworkScene`, `BeaconLinkScene`, ...).

**Platform and drawing**:

- `ClientPlatform` chooses every device: `createHost()` (windows with input, cursor, input method and `getGraphicsDevice()`), `openAudio()`, `getSoundDecoder()`, `getVideoDecoder()` and the optional `getExtras()` (`PlatformExtras.findPointerSpeed()`, `findTickClock()`, `findGammaControl(window)`). The application selects it: `LwjglPlatform` with `FfmpegVideoDecoder` on the desktop (its OpenGL context version is a constructor option, 3.3 by default) (the runtime sets it with `ModHostOptions.setClientPlatform`; a windowed launch without a platform fails), `HeadlessPlatform` in tests and tools.
- `Canvas` draws the interface: textures, `drawDistanceField` glyphs of a `GlyphAtlas`, shapes; into the window or a `RenderTarget` (`begin(target, width, height)`).
- A renderer's own drawing uses the `GraphicsDevice`: `createTexture` (`TextureFormat`, `TextureSampling`), `createTextureArray`, `createTextureBuffer`, `createRenderTarget` (color targets by index), `createShaderProgram` (a `ShaderSource` in a language of `GraphicsCapabilities.getShaderLanguages()`, for example `ShaderLanguage.GLSL_330`; typed uniforms `getIntUniform`, `getFloatUniform`, `getVector2Uniform`, `getVector4Uniform`), `createVertexBuffer` (`VertexLayout`), then `beginPass(target)`: viewport, scissor, `BlendMode`, `ColorMask`, `clear`, `setProgram`, `setTexture`, `draw`, `copyToTexture`, `end`. A loader thread uploads through `createSharedContext()`. No OpenGL call is needed.
- `HostWindow.setVsync(VsyncMode)`, `setWindowedSize`, `present()` (the shell calls them through `ClientDisplay`); audio streams play on `StreamVoice`s; `MusicPlayer.fadeOut` runs on `update`.

**Offscreen tests**: boot the mod with `TestModHost` (chapter 18), create a `SceneClient` over an `ImageCanvas` with a silent audio device from `host.getRun()` (the headless platform), start it with `host.findClient()`, send input with `client.handleInput`, run `client.runFrame` (demo: `DemoClientScenario`); `ImageIO.write(canvas.getImage(), "png", file)` saves a picture.

## 11. Computer players

A `ComputerController` that acts in its system's tick phase and sends no commands; it acts through `game.getPlayerActions()`, validated like a player's commands. Default: `StandardComputerPlayerSystem` with `StandardComputerController` (`ComputerSettings`); the system's decision interval (`new StandardComputerPlayerSystem(factory, 8)`) is the period of its phase. `ControllerKind.COMPUTER` slots run on every machine of a network game.

The default controller refreshes a `ComputerContext` (the player's unit counts, its base, what it knows: `isKnown` through `VisibilitySystem.isUnitVisible`, or everything with `ComputerSettings.Builder.setOmniscient(true)`) and runs four strategies in order: `EconomyStrategy` (idle workers gather, workers are trained), `BuildStrategy` (capacity provider and production buildings), `ResearchStrategy` (the first tech or upgrade level it may research) and `ArmyStrategy` (fighters are trained; waves attack-move to the nearest known enemy building or unit, else to an enemy start location it does not see, else to the nearest unexplored cell). A game replaces any of them: `StandardComputerController.createFactory(settings, economy, build, research, army)` with `ComputerStrategyFactory`s; a strategy with state between decisions implements `StateHashContributor` and `SnapshotContributor`.

## 12. Determinism

The same commands must give the same simulation results on every machine. `checkSimulationDeterminism` checks the engine's simulation packages; mod simulation code (systems, behaviors, controllers) follows the same rules:

- no `Math.random`, clock (`System.currentTimeMillis`, `System.nanoTime`, `java.time`) or `java.util` random generator (`Random`, `SecureRandom`, `SplittableRandom`, `ThreadLocalRandom`); use the game's seeded random generator;
- no hash-ordered collection (`HashMap`, `HashSet`, `Hashtable`, `IdentityHashMap`, `WeakHashMap`, `ConcurrentHashMap`) whose order the simulation sees, no identity hash code; use lists, arrays, `LinkedHashMap` or the entity pools;
- no `float` or `double`: integers or engine fixed-point values;
- the game changes only through commands and tick phases, never from scenes, input handlers or other threads;
- fixed order: systems and phases by registration, controllers by list, commands by submission.

The client may use anything. Check like `determinismCheck`: two runs and the replay give the same `Game.computeStateHash` after every tick (`--tick-hashes`).

## 13. Replays and saved games

`EngineReplayFormat` (`.sc4r`, magic `SC4R`) records the setup, a start snapshot for a game resumed from a save, and every command with a state hash checkpoint every n ticks (`createRecorder(game, interval)`, set on the game's `Simulation`); `read`, `restoreStart` and `createInputs` play it back and count mismatches. `ReplayPlayer` plays, pauses, changes speed and seeks a replay without a client; a game that cannot snapshot (`Game.canSnapshot`) plays forward only and records every tick it runs (a recorder on its `Simulation` hears them, so a live game can record its replay), the inputs may decide the end (`ReplayEnd`), and the pause runs no tick or ticks held paused (`ReplayPlayer.PauseMode`). `EngineSaveFormat` (magic `SC4S`) stores a game's state. Both load only with an equal identity. Own formats implement `GameFileFormat` (`engine.file`), created from the run's `GameFileContext` (`registerReplayFormat(context -> ...)`: the identity, the game definition and the mod's resource provider); a replay format also records (`createRecording(game, checkpointInterval)`, a `GameRecording` set as the simulation's recorder, or returned by `NetworkGameFactory.createRecorder(game)` for a network game; the mod records in its first replay format, `ModRun.findRecordingFormat()`, and `ModRun.writeReplay(recording, baseName)` writes the recording to the replay folder under the base name with the format's `getFileExtension()`) and plays back (`readPlayback(contents)`, a `GamePlayback` with the setup, `restoreStart`, `createInputs` and `createPlayer(games, snapshotInterval)` over a `GameFactory` such as the mod's playback games: by default each game is created from its own setup (`createSetup()`), brought to the replay's start and played with the replay's inputs to its end tick; a game whose playback drives itself overrides `createStart(games)` and returns a `ReplayStart` with its simulation after its setup ticks, its tick listener and inputs that also decide the end, and needs neither `restoreStart` nor `createInputs`). One playback plays any number of games. A seek back of a game that cannot snapshot restarts the playback on a new game from the setup and plays forward to the target (the ticks that ran held paused run held again); `ReplayPlayer.Listener` hears the restart (`onRestarted`, to move the view to the new game) and every tick of a seek (`onSeekProgress`), and a game that can snapshot keeps seeking over its snapshots. Keep files in the storage (`replays/`, `saves/`); `GameFileListScene` lists them.

## 14. Network play

`sc4j-engine-net` runs lockstep games: every machine runs the simulation and exchanges commands in turns.

Modules: `sc4j-net` is the network layer without the simulation (package `org.fogofwarlabs.sc4j.net`: links, ports, `udp`, `reliable`, `transfer`, `discovery`); `sc4j-engine-net` is the game layer over it (`engine.net.transport`, `engine.net.lobby`, `engine.net.game`); `sc4j-beaconlink-api` holds the Beacon.Link and community interfaces (`beaconlink.api`, `beaconlink.api.community`), `sc4j-beaconlink-chat` the channel chat (`beaconlink.chat`); `sc4j-net-nat` maps ports and checks the firewall for the Beacon.Link client and the launcher. A mod gets all of them through `sc4j-engine`.

- `GameNetwork<A>`: one datagram link shared by port (`DatagramPorts`), the wire form of its addresses (`AddressCodec`) and the reachability of its peers (`PeerReachability`). `LanNetwork` is one UDP socket (a host on port 6120, `LanNetwork.DEFAULT_PORT`); `LinkNetwork` is a Beacon.Link session. Ports: 1 lobby, 2 game, 3 transfer, 4 room discovery; 16 to 255 (`GameNetwork.FIRST_MOD_PORT`) are the mod's.
- Game datagrams on a LAN: `GameNetwork.isAuthenticated()` is `false` for `LanNetwork` and `true` for `LinkNetwork` (its channels are encrypted). On a network without its own authentication the host draws a 32-byte room key at the start and sends it with the start; every game datagram then ends with a 16-byte tag (the first bytes of its HMAC-SHA256 under the key, `AuthenticatedDatagramLink`), and a datagram without a valid tag is dropped. `NetworkGameStart.createTransport` adds the tag; `isAuthenticatedByRoomKey()` tells whether it does. The tag keeps out machines that did not take part in the lobby; the lobby itself is not encrypted.
- `ReliableStream`, `ReliablePort`, `MessageFraming`: ordered, acknowledged messages over any link (the lobby uses them); `RoundTripEstimator` sets the resend timeout.
- `RoomDirectory<A>` (package `discovery`): `publish(RoomDescription, password)` returns a `PublishedRoom`, `search()` a `RoomSearch<A>` (`getRooms()` own identity, `getOtherRooms()` other versions with `FoundRoom.getJoinRefusal()`, `isComplete()`), `join(room, password)` a `RoomJoin<A>`; the owner calls `poll()`. `LanRoomDirectory(network, clock, identity)` queries the loopback and every broadcast address at port 6120 itself (or the targets given); `LinkRoomDirectory(linkNetwork)` is the same over Beacon.Link. `RoomJoin.direct(address, password)` joins a typed address. `RoomDescription`: room, host and map name, members, capacity, started, private, up to 64 bytes of mod data.
- `RoomState` (package `lobby`): the draft of the `GameSetup`, the same on every member: map, `RoomSlot`s (`SlotState` `OPEN`, `CLOSED`, `HUMAN`, `COMPUTER`; team, color, faction), `RoomMember`s (a member without slot observes), capacity, `GameOptions`, `SessionRules`. `RoomChange.takeSlot`, `observe`, `ready`, `faction`, `team`, `color`; host only: `slotState`, `map`, `option`, `options`, `rules`. `RoomRules` (default `StandardRoomRules`; a mod extends it) decides `allows`, `isReadyToStart`, `createSetup(room, seed)` and the published mod data (`describe`). A mod's options (turn rate, game speed) go through the room, never through a network's room data.
- `LobbyHost(network, clock, identity, setupCodec, maps, rules, room, name, password)` and `LobbyGuest(network, join, clock, identity, setupCodec, maps, name)`: both `GameLobby<A>` on the network's lobby port. `request(RoomChange)`, `sendChat(text)`, `getChat()`, host `kick(peer)`, `publish(directory, roomName)` (keeps the description current, withdraws at the start), `isReadyToStart()`, `start(seed)` (`NetworkGameStart`). `JoinCheck` refuses another protocol, identity, a started or full room and a wrong password (`JoinRefusal`); `getFailure()` (`LobbyFailure`: `REFUSED`, `HOST_UNREACHABLE`, `MEMBER_UNREACHABLE`, `CONNECTION_LOST`, `KICKED`) says why a join ended. `MapExchange` sends a missing map over the transfer port (`LobbyMaps`; default `FolderLobbyMaps` over `context.createMapFolders()` finds maps by digest in `maps/` and saves received ones in `maps/downloads/`). `MeshCheck` (members connect each other and report whom they reach; the host starts once every pair does) is public for a mod's own lobby.
- `NetworkGame<A>(lobby, clock, NetworkGameFactory)` (package `game`): the headless driver. `poll()` runs network, lobby and transport in order and creates game, transport and session at the start; `start(seed)` at the host; `runTick()`, `update()`, `leave()`, `isFinished()`, `finish()` (answers until the departure is acknowledged, at most 2 s). The factory gives `createGame(setup)`, `getCommands()` and optionally the game link and timeouts.
- `DatagramLockstepTransport` (`ResendDelivery` turn-based, `RedundantDelivery` tick-stamped), `NetworkSession` (`LockstepSession`, `RollbackSession`): the inputs; `SessionFactory.createNetwork` runs the game. Departures, waiting and drops come from the lockstep core's `TurnBarrier`, the same in `InMemoryLockstepNetwork`.
- `TransferService.open(network, clock)`: payloads (maps, replays) with resume and digest check.
- Beacon.Link (`ModRun.getServices().findBeaconLink()`): Internet rooms and community. Failures (`JoinRefusal`, `ChannelFailure`, `LinkFailure`) have translation keys (`getTranslationKey()`).
- `LockstepTransport.receiveTurns()` may reuse its list and turns until the next receive; `sendTurn` copies the bytes.

Demo: [`DemoLobby`](../mods/demo/src/main/java/org/fogofwarlabs/sc4j/demo/net/DemoLobby.java), [`DemoRoomRules`](../mods/demo/src/main/java/org/fogofwarlabs/sc4j/demo/net/DemoRoomRules.java), [`DemoNetworkGame`](../mods/demo/src/main/java/org/fogofwarlabs/sc4j/demo/net/DemoNetworkGame.java), [`DemoNetworkSettings`](../mods/demo/src/main/java/org/fogofwarlabs/sc4j/demo/net/DemoNetworkSettings.java). Test network code on 127.0.0.1 only.

### 14.1 Beacon.Link rooms

`ModServices.findBeaconLink()` is `null` unless the command line names a seed source (`--seeds <file>`, `--seed <host:port>`, `--peers <file>`); `--account <dir>` names the account, else the run is the guest `Guest` (`BeaconLink.GUEST_NAME`). The launcher passes all of them. `BeaconLink.open()` returns a `BeaconLinkSession`, one connection of the account (`getParticipant()`: `LinkParticipant`, player and connection number). Calls only start work; the session's thread calls `poll()` in its loop and `close()` at the end. `getFailure()` (`LinkFailure`) says why no node is reachable; `getNodes()` gives each node's state. `getConnectivity()` (`LinkConnectivity`) says whether direct connections to other players are likely to work: `RESTRICTED` when the nodes observed the session at different ports ([protocol](beaconlink/protocol.md#registration-and-observed-address)).

- **Host**: `publishRoom(description, password)` (empty password: public) returns a `HostedRoom` (a `PublishedRoom`): `getState()` (`PUBLISHING`, `PUBLISHED`, `WITHDRAWN`, `FAILED`), `update(description)`, `acceptChannel()` per checked joiner, `withdraw()`. Room and map name at most 48 UTF-8 bytes each; the advertisement carries no host name.
- **Search**: `searchRooms()` returns a `LinkRoomSearch` (a `RoomSearch<LinkParticipant>` with `getFailure()`). A `FoundRoom` gives host, description, `isJoinable()`, `isPrivate()`, `getIdentity()` (mod id and version), `getLatencyEstimate()` (`LatencyEstimate.getLatencyClass()`: `GOOD` up to 100 ms, `FAIR` up to 200 ms, `POOR`, `UNKNOWN`).
- **Join**: `joinRoom(room, password)` opens a `ParticipantChannel`: `CONNECTING`, then `OPEN`, or `CLOSED` with a `ChannelFailure`; `JOIN_REFUSED` carries the `JoinRefusal`.
- **Play**: `new LinkNetwork(session)` is the session's `GameNetwork` (datagrams by participant over the `LinkOverlay`, at most 1023 bytes per port, unreliable), with the same ports as a LAN. `LinkRoomDirectory` hands the checked joiners to its `LinkAdmission` (`new LinkRoomDirectory(network, admission)`: a member cap, data the game assigns each member; an admitted joiner joins the overlay, a refused one's channel is closed, and so is the channel of an admitted joiner the overlay cannot take, which the poll logs and reports to `LinkAdmission.onAdmissionFailed` instead of throwing) and turns a channel's refusal into the join's; its join is a `LinkRoomJoin` with the channel's state and failure (`getState()`, `getFailure()`); a `LinkNetwork` reads its session's overlay only when it opens a port or reaches a peer; `LobbyHost`, `LobbyGuest` and `NetworkGame` run as on a LAN.

Demo: `DemoLobby`, [`BeaconLinkScene`](../mods/demo/src/main/java/org/fogofwarlabs/sc4j/demo/client/BeaconLinkScene.java), `DemoNetworkTask`.

### 14.2 Beacon.Link community

`BeaconLinkSession.getCommunity()` returns the `CommunitySession`:

- **Presence**: `getSelf()`, `setStatus(PlayerStatus)` (`AVAILABLE`, `AWAY`, `IN_ROOM`, `IN_GAME`), `setAwayText` (at most 32 UTF-8 bytes), `setAppearOffline`; `getPresence(player)` gives a `PlayerPresence` merged over the player's connections: name and tag, status, mod id and version, `canPlayTogether()`, channel, away text, latency estimate, device count.
- **Chat**: `joinChannel(name)` (at most 4 at once, shared by all mods) returns a `ChatChannel`: `say`, `emote` (at most 255 UTF-8 bytes; one line per second after a burst of five), `getLines()`, `getMembers()`, `leave()`; `listChannels()`.
- **Whispers**: `whisper(player, text)`; the outcome (`DELIVERED`, `NOT_ONLINE`) goes to the listeners.
- **Friends and ignored players**: `addFriend`, `removeFriend` (at most 16 friends), `ignore`, `unignore`, `isIgnored`; the account owns the list; ignored players' lines and whispers are dropped, the mod hides their rooms.
- **Listeners**: `addListener(CommunityListener)`: `onChatLine`, `onMembersChanged`, `onWhisper`, `onWhisperResult`, called inside `poll()`.

`BeaconLinkSession.signOutOtherDevices()` ends the account's other connections. `ChannelChat` (`beaconlink.chat`, `sc4j-beaconlink-chat`) runs the channel chat; `CommunityText` names the community texts by translation key (`community.*`, `getTranslationKey()`) and reads them from its catalog (`community.properties`, `_ko`, `_zh`; English for other languages); community screens use the room filter `RoomFilter` (`engine.app.lobby`, `sc4j-engine`), the widgets `ChatLogBox` and `TableBox` (`engine.client.ui`, `sc4j-engine-client`) and the hosted map list `RecentMaps` (`engine.map.storage`, `sc4j-engine-sim`). Wire: [protocol reference](beaconlink/protocol.md); public peers: [operator guide](beaconlink/operator.md).

## 15. Building, installing and running

- **Install**: put the jar into `<install>/mods/`. The launcher shows `READY`, `WARNING` (settings to fix) or `ERROR` (broken jar or manifest, unsupported engine version, missing image, duplicate id, a `requires` mod missing or too old).
- **Runtime**: `sc4j-runtime --mod <jar> [--install <dir>] [--settings <json>] [--storage <dir>] [--log <dir>] [--account <dir>] [--seeds <file>] [--seed <host:port>]... [--peers <file>] [--no-port-mapping] [--launcher-link <file>] [--translation-preset <id>] [--translation-device automatic|cpu] [--language <tag>] [--task <name>] [--replay <file>] [--join <host:port>|beaconlink:<room id>] [--tool <id>] [-- <mod or tool arguments>]` (`--help`). Exit codes: 0 normal, 1 run failure, 2 command line or settings error, 3 mod load or validation failure; a tool that runs to its end gives its own status. The command line and the exit codes are one contract of the module `sc4j-runtime-link` (`RuntimeArguments`, `RuntimeExitCode`), which the launcher writes and the runtime reads. Log: `<install>/userdata/logs/<id>/sc4j.log`.
- **Launcher**: starts the runtime with the mod's settings, storage and log folders and its own display language (`--language`).
- **Mod tools**: `SC4J.bat tool <mod id> <tool id> [arguments]` (Linux and macOS `SC4J`, Windows console `SC4J-cli.exe`) starts the runtime with `--tool <tool id> -- <arguments>` in the caller's current folder: the runtime loads the mod as for a game and runs the `ModTool` it registered (`int run(ModRun, List<String>)`) instead of a client; the tool's arguments are not the mod's (`ModContext.getArguments()` is empty) and its return value is the exit status. `tool` lists the tools of the installed mods with their descriptions, `tool <mod id>` those of one mod.

## 16. API and versions

Details: [engine API policy](api-policy.md).

- The API is the public and protected classes and members of `sc4j-base`, `sc4j-install`, `sc4j-mod-manifest`, `sc4j-engine-core`, `sc4j-engine-asset`, `sc4j-engine-sim`, `sc4j-net`, `sc4j-beaconlink-api`, `sc4j-beaconlink-chat`, `sc4j-engine-net`, `sc4j-engine-client`, `-client-lwjgl`, `-client-ffmpeg`, `sc4j-engine`, `sc4j-catalog` and `sc4j-translate`, listed in `api/*.api`. The Javadoc of each class is its contract.
- Internal, not API (`@ApiStatus.Internal`): the packages under `engine.client.lwjgl` (`gl`, `glfw`, `openal`, `stb`, `windows`). Use `engine.client.platform` (`ClientPlatform`, `PlatformExtras`), `engine.client.render` (`HostWindow.getGraphicsDevice()`), `engine.client.audio` (`ClientPlatform.openAudio()`) and the `engine.client.host` interfaces (`ClientPlatform.createHost()`; `HostWindow`: `createInput`, `isKeyDown`, `setPointerMode`, `createCursorSurface`, focus, clipboard, dropped files, `getTextInputMethod`; `SystemPointerSpeed`, `HostTickClock`).
- The SC4J version is a semantic version; its `MAJOR.MINOR` is the engine API version (`EngineVersion.CURRENT`), which the mod plugin writes into the manifest's `engine` field. A major may break mods, a minor only adds; at 0.x anything may change, visible as `.api` diffs.
- Changed simulation results raise at least the minor version; replays and saves do not cross engine versions.

## 17. Licences for assets

- Use own work or material licensed for redistribution in a mod (CC0, or a licence whose terms you meet). Put the licence files and a notice into the jar and the required notation into the manifest's `license` and `description`. Demo: [`mods/demo/THIRD-PARTY.md`](../mods/demo/THIRD-PARTY.md), packed in `demo.jar`.
- Never put files of another game's installation into a jar or repository; read them at run time through a directory setting (chapter 3).

## 18. Testing your mod

- In the test's process: `testImplementation testFixtures('org.fogofwarlabs.sc4j:sc4j-engine:<version>')` gives `TestModHost`: `TestModHost.open(TestModHost.readManifest(MyMod.class), new MyMod(), folder, arguments...)` boots the mod through the engine's `ModHost` (no jar, no fakes) with its install in a scratch folder; then `host.launch(...)`, `host.runTool(...)` or an offscreen client (chapter 10). `ModHost.open(JarModSource.read(jar), TestModHost.createOptions(folder).build())` boots the built jar in its own class loader as the runtime does.
- Outside the test's process: install the jar into a scratch install, run `--task simulate` twice (`--record` once) and `--task play-replay` on the replay, compare the tick hashes; `--task network-test` checks a network game in one process.
- Published test fixtures ([API policy](api-policy.md#1-what-the-api-is)): `TestModHost` (`sc4j-engine`), `ManualNetworkClock` (`sc4j-net`), `RecordingCommunitySession`, `RecordingBeaconLink` (`sc4j-beaconlink-api`), `ClientScenario` with emulated NATs on 127.0.0.1 (`sc4j-beaconlink`), `FakeInstallationRecords` (`sc4j-install`).
- Inside this repository: the demo and its jar through `TestModHost` (`DemoModTest`), the client offscreen (`DemoClientScenario`), two runtime JVMs (`determinismCheck`).

## 19. One application model

The engine owns the process: a mod registers parts, never a loop or a `main`.

| Run | What runs |
|---|---|
| window (no `--task`) | `ClientShell` on the client platform: window and devices from the engine settings, the mod's `ClientFactory` scene on a `SceneClient`, frames on `ClientHost.run` under the settings' vertical sync and frame limit |
| `--task <name>` | the mod's `HeadlessTask` of that name, else the engine's default task of a mod with games |
| `--tool <id>` | the mod's `ModTool` |

A mod without a client runs headless tasks only; one without games has only its own tasks.
