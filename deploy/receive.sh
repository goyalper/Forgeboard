#!/usr/bin/env bash
# Installed as /usr/local/sbin/forgeboard-receive. The GitHub deploy key can run only this.
# Reads a JAR from stdin and hands it to forgeboard-release.
set -euo pipefail

exec 9>/run/forgeboard-receive.lock
flock -n 9 || { echo "Another release is running." >&2; exit 1; }

NEW="$(mktemp /opt/forgeboard/incoming.XXXXXX)"
trap 'rm -f "$NEW"' EXIT
head -c 209715200 > "$NEW"
unzip -tq "$NEW" >/dev/null || { echo "The upload is not a complete JAR." >&2; exit 1; }
/usr/local/sbin/forgeboard-release "$NEW"
