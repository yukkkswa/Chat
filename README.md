# Nook

A private Android chat app that looks like Discord, or like WhatsApp, Telegram, Signal, iMessage, Slack or its own Lantern theme. Your friends are AI characters written by the Google Gemini API. They send you friend requests, start out as strangers, and have their own country, clock, sleep, mood and memory of you. GitHub builds the APK for you, so you don't need Android Studio or a computer.

Nook is an independent project. It isn't affiliated with Discord, WhatsApp, Telegram, Signal, Apple, Slack, Google or KLIPY.

## Get the app on your phone

### 1. Put the files on GitHub

If this repository is already on GitHub, skip to step 2.

**From a phone browser**

1. Go to [github.com/new](https://github.com/new) and create an empty repository. Private is fine.
2. Tap **uploading an existing file**, then pick the files in this project. Turn on "Desktop site" in your browser menu if you don't see the link.
3. Phones often drop folders when uploading. For the files listed below, use **Add file > Create new file** instead. Type the full path as the name, because each `/` makes a folder, then paste the contents:
   - `.github/workflows/build.yml`
   - `scripts/setup-android.mjs`
   - `www/index.html`
4. Commit to the `main` branch.

**From a computer**

```bash
git remote add origin https://github.com/YOUR_NAME/YOUR_REPO.git
git push -u origin HEAD:main
```

### 2. Let GitHub build it

Every push to `main` starts a build. To start one yourself, open the **Actions** tab, choose **Build Android APK**, then tap **Run workflow**.

### 3. Download and install

1. In the **Actions** tab, open the newest run with a green tick.
2. Under **Artifacts**, tap **app-debug**. You need to be signed in to GitHub.
3. Unzip the download and open `app-debug.apk`.
4. Android will ask you to allow installs from your browser or file manager. Allow it, then tap **Install**.

### 4. Add your keys

Open Nook, then go to **You > API Keys**.

| Key | What it's for | Where to get it |
| --- | --- | --- |
| Gemini | Required. Friends can't reply without it. | [aistudio.google.com/apikey](https://aistudio.google.com/apikey) |
| KLIPY | GIFs and stickers | [partner.klipy.com](https://partner.klipy.com) |
| Pexels | Optional photos for new friends' profiles | [pexels.com/api](https://www.pexels.com/api/) |
| Unsplash | Optional, used when there's no Pexels key. Paste the **Access Key**. | [unsplash.com/developers](https://unsplash.com/developers) |

Tap **Check keys** to test them. Each key shows whether it's working. Keys are stored on your phone, unencrypted, in the app's private storage, and are only sent to the service they belong to.

## How friends work

- **Requests.** Up to two people a day send you a request, rolled when you first open the app that day. The first time, at least one always arrives. Accept or ignore them in the **Requests** tab. You can have 10 friends.
- **They aren't editable.** Nobody can change a friend's name, picture, bio or personality. You can gift them store items.
- **Strangers first.** A new friend knows nothing about you, and the app never tells them your display name or bio. In group chats they see your username. They get closer over days of chatting.
- **They sleep.** If someone is asleep in their time zone, your message waits until they wake up. Their profile shows their local time.
- **Groups.** With two or more friends, tap the round button on Home to make a group. Now and then a friend adds you to one.

## Good to know

- **Friends texting first.** Android stops background timers, so friends can't write while the app is closed. Nook schedules one notification for whoever is due next, and the message is written when you open the app.
- **Privacy.** Your messages, the photos you upload to a chat and the friend's notes about you go to Google so Gemini can reply. Check [Google's terms](https://ai.google.dev/gemini-api/terms) for how free-tier data is used.
- **Rate limits.** Free Gemini keys have limits. When the chosen model is busy, Nook tries Flash-Lite. You can turn that off in **API Keys**. New requests, group chats, memories and the friends' own stories use a few extra calls.
- **Updating.** Builds share a signing key kept in GitHub's cache, so a new APK normally installs over the old one. GitHub deletes caches that go unused for 7 days. If Android then says the app conflicts with an existing one, export a backup, uninstall, install the new APK and import the backup.
- **Backups.** Go to **You > Data & Backup**. On Android the file is saved to `Documents/Nook`, and the share sheet lets you send it elsewhere. The file isn't encrypted, and it includes chats and hidden memories. Version 1 backups still import.

## Files

```
.github/workflows/build.yml   Builds the APK
.gitignore
README.md
capacitor.config.json         App name, ID and dark background
package.json
package-lock.json
scripts/setup-android.mjs     Adds permissions, icon and dark splash
www/index.html                The whole app
```

The `android/` folder is created fresh during each build, so it isn't in the repository.

## Making changes

Everything is in `www/index.html`. Open it in a desktop browser to try it out.

To show the "What's new" popup again after an update, raise `APP_VERSION`, add a matching entry to `CHANGELOG`, and set the same version in `package.json`.

To build locally you need Node.js 24, Java 21 and the Android SDK:

```bash
npm install
npx cap add android
node scripts/setup-android.mjs
npx cap sync android
cd android && ./gradlew assembleDebug
```
