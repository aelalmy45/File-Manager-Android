# Changelog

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
