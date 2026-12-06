# NEXORA → Endstone migration status

## Owner-confirmed legacy plugin set — 17 items

The server owner's complete original list is the source of truth for migration scope (this is broader than the 12 plugin archive folders found in the initial repository intake audit):

| Old plugin | Endstone implementation |
|---|---|
| Survival | Separate NEXORA_Survival wheel |
| PvP | Separate NEXORA_PvP wheel; command is `/pvpkit` to avoid Survival's `/kit` |
| Seller | Separate NEXORA_Seller wheel |
| DonShop | Separate NEXORA_DonShop wheel |
| RealisticWorldGen | On hold: no supported pre-chunk-generation hook in Endstone 0.11.x |
| Donate | Consolidated into NEXORA_Core; new Russian donor-rank labels and legacy wallet/rank migration |
| AdminRank | Consolidated into NEXORA_Core; legacy staff-rank migration |
| Cases | Separate NEXORA_Cases wheel; weighted rewards, four key types, chest binding and history |
| Prefix | Consolidated into NEXORA_Core; custom prefix commands, legacy import and chat/name-tag display |
| FloatingText | Separate NEXORA_FloatingText wheel; welcome text, four leaderboards and case labels |
| Regions | Separate NEXORA_Regions wheel |
| Scoreboard | Separate NEXORA_Scoreboard wheel |
| PluginManager | Separate NEXORA_PluginManager wheel |
| Quest | Separate NEXORA_Quests wheel |
| Arena | Separate NEXORA_Arena wheel; incremental round-coliseum build and barrier |
| Menus | Separate NEXORA_Menus wheel; unified native-form hub |
| MedievalSpawn | Separate NEXORA_MedievalSpawn wheel; incremental town/castle generator |

Donate, AdminRank and Prefix share Core rather than registering three overlapping rank/chat plugins. MapBuilder is an additional previously ported module in the bundle; it is not counted among the owner's 17. Beasts remains excluded, and Raids/Dungeons remain out of the install bundle as previously requested.

## Latest migration progress — 2026-12-06

- PvP port: combat tag/boss bar, pearl cooldown, kill/death persistence, legacy kit data import and all 10 old kit reward lists. Survival retains `/kit`; PvP uses `/pvpkit`.
- Cases port: original four weighted reward pools, independent keys, NEXCoins/rank/DonShop rewards, rare announcements, opening history, physical chest binding and legacy YAML import.
- Menus port: 14 sections using native ActionForms, plus working `/ping`, `/rules`, `/near`, `/playtime` and manual `/afk` commands. Nukkit's fake chest packet UI is not available in Endstone's supported Python API.
- FloatingText port: welcome, coins/playtime/kills/clans leaderboards, legacy import and case labels. The original Nukkit FloatingTextParticle is not exposed by Endstone; this port uses armor-stand name-tag markers and needs visual validation on a copied world.
- Arena port: round arena generator based on the original radii, gate tunnels, watchtowers, center plinth, join/leave, movement/teleport barrier and block protection. Decorative geometry and block-state orientations are simplified and need visual comparison. Build is destructive and requires `/arena build confirm`.
- MedievalSpawn port: incremental 129×129 medieval settlement with moat, walls, gates, towers, plaza, houses, tavern, market, well, smithy, windmill, field and castle at the original major layout positions. Building geometry is simplified, not a pixel-perfect recreation. Build is destructive and requires `/spawnbuild confirm`. The plugin stores its spawn and redirects first-time joins and respawns (returning players keep their location) because Endstone's Python Level API does not expose the old Nukkit global spawn setter.
- Core now also owns the NexCoins wallet bridge used by Scoreboard and Cases; imports the old Donate `nexcoins.yml` by UUID without overwriting existing Core JSON balances.
- Per-plugin CI has passed for PvP, Cases, Menus, FloatingText, Arena and MedievalSpawn. These runs verify compilation, pinned Endstone API imports, selected migration/config invariants and wheel builds—not live gameplay.
- No production world has been opened or modified. Arena and MedievalSpawn must only be generated on a copied world after a backup.

Working branch: endstone-port
Target: Endstone 0.11.16, Python 3.12, Bedrock 1.26.65.

## NEXORA_Quests RPG redesign — 2026-12-06

- Replaced the flat quest-only front page with a guild journal and three persistent quest-giver chains: Miner, Lumberjack and Hunter, five sequential quests each.
- Each chain has multi-objective stages, saved per-player progress, manual turn-in, increasing token/XP rewards and trader reputation titles. Later stages unlock only after the previous stage is handed in.
- Added NPC binding through Endstone's PlayerInteractActorEvent: an operator runs `/quests admin bind <miner|lumberjack|hunter>` and clicks an NPC/actor; players can then interact with that actor to open the corresponding quest chain.
- Kept the existing daily and weekly challenge pages and legacy players.yml progress/token import.
- Added CI checks for the Endstone actor-interaction event handler annotation and synthetic trader-chain progress/unlock behavior.
- Inspired by the quest-giver/linear unlock pattern documented for ReallyWorld and the trader progression/grind loop associated with SunRise; implementation is original NEXORA content, not copied server assets.
- CI validation: https://github.com/xboxmainqq-ctrl/Nexora-svoi-rejim/actions/runs/47629316790 (success; compilation, Endstone API imports, all four event-handler annotations, trader-chain objective/progression fixture, wheel build and artifact upload).
- Full Endstone bundle build before the latest exclusion change: https://github.com/xboxmainqq-ctrl/Nexora-svoi-rejim/actions/runs/47629332386 (success). The next bundle excludes Raids and Dungeons as requested; their source projects remain in the branch.
- No in-game NPC interaction or gameplay test has been performed yet; test first on a copied world.

## Current bundle milestone — 2026-12-06

The supported first-port scope is packaged as one GitHub Actions artifact:
- Artifact: **NEXORA-Endstone-All-Plugins**
- Workflow run: https://github.com/xboxmainqq-ctrl/Nexora-svoi-rejim/actions/runs/47627266268
- Result: **success** — [GitHub Actions run 47633300764](https://github.com/xboxmainqq-ctrl/Nexora-svoi-rejim/actions/runs/47633300764). Artifact: `NEXORA-Endstone-All-Plugins` (988 KB), expires 2027-01-05. SHA-256: `e1b77afbb388a59ca62e06a734a1151fa28f7703e107a086489e1117b6e98eb1`. The archive contains 15 wheels: Core, Survival, Seller, Regions, Quests, MapBuilder, PluginManager, DonShop, Scoreboard, PvP, Cases, Menus, FloatingText, Arena and MedievalSpawn, plus PyYAML for offline installation. Donate, AdminRank and Prefix are consolidated into Core. RealisticWorldGen remains on hold; Raids and Dungeons are omitted.
- This is a build/package milestone, not proof of in-game compatibility. No production server or live world was opened.
- NEXORA_Beasts remains excluded at the user's request. NEXORA_RealisticWorldGen remains blocked by the lack of a supported custom chunk-generation API in Endstone 0.11.x.
- Continue to keep all work on endstone-port; do not modify main.


## Migration rules

- Keep the existing Nukkit-MOT projects and JARs unchanged on main.
- Reimplement plugin behaviour against the Endstone Python API; do not rename Java JARs or copy Nukkit classes.
- Preserve existing command names, visible rank names, donor IDs, economy values, kit IDs, and player data semantics wherever the old files provide them.
- Use UUIDs for player-owned data. Add explicit import/migration code before reusing old YAML data.
- Build every Python plugin as a wheel and run CI before asking the server owner to install it.
- Treat a successful wheel build as a packaging check, not proof of in-game runtime correctness.

## Existing repository inventory

The initial intake audit found these 12 Nukkit-MOT plugin projects/artifact folders. The owner's confirmed legacy list contains 17 items and is documented above:

| Old plugin | Existing reference material | Endstone status |
|---|---|---|
| NEXORA_AdminRanks | JAR, plugin.yml, config.yml, decompiled Java | Consolidated into NEXORA_Core; legacy ranks.yml import and staff rank limits/kit entitlements connected to Survival |
| NEXORA_Beasts | JAR, config.yml, decompiled Java and entity assets | Explicitly excluded from Endstone migration at the user's request; legacy source/JAR remains on main only |
| NEXORA_Donate | JAR, plugin.yml, config.yml, decompiled Java | Consolidated into NEXORA_Core; legacy rank IDs are migrated to the approved Russian privilege labels |
| NEXORA_Survival | JAR, config.yml, plugin.yml, decompiled Java modules | Endstone first migration slice committed; shop v3 and clan RGB selector included; CI build passed, not game-tested |
| NEXORA_Seller | JAR, config.yml, decompiled Java | Endstone 0.1.0 first port committed; CI build pending |
| NEXORA_Regions | JAR, config.yml, plugin.yml, decompiled Java modules | Endstone 0.1.0 first port committed; CI build passed, not game-tested |
| NEXORA_Quests | JAR, plugin.yml, decompiled Java | Endstone 1.0.0 first port committed; CI build passed, not game-tested |
| NEXORA_Raids | JAR, plugin.yml, decompiled Java | Endstone 1.0.0 first port committed; CI build passed, not game-tested |
| NEXORA_Dungeons | JAR, plugin.yml, decompiled Java | Endstone 1.0.0 first port committed; CI build passed, not game-tested |
| NEXORA_MapBuilder | Maven Java project and decompiled reference | Endstone first port committed; CI build passed, not game-tested |
| NEXORA_PluginManager | Maven Java project and decompiled reference | Endstone 1.0.0 first port committed; CI build passed, not game-tested |
| NEXORA_RealisticWorldGen | Maven Java project and decompiled reference | Blocked: Endstone 0.11.x Python API has no supported custom chunk-generator registration or chunk block-buffer API; no unsafe post-generation mass edits will be used |

Some folders contain decompiled Java rather than original authoring source. Those files are behavioural references; they must be reviewed and rewritten in Python, not mechanically translated.

## Implemented: NEXORA_Core 0.1.0 + rank compatibility update

- Staff-rank assignment and removal commands.
- Donor-rank assignment and removal commands.
- Bedrock ActionForm donor catalogue.
- Chat format using staff/donor prefixes.
- Runtime event-handler annotations use concrete event classes (required by Endstone 0.11.16).
- UUID-keyed JSON persistence with atomic writes.
- GitHub Actions wheel build and Endstone API import check.
- Imports old AdminRanks and Donate `ranks.yml` mappings by UUID without overwriting existing JSON assignments or modifying source YAML files.
- Converts old donor IDs (`nova` through `infinity`) to the new internal IDs behind the approved Russian labels.
- Exposes staff/donor home limits and kit access to NEXORA_Survival.

Commands:
- /adminrank <player> <rank>
- /donaterank <player> <rank>
- /donate
- /nexora

## Endstone NEXORA_Survival 0.1.0 — first migration slice

Added as a separate Python wheel project in `endstone/NEXORA_Survival`.

Ported in this slice:
- Economy: balance, transfers, baltop and admin balance changes; item selling is handled by the separate NEXORA_Seller plugin.
- Homes, spawn, warps and player-to-player teleport requests.
- Starter, daily and donor kits with the legacy item lists and cooldowns.
- Reports with a one-minute player cooldown and staff visibility.
- Custom moderation commands use `/nexorakick` (`/nkick`), `/nexoraban` (`/nban`), `/mute`, `/nexoraunban` (`/nunban`) and `/unmute`, avoiding conflicts with server-native `/kick`, `/ban` and `/unban`.
- Runtime event-handler annotations use concrete event classes so damage, chat, join and quit listeners can register under Endstone 0.11.16.
- Clan creation, invitations, membership roles, leader transfer, management commands and clan chat.
- Category-based shop forms for food, blocks, farming, resources, weapons, armor and tools.
- Legacy custom gear catalogue and delivery for weapons, armor sets and tools.
- Guarded YAML import for economy, homes, warps, kits, reports, moderation and clans. Import only runs when the matching JSON store is empty; original YAML files are never modified.
- UUID-based storage with atomic writes.

Still to port from the original Survival project:
- Compare the Endstone clan ActionForm flow with the complete original clan GUI and validate imported clan color data against a real legacy data-folder copy.
- Validate YAML field mappings against a copy of the real Nukkit plugin data folder.
- Review command syntax and runtime behaviour on the actual MCPEHost server.

The first slice is a migration milestone, not a claim that Survival is complete or game-tested.

## Next migration order

1. Finish Core/Survival/Seller/Regions data compatibility and visual/runtime refinements.
2. Keep NEXORA_RealisticWorldGen on hold until Endstone exposes a supported native chunk-generator extension point; the original Java generator remains untouched on `main`.
3. Validate all first-port plugins together on a copied Endstone world before production.

## Test status

A successful GitHub Actions wheel build verifies Python packaging and import compatibility against the pinned Endstone version. Each plugin still requires a real server test on a copied world before production use.


## Endstone NEXORA_Seller 0.1.0 — first migration slice

Added as a separate Python wheel in `endstone/NEXORA_Seller`.

Ported:
- `/sell`, `/sell all`, `/sell hand [amount]`, `/seller`, and `/prices`.
- Original five categories: food, ores, blocks, farming and mob drops.
- Category/item sale forms, inventory estimates, price list and individual/category/all sales.
- Rejects custom-named and enchanted items, matching the old seller.
- Uses the shared NEXORA_Survival balance API when Survival is loaded; otherwise keeps its own UUID-based JSON balance.
- Imports legacy `seller-balances.yml` only when the local JSON store is empty and never edits the source file.

The `/sell` command was removed from NEXORA_Survival so the dedicated Seller plugin owns the command without a duplicate registration.


## Endstone NEXORA_Regions 0.1.0 — first migration slice

Added as a separate Python wheel in `endstone/NEXORA_Regions`.

Ported:
- Selection wand and manual `pos1/pos2` selection, rectangular claims, claim limits, overlap/size checks.
- Claim creation/removal, expansion, transfer, co-owners, trusted players, and per-region flags.
- Block break/place and block/entity interaction protection.
- PvP, explosions, fire spread, mob explosions, liquid flow and piston-boundary protection.
- Spawn protection centred on the Survival spawn when available.
- Legacy `claims.yml` and `trust.yml` import, including owner/co-owner names; source files remain unchanged.
- Shared Survival economy bridge for claim fees and refunds.

Remaining refinement: visual selection borders and validation against a real copy of the old claims/trust files. The root menu now includes ActionForms for trust, co-owners, expansion, flags and transfer. Piston protection currently checks a conservative 12-block envelope because Endstone's piston events do not expose facing direction.


## Endstone NEXORA_Quests 1.0.0 — first migration slice

Added as a separate Python wheel in `endstone/NEXORA_Quests`.

Ported:
- Four daily quests (stone, wood, hunt, playtime) and three weekly quests (miner, hunter, adventurer).
- Original progress targets, token rewards and XP rewards.
- Daily reset by local date and weekly reset by ISO week.
- Interactive journal, quest cards, progress bars, claim buttons and token wallet.
- Operator command `/quests admin tokens <player> <amount>`.
- Legacy `players.yml` progress, claimed quest lists and token balances import into JSON without changing the source file.

The token wallet remains separate from the Survival economy, matching the old plugin's design. Its future token shop is not part of the old implementation.


## Endstone NEXORA_Raids 1.0.0 — first migration slice

Added as a separate Python wheel in `endstone/NEXORA_Raids`.

Ported:
- Three difficulties: Story, Hero and Nightmare, with original boss HP, XP, diamond, gold and add counts.
- Three-stage solo raid: zombie/skeleton wave, Ruins Keeper with spiders, Ancient Guardian.
- Repeating boss summon mechanics and delayed stage transitions.
- Per-player run tracking, mob ownership, cleanup on leave/disconnect/plugin disable, and reward delivery on completion.
- Arena construction at the administrator's position, plus separate saved start and exit coordinates.
- Legacy `config.yml` start/exit coordinates import into JSON without modifying the source.

The arena block layout is a first Endstone translation; block-state variants such as torch facing and leaf species still need visual comparison in-game.


## Endstone NEXORA_Dungeons 1.0.0 — first migration slice

Added as a separate Python wheel in `endstone/NEXORA_Dungeons`.

Ported:
- Easy, Normal and Challenge modes with 3, 5 and 7 waves.
- Zombie, skeleton and spider waves, followed by the Dungeon Lord iron-golem boss.
- Original XP and gold rewards, boss health scaling and delayed wave transitions.
- Per-player run tracking, mob cleanup on leave/disconnect/plugin disable, and exit teleport.
- Mine arena construction, saved entrance/exit positions, and legacy `config.yml` coordinate import.

The arena block layout is an Endstone translation; legacy block metadata (for example rail, torch and plant variants) still needs visual comparison in-game.


## Endstone NEXORA_PluginManager 1.0.0 — first migration slice

Added as a separate Python wheel in `endstone/NEXORA_PluginManager`.

Ported:
- `/plugin list`, `/plugin info <name>`, `/plugin reload <name>`, `/plugin reloadall`.
- Loaded plugin name/version/status, author and dependency details.
- Reload one plugin by disabling and re-enabling its existing instance.
- Reload all plugins in reverse disable order and original enable order.
- Protects the manager itself from reload.

As on Nukkit-MOT, this is a lifecycle restart only; it does not replace a loaded Python module or install a new wheel without a full server restart.


## NEXORA_RealisticWorldGen compatibility assessment

The legacy generator is a real chunk generator: it invokes the native Nukkit generator first, then reshapes each generated chunk using a deterministic seed/coordinate terrain model (continents, ocean basins, mountain ridges, valleys, rivers, lakes, surface materials and biome selection).

The Endstone 0.11.x Python API does not expose an equivalent generator registry or a mutable chunk block-buffer interface. Its public Chunk wrapper exposes chunk coordinates and owning level/dimension, while block access is exposed separately through Dimension. Chunk load events are notifications, not a supported generation hook. Rewriting terrain by scheduling thousands of ordinary block edits after chunks load would be unsafe, expensive, and would not preserve the old generator's semantics.

Decision:
- Do not publish a fake Python world generator or run mass block edits on live chunks.
- Keep the original Nukkit-MOT generator and its source/JAR untouched on `main`.
- Revisit this port only with a supported Endstone native extension/generator API or a server-side engine hook that can safely populate chunk data before it is exposed to players.
- The old deterministic terrain algorithm remains the reference for that future native implementation.


## Seller/Regions runtime listener compatibility fix — 2026-12-06

- Removed postponed Python annotations from the Seller and Regions plugin modules. Endstone 0.11.16 inspects listener parameter annotations at runtime; postponed annotations leave event classes as strings and cause listener registration to be rejected.
- Seller and Regions wheels both compile, import against Endstone 0.11.16, package, and publish successfully in GitHub Actions after this fix.
- This confirms packaging/API import checks only. Actual listener execution, forms, item IDs, region protection and data migration still require the planned copied-world server test.


## Endstone NEXORA_DonShop 0.1.0 — newer donor catalogue port

Source: feature/nexora-menus-v2 (the updated 22-item NEXORA_DonShop, not the older basic shop).

- Added /donshop with the five catalogue sections: talismans, swords, armor sets, orbs and elixirs; all 22 IDs and source prices are preserved.
- Added item delivery, UUID-keyed NEXCoins balances, purchase checks/refunds, configurable prices, /donshop list, /donshop give, /nexcoins and /nexcoin give|take|set.
- Imports the separate legacy NEXCoins wallet from NEXORA_Donate/nexcoins.yml only when the new wallet is empty; the legacy file is never edited.
- Ported passive talisman/orb/full-set effects, stacking of passive effect levels, armor-set damage reduction, Wind Talisman fall protection, Immortality Seal cooldown, sword hit effects and elixir effects.
- Endstone 0.11.16 Python API does not expose a supported arbitrary 54-slot container-opening API or Nukkit custom-item registration. The port therefore uses ActionForms and named vanilla item stacks; it does not claim to be the original chest UI or to activate the old custom-item texture pack.
- Added a dedicated GitHub Actions wheel build, API import check and 22-item catalogue assertion.

Test status: wheel/API CI succeeded (run 47623072700). No live server or production world was opened. The CI confirms packaging and API imports only; item effects, economy integration and the chest interaction still need a copied-world in-game check.


## DonShop UI correction — InventoryUI 54-slot chest

The earlier note that Endstone had no chest-menu option was incomplete. A third-party InventoryUI library provides virtual DOUBLE_CHEST menus. NEXORA_DonShop includes an optional 54-slot adapter with root categories, item pages, detail pages, purchase buttons, balance display, back and close actions. This adapter is disabled by default because available package versions are not safe/compatible enough for the server target; see the safety correction below.

The original Nukkit custom item registration and client texture pack remain unavailable through the supported Endstone Python API; item identities are represented by vanilla stacks with custom names/lore and the source enchantments. The latest wheel/API CI run 47623072700 succeeded after the marker-detection and safe-menu configuration corrections: https://github.com/xboxmainqq-ctrl/Nexora-svoi-rejim/actions/runs/47623072700. No in-game test was performed.


## DonShop chest dependency safety correction

The optional 54-slot DOUBLE_CHEST adapter remains in the source, but it is now disabled by default via [menu].use_inventoryui=false. The currently available non-yanked InventoryUI 2.0.5 predates Bedrock 26.50 support; InventoryUI 2.0.6 adds 26.50 support but is yanked upstream for an item-duplication issue. Since this server target is Endstone 0.11.16 / Bedrock 1.26.65, the DonShop wheel no longer auto-installs InventoryUI and uses ActionForms by default. Do not enable the optional chest mode on the production world until a compatible, non-yanked release is validated on a copied world. The 54-slot layout code is retained for that future adapter. The original custom item textures remain unavailable through the supported Endstone Python API.


## Ordinary /shop — latest version 3 catalogue port

Source: `feature/nexora-menus-v2`, `plugins/NEXORA_Survival/runtime/shop.yml` and the decompiled `ShopModule.java` / `GearModule.java`. Added the complete v3 shop.yml to the Endstone Survival wheel and replaced the earlier short hard-coded shop catalogue with a data-driven loader. It contains the seven sections food, blocks, farm, resources, tools, weapons and misc, with 100+ goods, original pack counts and prices. Added detail pages and ×1/×5/×10 purchases for stackable goods, single-purchase special gear, UUID economy withdrawals, inventory slot prechecks, and refund if item delivery unexpectedly returns leftovers. The v3 loader backs up an older shop.yml before replacing it and preserves the previous file. Legacy numeric item variants are mapped to Bedrock item identifiers. New source weapon gear IDs and prices are included.

Endstone UI note: the source Nukkit shop uses a fake 54-slot double-chest built from Nukkit packets and fake block entities. That packet/window API is not supported by Endstone's public Python API. This migration therefore uses native ActionForms, retaining the catalog and purchase logic without injecting protocol packets or depending on an unverified chest library. `/donshop` remains a separate NEXCoins shop.

Test status: Survival CI succeeded in run 47623858359: https://github.com/xboxmainqq-ctrl/Nexora-svoi-rejim/actions/runs/47623858359. It verified all 7 sections, 128 goods, every gear/item mapping, Python compilation and wheel packaging. DonShop CI also succeeded in run 47623072700: https://github.com/xboxmainqq-ctrl/Nexora-svoi-rejim/actions/runs/47623072700. These are build/API/catalog checks only; no server/game testing performed.


## Survival clan RGB rendering refinement — 2026-12-06

- Restored the original 16 exact RGB solid-color presets and all four named gradient palettes (sunset, ocean, neon, royal).
- Added a leader-only ActionForm selector for solid colors and gradients; the chosen style is stored in the clan data and refreshes online member name tags.
- Replaced nearest-legacy-color approximation with Bedrock RGB formatting for each clan-name character. Gradient names interpolate the source three-stop palettes character by character, so the chat tag and overhead name tag use the same gradient.
- The /clan gradient command remains supported and now stores a gradient selection rather than flattening it to one legacy color.
- Added CI assertions for all 16 solid presets, all four gradients, exact RGB formatting and per-character gradient output.

This is source-level and CI validation only. Client rendering and the clan menu still require a copied-world in-game check; no live server was tested.


## Regions management GUI refinement — 2026-12-06

- Expanded /rg from the basic eight-button menu into a full management hub: selection wand, pos1/pos2, create, info, list, unclaim, trusted players, co-owners, expansion, protection flags and transfer.
- Added separate ActionForms for trust add/remove, co-owner add/remove/list, expansion presets (5/10/20 blocks in each direction), per-claim flag toggles, and online-player transfer.
- Existing command handlers remain the source of permission and ownership checks; the forms only collect the user's selection and route to those handlers.
- Added CI checks that the new menu handlers and all four supported region flags are present.

This change is source/CI validation only. Selection visuals, precise piston-boundary checks, and imported data still need copied-world validation; no live server was tested.


## Core donor-rank grant validation — 2026-12-06

- Kept the approved Russian privilege order: Искра, Рубин, Сапфир, Аметист, Изумруд, Обсидиан, Титан, Бессмертный.
- Added a dedicated resolver for player-facing donor-rank grant names. Internal IDs (aurvex through nexorion) remain for existing data and plugin-to-plugin lookups but are rejected by /donaterank.
- Old public names and old legacy IDs (VIP/Premium/Deluxe/Elite/Legend/Master/Emperor/God and Nova/Pulse/Vortex/Eclipse/Astral/Phantom/Sovereign/Infinity) are not valid grant arguments.
- Added CI checks for exact rank order, accepted Russian names, and rejection of old labels and storage IDs.
- Core CI passed in run 47624753514: https://github.com/xboxmainqq-ctrl/Nexora-svoi-rejim/actions/runs/47624753514.

This confirms the Python import, rank validation and wheel build only; no live server was tested.


## Seller/Survival configuration parity — 2026-12-06

- Compared the original Nukkit `plugins/NEXORA_Seller/runtime/config.yml` and `plugins/NEXORA_Survival/runtime/config.yml` against both Endstone TOML defaults.
- Restored the original item display names alongside exact prices for all 44 sellable legacy item IDs in both Endstone configs. TOML uses nested `[economy.sell_prices."<id>"]` records with `name` and `price`, which both Seller and Survival price readers already support.
- Preserved Seller's 100-coin standalone starting balance, shared currency and prices; preserved Survival's 100-coin starting balance, currency, teleport warmup/cooldown/TPA timeout/spawn-protection settings, chat enabled/format, first-join kit toggle, and exact start/daily/donate kit item lists and cooldowns.
- The `vip` kit key is intentionally retained as an internal compatibility key for the existing Core `has_kit` bridge and imported cooldown records; its user-facing label is `Донат-набор`, not a VIP rank.
- Added CI parity checks that parse the original YAML and new TOML, compare every name and price, and validate all other migrated Survival settings. Both Seller and Survival workflows now run these checks and trigger when either original source config changes.

No live server or in-game testing was performed; this is configuration-source parity validation plus the normal wheel build.


## Economy balance migration hardening
- Confirmed the original Nukkit schema in `EconomyModule`: `economy.yml` contains `balances.<UUID>` and `names.<UUID>`.
- Endstone Survival now merges legacy balances and player names per UUID into `economy.json`; existing JSON balances and names take precedence, so partially migrated stores do not block missing player balances.
- Repeated imports are idempotent and source YAML remains untouched.
- Standalone Seller applies the same merge rule to legacy `seller-balances.yml` when Survival is not installed.
- CI includes synthetic migration cases for existing/new/invalid/negative balances, names, and repeated imports.


## Full Survival player-data migration
- Verified the legacy Nukkit storage layouts against the decompiled `TeleportModule`, `SocialModule`, `ModerationModule`, `ReportModule` and `ClanModule`.
- Startup import covers `economy.yml`, `homes.yml`, `warps.yml`, `kits.yml`, `moderation.yml`, `reports.yml` and `clans.yml`.
- Changed non-economy stores from all-or-nothing import to recursive record merge: existing Endstone JSON fields win, missing legacy records are added. This prevents a partially migrated JSON file from blocking other players' homes, cooldowns, punishments, reports or clan data.
- Legacy millisecond timestamps are converted to seconds for kit cooldowns, report timestamps/cooldowns and clan invitations; moderation expiry timestamps are normalized while original record metadata is preserved.
- Added synthetic CI fixtures for all seven legacy YAML schemas, including locations, kit cooldowns, moderation records, report records, clan membership/colors/invites, partial JSON merges and idempotent repeat imports.
- Survival migration CI: https://github.com/xboxmainqq-ctrl/Nexora-svoi-rejim/actions/runs/47626301149 (success; wheel built and uploaded).
- Earlier Survival code/build CI: https://github.com/xboxmainqq-ctrl/Nexora-svoi-rejim/actions/runs/47626234414 (success).
- No real player data was copied or modified; no live server/game test was performed.


## Rank and region data migration hardening
- NEXORA_Core imports `players.<UUID>` assignments from the original `NEXORA_AdminRanks/ranks.yml` and `NEXORA_Donate/ranks.yml`, normalizes legacy staff aliases and maps old donor IDs/labels to the current Russian privilege tiers.
- Rank import now validates UUIDs, skips unknown rank values, and never overwrites an existing `staff_rank` or `donate_rank` in `players.json`.
- Core migration CI: https://github.com/xboxmainqq-ctrl/Nexora-svoi-rejim/actions/runs/47626444627 (success; legacy-rank fixture, wheel and entry point verified).
- Corrected the Regions legacy source path: the original Nukkit RegionsModule stored both claims and trust under `plugins/NEXORA_Survival/claims.yml`. Endstone now searches that folder as well as the Regions legacy folder.
- Regions migration now imports claims and trust from that original combined file, plus optional standalone `trust.yml`; converts chunk and rectangular claim bounds, co-owners, flags, owner/trusted names and trusted-player lists.
- Claims, names and trust lists are merged record-by-record; existing JSON values win and missing values are added. Repeated imports do not duplicate list entries; source YAML remains untouched.
- Regions migration CI: https://github.com/xboxmainqq-ctrl/Nexora-svoi-rejim/actions/runs/47626550405 (success; migration fixtures, wheel and entry point verified).
- No actual Nukkit data folder has been copied to the repository or server; no live game test was performed.
