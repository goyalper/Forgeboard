#!/usr/bin/env bash
# Prepares an Ubuntu 24.04 server for ForgeBoard. Safe to run again.
# Usage: sudo bash setup.sh board.example.com ["ssh-ed25519 AAAA... deploy"]
# The optional second value is the PUBLIC key that GitHub Actions deploys with.
set -euo pipefail

DOMAIN="${1:-}"
DEPLOY_KEY="${2:-}"
HERE="$(cd "$(dirname "$0")" && pwd)"
ENV_FILE=/etc/forgeboard/forgeboard.env

[[ $EUID -eq 0 ]] || { echo "Run this with sudo." >&2; exit 1; }
[[ "$DOMAIN" =~ ^[a-z0-9]([a-z0-9-]*[a-z0-9])?(\.[a-z0-9]([a-z0-9-]*[a-z0-9])?)+$ ]] \
  || { echo "Usage: sudo bash setup.sh board.example.com" >&2; exit 1; }

[[ -z "$DEPLOY_KEY" || "$DEPLOY_KEY" =~ ^ssh-ed25519\ [A-Za-z0-9+/=]+(\ [A-Za-z0-9@._-]+)?$ ]] \
  || { echo "The deploy key must be one ssh-ed25519 PUBLIC key, in quotes." >&2; exit 1; }

# Java and PostgreSQL together need swap on a small (1 GB) server.
if (( $(awk '/^MemTotal/ {print $2}' /proc/meminfo) < 2000000 )) && [[ -z "$(swapon --show --noheadings)" ]]; then
  echo "== Adding 2 GB of swap"
  fallocate -l 2G /swapfile
  chmod 600 /swapfile
  mkswap /swapfile
  swapon /swapfile
  grep -q '^/swapfile ' /etc/fstab || echo '/swapfile none swap sw 0 0' >> /etc/fstab
fi

echo "== Installing packages"
export DEBIAN_FRONTEND=noninteractive
apt-get update
apt-get install -y openjdk-21-jdk-headless maven postgresql caddy curl unzip openssl iptables-persistent

echo "== Creating the service user and folders"
id forgeboard &>/dev/null || useradd --system --home-dir /var/lib/forgeboard --shell /usr/sbin/nologin forgeboard
install -d -m 755 /opt/forgeboard
install -d -m 750 -o forgeboard -g forgeboard /var/lib/forgeboard /var/lib/forgeboard/uploads
install -d -m 700 /etc/forgeboard
# The login user can read backups, so they can be copied off the server with scp.
install -d -m 2750 -g "${SUDO_GID:-0}" /var/backups/forgeboard

echo "== Creating the settings file and database"
systemctl enable --now postgresql
if [[ ! -f "$ENV_FILE" ]]; then
  (umask 077; sed -e "s/__DOMAIN__/$DOMAIN/g" -e "s/__DB_PASSWORD__/$(openssl rand -hex 24)/" \
    "$HERE/forgeboard.env" > "$ENV_FILE")
else
  echo "Keeping the existing $ENV_FILE"
fi
DB_PASSWORD="$(sed -n 's/^DB_PASSWORD=//p' "$ENV_FILE")"
[[ "$DB_PASSWORD" =~ ^[0-9a-f]{48}$ ]] || { echo "DB_PASSWORD in $ENV_FILE is not the generated value." >&2; exit 1; }

cd /
runuser -u postgres -- psql -v ON_ERROR_STOP=1 -q <<SQL
SELECT 'CREATE ROLE forgeboard LOGIN' WHERE NOT EXISTS (SELECT FROM pg_roles WHERE rolname = 'forgeboard')\gexec
ALTER ROLE forgeboard PASSWORD '$DB_PASSWORD';
SELECT 'CREATE DATABASE forgeboard OWNER forgeboard' WHERE NOT EXISTS (SELECT FROM pg_database WHERE datname = 'forgeboard')\gexec
SQL

echo "== Installing services"
install -m 755 "$HERE/release.sh" /usr/local/sbin/forgeboard-release
install -m 755 "$HERE/backup.sh" /usr/local/sbin/forgeboard-backup
install -m 755 "$HERE/receive.sh" /usr/local/sbin/forgeboard-receive
install -m 644 "$HERE/forgeboard.service" "$HERE/forgeboard-backup.service" "$HERE/forgeboard-backup.timer" /etc/systemd/system/
sed "s/__DOMAIN__/$DOMAIN/g" "$HERE/Caddyfile" > /etc/caddy/Caddyfile
systemctl daemon-reload
systemctl enable forgeboard
systemctl enable --now forgeboard-backup.timer

if [[ -n "$DEPLOY_KEY" ]]; then
  echo "== Allowing GitHub Actions to deploy"
  id deploy &>/dev/null || useradd --create-home --shell /bin/bash deploy
  install -d -m 700 -o deploy -g deploy /home/deploy/.ssh
  # No shell and no forwarding: this key can only send a new JAR.
  printf 'restrict,command="sudo -n /usr/local/sbin/forgeboard-receive" %s\n' "$DEPLOY_KEY" > /home/deploy/.ssh/authorized_keys
  chown deploy:deploy /home/deploy/.ssh/authorized_keys
  chmod 600 /home/deploy/.ssh/authorized_keys
  echo 'deploy ALL=(root) NOPASSWD: /usr/local/sbin/forgeboard-receive ""' > /etc/sudoers.d/forgeboard-deploy
  chmod 440 /etc/sudoers.d/forgeboard-deploy
  visudo -cf /etc/sudoers.d/forgeboard-deploy
fi

echo "== Opening ports 80 and 443"
# Oracle's Ubuntu images reject everything except SSH, so these must come before that rule.
for port in 80 443; do
  iptables -C INPUT -p tcp --dport "$port" -j ACCEPT 2>/dev/null || iptables -I INPUT 1 -p tcp --dport "$port" -j ACCEPT
done
netfilter-persistent save

systemctl enable caddy
systemctl restart caddy

echo
echo "Server ready. Next:"
echo "  1. Add mail and other settings: sudo nano $ENV_FILE"
echo "  2. Run deploy.ps1 on your PC to build and start the app."
if [[ -n "$DEPLOY_KEY" ]]; then
  IP="$(curl -4fsS --max-time 10 https://api.ipify.org || echo SERVER_IP)"
  echo "  Or deploy from GitHub Actions with these repository secrets:"
  echo "  DEPLOY_HOST=$IP"
  echo "  DEPLOY_KNOWN_HOSTS=$IP $(cut -d' ' -f1,2 /etc/ssh/ssh_host_ed25519_key.pub)"
fi
