# Deploy ForgeBoard to Oracle Cloud Always Free

One Ubuntu server runs ForgeBoard, PostgreSQL and Caddy (automatic HTTPS). Run the PowerShell commands from the project folder on your PC. Replace `SERVER_IP`, `KEY_PATH` and `board.example.com` with your own values.

## 1. Create the server

In the Oracle Cloud console, open **Compute > Instances > Create instance**:

- **Image:** Canonical Ubuntu 24.04
- **Shape:** Ampere `VM.Standard.A1.Flex`, 1 OCPU and 6 GB memory
- **Network:** a public subnet, with a public IPv4 address
- **SSH keys:** generate a pair and download the private key

"Out of capacity" means Oracle has no free Arm servers there right now. Try another availability domain, or try later.

Then open the subnet's **security list** and add two ingress rules: source `0.0.0.0/0`, protocol TCP, destination ports `80` and `443`.

## 2. Point your domain at it

Add a DNS **A record** for `board.example.com` with the server's public IP. Check it before continuing, because HTTPS needs it:

```powershell
nslookup board.example.com
```

## 3. Prepare the server

```powershell
scp -i KEY_PATH -r deploy ubuntu@SERVER_IP:
```

```powershell
ssh -i KEY_PATH ubuntu@SERVER_IP "sudo bash deploy/setup.sh board.example.com"
```

This installs everything and generates the database password. It is safe to run again, but it keeps the existing settings file. If the domain changes, also update `APP_BASE_URL` there.

## 4. Add your settings

```powershell
ssh -t -i KEY_PATH ubuntu@SERVER_IP "sudo nano /etc/forgeboard/forgeboard.env"
```

Everything here is optional for a first start:

- **Mail:** fill in the `MAIL_` values. Use port 587; Oracle blocks port 25.
- **Google sign-in:** add `https://board.example.com/login/oauth2/code/google` as an authorized redirect URI in the Google Cloud console.
- **Platform owner:** set the three `PLATFORM_OWNER_` values.

## 5. Deploy

```powershell
powershell -ExecutionPolicy Bypass -File deploy\deploy.ps1 -Server SERVER_IP -KeyFile KEY_PATH
```

Use the same command for every update. It sends your **last commit**, then builds and tests it on the server, so your PC does not need Java 21. If the new version does not start, the previous one is restored. Everyone has to sign in again after a deploy.

## Optional: deploy from GitHub Actions

Choose this instead of the manual setup above; do not run both setup scripts on the same VM.

1. Use an Ubuntu 22.04+ VM, open TCP ports 80 and 443 in its firewall, and point a DNS A record for your domain to its public IP.
2. Create a deploy key with `ssh-keygen -t ed25519 -f forgeboard_deploy -N "" -C deploy`.
3. Copy the `deploy` folder to the VM and run `sudo bash setup-server.sh your.domain "PASTE forgeboard_deploy.pub HERE"`.
4. Add the `DEPLOY_HOST`, `DEPLOY_KNOWN_HOSTS` and `DEPLOY_SSH_KEY` values printed by the script as GitHub Actions secrets, and set the `DEPLOY_ENABLED` repository variable to `true`.
5. Pushes build, test and start the app in GitHub Actions. Deployment runs only for `main` after those steps pass. You can also select **Actions > Build and deploy > Run workflow** on `main`.

Never commit the private key or `/etc/forgeboard.env`. The server backs up PostgreSQL and restores the previous JAR if the health check fails; a rollback does not restore the database.

Open `https://board.example.com`.

## Look after it

After changing settings, restart the app. The other two commands show its log and the HTTPS log. Run these on the server:

```bash
sudo systemctl restart forgeboard
sudo journalctl -u forgeboard -n 100
sudo journalctl -u caddy -n 100
```

### Backups

The database and uploads are saved every night, and before each update, in `/var/backups/forgeboard`. They are kept for about 7 days. Oracle can reclaim idle free servers, so **copy them to your PC regularly**:

```powershell
scp -i KEY_PATH -r ubuntu@SERVER_IP:/var/backups/forgeboard .\forgeboard-backups
```

Keep that folder out of Git; it contains customer data.

To restore, run this on the server with the `STAMP` you want. It **replaces the current data**:

```bash
sudo forgeboard-backup
sudo systemctl stop forgeboard
sudo sh -c 'cd / && runuser -u postgres -- pg_restore --clean --if-exists --exit-on-error --single-transaction -d forgeboard < /var/backups/forgeboard/db-STAMP.dump'
sudo mv /var/lib/forgeboard/uploads /var/lib/forgeboard/uploads.old
sudo tar -C /var/lib/forgeboard -xzpf /var/backups/forgeboard/uploads-STAMP.tar.gz
sudo systemctl start forgeboard
```
