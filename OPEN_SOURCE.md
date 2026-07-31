# Open Source Components — BMobile Inbox AI

| Component | License | Use |
|-----------|---------|-----|
| llama.cpp | MIT | On-device GGUF inference (shared JNI with BMobile Tutor) |
| AndroidX AppCompat | Apache 2.0 | UI resources |
| ShareButton (animation pattern) | Apache 2.0 | Expand/collapse card UX inspiration |
| LineageOS / AOSP platform APIs | Apache 2.0 | System integration |

Inbox AI does not bundle model weights in the ROM image. Verified models are
downloaded on demand when the user taps **Download verified model** in Settings.

Heuristic summarization (no model installed) runs entirely offline without network.
