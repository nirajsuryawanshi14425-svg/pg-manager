#!/usr/bin/env bash
# Restores a PG Manager backup (Termux / Linux). Read RESTORE.md first.
# Usage: scripts/restore.sh <backup.zip> [data-dir] [db-name]
#   data-dir  default: $HOME/pg-manager-data
#   db-name   default: pgdb3
# The CURRENT database is copied aside first and is never deleted.
set -euo pipefail

BACKUP="${1:-}"
DATA_DIR="${2:-$HOME/pg-manager-data}"
DB_NAME="${3:-pgdb3}"

[ -n "$BACKUP" ] || { echo "Usage: $0 <backup.zip> [data-dir] [db-name]"; exit 1; }
[ -f "$BACKUP" ] || { echo "Backup file not found: $BACKUP"; exit 1; }
command -v unzip >/dev/null || { echo "unzip is needed (Termux: pkg install unzip)"; exit 1; }

if pgrep -f "pg-manager.*\.jar|pg_manager.*Application" >/dev/null 2>&1; then
  echo "The app looks like it is still running. Stop it first, then run this again."
  exit 1
fi

unzip -tq "$BACKUP" >/dev/null || { echo "This backup zip is damaged. Nothing was changed."; exit 1; }

WORK="$(mktemp -d)"
trap 'rm -rf "$WORK"' EXIT
unzip -q "$BACKUP" -d "$WORK"
FOUND="$(find "$WORK" -type f -name '*.mv.db' | head -n 1)"
[ -n "$FOUND" ] && [ -s "$FOUND" ] || { echo "No database inside this backup. Nothing was changed."; exit 1; }

mkdir -p "$DATA_DIR"
TARGET="$DATA_DIR/$DB_NAME.mv.db"
STAMP="$(date +%Y%m%d-%H%M%S)"
ASIDE="$DATA_DIR/before-restore-$STAMP"

if [ -e "$TARGET" ]; then
  mkdir -p "$ASIDE"
  cp -p "$DATA_DIR/$DB_NAME".* "$ASIDE"/
  echo "Current database saved to: $ASIDE"
fi

# the new file is placed beside the old one first, then moved in, so a failure never leaves half a file
cp "$FOUND" "$TARGET.restoring"
rm -f "$DATA_DIR/$DB_NAME".trace.db "$DATA_DIR/$DB_NAME".lock.db
mv -f "$TARGET.restoring" "$TARGET"
chmod 600 "$TARGET" 2>/dev/null || true

echo "Restored $BACKUP -> $TARGET"
echo "Start the app and check your data. If it is wrong, copy the files from $ASIDE back."
