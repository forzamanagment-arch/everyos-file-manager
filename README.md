# EveryOS File Manager

Universal Android file manager for OriginOS / Android 12+.

## Product direction
EveryOS combines a file manager, archive utility and file-inspection toolkit.

### File management
- Internal and removable storage browsing.
- Grid/list layouts, sorting, filtering, search and multi-selection.
- Copy, move, rename, create folders, delete and recycle bin.
- Storage Access Framework support for user-granted document trees.

### Read-only system browsing
- Read-only inspection of system and app directories where Android grants access.
- SAF first; optional Shizuku only when a specific operation is blocked by permissions.
- No Shizuku prompt at startup.
- Read-only mode disables mutation actions.
- No attempt to bypass Android security boundaries.

### Universal file inspector
- Text and structured data: TXT, LOG, XML, JSON, CSV, INI, CFG, YAML.
- Binary and save files: HEX viewer, ASCII/UTF-8 string extraction, header and metadata inspection.
- Android/Java: DEX, ODEX, VDEX, CLASS, JAR, APK, AAB metadata and structure inspection.
- Archives: ZIP, 7Z, TAR, GZIP, BZIP2 and XZ, including nested archive browsing where supported.
- Media preview for common image, audio and video formats.
- File hashes, MIME type, size, timestamps and permissions.

Unknown files are inspected as bytes; they are never executed automatically.

## Permissions model
1. Use normal Android APIs for generally accessible storage.
2. Use SAF when a user can grant a document-tree permission.
3. Only when a specific requested read operation is denied, explain the restriction and offer Shizuku if the device and operation support it.
4. Keep read-only and read-write capabilities separate.
5. If Shizuku is unavailable or declined, keep the rest of the app usable.

Android does not permit unrestricted access to every protected system location. EveryOS will show inaccessible locations honestly.

## Build
GitHub Actions builds a debug APK on pushes to main and manual workflow dispatch.
