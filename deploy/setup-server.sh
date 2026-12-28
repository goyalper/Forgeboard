#!/usr/bin/env bash
# One-time setup for an Ubuntu 22.04+ Oracle VM. Safe to run again.
# Usage: sudo ./setup-server.sh forgeboard.forgesoft.in "ssh-ed25519 AAAA... deploy"
set -euo pipefail
domain="${1:?Give the domain}"
pubkey="${2:?Give the PUBLIC deploy key}"
here="$(cd "$(dirname "$0")" && pwd)"
[ "$(id -u)" = 0 ] || { echo "Run with sudo"; exit 1; }
[[ "$domain" =~ ^[a-z0-9.-]+$ ]] || { echo "Bad domain"; exit 1; }
[[ "$pubkey" =~ ^ssh-ed25519\ [A-Za-z0-9+/=]+(\ [A-Za-z0-9@._-]+)?$ ]] || { echo "Give an ssh-ed25519 public key"; exit 1; }

# A 1 GB VM needs swap to run Java and PostgreSQL together.
if [ ! -f /swapfile ]; then
  fallocate -l 2G /swapfile
  chmod 600 /swapfile
  mkswap /swapfile
fi
swapon --show=NAME --noheadings | grep -qx /swapfile || swapon /swapfile
grep -q '^/swapfile ' /etc/fstab || echo '/swapfile none swap sw 0 0' >> /etc/fstab

export DEBIAN_FRONTEND=noninteractive
apt-get update
apt-get install -y openjdk-21-jre-headless postgresql curl unzip gnupg openssl iptables-persistent
if [ ! -f /etc/apt/sources.list.d/caddy-stable.list ]; then
  curl -1sLf https://dl.cloudsmith.io/public/caddy/stable/gpg.key | gpg --dearmor --yes -o /usr/share/keyrings/caddy-stable-archive-keyring.gpg
  curl -1sLf https://dl.cloudsmith.io/public/caddy/stable/debian.deb.txt > /etc/apt/sources.list.d/caddy-stable.list
  apt-get update
fi
apt-get install -y caddy

# Oracle's Ubuntu image blocks everything except SSH in its own firewall.
for port in 80 443; do
  iptables -C INPUT -p tcp --dport "$port" -j ACCEPT 2>/dev/null || iptables -I INPUT 1 -p tcp --dport "$port" -j ACCEPT
done
netfilter-persistent save

id forgeboard >/dev/null 2>&1 || useradd --system --home-dir /var/lib/forgeboard --shell /usr/sbin/nologin forgeboard
id deploy >/dev/null 2>&1 || useradd --create-home --shell /bin/bash deploy
install -d -o root -g root -m 755 /opt/forgeboard
install -d -o forgeboard -g forgeboard -m 750 /var/lib/forgeboard
install -d -o root -g root -m 700 /var/backups/forgeboard

if [ ! -f /etc/forgeboard.env ]; then
  pass="$(openssl rand -hex 24)"
  runuser -u postgres -- psql -v ON_ERROR_STOP=1 <<SQL
DO \$\$ BEGIN
  IF NOT EXISTS (SELECT FROM pg_roles WHERE rolname = 'forgeboard') THEN CREATE ROLE forgeboard LOGIN; END IF;
END \$\$;
ALTER ROLE forgeboard PASSWORD '$pass';
SQL
  runuser -u postgres -- psql -tAc "SELECT 1 FROM pg_database WHERE datname='forgeboard'" | grep -q 1 || runuser -u postgres -- createdb -O forgeboard forgeboard
  (umask 077; cat > /etc/forgeboard.env <<ENV
SPRING_PROFILES_ACTIVE=postgres
DB_URL=jdbc:postgresql://127.0.0.1:5432/forgeboard
DB_USERNAME=forgeboard
DB_PASSWORD=$pass
DEMO_USER_ENABLED=false
UPLOAD_DIR=/var/lib/forgeboard/uploads
SERVER_ADDRESS=127.0.0.1
SERVER_FORWARD_HEADERS_STRATEGY=framework
SERVER_ERROR_INCLUDE_MESSAGE=never
SERVER_SERVLET_SESSION_COOKIE_SECURE=true
ENV
  )
fi

install -m 755 "$here/forgeboard-release" /usr/local/sbin/forgeboard-release
install -m 644 "$here/forgeboard.service" /etc/systemd/system/forgeboard.service
systemctl daemon-reload
systemctl enable forgeboard

# This key can only run the release script. It gets no shell.
install -d -o deploy -g deploy -m 700 /home/deploy/.ssh
printf 'restrict,command="sudo -n /usr/local/sbin/forgeboard-release" %s\n' "$pubkey" > /home/deploy/.ssh/authorized_keys
chown deploy:deploy /home/deploy/.ssh/authorized_keys
chmod 600 /home/deploy/.ssh/authorized_keys
echo 'deploy ALL=(root) NOPASSWD: /usr/local/sbin/forgeboard-release ""' > /etc/sudoers.d/forgeboard
chmod 440 /etc/sudoers.d/forgeboard
visudo -cf /etc/sudoers.d/forgeboard

# This replaces the whole Caddyfile; the old one is kept beside it.
if [ -f /etc/caddy/Caddyfile ] && ! grep -q "^$domain {" /etc/caddy/Caddyfile; then cp /etc/caddy/Caddyfile "/etc/caddy/Caddyfile.$(date +%s).bak"; fi
printf '%s {\n\tencode gzip\n\treverse_proxy 127.0.0.1:8080\n}\n' "$domain" > /etc/caddy/Caddyfile
systemctl reload-or-restart caddy

ip="$(curl -4fsS https://api.ipify.org)"
echo
echo "Server is ready. Put these in GitHub > Settings > Secrets and variables > Actions:"
echo "DEPLOY_HOST: $ip"
echo "DEPLOY_KNOWN_HOSTS: $ip $(cut -d' ' -f1,2 /etc/ssh/ssh_host_ed25519_key.pub)"
echo "DEPLOY_SSH_KEY: your PRIVATE deploy key (it is not on this server)"
echo "Then add the variable DEPLOY_ENABLED = true."
