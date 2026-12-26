An early version of Name Craft, which renames many files at once. New names appear in a preview first, nothing is ever overwritten, and Undo brings the old names back.

## What's new

- **Updates install inside the app.** From this version on, *Check for updates* shows what is new, downloads it with its progress, checks the signature and installs it. On Windows, macOS and as an AppImage the program closes and comes back as the new version. Android asks you to confirm, and the `.deb` version shows the command to run.
- An interrupted download goes on where it stopped, and one that is complete is offered again at the next start.
- On a phone the app opens with **Preview**, where you choose the folder.
- *General* is now the last page of the settings.
- On a computer the icon and the name no longer appear twice. On Windows 11 the title bar has the colors of the app.

## What it can do

- **Update** under *Settings > General*, only when you ask. It can also look for a new version once a day, if you switch that on.
- **Copy or move** files to another folder under their new names, on every platform. Switch it on under *Settings > Advanced*.
- **Interruptions do no harm.** Every copy is compared with its original, and a moved original is deleted last. After a crash, a restart or a closed app the transfer goes on by itself.
- **Android works in the background**, with the progress in a notification.
- Leave out, rename or reorder single items, paste a list of names, and use more details in name templates.
- On Windows, macOS and Linux: change dates and attributes.
- **Look inside**: click a file to see the picture or the text in it, right beside the list.
- The settings, the appearance and the activity log open in one place on the right, beside the list.

## Which file?

| System | File |
|---|---|
| Windows | `…-windows-x64.msi` to install, or `…-windows-x64-portable.zip` to unpack and start `Name Craft.exe` |
| Mac with Apple Silicon | `…-macos-arm64.dmg` |
| Debian, Ubuntu | `…-linux-x64.deb` |
| Other Linux systems | `…-linux-x64.AppImage`, made executable |
| Android 7 or later | `…-android.apk` |
| Your own web server | `…-web.zip` |

Without installing anything, Chrome and Edge on a computer can [run it in the browser](https://honneground.github.io/name-craft/).

## The first start

The Windows and Mac programs are not signed by a registered developer, so both systems warn about them.

- **Windows**: choose *More info*, then *Run anyway*.
- **Mac**: try to open it once, then choose *Open Anyway* under *System Settings > Privacy & Security*.
- **Android**: allow your browser or file manager to install apps when asked.

`SHA256SUMS.txt` lets you check that a download is complete and unchanged. The app does that by itself for updates, with the signature in `SHA256SUMS.txt.sig`.

## Known limits

- The browser version renames files, not folders, and Undo works until the page is closed.
- Changing dates or attributes works in the desktop versions only. Copies made on Android and in the browser get the current date.
- Copying and moving in the browser needs Chrome, Edge or another Chromium browser on a computer. It takes time and space even within one drive.
- Android 15 and later lets an app work in the background for six hours a day. A longer transfer goes on in short stretches, or at full speed whenever you open the app.
- After *Force stop* in the Android settings, or on phones that treat every swiped-away app like that, a transfer goes on when you open the app again.
- The portable Windows version does not start from a folder whose name has letters the system language does not know, such as Chinese on an English Windows.
- There is no version for Macs with Intel processors, and none for iPhone and iPad.

Name Craft is free software under the [GNU General Public License, version 3](https://github.com/honneground/name-craft/blob/main/LICENSE). The source code of this version is attached below. [Licenses of the software it contains](https://github.com/honneground/name-craft/blob/main/THIRD_PARTY.md)
