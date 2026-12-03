# Changelog

## v1.2 - category screens, apps, folder sizes

Frozen from test-12. versionCode 25.

- Storage tab category rows open a real list of every file of that type, gathered from internal storage and the SD card: sort, filters (all / last 30 days / over 5 MB / over 50 MB), search, list and grid, and the same long-press actions as the Files tab. The lists read a local file index instead of Android's media database, which comes back empty on some phones.
- App folders (Android/data, Android/obb, Android/media) are indexed too, so videos and archives appear.
- Cache junk stays out: cache and tmp folders, `*.tmp`, `*.crypt14` and `*_thumb` files.
- "Apps and system" opens an apps list with each app's size, the app info page on tap, uninstall on long press, and real app + data sizes once usage access is granted.
- Files tab: folder rows show the folder's total size next to the item count, computed in the background and cached.
- Recycle bin from v1.1 is unchanged and working.
- Known issue: in grid view the file name and size are still drawn over the photo instead of on a caption line under it. Deferred to the next version by request.

## v1.1 - recycle bin

Frozen from test-9. versionCode 22.

- Deleting a file or folder now moves it into a recycle bin instead of erasing it. The bin lives at `.recycle_bin` on the same storage, so a delete is an instant move, not a copy, and it stays out of the gallery.
- New "سلة المحذوفات" entry in the overflow menu opens the bin.
- Each deleted item shows its name, size, the folder it came from and the deletion date, with Restore, Delete forever, and Empty bin.
- Restoring puts the file back in its original folder and rescans it so it shows in the gallery again; if something with the same name is there, the restored copy gets a "(restored)" suffix instead of overwriting.
- Files on USB OTG, or behind SAF storage, cannot be moved into the bin; those are still deleted permanently, with a warning.

## v1.0 - first stable version

Frozen from test-8. Package `com.aelalmy45.filemanager`, versionCode 21.

- Dark modern design across the app, with animations.
- Long-press actions sheet: copy, move, share, Open in Termux, Open in Neovim, rename, delete, plus "More options" for the rest.
- Open in Termux / Open in Neovim from any folder.
- Storage tab: device capacity, free space, media categories and an "Apps and system" row.
- Storage analyzer and duplicate finder (skips hidden, cache and app-owned paths).
- Recent tab hides hidden, app-private, log, database and temp files.
- New dark purple adaptive icon.
- Every build is signed with one fixed key, so updates install over the previous version.
- Faster file list: cached row backgrounds, thumbnail options, date formatting and app icons; bigger view cache.
