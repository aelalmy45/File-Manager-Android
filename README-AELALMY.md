# Aelalmy Files

A personal fork of [Fossify File Manager](https://github.com/FossifyOrg/File-Manager) (GPL-3.0), rebuilt with a dark modern look and a few additions for daily use on an Android 9 phone.

Package: `com.aelalmy45.filemanager` · min Android 8.0 · built with GitHub Actions on every push to `main`.

## What is different from the original

- Dark purple design across the whole app, with subtle animations.
- Long press opens an actions sheet: copy, move, share, **Open in Termux**, **Open in Neovim**, rename, delete. The rest of the old actions sit behind "More options".
- Open in Termux / Open in Neovim start a shell (or `nvim`) in the folder you are looking at. Needs Termux with `allow-external-apps=true` and the `RUN_COMMAND` permission granted.
- Storage tab: free space and device capacity, media categories, and an "Apps and system" row.
- Storage analyzer and duplicate finder.
- Category screens: tapping a row on the Storage tab (photos, videos, audio, documents, archives, others) opens every file of that type from internal storage and the SD card in one list, with sort, filters, search, list and grid. They read a local file index, not Android's media database.
- Apps screen: the "apps and system" row lists installed apps with their size, opens the app info page, and shows real app + data sizes once usage access is granted.
- Folder sizes in the Files tab: each folder row shows its total size next to the item count, computed in the background.
- Recycle bin: deleted files and folders go to **سلة المحذوفات** in the overflow menu, where you can restore them, delete them forever, or empty the bin. It lives at `.recycle_bin` on the same storage, so deleting is an instant move.
- Recent tab skips hidden files, app-private files and log/database/temp files.
- New adaptive icon (dark purple).

## Building

Push to `main`; the `Build APK` workflow runs `./gradlew assembleFossRelease` and uploads the APK as an artifact. The build is signed with the test key in `app/keystore/test.jks` (see `keystore.properties`), so every build installs over the previous one. That key is fine for personal testing; use a private key before publishing anywhere.

## Known limits

- Termux's private home (`/data/data/com.termux/files/home`) cannot be read by any other app without root. The app opens Termux's shared folder (`~/storage/shared`, the same as `/storage/emulated/0`) instead, and the "Termux" menu entry explains that.
- Grid view draws the file name and size over the photo instead of under it. Known issue, next version.
- Files on USB OTG, or behind SAF storage, cannot be moved into the recycle bin; those are still deleted permanently, and the app says so when it happens.
- The storage numbers come from Android's own storage APIs. Some vendor Settings screens (ColorOS, for example) count only the user partition and hide system partitions, so their "used" figure can be smaller than the one here.
