# Nook

A private Android chat app whose friends are AI characters written by the Google Gemini API. They send you friend requests, start out as strangers, and have their own country, clock, sleep, week, mood and memory of you. It can look like Discord, Signal or Telegram.

Nook is written in Kotlin and Jetpack Compose. GitHub builds the APK, so a phone browser is all you need.

Nook is an independent project. It isn't affiliated with Discord, Signal, Telegram, Spotify, YouTube, TikTok, SoundCloud, Reddit, Pinterest, Google or KLIPY.

## Set it up from your phone

Turn on "Desktop site" in your browser menu if GitHub hides a button.

### 1. Make your signing key (once)

Android only installs an update that is signed with the same key as the app you already have. This makes that key.

1. Open the **Actions** tab, choose **Generate Keystore**, then tap **Run workflow**.
2. Type a password with 16 or more letters and numbers. Save it in your password manager. Leave the other fields as they are.
3. When the run is green, open it and download **nook-keystore** under **Artifacts**. Unzip it.
4. Open `nook-keystore-base64.txt` and copy everything in it.
5. Go to **Settings > Secrets and variables > Actions > New repository secret** and add these four:

| Secret | Value |
| --- | --- |
| `ANDROID_KEYSTORE_BASE64` | Everything in the text file |
| `KEYSTORE_PASSWORD` | Your password |
| `KEY_ALIAS` | `nook`, unless you changed it |
| `KEY_PASSWORD` | The same password again |

6. Keep the zip somewhere private. If you lose it and the secrets, you can't update the app without reinstalling it.
7. Delete the **Generate Keystore** run. In a public repository, anyone signed in to GitHub can download the file until it expires after a day. It's encrypted with your password, so make the password a long one.

### 2. Build the app

Open **Actions > Build Android APK** and tap **Run workflow**. Every push to `main` also starts a build.

Without the secrets the build still works, but it uses a temporary key and shows a warning. GitHub can delete that key after 7 days without a build, and then updates stop installing.

### 3. Install it

1. Open the newest green run and download **app-debug** under **Artifacts**. You need to be signed in.
2. Unzip it and open `app-debug.apk`.
3. Allow installs from your browser or file manager if Android asks, then tap **Install**.

If Android says the app conflicts with an existing one, the keys are different. Export a backup in **Data & Backup**, uninstall Nook, install the new APK and choose the backup file on the first screen.

### 4. Add your API keys

Open Nook and go to **Settings > API Keys**.

| Key | What it's for | Where to get it |
| --- | --- | --- |
| Gemini | Needed. Friends can't reply without it. | [aistudio.google.com/apikey](https://aistudio.google.com/apikey) |
| KLIPY | GIFs and stickers | [partner.klipy.com](https://partner.klipy.com) |
| Pexels | Optional photos for new friends, view-once photos in the Signal theme and video messages in the Telegram theme | [pexels.com/api](https://www.pexels.com/api/) |
| Unsplash | Optional, used when there's no Pexels key. Paste the **Access Key**. | [unsplash.com/developers](https://unsplash.com/developers) |

Tap **Check keys** to test them.

## Accounts

The first screen asks you to sign up with an email, a username and a password. Each account has its own friends, chats, memories and items. Go to **Settings > Account** to switch, log out, change your password or delete an account.

- Accounts live on your phone and in your backup file, not on a server. No email is ever sent, and you can't log in on another phone without the backup file.
- Passwords are stored as a salted hash. If you forget yours, you can set a new one after confirming your phone's screen lock.
- API keys are shared by all accounts unless you turn that off in **Settings > Account**.

## Coming from version 3.0

Install 3.1 over it. Nook asks once whether your chats should move into your new account. You can choose **Not now** and do it later.

## Coming from version 2

Install version 3 over version 2 and your chats move over when it first opens. If you have to uninstall first, export a backup before you do. Backups from versions 1 and 2 still import.

## Good to know

- **Backups.** Nook saves everything to `Documents/Nook/nook-backup.json` a few seconds after something changes, and when you leave the app. The file survives an uninstall. A reinstalled app isn't allowed to open it by itself, so Android asks you to pick it once. Its new backups then get a number, like `nook-backup (1).json`. The newest file is always the right one.
- **The backup isn't encrypted.** It holds your chats, the friends' memories and, by default, your API keys. Turn the keys off in **Data & Backup** if other apps on your phone can read your files.
- **Friends text while the app is closed.** Android decides exactly when background work runs, so messages can be late. Battery savers can delay them a lot. If you get none, set Nook's battery use to **Unrestricted** in Android's settings.
- **Notifications.** You can reply or mark a message as read without opening Nook. **Settings > Notifications** can hide what the message says.
- **Privacy.** Your messages, the pictures you send to a chat or put in a story and the friends' notes about you go to Google so Gemini can answer. When you play a voice note, its words go to Google too, and the sound that comes back stays on the phone. Check [Google's terms](https://ai.google.dev/gemini-api/terms) for how free keys are treated.
- **Rate limits.** Free Gemini keys have limits. When the chosen model is busy, Nook tries Flash-Lite. You can turn that off in **API Keys**.
- **The songs, activities, links and stories are made up.** Nothing connects to Spotify, and the only thing that connects to YouTube is Watch Together. The weather and trips friends talk about are made up too, on your phone, from the place and the season.
- **Friends have lives of their own.** Storylines, birthdays, fights and trips go on whether you write or not, and people drift apart a little after about a week without a word. The faint "i" in the corner of a profile shows what's going on.
- **Voice notes are read out by Gemini** the first time you press play. That uses your key, and the free limits for voices are small. The transcript is always there.
- **Calls.** Tap the phone in a chat, or **Call** on a profile. In the Telegram theme it's only on the profile. Calls need a Gemini key, an internet connection and the microphone. Headphones sound best, because a loud speaker can make a friend hear themselves.
- **What happens to a call.** Your voice goes to Google while you talk. Nook never saves the sound. After a call longer than a few seconds, its words go to Gemini once more to make a short summary and a few memories, and then they are thrown away.
- **Calls use your key's limits.** Free keys only allow a certain amount of talking. If Google ends a call, Nook tells you why.
- **Watch Together** is in the Discord theme. During a call, tap the screen button and paste a YouTube link or search on YouTube. The video plays in YouTube's own player, so YouTube sees that you watch it and can show ads. Google also looks at the video for your friend, ten minutes at a time, which uses your key. Private videos and videos that may only be played on YouTube don't work. If Google can't look at one, your friend only knows its title. The video pauses when you leave the call screen.
- **Your year** shows up above your chats in December and January, and in Settings, once you have sent 20 messages in that year. It's counted on your phone from the chats that are still there, so deleted messages don't count. After you've looked at it, your top friend may write to you about it. For that, Gemini is told who it was and how many messages you two wrote.
- **Friends can call you** once you have called one of them yourself. Only close ones do, seldom, and never at night. Turn it off in **Settings > Notifications**. Newer Android versions may only show a small notification until you allow Nook to ring over the lock screen on the same page.
- **Each theme has its own extras.** Super reactions and Watch Together in Discord, disappearing messages and view-once photos in Signal, effects, dice, gifts and video messages in Telegram.
- **Disappearing messages** are deleted from your phone, and from the automatic backup the next time it is saved. Copies you exported yourself keep them. What you wrote has already gone to Google, and a friend can still remember it.
- **Developer Mode.** Tap the version in **Settings > App Info** ten times quickly. It has switches for testing and turns itself off when you close the app. Its test call uses your microphone and sends your voice to Google while the call lasts. Nook doesn't save it.

## Credits

Emoji are [Twemoji](https://github.com/jdecked/twemoji) 17.0.3, licensed under [CC BY 4.0](https://creativecommons.org/licenses/by/4.0/). GIFs and stickers are powered by KLIPY. Photos and videos come from Pexels and Unsplash. The credit is on the profile, or in the menu when you hold a message. The font is Figtree, and its license is in the app's files.

Developers: see [CLAUDE.md](CLAUDE.md) for how the code is laid out.
