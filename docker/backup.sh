#!/bin/sh
# Nightly database backups for the compose setup.
#   backup.sh         wait for BACKUP_AT each day, back up, keep the newest BACKUP_KEEP
#   backup.sh now     back up once, straight away
# Connection comes from the standard PGHOST / PGUSER / PGPASSWORD / PGDATABASE variables.
BACKUP_DIR="${BACKUP_DIR:-/backups}"
BACKUP_AT="${BACKUP_AT:-02:00}"
BACKUP_KEEP="${BACKUP_KEEP:-14}"

backup() {
  stamp=$(date +%Y-%m-%d-%H%M)
  file="$BACKUP_DIR/emogram-$stamp.dump"
  # Write to a temporary name first, so a half-written file is never taken for a backup.
  if pg_dump --format=custom --no-owner --file="$file.partial"; then
    mv "$file.partial" "$file"
    echo "$(date '+%F %T') backed up to $(basename "$file") ($(du -h "$file" | cut -f1))"
    # Keep the newest BACKUP_KEEP backups.
    ls -1t "$BACKUP_DIR"/emogram-*.dump 2>/dev/null | tail -n +"$((BACKUP_KEEP + 1))" | while read -r old; do
      rm -f "$old" && echo "$(date '+%F %T') removed old backup $(basename "$old")"
    done
  else
    rm -f "$file.partial"
    echo "$(date '+%F %T') BACKUP FAILED" >&2
    return 1
  fi
}

mkdir -p "$BACKUP_DIR"
if [ "$1" = "now" ]; then
  backup
  exit $?
fi

echo "Backing up every day at $BACKUP_AT ($TZ), keeping the newest $BACKUP_KEEP, in $BACKUP_DIR"
while true; do
  now=$(date +%s)
  next=$(date -d "today $BACKUP_AT" +%s)
  [ "$next" -le "$now" ] && next=$(date -d "tomorrow $BACKUP_AT" +%s)
  sleep $((next - now))
  backup || true
done
