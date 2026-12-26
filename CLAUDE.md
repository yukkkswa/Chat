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
| `data/` | Room entities and DAOs, `Repo` (StateFlows over the account that is logged in), `Auth` (`AuthRepository`, accounts, password hashing), preferences, key encryption, `Backup` and `Legacy` (v1 and v2 import) |
| `engine/` | `World` (personas and countries), `Life` (sleep, week, mood, energy, presence), `Own` (storylines, trips, birthdays, weather) and `Circle` (fights and plans between friends), `Habits` (what friends notice, words that rub off), `Prompts`, `ChatEngine` (when and how someone answers), `Social` (requests, groups, gifts), text parsing, `Catalog` (store), `Dev` (Developer Mode state), `Calls` (who picks up, who calls, what a call leaves behind), `Talk` (one voice call with the Live API), `Stories`, `Watch` (what a friend says about a video you watch together), `Recap` (a year in numbers), `Extras` (what only one theme has: timers, effects, dice, gifts) |
| `net/` | Gemini, its Live API for calls (`LiveSocket`), its voices (`Speech`), KLIPY, Pexels, Unsplash, `Cinema` (asks YouTube for a title and Gemini what happens in a video), `Reels` (keeps the clips of video messages in the cache). `Hosts` lets tests use a local server |
| `backup/` | Automatic copy through MediaStore, v2 WebView import |
| `audio/` | Sound packs made from PCM with `AudioTrack`, `CallAudio` (microphone and speaker of a call) and `VoiceNotes` (makes, caches and plays them) |
| `work/` | `LifeWorker`, scheduling, notifications and their buttons, `CallService` (keeps a call going in the background) |
| `ui/` | Compose. `Skin.kt` has colors and shapes per theme; each screen has the layouts. `AuthFlow.kt` is sign up and log in, `AccountPage.kt` and `DevPage.kt` are settings pages, `PollView.kt` and `StoryViews.kt` draw those per theme, `ExtraViews.kt` draws what only one theme has, `CallViews.kt` has the call screens, chat entries and call lists, `WatchViews.kt` the YouTube player and picker, `RecapViews.kt` the look back at a year |

`app/src/main/assets/`: `personas.json`, `world.json`, `emoji.json`. Room schemas are in `app/schemas` and are committed.

## Rules

- **Release.** Raise `versionName` in `app/build.gradle.kts` and add the same version to the top of `Changelog.kt`, or the "What's new" popup won't open. A test checks this. `versionCode` is `30000 + BUILD_NUMBER`.
- **Database.** Changing an entity needs a new version and a migration. Never use destructive migration: these are somebody's chats. `UpgradeTest` opens a real old database.
- **Backups.** Everything people make must be in `Backup`. Old formats must keep importing. Nothing in a file is trusted: `checked()` cleans it. Format 5 has one `AccountData` per account plus the account records, with salted hashes only.
- **Auto-backup** goes to `Documents/Nook/nook-backup.json` through MediaStore, debounced, and on `ON_STOP`. After a reinstall Android hides the old file from the app, so the first screen offers a file picker.
- **Signing.** The key lives in the secrets `ANDROID_KEYSTORE_BASE64`, `KEYSTORE_PASSWORD`, `KEY_ALIAS`, `KEY_PASSWORD`. Never change `applicationId` or how the key is loaded: updates would stop installing. The repository is public, so never commit or print a key or password.
- **WorkManager** starts on demand (`Configuration.Provider`); its startup initializer is removed in the manifest.
- **minSdk 26** without desugaring. Don't use newer Java APIs.

## Accounts

- The UI only talks to the `AuthRepository` interface. The one we have is local: accounts in the Room table `accounts`, the session ID in DataStore, passwords hashed with `PBKDF2WithHmacSHA256` and a random salt per account. A cloud backend replaces that class and nothing else.
- Every row that belongs to somebody has an `accountId`, and queries that list things filter on it. A new table or list needs it too. `AppTest` checks that two accounts never see each other's data.
- `GUEST` is the world from before accounts, or for people who tapped "Not now". Signing up can claim it. Never wipe it.
- API keys are shared by all accounts unless the person turns that off.
- Accounts exist on this phone only. Don't write text that suggests a server, a sent email or syncing.
- Never log or store a password, or put one in a backup.

## Developer Mode

- Ten quick taps on the version in App Info unlock it, with a countdown from tap six.
- Its state is `Dev`, in memory only. Never save any of it to Room, DataStore or a backup. It ends when the app closes.
- The engine asks `Dev` (`pace`, `awake`, `noLeftOnRead`, `boost` and so on), so with it off all normal rules apply. New switches go there and on `DevPage`.
- It's the only place where a person can change a friend's tier, mood or energy.
- The log keeps the last requests to Gemini and never an API key.

## Notifications

- A message in the open chat only plays its sound. Any other chat shows a banner, or a notification when the app is closed. A banner leaves when its chat opens.
- A notification carries its `accountId`. Its buttons do nothing when another account is logged in.
- "Hide message text" is applied once, in `ChatEngine.receive`, so new places that show a message get it for free. Never put a person's own reply in a notification while it is on.

## Calls

- `Calls` runs the one call there can be, on the chats' own thread. `Talk` is the connection: it moves to a new one before Google closes the old one, and falls back to a shorter setup and an older model. `Line` is what both need from the phone, so tests pass a pretend one.
- `answers` decides who picks up and `wantsToCall` who calls. Both are pure functions. Friends only call after a call of your own has worked (`Device.talked`), at most every two days and never at night.
- A call is a message with `Media.CALL`: the sender is the caller, `kind` how it ended, `w` the seconds and `by` a one-line gist, which is hidden and only shown in the dossier. What was said is never saved, only the gist and memories. The test call in Developer Mode saves nothing at all.
- The microphone is asked for when a call starts. It may stay on in the background only behind `CallService` and its notification. Without the service a call ends when the app is left.
- Only the call shows over a locked screen. Leaving it asks to unlock first.
- Discord has the phone in the chat and a line per call, Signal the same plus a Calls tab, Telegram the phone on the profile, a bubble per call and Recent Calls in settings. No video button and no claim about encryption.
- The Live API takes the key in the address, so never log or show that address.
- A friend keeps one voice, from `voiceFor`.

## Watch Together

- Discord only (`watchIn`), inside a live call. `Calls.watch` starts a video and `Ongoing.film` is what's on.
- Only IDs that `videoIn` found are ever put into the page or a request. The page is YouTube's own player with its controls and logo, loaded with the `applicationId` as its address, which YouTube asks for. Never block its ads, cover it, or take the video from anywhere else. The app reads from the page, the page can't call the app.
- `Cinema.notes` has Gemini look at the same link in pieces of `PIECE` seconds, only when they're needed. `Reel` picks what is worth a remark. If that fails they know the title only and say so (`Eyes.BLIND`), they never invent what's in a video.
- While it plays, `Talk.calm` stops them from minding silence and keeps the speaker's sound out of the microphone.
- `Media.CALL` keeps how many videos there were in `h`.

## The look back at a year

- Offered in December for that year and in January for the last one (`recapYear`), from `RECAP_MIN` messages on. All three themes have it because the owner asked for it, although none of the real apps does. Each has its own look.
- `recapOf` is a pure function over the messages of one account. It says nothing about streaks and never nags. Nothing it finds is saved, only `Prefs.recap`, the last year that was opened or put away.

## Voice notes, polls and stories

- A voice note is only words until someone presses play. Then `Speech` makes the sound and `VoiceNotes` keeps it in the cache, never in Room or a backup. Don't make sound ahead of time, it uses up the free limit.
- `pollsIn` decides where polls can be made: every chat in Discord, groups only in Signal and Telegram. A poll that exists shows in every theme.
- Friends vote with `[VOTE:n]` in an answer. Whoever stays silent votes later in `ChatEngine.tally`.
- Stories exist only for `STORY_THEMES`, so never in Discord: not shown, not posted, not mentioned in a prompt. They are gone after a day.
- When a friend posts, sees a story or changes their picture comes from `hash` and dates, so it doesn't matter how often the app wakes up.
- A reply to a story quotes it with the ID `story:<id>`.

## What only one theme has

- `Extras.kt` says who has what: `burstsIn` and, in `Watch.kt`, `watchIn` (Discord), `timersIn` and `onceIn` (Signal), `playIn` and `effectsIn` (Telegram). New ones are made only in that theme. What is already in a chat shows in every theme.
- **Timers.** `Message.lasts` is how long, `goneAt` when it's over. Your own start when sent, theirs when read. `ChatEngine.fade` really deletes them, also in `sweep`. `echo` keeps them in memory only, so a friend doesn't lose the thread. Friends never turn a timer on: it would delete the person's chats.
- **View-once.** `Media.once` is `SEALED` or `OPENED`. Gemini gets the photo with one answer, then `opened` deletes the file and the address. `isPicture` is false for these, so they never land in a media grid.
- **Dice** are rolled by `toss` before Gemini is asked, so nobody can cheat. Prompts only say what came out.
- **Gifts** (`PRESENT`) are messages, and the shelf on a profile is a query over them. Store items stay `GIFT`.
- **Video messages** are a Pexels clip with the friend's voice from `VoiceNotes`. Only `okFilm` addresses are ever loaded. Without a Pexels key friends don't send them.
- A new media type also needs `previewOf`, `Prompts.note`, `Body` and `Backup.checked()`, which drops what it doesn't know.
- `Ui.fly` sends emoji across the screen. `Ui.first` makes sure something plays once.
- A dialog sets its own width (`STEADY` in `Sheets.kt`). With Android's default width an emoji at the end of a line makes it lay itself out forever.

## Themes

Three themes, and each is a full layout, not a palette: navigation, top bar, list rows, bubbles and tails, read marks, composer, settings and profile all differ. A new screen or element needs a decision for each of `discord`, `signal` and `telegram`. A removed or unknown theme in an old file becomes `discord`. Run the screenshot tests and look at all three after a UI change.

Don't make claims a theme's app makes but Nook can't keep, such as encryption.

## Icon

A yellow (`#FFD21F`) watcher on black (`#0B0B0D`), one shape with two holes for eyes. `ic_nook_foreground` is the launcher, splash and first screen, `ic_stat_nook` the status bar. Two colors only.

## Emoji, GIFs and pictures

- Emoji are Twemoji 17.0.3 from the jsDelivr CDN, everywhere, including reactions, bios and statuses. Keep the CC BY 4.0 credit.
- GIFs and stickers are KLIPY. Keep the "Powered by KLIPY" credit and the states for a missing key, no results and no connection.
- Links with custom text only work in the app's own copy, never in chat messages.

## Friends

- Nobody can edit a friend, except in Developer Mode. People can give a nickname, mute, block, gift and remove.
- Trust goes Stranger, Acquaintance, Friend, Close Friend, over days. After `DRIFT_AFTER` quiet days it slowly falls again, but never back to Stranger.
- The faint "i" in the corner of a profile opens the dossier, with everything hidden about that friend. Keep it easy to miss. Anything new that is hidden about a friend belongs there.
- `Own` and `Circle` work everything out from IDs and dates and store nothing, so both sides of a fight agree and it never matters how often the app wakes up. Their texts are in `world.json`. Tests set `Own.still` to switch them off, and `Scene` in Developer Mode switches single things on.
- On a trip a friend is in another time zone. Use `zoneAt(ts)` or `local(ts)`, never `tz`, for what their clock says.
- The weather is invented. Whoever lives in the phone's own time zone only gets the season, because the real window would prove them wrong.
- Words that rubbed off are memories of the kind `SLANG`. A plan with a group's ID is something that group agreed on.
- Old messages come back through `oldLine`, which leaves out anything heavy, serious or private. Keep it that way.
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
- Thinking never reaches a chat: `Net` drops thought parts and leaked tags, and gives a slow model a time limit before Flash-Lite takes over. Typing dots are cleared in `finally`.
- Reply markup: `|||` splits bubbles, `[REACT:emoji]` reacts, `[VOICE: ...]` is a voice note, `[VOTE:n]` votes, `[POLL: question | a | b]` is a poll.

## Text in the app

Short, plain and in sentence case. No em dashes. Say what happened and what to do next.
