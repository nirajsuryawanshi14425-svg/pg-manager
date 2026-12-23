# Backups and restore

## How backups work
- The app makes a backup every night at 2 AM, and at start-up if none is newer than 20 hours.
- Each backup is checked right after it is made (it must open as a zip and contain the database). A
  backup that fails the check is removed and an error is logged; older good backups are never deleted
  because of it. The latest 14 are kept.
- Folder: `~/pg-manager-backups` (Windows: `C:\Users\<you>\pg-manager-backups`). On Android/Linux only
  the account that runs the app can read it.
- Owner screen: **Backup** menu -> *Backup now* / *Download*.

## Keep a copy off the phone (important)
A backup on the same phone is lost with the phone. Regularly **Download** one from the Backup page
and keep it on your laptop or Google Drive. Do this at least weekly, and before any update.

## Restoring (the app does NOT restore by itself, on purpose)
Restoring replaces all current data with the backup's data, so it is done by hand, with the app stopped.
Your current database is **always copied aside first**; nothing is deleted.

1. Stop the app (close Termux session / stop the Java process).
2. Put the backup zip on the device, e.g. `~/pg-manager-backups/pgbackup-20261223-020000.zip`.
3. Run the script:
   - Termux / Linux: `bash scripts/restore.sh ~/pg-manager-backups/pgbackup-20261223-020000.zip`
   - Windows: `powershell -File scripts\restore.ps1 -Backup C:\path\pgbackup-20261223-020000.zip`
   Optional arguments: data folder (default `~/pg-manager-data`) and database name (default `pgdb3`).
4. The script prints where the old database was saved, e.g. `~/pg-manager-data/before-restore-20261223-141500`.
5. Start the app and check tenants, rent and payments.
6. If something is wrong: stop the app and copy the files from the `before-restore-...` folder back
   into `~/pg-manager-data`.

Data changed after the backup was taken (rent paid since) is not in the backup. Enter it again.

## Testing a restore safely
Never practise on the real data folder. Pass a different data folder to the script:
`bash scripts/restore.sh <backup.zip> /tmp/restore-test pgdb3`
The automated tests restore only into `target/` test folders and never touch `~/pg-manager-data`.
