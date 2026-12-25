# Nook

Native Android chat app, DM and small groups only. Every friend is a character written by Gemini. Kotlin, Jetpack Compose (Material 3), Room, DataStore, WorkManager, OkHttp, kotlinx.serialization, Coil 3. The owner works only from a phone, so everything has to build in GitHub Actions and every instruction has to work in a mobile browser.

## Commands

```bash
./gradlew testDebugUnitTest                                   # all tests, no device needed
./gradlew testDebugUnitTest --tests '*Shots' -Proborazzi.test.record=true   # screenshots to app/build/shots
./gradlew assembleDebug                                       # app/build/outputs/apk/debug/app-debug.apk
```

The `debug` build is the one people install. It is shrunk with R8 and not debuggable.

## Layout

`app/src/main/kotlin/app/nookdm/chat/`

| Path | What it holds |
| --- | --- |
| `NookApp.kt` | `Graph`, the hand-made dependency graph, and the glue between engine, sounds and notifications |
| `data/` | Room entities and DAOs, `Repo` (StateFlows over everything), preferences, key encryption, `Backup` and `Legacy` (v1 and v2 import) |
| `engine/` | `World` (personas and countries), `Life` (sleep, week, mood, energy, presence), `Prompts`, `ChatEngine` (when and how someone answers), `Social` (requests, groups, gifts), text parsing, `Catalog` (store) |
| `net/` | Gemini, KLIPY, Pexels, Unsplash. `Hosts` lets tests use a local server |
| `backup/` | Automatic copy through MediaStore, v2 WebView import |
| `audio/` | Sound packs made from PCM with `AudioTrack` |
| `work/` | `LifeWorker`, scheduling, notifications |
| `ui/` | Compose. `Skin.kt` has colors and shapes per theme; each screen has the layouts |

`app/src/main/assets/`: `personas.json`, `world.json`, `emoji.json`. Room schemas are in `app/schemas` and are committed.

## Rules

- **Release.** Raise `versionName` in `app/build.gradle.kts` and add the same version to the top of `Changelog.kt`, or the "What's new" popup won't open. A test checks this. `versionCode` is `30000 + BUILD_NUMBER`.
- **Database.** Changing an entity needs a new version and a migration. Never use destructive migration: these are somebody's chats.
- **Backups.** Everything people make must be in `Backup`. Old formats must keep importing. Nothing in a file is trusted: `checked()` cleans it.
- **Auto-backup** goes to `Documents/Nook/nook-backup.json` through MediaStore, debounced, and on `ON_STOP`. After a reinstall Android hides the old file from the app, so the first screen offers a file picker.
- **Signing.** The key lives in the secrets `ANDROID_KEYSTORE_BASE64`, `KEYSTORE_PASSWORD`, `KEY_ALIAS`, `KEY_PASSWORD`. Never change `applicationId` or how the key is loaded: updates would stop installing. The repository is public, so never commit or print a key or password.
- **WorkManager** starts on demand (`Configuration.Provider`); its startup initializer is removed in the manifest.
- **minSdk 26** without desugaring. Don't use newer Java APIs.

## Themes

Seven themes, and each is a full layout, not a palette: navigation, top bar, list rows, bubbles and tails, read marks, composer, settings and profile all differ. A new screen or element needs a decision for each of `discord`, `whatsapp`, `telegram`, `signal`, `imessage`, `slack` and `lantern`. Lantern is the original one: chats glow when they are new and cool down as they age. Run the screenshot tests and look at all seven after a UI change.

Don't make claims a theme's app makes but Nook can't keep, such as encryption.

## Emoji, GIFs and pictures

- Emoji are Twemoji 17.0.3 from the jsDelivr CDN, everywhere, including reactions, bios and statuses. Keep the CC BY 4.0 credit.
- GIFs and stickers are KLIPY. Keep the "Powered by KLIPY" credit and the states for a missing key, no results and no connection.
- Links with custom text only work in the app's own copy, never in chat messages.

## Friends

- Nobody can edit a friend. People can give a nickname, mute, block, gift and remove.
- Trust goes Stranger, Acquaintance, Friend, Close Friend, over days.
- The faint "i" in the corner of a profile opens the dossier, with everything hidden about that friend. Keep it easy to miss. Anything new that is hidden about a friend belongs there.
- All characters are adults, flirting is never explicit, and the crisis rule in the prompt stays.

### No AI tells

The point of the app is that friends feel like people. In prompts, personas and parsing:

- No assistant phrases, no "how can I help", no summing up, no advice nobody asked for.
- No em dashes, no lists, no headings, no bold used for emphasis, no perfect grammar unless the character types that way.
- Not every message ends in a question. Short, dry or no answers are fine.
- Each character has a fixed way of typing. Parsing enforces it, so it can't drift.
- Moods and conditions show in how someone writes. They never announce them.
- They can be wrong, forget, change the subject, leave you on read and be busy.
- What they say has to match their clock, week, activity and memory. The state comes from `Life`, never from the model.
- Reply markup: `|||` splits bubbles, `[REACT:emoji]` reacts, `[VOICE: ...]` is a voice note.

## Text in the app

Short, plain and in sentence case. No em dashes. Say what happened and what to do next.
