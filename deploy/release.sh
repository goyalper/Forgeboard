#!/usr/bin/env bash
# Installs an uploaded JAR, and restores the previous one if the new one does not start.
# Usage: sudo forgeboard-release /tmp/forgeboard.jar
set -euo pipefail

NEW="${1:-}"
APP=/opt/forgeboard/forgeboard.jar
PREVIOUS=/opt/forgeboard/forgeboard.previous.jar

[[ $EUID -eq 0 ]] || { echo "Run this with sudo." >&2; exit 1; }
[[ -s "$NEW" ]] || { echo "JAR not found: $NEW" >&2; exit 1; }

healthy() {
  for _ in {1..60}; do
    curl -fsS -o /dev/null --max-time 3 http://127.0.0.1:8080/api/health 2>/dev/null && return 0
    sleep 2
  done
  return 1
}

# Startup can change the database schema, so keep a copy from before the release.
if [[ -f "$APP" ]]; then
  /usr/local/sbin/forgeboard-backup
  cp -p "$APP" "$PREVIOUS"
fi

install -m 644 "$NEW" "$APP.new"
mv "$APP.new" "$APP"
rm -f "$NEW"
systemctl restart forgeboard || true

if healthy; then
  echo "ForgeBoard is running."
  exit 0
fi

echo "ForgeBoard did not start. Recent log:" >&2
journalctl -u forgeboard -n 60 --no-pager >&2
if [[ -f "$PREVIOUS" ]]; then
  echo "Restoring the previous version." >&2
  cp -p "$PREVIOUS" "$APP"
  systemctl restart forgeboard || true
  if healthy; then echo "The previous version is running." >&2; else echo "The previous version did not start either." >&2; fi
fi
exit 1
