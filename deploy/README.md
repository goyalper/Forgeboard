# Deploying ForgeBoard to Oracle Cloud

Every push to `main` builds, tests and starts the app on GitHub. If that passes, the jar goes to the VM. The VM backs up PostgreSQL, restarts the app and restores the previous jar if the health check fails. A rollback restores the jar only, not the database.

## One-time setup

1. In Oracle Cloud, add ingress rules to the subnet's security list for TCP 80 and 443 from `0.0.0.0/0`.
2. In DNS, delete the `forgeboard` CNAME and add an **A** record: `forgeboard` -> the VM's public IP.
3. On your PC, make a deploy key: `ssh-keygen -t ed25519 -f forgeboard_deploy -N "" -C deploy`
4. Copy the `deploy` folder to the VM and run it there:
   `sudo bash setup-server.sh forgeboard.forgesoft.in "PASTE forgeboard_deploy.pub HERE"`
5. In GitHub, add the three secrets and the `DEPLOY_ENABLED` variable that the script prints.
6. Open Actions > Build and deploy > Run workflow.

Never commit the private key or `/etc/forgeboard.env`.

Useful on the VM: `journalctl -u forgeboard -f` and `systemctl status forgeboard`.
