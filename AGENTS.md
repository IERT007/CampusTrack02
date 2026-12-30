# AGENTS.md — Caliper (CampusTrack02)

Rules for all AI coding agents and contributors modifying this Android/Compose repository.

## 1. Database & Migration Safety
- **NEVER use `fallbackToDestructiveMigration()`** (or `fallbackToDestructiveMigrationOnDowngrade()`).
- Every Room schema change in `AppDatabase.kt` must increment `version` and provide an explicit, non-destructive `Migration(old, new)`.
- Keep `exportToJson()` / `importFromJson()` in `CampusRepository.kt` strictly aligned with all Room entities and valid enum values (including `PRODUCTIVE`, `ESSENTIAL`, `RECHARGE`, `SLEEP`, `LEAK`). Wrap destructive restore steps inside `db.withTransaction { ... }`.

## 2. Secrets, API Keys & Backup Isolation
- **NEVER hardcode API keys, tokens, or credentials** anywhere in source, resources, tests, or git-tracked files.
- **NEVER include Jarvis/Friday API keys** (or `caliper_jarvis_local_vault` prefs) in JSON exports, Auto-Vault (`caliper_vault_snapshot.json`), Supabase cloud backups, or Android OS backups (`backup_rules.xml` / `data_extraction_rules.xml`).
- Never log raw API keys or pass API keys in URL query strings when a header option exists (e.g., use `x-goog-api-key` for Gemini).

## 3. Dependency Discipline
- **Keep zero heavy third-party chart, blur, or AI SDK dependencies.**
- Use native Android/Compose Canvas for charts and gauges, `HttpURLConnection` / existing `OkHttp` + `org.json` for networking/LLM/Supabase, and standard `AppWidgetProvider` + XML `RemoteViews` for widgets.
- Do not add or re-enable `firebase-ai`, `retrofit`, `moshi`, `glance`, or external charting/blur libraries.

## 4. Feature & Schema Preservation
- **Preserve all existing 4-tab features** (`TODAY`, `SAFE_ZONE`, `FOCUS`, `AUDIT`), sub-tabs, dialogs, and Settings Hub flows.
- **Preserve all system integrations:** Home Screen 4×1 pill widget (`CaliperAssistantWidgetProvider`), Quick Settings tile (`CaliperAssistantTileService`), `AssistantOverlayActivity` (`ACTION_ASSIST` / `ACTION_VOICE_COMMAND`), alarms/notifications, PDF/text report generators, and OTA updater.
- **Preserve existing Room table/column names, JSON Backup Schema v2 compatibility, and theme tokens** (`CaliperTheme.colors` across all 5 presets in Light, Dark, and System modes — no hardcoded dark/white UI colors).

## 5. Verification Before Completing Edits
- Keep changes minimal and scoped to one task at a time.
- Avoid unsafe `!!` assertions on Compose/Flow state, unmanaged coroutine leaks, and silent `catch` blocks on data-loss paths.
- Run `./gradlew :app:testDebugUnitTest :app:assembleDebug` (or relevant build/test tasks) after edits and report exact pass/fail results.
