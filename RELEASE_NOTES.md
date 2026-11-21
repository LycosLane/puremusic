## PureMusic v0.1.2 – Scoped Folder Access & Save Queue as Playlist

### What's Changed
* **Save Queue as Playlist:** Inside the **Queue** sheet, you can now save your current (shuffled or manually reordered) working queue as a persistent playlist and replay it anytime from **Lists → Saved Lists**.
* **User-Selected Music Folders (SAF):** Removed `MANAGE_EXTERNAL_STORAGE` (system-wide All Files Access) in favor of scoped folder selection via **Settings → Add Folder** (`OpenDocumentTree`).
* **Fast Bulk-Cursor SAF Scanner:** Uses direct `DocumentsContract` bulk cursor queries per folder combined with Room delta-fingerprinting.
