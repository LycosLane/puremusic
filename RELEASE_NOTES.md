## PureMusic v0.1.1 – Scoped Folder Selection (No System-Wide Storage Access)

### What's Changed
* **User-Selected Music Folders (SAF):** Removed `MANAGE_EXTERNAL_STORAGE` (system-wide All Files Access). You can now pick one or more specific music folders via Android's folder picker in **Settings → Add Folder**.
* **Fast Bulk-Cursor SAF Scanner:** Uses direct `DocumentsContract` bulk cursor queries per folder combined with Room delta-fingerprinting for fast library scanning.
* **SAF Playback & Direct Tag Writing:** Plays and writes ID3v2.3 metadata updates directly via persistent SAF document URIs.
