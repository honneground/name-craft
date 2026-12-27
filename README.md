# Name Craft

**Name Craft** is a fast, offline-first, cross-platform batch file renamer built with **Kotlin** and **Compose Multiplatform**.

It combines a low-friction **Simple** mode for everyday renames with a composable **Advanced** rule pipeline, real-time character-level diff previews, proactive conflict detection, and a safe two-phase execution engine with one-click **Undo**.

![Name Craft renaming photos, with the old and new names side by side](docs/screenshot.png)

- **In the browser**: https://honneground.github.io/name-craft/ (renames files in your own folders in Chrome and Edge on a computer; other browsers can only try the sample files)
- **Windows, macOS, Linux and Android**: download it from the [latest release](https://github.com/honneground/name-craft/releases/latest), which also tells which file is the right one and what to do about the warnings at the first start.

## Features

- **Simple & Advanced Modes**
  - One switch above the rules changes between the two.
  - **Simple Mode** (default): a whole new name, Find & Replace, Prefix / Suffix, Numbering, and Case / Clean on a single clean view.
  - **Advanced Mode**: Reorderable, toggleable, collapsible rule pipeline supporting:
    - Replace (case sensitivity, first-only or all, multiple pairs in one pass so two words can swap places)
    - Regex (capture groups `$1`, `$2`, live syntax validation)
    - Insert (prefix, suffix, or specific character index, with [template tokens](#template-tokens))
    - Remove (first or last N, index range, word, brackets, characters by type or by hand, everything before or after a match, or the whole name)
    - Case (`lower`, `UPPER`, `Title Case`, `Sentence`, with exceptions such as `iPhone` or `USA`)
    - Numbering (start, step, zero-padding, separator, before, after or inside the name, as digits, letters or Roman numerals, through the whole list or starting over in each folder)
    - Extension (keep, lowercase, uppercase, replace)
    - Trim / Clean (trim whitespace, collapse spaces, replace illegal characters, remove accents from Latin letters)
    - Only a part (choose positions or the text between two markers for the following rules, then choose Whole name to end the selection)
    - [JavaScript](#javascript-rule) for short expressions and conditions
  - **Presets**: Save, load, rename, delete, and import/export rule pipelines as JSON.
- **Every Item Under Control**
  - Uncheck items to leave them out; they keep their name and take no number.
  - Double-click a row, or use its menu, to type one new name by hand.
  - **Paste a list of names**: one per line in the order shown, or old and new names in two columns, as copied from a spreadsheet.
  - **Arrange by hand**: drag rows into the order in which they are numbered.
- **Real-Time Diff Preview & Validation**
  - Side-by-side `Current name → New name` with character-level insertion and deletion highlights.
  - `Changes only` toggle to focus strictly on modified entries, and one click to show only items with issues.
  - Blocks execution automatically on duplicate target names, collisions with unselected siblings, empty or overlong names, illegal characters, trailing dots/spaces, and Windows reserved names (`CON`, `NUL`, `COM1`–`COM9`, `LPT1`–`LPT9`).
  - Non-blocking warnings for long paths, extension changes, and files that lack a detail the rules ask for.
- **Safe Two-Phase Rename & Undo**
  - Never replaces an existing file, even one that appeared after the preview was made.
  - Mutual swaps (`a.jpg ↔ b.jpg`) and case-only renames (`Photo.JPG → photo.jpg`) go through a unique temporary name; everything else is renamed directly.
  - Journals each step on desktop and Android. If the app is killed halfway, the next start offers to restore the original names.
  - Closing the desktop window during a rename waits for the batch to finish.
  - Rules rest after a rename until you change them or press **Apply again**, so a double click cannot add the same prefix twice.
  - Processes directories deepest-first when renaming and shallowest-first when rolling back.
  - Automatically stores recent `{ oldRef, newRef }` mappings for one-click **Undo**, skipping items moved or deleted externally. Items that could not be restored can be retried.
  - Detailed **Activity Log** with one-click copy.
- **Keyboard Shortcuts (Desktop)**: `Ctrl+O` open folder, `Ctrl+Enter` rename, `Ctrl+Shift+Z` undo the last rename, `Ctrl+,` settings, `Ctrl+=` / `Ctrl+-` / `Ctrl+0` interface size (`⌘` on macOS).
- **Appearance and Settings**, each with a button of its own (applied immediately and kept between sessions)
  - Both open beside the file list, which shows every change right away.
  - **Appearance**: light, dark or system theme and eight color palettes, or any color of your own; backgrounds and text follow and stay readable. Interface size (80% to 150%), spacing, corners, dark style, background tint and contrast are under **Fine-tuning**.
  - **Appearance, file list**: how changed text is marked and in which colors (including a color-blind friendly pair), fixed-width names, icons, grid lines, row shading, columns, and size and date formats.
  - **Settings, renaming**: stop on taken names or add a number in one of several formats, continue numbering across batches, keep matching files such as `shot.raw`, `shot.jpg` and `shot.jpg.json` together under one name and number, ask before renaming, and undo history length.
  - **Settings, order**: by name, modified, created or taken date, size or type. The order also decides the numbering.
  - **Settings, general**: reopen the last folder, keep rules between sessions, remember the window size, keep the window on top and add a [folder menu](#opening-folders-from-the-desktop).
  - **Settings, advanced**: opens made-up sample files to try the rules on, without touching your own. These are off until you switch them on:
    - Copy or move the files to another folder under their new names, on every platform. Under **Subfolders there**, choose **Same as here** to keep the folder structure or **New** to build it from a template. Try `{exif_date:yyyy}/{exif_date:MM}` for year and month or `{ext}/{name:1}` for type and initial. **This folder** sorts files in place. The folder template uses the new name. Preview shows each destination, and Undo removes newly created folders once empty.
    - A transfer can be paused, and goes on by itself where it stopped: after the app was closed, a crash, a power cut or a restart of the device. In a browser it may first ask for the folder again. Every file is written under a temporary name, compared with its original byte by byte, and only then named; a moved original is deleted last. Within one drive the desktop and Android versions move files directly.
    - On Android it runs in the background, with its progress and a Pause button in a notification. If Android ends the app or the device restarts, it goes on without being opened; only after a *Force stop* it waits for that.
    - On Windows, macOS and Linux: change the modified date (date taken, date in the name, a fixed one, or a shift by hours), read-only, and on Windows the created date and the hidden attribute. Undo brings them back.
- **Look Inside**
  - A click on a file shows its picture or its text beside the list, with its size, dates and dimensions. It pushes in from the right and narrows the list; on a phone it covers it. A second click or Escape closes it, a double click edits the new name.
- **Scope Control**
  - Recursive **Subfolders** scanning with progress reporting and cancellation.
  - **Hidden** file toggle (off by default).
  - **Target** filter (`Files`, `Folders`, or `Both`).
  - Real-time **Filter** supporting keywords, wildcards (`IMG_*.jpg`), comma-separated extensions (`.jpg, .png`), exclusions (`!draft`), length including the extension (`length>60`), or a case-insensitive regular expression as the entire filter (`/IMG_\d+/` or `!/IMG_\d+/`).
- **Offline & Private by Design**
  - No telemetry, and files never leave the device.
  - The only connection the installed versions make is for **updates**, under *Settings > General*. The check runs when you press the button, or once a day at startup if you switch that on, and asks GitHub for the latest published release (the web version asks its own site). Only when you choose *Download and install* does the app fetch the new version. It checks the signature of the project and the checksum before anything is installed. Android needs its network and install permissions for this alone.
  - The web version loads fallback fonts from the web when names use scripts the bundled font lacks, such as Chinese or Cyrillic.
  - Android 11+ (API 30+) uses **Storage Access Framework** (`ACTION_OPEN_DOCUMENT_TREE`) without requesting `MANAGE_EXTERNAL_STORAGE`.
- **Theming & i18n-Ready Architecture**
  - Color schemes generated from the accent color, or taken from the system on Android 12+.
  - Clean English UI with a retained i18n resource contract (`composeResources/values/strings.xml` + `AppStrings`) ready for future translations.

### Template tokens

They work in every field that adds text, in Simple mode as well.

| Token | Becomes |
|---|---|
| `{n}`, `{n:010}` | the position in the list; the second form starts at 10 with three digits |
| `{folder_n}` | the same, starting over in each folder |
| `{name}`, `{name:3}`, `{ext}` | name without extension, first three characters, extension without the dot |
| `{parent}`, `{parent:2}` | containing folder, folder one level above it |
| `{exif_date}` | when a photo or video was taken; without one the modified date, with a warning |
| `{mtime}`, `{ctime}`, `{now}` | modified date, created date, today |
| `{width}`, `{height}` | size of a picture or video in pixels |
| `{artist}`, `{title}`, `{album}`, `{track}`, `{year}` | tags of a song |
| `{camera}`, `{lens}`, `{iso}`, `{aperture}`, `{exposure}`, `{focal}` | camera, lens, ISO, aperture, exposure time and focal length |
| `{title}`, `{author}`, `{exif_date}` | document title, author and creation date from an unencrypted PDF |
| `{crc32}`, `{md5}`, `{sha1}`, `{sha256}` | checksum of the entire file. Use `{sha256:8}` for the first eight characters |

Dates take a format of their own: `{exif_date:yyyyMMdd_HHmmss}`. The letters are `yyyy`, `yy`, `MM`, `dd`, `HH`, `mm` and `ss`.
Details are read from JPEG, PNG, WebP, TIFF, GIF, HEIC and AVIF pictures, common camera raw files, MP4 and MOV videos, and MP3, M4A, FLAC, Ogg and Opus music.

### JavaScript rule

Choose **Advanced → JavaScript**. For example, this turns `IMG_234.JPG` into `001-234.JPG` in the first row and leaves other prefixes alone.

```js
if (!/^IMG_/i.test(name)) return name;
const number = String(n).padStart(3, "0");
return number + "-" + name.slice(4);
```

The input `name` is the result of earlier rules, or the selected part of it. Return the new text without the extension, write a single expression, or assign to `name` or `newName`. Use `ext`, `parent`, `size` (bytes), `isFolder`, `index` (from zero), `n` and `folderN` (from one). Each row starts fresh.

All platforms use the same small JavaScript subset. It supports local variables, arithmetic, `+=`, comparisons, `if` / `else`, `?:`, template strings such as `` `${parent}-${n}` ``, `parseInt`, `toFixed`, string methods such as `trim`, `toLowerCase`, `replace`, `split` and `padStart`, array `slice`, `reverse` and `join`, and basic `Math` operations. Regular expressions use the app's regex engine with optional `g` and `i` flags. Scripts have no access to files, the network or system commands. Loops, user-defined functions and browser APIs are unavailable. Keep scripts under 4,096 characters. Syntax errors and excessive work block the batch in Preview.

### Opening folders from the desktop

On Windows and Linux, enable **Settings → General → Open folders with Name Craft** in the packaged app. On Windows, right-click a folder or its background and choose **Open with Name Craft** (under **Show more options** on some systems). On Linux, use **Open With** in a file manager that supports folder handlers. Turn the option off before moving or uninstalling Name Craft.

The Mac app accepts folders from Finder, including folders dropped onto the app icon. On all three systems you can pass a folder path to the launcher. The requested folder takes priority over the remembered one.

## Architecture

- **`composeApp/src/commonMain`**: Shared UI, state controller, Simple/Advanced rule models, diff engine, conflict validator, two-phase rename executor, reader for photo, video and music details, and localization resources.
- **`composeApp/src/desktopMain`**: `java.nio.file` filesystem operations, drag-and-drop window integration, native file/folder pickers, transfers to other folders, and changes of dates and attributes.
- **`composeApp/src/androidMain` & `androidApp`**: Native Storage Access Framework (`DocumentsContract` / `ContentResolver`) with recursive tree traversal for API 30+, plus standard storage compatibility for API 24–29.
- **`composeApp/src/wasmJsMain`**: Kotlin/Wasm browser build. Real folders are reached through the File System Access API (files only, since browsers cannot rename folders).

### Android Storage Notes

On Android 11+ (API 30+), Name Craft relies strictly on Android's Storage Access Framework instead of requesting all-files access. Due to Android platform restrictions, the system folder picker does not allow selecting the internal storage root, `Android/data`, or `Android/obb`.

## Building & Running

### Requirements

- **JDK 25** (or compatible JDK 21+)
- **Android SDK** with Platform `37.1` (only required for Android builds; desktop and web builds work cleanly without an Android SDK installed)

### Desktop

```bash
# Run unit & integration tests
./gradlew :composeApp:desktopTest

# Build desktop JAR
./gradlew :composeApp:desktopJar

# Run desktop app
./gradlew :composeApp:run

# Package native installers (platform-specific)
./gradlew :composeApp:packageMsi       # Windows
./gradlew :composeApp:packageDmg       # macOS
./gradlew :composeApp:packageDeb       # Linux
./gradlew :composeApp:createDistributable
```

### Web (Kotlin/Wasm)

```bash
# Local dev server
./gradlew :composeApp:wasmJsBrowserDevelopmentRun

# Production bundle
./gradlew :composeApp:wasmJsBrowserDistribution
```

### Android

Set `ANDROID_HOME` (or `sdk.dir` in `local.properties`) pointing to your Android SDK, then:

```bash
./gradlew :androidApp:assembleDebug
```

## CI / Pages / Release

- **CI** (`.github/workflows/ci.yml`): Runs on every push and pull request to `main`. On Windows, macOS and Linux it runs all tests, builds the installer, installs it and starts the program. On Android 8 and 15 emulators it opens a folder, renames its files and undoes that, then copies and moves files to another folder while the app is stopped, swiped away or killed and the device is restarted. Everywhere, the installed program also has to update itself to a newer one. It also makes the Kotlin/Wasm production build.
- **Web PWA** (`.github/workflows/pages.yml`): Automatically builds and deploys the offline-capable Kotlin/Wasm Progressive Web App to GitHub Pages on every push to `main`.
- **Release** (`.github/workflows/release.yml`): A `v*` tag builds the Windows, macOS, Linux, Android and web files, starts the programs, and leaves a draft release with `SHA256SUMS.txt` and its signature `SHA256SUMS.txt.sig` to be published by hand. The signature comes from the Android signing key, whose public half is in `UpdateSource.kt`. The app installs nothing without it. The tag must match `appVersion` in `gradle.properties`, and the `ANDROID_KEYSTORE_BASE64`, `ANDROID_KEYSTORE_PASSWORD` and `ANDROID_KEY_ALIAS` secrets must be set. Started by hand from the Actions page, it does the same without making a release.

## License

Copyright (C) 2026 Name Craft Contributors

Name Craft is free software under the [GNU General Public License, version 3](LICENSE). You may use, change and pass it on; whoever passes on a changed version has to do so under the same license and with its source code. It comes without any warranty. Versions up to 0.1.3 were under the MIT License.

[THIRD_PARTY.md](THIRD_PARTY.md) lists the software and the font it contains.
