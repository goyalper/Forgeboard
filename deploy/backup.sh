#!/usr/bin/env bash
# Saves the database and uploaded files to /var/backups/forgeboard.
set -euo pipefail
umask 027

DIR=/var/backups/forgeboard
STAMP="$(date -u +%Y%m%dT%H%M%SZ)"
trap 'rm -f "$DIR"/*.partial' EXIT

cd /
runuser -u postgres -- pg_dump -Fc forgeboard > "$DIR/db-$STAMP.dump.partial"
tar -C /var/lib/forgeboard -czf "$DIR/uploads-$STAMP.tar.gz.partial" uploads
mv "$DIR/db-$STAMP.dump.partial" "$DIR/db-$STAMP.dump"
mv "$DIR/uploads-$STAMP.tar.gz.partial" "$DIR/uploads-$STAMP.tar.gz"

# Only reached when the new backup succeeded.
find "$DIR" -maxdepth 1 -type f \( -name 'db-*.dump' -o -name 'uploads-*.tar.gz' \) -mtime +7 -delete
echo "Backup saved: $STAMP"
