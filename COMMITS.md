# Inbox AI — Implementation commits (reference)

Suggested commit series when landing to Gerrit:

1. **scaffold** — `vendor/bmobile/inboxai` Android.bp, manifest, LICENSE, config.mk
2. **ingress** — NLS, SMS, CallIngestFilter, PrivacyFilter, SummaryPipeline
3. **storage** — SQLite message_records, feed/status providers
4. **llm** — model catalog, download service, InboxLlamaRuntime + shared LlamaEngine JNI
5. **ui** — InboxSummaryCardView, detail sheet, overlay, copy/call actions
6. **settings** — InboxAiSettingsFragment, bridge, model download controllers
7. **outputs** — SummaryNotifier, AOD hook, saved/export/allowlist/retention settings
8. **docs** — ROM_AI/inbox-ai, NOTICE ShareButton attribution, smoke scripts
9. **qa-fixes** — RAM gating, Tiny default on low RAM, SHA pins, status `model_loaded`/`model_loadable`, harness hardening

### QA fix series (Jul 2026)

| # | Subject | Paths |
|---|---------|-------|
| 1 | `Inbox AI: RAM gate, load logging, Tiny fallback on low RAM` | inboxai runtime, ModelStorage, InboxDeviceProfile |
| 2 | `Inbox AI: split model_ready vs model_loadable in status provider` | InboxStatusProvider, InboxAiBridge |
| 3 | `Inbox AI: pin Tiny/Swift SHA-256; verify on syncInstalledModesMask` | model_catalog.json, ModelFileOps, ModelStorage |
| 4 | `Inbox AI: record LLM_FAILED in diagnostics (no heuristic mask)` | SummaryPipeline, InboxDiagnostics |
| 5 | `Inbox AI: E2E probe match by sourceKey; quality gate in harness` | InboxDebugProbe, adb_inboxai_e2e.py |
| 6 | `Settings: hide Swift+ on 4 GB; download RAM warning; diagnostics toggle` | InboxAiDeviceProfile, InboxAiDownloadController, privacy XML |
| 7 | `QA: production suite harness fixes (network probe, LLM-only tutor slice)` | vendor/bmobile/scripts, tutor/inboxai scripts |

Each commit should be buildable: `m BMobileInboxAi Settings`.
