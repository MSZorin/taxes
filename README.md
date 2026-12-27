# Taxes

Taxes is a Fabric mod for **Minecraft 26.4.1** (Java 25). Every so often, the IRS sends you a Tax Notice. You can pay what you owe, defer it with compounding interest, or refuse and get hunted by the immortal IRS Wither.

**Mod ID:** `taxes` | **Version:** `1.0.0` | **Environment:** client and server

![Minecraft 26.4.1](https://img.shields.io/badge/Minecraft-26.4.1-62B47A?style=for-the-badge)
![Fabric Loader 0.20.1](https://img.shields.io/badge/Fabric-0.20.1-DBB069?style=for-the-badge)
![Java 25](https://img.shields.io/badge/Java-25-orange?style=for-the-badge)
[![License MIT](https://img.shields.io/badge/License-MIT-blue?style=for-the-badge)](LICENSE)

## Table of Contents

- [Features](#features)
- [Requirements](#requirements)
- [Installation](#installation)
- [How It Works](#how-it-works)
- [Tax Notice Screen](#tax-notice-screen)
- [IRS Wither](#irs-wither)
- [Configuration](#configuration)
- [Commands and Permissions](#commands-and-permissions)
- [Storage Sources](#storage-sources)
- [Persistence](#persistence)
- [Building from Source](#building-from-source)
- [Project Structure](#project-structure)
- [Testing and Verification](#testing-and-verification)
- [License](#license)

## Features

- Recurring tax assessments every `taxIntervalDays` in-game days (default `10`), checked on wake-up and while awake.
- A parchment-style **Tax Notice** screen with the Minecraft pixel font, page-rustle sound, itemized taxable items, and a full math breakdown.
- Three choices: **Ok**, **Pay Later**, and **Nah.**
- Compounding debt: debt interest is charged on regular notices and missed deadlines, and payment-plan interest is added every time you defer.
- ESC anti-cheese: closing a notice with ESC reopens it with escalating warnings, then automatically chooses **Nah.**
- The immortal **IRS Wither** with its own boss bar, custom death messages, a hunting routine, and a configurable anti-grief safeguard.
- Configurable eligibility: tax rate, interval, stack-size rules, storage sources, category toggles, exempt items, and always-tax items.
- Server-authoritative, per-player state with linked containers and world-level persistence.
- Built-in config screen and `/taxes` commands. No optional config library is required.

## Requirements

| Requirement | Version |
| --- | --- |
| Minecraft | `26.4.1` |
| Fabric Loader | `0.20.1` or newer |
| Fabric API | Required for `26.4.1` (project builds against `0.170.1+26.4.1`) |
| Java | `25` or newer |

## Installation

Taxes must be installed on both the client and the server. It is not server-side only, because notices and config screens are custom client GUIs.

1. Install Minecraft `26.4.1` with Fabric Loader `0.20.1` or newer.
2. Put **Fabric API** for `26.4.1` in your `mods` folder.
3. Put the Taxes jar (`taxes-1.0.0.jar`, see [Building from Source](#building-from-source)) in the same `mods` folder.
4. Start the game or server.

Where the mod goes:

- **Singleplayer:** install both jars in your client `mods` folder. The integrated server handles all tax logic.
- **LAN world:** the host and every joining player need both jars in their own client `mods` folder.
- **Dedicated server:** install both jars on the server and on every client that connects.

Tax data and configuration are stored inside the world save, not in a global config folder.

## How It Works

Taxes is server-authoritative. Clients only draw the notice and config screens and send choices or config requests. The server owns the config, every player record, item deduction, debt, timers, and the IRS Wither.

### Tax Cycle

- In-game days come from the overworld clock: `day = floorDiv(overworldClockTime, 24000)`.
- The first time a player joins, `nextTaxDay` is set to `current day + taxIntervalDays` if it has no value yet.
- A periodic check runs every 10 server ticks. It opens a regular notice when `day >= nextTaxDay`, the player is alive and in survival, and the player is not sleeping.
- Sleeping through the due night triggers a check when the player wakes up.
- Dead, creative, and spectator players are skipped. Once they are alive and back in survival, the due check resumes.
- Opening a regular notice schedules the next assessment for `current day + taxIntervalDays`. Resolving a notice with **Ok** or **Nah.** also resets the timer based on the current day.

### Tax Math

```text
base tax      = floor(eligible items * taxRatePercent / 100)
debt interest = floor(debt * debtInterestPercent / 100)
plan interest = ceil(balance * paymentPlanInterestPercent / 100)
```

- A regular notice totals `base tax + prior debt + debt interest`.
- **Pay Later** on a regular notice adds plan interest to the total due: `new balance = total due + plan interest(total due)`. The balance is due after `paymentPlanDelayDays` days.
- Missing a payment-plan deadline adds debt interest to the whole balance: `balance = balance + debt interest(balance)`. A Final Notice opens with the penalty shown separately.
- **Pay Later** on a Final Notice adds plan interest to the whole current balance and starts another delay. Repeated deferrals and missed deadlines keep compounding.
- Any debt still owed is charged debt interest again when the next regular notice opens.
- Plan deadlines use world ticks: `dueTime = now + paymentPlanDelayDays * 24000`. A deadline still matures while the player is offline, and the overdue notice opens when they next join.

### The Three Choices

- **Ok:** deducts up to the total due from eligible items in your enabled storage sources, in storage order. If storage cannot cover the full amount, the shortfall stays on your balance as debt. Chat reports whether the balance was settled, partially paid, or not paid at all. The next assessment day is rescheduled.
- **Pay Later:** adds plan interest to the current balance and starts a payment plan due after `paymentPlanDelayDays` days. The server broadcasts the deferral. When the deadline passes, a Final Notice opens.
- **Nah.:** marks the player as evading, broadcasts the evasion to everyone, and spawns the **IRS Wither** to hunt them down. The balance stays as debt.

The notice screen does not pause the game. The world keeps running behind it.

### ESC Anti-Cheese

Closing the notice with ESC is tracked per notice:

1. First ESC: the notice closes and reopens after 3 seconds with `Dismissed. Reopening in 3s.`
2. Second ESC: the notice closes and reopens after 4 seconds with `Final warning. Dismiss again to evade.`
3. Third ESC: automatically sends **Nah.** for that notice.

The warning replaces the normal Pay Later preview while it is shown. The dismissal count resets when a new notice arrives, when a choice is sent, when the server closes the notice, or when the client disconnects.

## Tax Notice Screen

The notice opens as a parchment panel over a dark backdrop. It uses the Minecraft font, plays a book page-turn sound on open, and keeps the world running.

- The item list is a snapshot from when the notice opened. It is sorted by item count (highest first), then by item ID.
- Up to 6 item lines are shown. If there are more than 6 item types, the panel shows the top 5 and adds `... and N more item types (X items)`.
- If no eligible items are found, the panel shows `No taxable items found in your storage.`
- **Ok** still deducts from whatever is in your storage when you confirm it, even if that differs from the snapshot.

**Regular assessment:**

- Header: `INTERNAL REVENUE SERVICE`
- Subtitle: `Tax Notice <id> - Assessment`
- `Taxable items on hand`
- `Base tax (rate%)`
- `Prior debt`
- `Debt interest`
- `TOTAL DUE`
- `Pay Later: +N interest (X%), due in D days.` If that line is too wide, it shortens to `Pay Later: +X% interest, due in D days.`

**Overdue Final Notice:**

- Header: `INTERNAL REVENUE SERVICE - FINAL NOTICE`
- Subtitle: `Tax Notice <id> - Overdue Balance`
- `Taxable items on hand` (current eligible items for payment)
- `Outstanding balance` (balance before the missed-deadline penalty)
- `Missed deadline interest`
- `TOTAL DUE`
- `If deferred again (+X%): N interest`
- `Pay Later again: new balance N items, due in D days.`

Every notice displays this bold red warning:

> **WARNING: Refusing to pay is tax evasion. The IRS Wither cannot be killed and will hunt you down.**

Buttons: **Ok**, **Pay Later (+X%)**, and **Nah.**

## IRS Wither

Choosing **Nah.** or hitting the third ESC dismissal spawns `taxes:irs_wither`, named **Internal Revenue Service** in the world. It has a red `INTERNAL REVENUE SERVICE` boss bar showing its health.

- Health: `1024`
- Movement speed: `0.7`
- Flying speed: `0.7`
- Follow range: `128`
- Attack damage attribute: `40`
- Armor: `20`
- Knockback resistance: `1.0`

Behavior:

- Immune to all damage, cannot be pushed, ignores natural despawn checks, and drops no loot.
- Vanilla wither goals are removed.
- Every tick it targets its assigned evader. If the evader is more than 36 blocks away, or more than 16 blocks away when its teleport cooldown is ready, it teleports near the evader. The teleport cooldown is 80 ticks.
- Within 18 blocks it strikes the evader for `80` damage on a 25-tick cooldown and plays a wither hurt sound.
- **IRS Anti-Grief** is on by default. While on, the custom hunter logic runs without vanilla wither AI, so the wither does not fire skulls or damage blocks.
- Turning **IRS Anti-Grief** off runs vanilla wither AI, including its normal ranged attacks and block damage. The wither is still immune to damage in this mode.

Custom death messages use the `taxes:irs` damage type:

- `%1$s was audited to death by %2$s`
- `%1$s was audited to death by %2$s using %3$s`
- `%1$s was audited to death while fighting %2$s`

Ending an audit:

- When the evader dies, the wither is removed, evasion ends, the result is broadcast, the next assessment is rescheduled, and any remaining balance stays as debt. This applies even if the evader dies from something other than the wither.
- When the evader logs out, the wither is removed but evasion stays active. On login, the wither respawns and the player is reminded of the outstanding balance.
- Orphan withers are discarded on server start. Any wither whose UUID no longer matches an active evasion record discards itself during its tick.
- `/taxes clear` removes the evader's wither.

## Configuration

Open the config screen with the **K** key (rebindable under Controls, category Misc, named `Open Taxes Config`) or with `/taxes config`.

The screen has three tabs:

- **Rates:** tax rate, tax interval, Only Stack-64 toggle, Pay Later delay, Pay Later interest, debt interest.
- **Storage:** player inventory, ender chest, nearby chests, nearby chest radius, linked chests, IRS anti-grief.
- **Categories:** weapons, tools, armor, mob drops, non-64-stackables toggle, plus text fields for exempt items and always-tax items.

Integer options use cycle buttons. Boolean options use ON/OFF toggles. Item lists are comma-separated `namespace:path` IDs; entries are trimmed, lowercased, deduplicated, and validated. Invalid IDs are dropped, and each list holds at most 512 IDs.

Only players with gamemaster permission or the singleplayer host can edit and save. Everyone else sees the same screen read-only with a **Close** button. **Reset Defaults** changes the draft only; nothing is applied until **Save**.

### Options

| Option | Default | Range / Values | Notes |
| --- | --- | --- | --- |
| `taxRatePercent` | `25` | `0` to `100` | UI presets: 0, 5, 10, 15, 20, 25, 30, 40, 50, 75, 100 |
| `taxIntervalDays` | `10` | `1` to `365` | UI presets: 1, 2, 3, 5, 7, 10, 14, 20, 30, 60 |
| `onlyStack64` | `true` | boolean | Only tax items whose max stack size is 64 |
| `paymentPlanDelayDays` | `2` | `1` to `30` | UI presets: 1, 2, 3, 4, 5, 7, 10, 14 |
| `paymentPlanInterestPercent` | `10` | `0` to `100` | UI presets: 0, 5, 10, 15, 20, 25, 50, 75, 100 |
| `debtInterestPercent` | `5` | `0` to `100` | UI presets: 0, 2, 5, 10, 15, 20, 30, 50 |
| `includeInventory` | `true` | boolean | Tax items in the player's inventory |
| `includeEnderChest` | `true` | boolean | Tax items in the player's ender chest |
| `includeNearbyChests` | `false` | boolean | Tax containers around the player |
| `nearbyChestRadius` | `8` | `0` to `16` | UI presets: 4, 6, 8, 10, 12, 16. `0` effectively disables the nearby scan |
| `includeLinkedChests` | `true` | boolean | Tax containers the player has linked |
| `irsAntiGrief` | `true` | boolean | Stop the IRS Wither from damaging blocks and using vanilla ranged attacks |
| `taxWeapons` | `true` | boolean | Tax swords, axes, spears, bows, crossbows, tridents, and maces |
| `taxTools` | `true` | boolean | Tax pickaxes, shovels, hoes, and axes |
| `taxArmor` | `true` | boolean | Tax head, chest, leg, and foot armor |
| `taxMobDrops` | `true` | boolean | Tax items that appear in mob loot tables |
| `taxNonStack64` | `false` | boolean | Tax non-64-stackables when Only Stack-64 is off |
| `exemptItems` | `[]` | up to 512 item IDs | Never taxed. Highest priority |
| `alwaysTaxItems` | `[]` | up to 512 item IDs | Always taxed. Skips stack and category checks |

Values outside the ranges are clamped on load. A custom value that is inside the valid range but missing from the UI presets is added to that option's cycle button, so it stays visible and editable. If an item appears in both lists, `exemptItems` wins.

<details>
<summary>Default config.json</summary>

```json
{
  "taxRatePercent": 25,
  "taxIntervalDays": 10,
  "onlyStack64": true,
  "paymentPlanDelayDays": 2,
  "paymentPlanInterestPercent": 10,
  "debtInterestPercent": 5,
  "includeInventory": true,
  "includeEnderChest": true,
  "includeNearbyChests": false,
  "nearbyChestRadius": 8,
  "includeLinkedChests": true,
  "irsAntiGrief": true,
  "taxWeapons": true,
  "taxTools": true,
  "taxArmor": true,
  "taxMobDrops": true,
  "taxNonStack64": false,
  "exemptItems": [],
  "alwaysTaxItems": []
}
```

</details>

### Eligibility Order

1. Empty stacks are never taxed.
2. Items in `exemptItems` are never taxed.
3. Items in `alwaysTaxItems` are always taxed.
4. Stack gate:
   - If `onlyStack64` is on, the item must have a max stack size of 64.
   - If `onlyStack64` is off, max-stack-64 items pass. Other items need `taxNonStack64` on.
5. Category toggles exclude matching items when their group is off. Axes match both weapons and tools, so turning either group off excludes axes.
6. Everything else is eligible.

Mob drops are resolved from the server's entity loot tables on server start and on a successful datapack reload. Item and tag references inside those tables are followed. They are not a hardcoded list of item IDs.

## Commands and Permissions

| Command | What it does | Who can run it |
| --- | --- | --- |
| `/taxes status` | Show your balance, open notice, payment plan, anti-grief state, evasion state, next assessment day, linked container count, lifetime stats, and active config summary | Everyone |
| `/taxes status <player>` | Show the same view for another player | Gamemaster or singleplayer host |
| `/taxes trigger` | Open a regular assessment now, resend a pending notice, or open a lapsed deferred notice | Gamemaster or singleplayer host |
| `/taxes trigger <player>` | Run the same trigger for another player | Gamemaster or singleplayer host |
| `/taxes clear` | Wipe your debt, pending notice, payment plan, evasion, and lifetime stats. Keeps linked containers and sets a fresh assessment day | Gamemaster or singleplayer host |
| `/taxes clear <player>` | Run the same clear for another player | Gamemaster or singleplayer host |
| `/taxes config` | Open the config screen. Editable with permission, read-only otherwise | Everyone |
| `/taxes link add` | Link the chest, barrel, or shulker box you are looking at within 6 blocks | Everyone |
| `/taxes link remove` | Unlink the container you are looking at | Everyone |
| `/taxes link list` | List your linked containers with dimension and coordinates | Everyone |
| `/taxes link clear` | Remove all of your linked containers | Everyone |

Debug commands and config edits require gamemaster permission (`Permissions.COMMANDS_GAMEMASTER`, op level 2 by default) or being the host of a singleplayer world. The server also rejects config saves from players without edit permission.

`/taxes trigger` refuses to run while the target is actively evading or in the middle of an active payment plan. If the target already has a pending notice, it resends that notice instead of creating a new assessment.

## Storage Sources

For both assessment snapshots and **Ok** deductions, storage is checked in this fixed order:

1. Player inventory (`includeInventory`)
2. Player ender chest (`includeEnderChest`)
3. Nearby containers (`includeNearbyChests`): every block in a cube of `nearbyChestRadius` blocks around the player's block position, limited to loaded chunks
4. Linked containers (`includeLinkedChests`): the player's links in the current dimension, up to 16 per player

Rules:

- Only **chests**, **barrels**, and **shulker boxes** count as storage. Furnaces, hoppers, and other inventories are ignored.
- Double chests are treated as one container. Both halves resolve to the same lower corner, and the combined inventory is read once, so it is never double counted.
- Nearby scans and linked entries share the same seen set. A linked container inside an enabled nearby scan is not counted twice.
- Linked containers in another dimension, unloaded chunks, or missing blocks are skipped.
- Linking uses the block you are looking at with a 6-block reach. `/taxes link add` and `/taxes link remove` store and look up the canonical corner for double chests.
- A player can link at most 16 containers. Links persist in `state.json` and survive `/taxes clear`.

## Persistence

Data is stored per world inside `<world>/taxes/`:

- `config.json`: the active `TaxConfig`.
- `state.json`: per-player records keyed by UUID, plus the next notice ID.

Each player record stores name, debt, next assessment day, payment-plan state, pending notice data, evasion state, wither UUID, lifetime stats, and linked containers.

- Files are written to a `.tmp` file first, then moved over the target. An atomic move is used when the filesystem supports it.
- A missing `config.json` is created immediately with defaults. Malformed values are clamped or reset, and item lists are cleaned.
- A malformed `state.json` starts fresh. Null player entries and broken linked-container entries are dropped when state is loaded.
- State is saved on every mutation, on join and leave, on server stop, and every 6000 ticks.
- Pending notices are resent when a player rejoins. Payment-plan deadlines continue to mature for offline players, and overdue notices open on their next join.
- Edit `config.json` only while the world or server is stopped, or use the in-game config screen. A running server keeps its loaded config and overwrites the file on its next save.

## Building from Source

You need **JDK 25** installed and available through `JAVA_HOME` or `PATH`. The project uses Fabric Loom `1.20.2`, Gradle `9.9.4`, and Java `25`. No mappings dependency is used.

The wrapper scripts and `gradle/wrapper/gradle-wrapper.properties` are included, but the binary `gradle/wrapper/gradle-wrapper.jar` is not committed. Generate it once with a local Gradle `9.9.4` install:

```bash
gradle wrapper --gradle-version 9.9.4
```

Without the wrapper jar, you can also run `gradle build` directly with Gradle `9.9.4` installed. After the wrapper jar exists, the first wrapper run downloads Gradle `9.9.4` and dependencies from the Fabric Maven, Gradle Plugin Portal, and Maven Central.

Windows:

```powershell
.\gradlew.bat build
```

Linux and macOS:

```bash
./gradlew build
```

Useful tasks (shown with `./gradlew`, or `.\gradlew.bat` on Windows):

| Task | Purpose |
| --- | --- |
| `test` | Run the JUnit test suite |
| `build` | Compile, test, and build the mod jars |
| `runClient` | Start a development client with the mod loaded |
| `runServer --args nogui` | Start a development server without a GUI |

The development server needs `run/eula.txt` containing `eula=true`.

Build output:

- `build/libs/taxes-1.0.0.jar` is the mod jar.
- `build/libs/taxes-1.0.0-sources.jar` is generated alongside it.

## Project Structure

```text
.
├── .gitignore
├── LICENSE
├── README.md
├── build.gradle
├── gradle.properties
├── settings.gradle
├── gradle/wrapper/
│   └── gradle-wrapper.properties
├── gradlew
├── gradlew.bat
├── src/main/java/com/taxes/
│   ├── TaxesMod.java                  common entrypoint and event hooks
│   ├── config/TaxConfig.java          config fields, defaults, clamping, JSON
│   ├── data/
│   │   ├── PlayerTaxState.java        per-player saved state
│   │   ├── TaxNotice.java             notice model and JSON codec
│   │   └── TaxWorldData.java          root state.json model
│   ├── entity/
│   │   ├── IrsWither.java             IRS Wither entity and hunting AI
│   │   └── TaxesEntities.java         entity type and attribute registration
│   ├── net/TaxesPayloads.java         payload codecs and server receivers
│   └── tax/
│       ├── TaxesCommands.java         /taxes command tree
│       ├── TaxesEngine.java           tax cycle, choices, plans, evasion, links
│       ├── TaxMath.java               rounding and clock helpers
│       ├── TaxRules.java              eligibility and mob drop scanning
│       ├── TaxStorage.java            storage discovery, snapshots, deduction
│       └── TaxStore.java              world config and state files
├── src/main/resources/
│   ├── fabric.mod.json                mod metadata
│   └── data/taxes/damage_type/irs.json
├── src/client/java/com/taxes/client/
│   ├── NoticeGuard.java               ESC dismissal tracking and reopen logic
│   ├── TaxConfigScreen.java           config screen
│   ├── TaxesClient.java               client entrypoint, keybind, renderer
│   └── TaxNoticeScreen.java           notice screen
├── src/client/resources/assets/taxes/
│   ├── icon.png
│   └── lang/en_us.json
└── src/test/java/com/taxes/
    ├── config/TaxConfigTest.java
    ├── data/TaxDataTest.java
    └── tax/TaxMathTest.java
```

## Testing and Verification

### Unit Tests

The project includes 14 JUnit tests covering:

- Tax, debt interest, and plan interest rounding
- Day and due-time tick math
- Config defaults, clamping, item list parsing, and JSON fallback
- Notice, player state, and world data JSON round trips and sanitization

Run them with:

```bash
./gradlew test
```

### Live Checks

The main gameplay loop was exercised in a singleplayer `26.4.1` world:

- Periodic and wake-triggered notices
- **Ok**, **Pay Later**, overdue Final Notices, compounding interest, shortfall debt, and debt interest
- ESC re-open sequence and forced **Nah.** on the third dismissal
- Evasion broadcast, IRS Wither boss bar, damage immunity, teleport and hunt behavior, player death, cleanup, and retained debt
- Inventory, nearby container, and linked container storage sources
- `/taxes link add`, `list`, `remove`, and `clear`
- Config screen editing, Save, Reset Defaults, Cancel, persistence, and behavior changes after saving
- Persistence of active plans, debt, next assessment day, linked containers, and config across save, quit, and rejoin

The following paths are implemented in the source but have not been live-tested yet:

- Multiplayer and LAN worlds with multiple clients
- Ender chest storage
- Double chest deduplication
- Reopening a pending notice after a rejoin
- Direct measurement of IRS Anti-Grief block protection

## License

This project is licensed under the MIT License. See [LICENSE](LICENSE) for details.
