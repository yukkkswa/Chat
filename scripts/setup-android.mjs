// Runs after `npx cap add android`. Patches the generated project with the
// permissions, launcher icon, notification icon and dark splash screen.
// Safe to run more than once.
import { existsSync, mkdirSync, readFileSync, readdirSync, rmSync, writeFileSync } from "node:fs";
import { dirname, join } from "node:path";

const APP = join("android", "app");
const MAIN = join(APP, "src", "main");
const RES = join(MAIN, "res");

if (!existsSync(MAIN)) {
  console.error("No android/ project found. Run `npx cap add android` first.");
  process.exit(1);
}

const write = (path, text) => {
  mkdirSync(dirname(path), { recursive: true });
  writeFileSync(path, text.trimStart());
};

/* ---------- permissions ---------- */
const manifestPath = join(MAIN, "AndroidManifest.xml");
let manifest = readFileSync(manifestPath, "utf8");
for (const name of ["INTERNET", "ACCESS_NETWORK_STATE", "POST_NOTIFICATIONS", "RECEIVE_BOOT_COMPLETED", "WAKE_LOCK", "VIBRATE"]) {
  if (!manifest.includes(`android.permission.${name}"`)) {
    manifest = manifest.replace("</manifest>", `    <uses-permission android:name="android.permission.${name}" />\n</manifest>`);
  }
}
writeFileSync(manifestPath, manifest);

/* ---------- dark splash and window background ---------- */
write(join(RES, "values", "nook_colors.xml"), `
<?xml version="1.0" encoding="utf-8"?>
<resources>
    <color name="nook_background">#1E1F22</color>
    <color name="nook_blurple">#5865F2</color>
</resources>
`);

for (const dir of readdirSync(RES)) {
  if (dir.startsWith("drawable")) rmSync(join(RES, dir, "splash.png"), { force: true });
}
write(join(RES, "drawable", "splash.xml"), `
<?xml version="1.0" encoding="utf-8"?>
<layer-list xmlns:android="http://schemas.android.com/apk/res/android">
    <item android:drawable="@color/nook_background" />
</layer-list>
`);

const stylesPath = join(RES, "values", "styles.xml");
let styles = readFileSync(stylesPath, "utf8");
if (!styles.includes("windowSplashScreenBackground")) {
  styles = styles
    .replace(
      /(<style name="AppTheme.NoActionBarLaunch"[^>]*>)/,
      `$1
        <item name="windowSplashScreenBackground">@color/nook_background</item>
        <item name="windowSplashScreenAnimatedIcon">@drawable/ic_nook_foreground</item>
        <item name="postSplashScreenTheme">@style/AppTheme.NoActionBar</item>`
    )
    .replace(
      /(<style name="AppTheme.NoActionBar"[^>]*>)/,
      `$1
        <item name="android:windowBackground">@color/nook_background</item>`
    );
  writeFileSync(stylesPath, styles);
}

/* ---------- icons ---------- */
const BUBBLE =
  "M40,34 h28 a12,12 0 0 1 12,12 v14 a12,12 0 0 1 -12,12 h-14 l-11,9 c-1.2,1 -3,0.1 -3,-1.5 v-7.5 a12,12 0 0 1 -12,-12 v-14 a12,12 0 0 1 12,-12 z";
const EYES = "M46,48 a4,5 0 1 0 0.01,0 z M62,48 a4,5 0 1 0 0.01,0 z";

write(join(RES, "drawable", "ic_nook_foreground.xml"), `
<?xml version="1.0" encoding="utf-8"?>
<vector xmlns:android="http://schemas.android.com/apk/res/android"
    android:width="108dp" android:height="108dp"
    android:viewportWidth="108" android:viewportHeight="108">
    <path android:fillColor="#FFFFFF" android:pathData="${BUBBLE}" />
    <path android:fillColor="#5865F2" android:pathData="${EYES}" />
</vector>
`);

write(join(RES, "drawable", "ic_stat_nook.xml"), `
<?xml version="1.0" encoding="utf-8"?>
<vector xmlns:android="http://schemas.android.com/apk/res/android"
    android:width="24dp" android:height="24dp"
    android:viewportWidth="64" android:viewportHeight="64">
    <group android:translateX="-22" android:translateY="-25">
        <path android:fillColor="#FFFFFF" android:fillType="evenOdd" android:pathData="${BUBBLE} ${EYES}" />
    </group>
</vector>
`);

for (const name of ["ic_launcher", "ic_launcher_round"]) {
  write(join(RES, "mipmap-anydpi-v26", `${name}.xml`), `
<?xml version="1.0" encoding="utf-8"?>
<adaptive-icon xmlns:android="http://schemas.android.com/apk/res/android">
    <background android:drawable="@color/nook_blurple" />
    <foreground android:drawable="@drawable/ic_nook_foreground" />
    <monochrome android:drawable="@drawable/ic_nook_foreground" />
</adaptive-icon>
`);
}

/* ---------- version ---------- */
const gradlePath = join(APP, "build.gradle");
const { version } = JSON.parse(readFileSync("package.json", "utf8"));
const build = Number.parseInt(process.env.BUILD_NUMBER ?? "", 10);
let gradle = readFileSync(gradlePath, "utf8");
gradle = gradle.replace(/versionName "[^"]*"/, `versionName "${version}"`);
if (Number.isInteger(build) && build > 0) gradle = gradle.replace(/versionCode \d+/, `versionCode ${build}`);
writeFileSync(gradlePath, gradle);

console.log("Android project configured.");
