# Flashpause — project guide for Claude

## What this is

**Flashpause** (`app.flashpause`) is a personal Android app (Kotlin + Jetpack Compose) that intercepts distracting apps and websites and requires the user to complete a spaced-repetition study session (flashcards + multiple-choice) before granting access. It can also run as a pure flashcard app with protection turned off.

The long-term vision is a **flashcard marketplace**: a backend where any user can publish decks, subscribe to others', and have their FSRS study progress synced to the cloud.

## Repo layout

```
flashpause/
├── android/          Kotlin + Jetpack Compose app (minSdk 29, targetSdk 35)
├── content/          Git submodule — deck JSON for EN/ES/DE (private repo)
├── content-fr/       Git submodule — deck JSON for FR (private repo)
├── backend/          NestJS API — to be created (Sprint 0)
├── landing/          Future web landing page — to be created later
└── CLAUDE.md         ← this file
```

## Android app

**Internal package:** `app.momentmal` (not yet renamed in source; display name and bundle ID are Flashpause / app.flashpause)
**Key modules:** `blocker/` (AccessibilityService), `session/` (card engine), `srs/` (FSRS v5/6), `content/` (JSON parser + GitHub sync), `data/` (Room), `stats/`, `backup/`, `ui/`

**UI languages:** English (default), German, Spanish, French, Portuguese
**Themes:** dark/light + 5 accent colours
**Distribution:** APK sideload only (no Play Store)

### Modes
- **Full mode** (default): intercepts blocked apps/sites, forces study sessions
- **Flashcard-only mode**: protection and notifications are optional; app works as a pure SRS study tool

### FSRS sync principle
FSRS is deterministic. `review_log` (append-only events) is the source of truth; `card_state` is derived. The Android app runs FSRS on-device, batches review events, and flushes them to the backend after each session. No per-swipe API call.

## Backend (to build — NestJS + PostgreSQL)

**Stack:** Node.js 22 LTS + TypeScript, NestJS, Prisma, PostgreSQL 16, Google OAuth2, Docker, Kubernetes

**Roles:** `user` (create/publish decks, subscribe, study) | `admin` (Monica only — bulk-import Claude-generated decks via privileged endpoint)

**Images:** Cards support images on front, back, and quiz options/questions. Images are stored in object storage (R2/S3); the backend issues pre-signed upload URLs; card content JSONB stores the resulting public URL.

See `/Users/monicahyperspace/.claude/plans/i-want-to-create-goofy-hearth.md` for the full roadmap.

## Content format

Decks are JSON files with a `manifest.json` index. Cards have `id`, `type`, `stufe` (1–3), `tags`, `directions`, and type-specific fields (`nomen`, `verb`, `konzept`, etc.) in `en`/`es` bilingual blocks. User-created cards follow the same schema. See `content/SCHEMA.md`.

## Conventions

- Kotlin: Jetpack Compose, Material 3, coroutines, Hilt DI, Room, DataStore
- Backend: NestJS modules/controllers/services, Prisma migrations (SQL reviewed before applying), Vitest tests
- Never commit secrets — use environment variables and EncryptedSharedPreferences on Android
- Monica designs schemas and API contracts first; Claude reviews — not the other way around
