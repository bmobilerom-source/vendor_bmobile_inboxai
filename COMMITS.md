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

Each commit should be buildable: `m BMobileInboxAi Settings`.
