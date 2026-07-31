# Porting BMobile Inbox AI / Safety Journal to another ROM

This tree is self-contained under `vendor/bmobile/inboxai/` (Soong `BMobileInboxAi`).
It does **not** require BMobile Settings fragments to launch — the journal has a launcher icon and `MAIN`/`LAUNCHER` intent.

## Minimal product include

In your device or product makefile:

```make
$(call inherit-product-if-exists, vendor/bmobile/inboxai/inboxai.mk)
```

Or:

```make
PRODUCT_PACKAGES += BMobileInboxAi
```

Rebuild the module (example):

```text
m BMobileInboxAi
```

## Optional peers

| Piece | Why | Required? |
|-------|-----|-----------|
| `BMobileTutor` + shared llama JNI | On-device LLM for weekly/monthly reviews | No — heuristic reports still work |
| Settings controllers under `packages/apps/Settings` | Deep Settings UI for Inbox toggles | No — use the app’s **More** pages |
| Notification listener grant | Ingest chat/SMS notifications | Yes — user must enable in system Settings |

## Signing / privilege notes

- Default `Android.bp` uses `certificate: "testkey"` and `product_specific: true` (dev-friendly on many Lineage trees).
- For production on another ROM: sign with your platform or a dedicated app key; keep `platform_apis: true` if you rely on privileged APIs / NLS packaging.
- Permissions: SMS read (outgoing SMS observer), contacts (optional starred filter), notification listener, post notifications, exact alarms (scheduled reviews).

## Entry points (ROM-agnostic)

- Launcher: **Safety Journal** (`SafetyJournalActivity`)
- Explicit: `com.bmobile.inboxai.action.OPEN_JOURNAL`
- Pages via extra `page`: `reports`, `more`, `urgent`, `words`, `scope`, `schedule`, `export`, `day`, `about`

Digest / catch-up notifications open the journal app (not `com.android.settings.SubSettings`), so they work without BMobile Settings patches.

## Without Study Helper models

AI review text needs a downloaded GGUF (via Tutor share or Inbox download path). Without a model, journal still records hits/rollups and builds **heuristic** reviews.

## Checklist after flash

1. Open **Safety Journal** from launcher  
2. **More → Schedule** — enable journal  
3. **More → Apps & contacts** — scope messaging apps  
4. Enable notification access for Inbox AI  
5. (Optional) Install / share an LLM model for AI reviews  
