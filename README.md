# ForgeBoard 2.0 — Spring Boot workspace MVP

ForgeBoard is a single-application project management workspace built with **Java 21, Spring Boot 3.5, Thymeleaf, vanilla JavaScript, Spring Security, JPA, and WebSocket/STOMP**. It does not use React or a separate Node frontend.

This revision replaces the earlier UI prototype with a server-backed application. It is an **expanded MVP**, not a fully production-certified SaaS. The core flows below are implemented; production integrations and several advanced roadmap items are still outstanding.

## What works in this build

- Account registration, database-backed sign-in, BCrypt password storage, logout, profile editing, and password changes.
- A workspace is created for each new account, with a 30-day trial. Trial expiry is checked on the server for write operations.
- Workspace membership and roles (`OWNER`, `ADMIN`, `MANAGER`, `MEMBER`). Owners/admins can create member accounts and change roles or remove members.
- Workspace-scoped boards, dynamic groups/columns, task creation/editing/deletion, task movement by drag and drop, and a table/list view.
- Task priority, assignee, due date, description, checklists, comments, and private task attachments.
- WebSocket board-change broadcasts and temporary 90-second field locks. JPA optimistic versioning helps reject stale task updates.
- Workspace dashboard and live-data analytics for task counts, completion, overdue tasks, priority and assignee workload.
- Support ticket creation, status tracking, optional private attachments, and optional SMTP notification to the configured support address.
- Razorpay order creation, checkout signature verification, server-side confirmation that the payment is captured, workspace plan activation, payment history, and full-refund requests from the platform-owner console.
- A separate platform-owner overview and payment/refund panel. Platform-owner access is distinct from customer workspace admin roles.
- Calendar view across active workspace boards, searchable activity history, recurring tasks (daily/weekly/monthly/yearly), one-day-ahead in-app reminders, optional SMTP email reminders, and a keyboard shortcut guide.
- Animated sign-in and registration screens, ambient workspace motion, reduced-motion support, responsive UI, dark mode, loading/empty states, task detail modal, and mobile navigation.

## Requirements

- JDK 21
- Apache Maven 3.9+
- PostgreSQL 15+ for a hosted environment. H2 file-backed storage is used for local evaluation.

## Run on Windows 10/11

Open PowerShell in the extracted project folder:

```powershell
java -version
mvn -version
mvn clean spring-boot:run
```

Open `http://localhost:8080`.

### Demo account

- Email: `owner@forgesoft.in`
- Password: `Demo@12345`

This account is a development-only **workspace owner** account, not a ForgeSoft platform-owner account. Change the password immediately during evaluation. To disable automatic creation of this demo account, set this environment variable before starting the app:

```powershell
$env:DEMO_USER_ENABLED = "false"
mvn spring-boot:run
```

You can also create a normal customer account from the **Create an account** link on the sign-in page. New registrations receive a 30-day workspace trial.

### Configure your real ForgeSoft platform-owner account

For a non-demo owner account, disable the demo user and bootstrap a separate platform owner with a long password. Run this once against the database you intend to keep:

```powershell
$env:DEMO_USER_ENABLED = "false"
$env:PLATFORM_OWNER_ENABLED = "true"
$env:PLATFORM_OWNER_EMAIL = "your-owner-email@forgesoft.in"
$env:PLATFORM_OWNER_PASSWORD = "use-a-unique-password-of-at-least-16-characters"
mvn spring-boot:run
```

After the account is created, set `PLATFORM_OWNER_ENABLED=false` and remove the bootstrap password from the environment. The owner role remains stored in the database. Do not use the sample demo password on a public server.

H2 data persists under `./data/forgeboard*`. Delete that data folder to reset a local test database. Uploaded files are stored separately under `./data/uploads` by default.

## PostgreSQL configuration

Create a database called `forgeboard`, then set the environment variables in the same PowerShell session:

```powershell
$env:SPRING_PROFILES_ACTIVE = "postgres"
$env:DB_URL = "jdbc:postgresql://localhost:5432/forgeboard"
$env:DB_USERNAME = "postgres"
$env:DB_PASSWORD = "your-local-password"
$env:DEMO_USER_PASSWORD = "replace-with-a-long-random-password"
mvn spring-boot:run
```

Do not commit database passwords, API keys, or SMTP credentials to source control.

## Enable Razorpay payments

Set Razorpay **test-mode** credentials on the server first:

```powershell
$env:RAZORPAY_KEY_ID = "rzp_test_..."
$env:RAZORPAY_KEY_SECRET = "..."
mvn spring-boot:run
```

A workspace owner/admin can then open **Plans & billing** and start checkout. ForgeBoard creates the order on the server, verifies the checkout signature, and calls Razorpay to confirm the payment is captured before switching the workspace to `ACTIVE`. The platform owner can request a full refund for a captured payment from **Platform console**. A successful refund suspends the related workspace plan.

The product pricing in this build (₹299 and ₹799 per workspace/month) is starter pricing and is not a final commercial commitment. Configure tax invoicing, legal business details, webhook operations, and a tested production payment setup before accepting live payments. No payment is marked successful when the gateway keys are missing or the provider cannot confirm capture.

## Enable support email

Support requests are saved in the database whether or not SMTP is configured. To send notifications to the support inbox, set:

```powershell
$env:MAIL_HOST = "smtp.your-provider.com"
$env:MAIL_PORT = "587"
$env:MAIL_USERNAME = "smtp-user"
$env:MAIL_PASSWORD = "smtp-password"
$env:SUPPORT_EMAIL = "support@forgesoft.in"
mvn spring-boot:run
```

If mail delivery fails, the support ticket remains saved. Configure SPF, DKIM, sender identity, and delivery monitoring for production.

## Calendar, history, recurring tasks, and shortcuts

- **Calendar:** The Calendar view shows due-dated tasks from all active boards in the current workspace. Select a task chip to open its task details. Tasks without a due date do not appear in the month grid.
- **Activity history:** The workspace timeline stores board, group, task, move, comment, and checklist actions. It displays the latest 100 recorded events. Existing activity from before this version is not backfilled.
- **Recurring tasks:** A task can repeat daily, weekly, monthly, or yearly, with an interval and optional end date. The next occurrence is created when the current instance is moved into a group whose name contains `Done`, `Completed`, or `Closed`. This is completion-driven recurrence; an overdue, unfinished occurrence does not automatically spawn its successor.
- **One-day reminder:** Reminder is enabled by default on tasks. The scheduler checks hourly for tasks due tomorrow and creates a persistent in-app notification for the selected workspace member when the assignee name matches a member; otherwise it notifies the task creator. A reminder is generated once per task/user. Email delivery also occurs when SMTP is configured. The scheduler requires the Spring Boot process to be running. Configure `APP_TIME_ZONE` (defaults to `Asia/Kolkata`) to match the team's timezone.
- **Keyboard shortcuts:** `Ctrl/⌘ + K` opens search, `N` starts a new task, `O` opens Overview, `B` opens Boards, `C` opens Calendar, `H` opens Activity history, `?` opens the shortcut guide, and `Esc` closes a dialog. Navigation shortcuts are paused while the user is typing in a field or a dialog is open.
- **Visual design:** Login and registration pages use an animated workspace preview and ambient backgrounds. The main workspace includes soft animated ambient shapes and hover/focus transitions. Animations are disabled/reduced when the operating system requests reduced motion.

To enable email reminders as well as support email, configure the `MAIL_HOST`, `MAIL_PORT`, `MAIL_USERNAME`, and `MAIL_PASSWORD` variables in the Enable support email section above. In-app notifications do not require SMTP.

## Main API routes

- `GET /api/health`, `GET /api/me`, `PATCH /api/me`, `POST /api/me/password`
- `GET/POST /api/boards`, `PATCH/DELETE /api/boards/{id}`
- `GET/POST /api/boards/{id}/columns`, `PATCH/DELETE /api/columns/{id}`
- `GET/POST /api/boards/{id}/tasks`, `GET/PATCH/DELETE /api/tasks/{id}`, `POST /api/tasks/{id}/move`
- `GET/POST /api/tasks/{id}/comments`
- `GET/POST /api/tasks/{id}/checklist`, `PATCH/DELETE /api/checklist/{id}`
- `GET/POST /api/tasks/{id}/attachments`, `GET /api/files/task/{id}`
- `GET/POST /api/members`, `PATCH/DELETE /api/members/{id}`
- `GET /api/analytics`, `GET /api/calendar?from=YYYY-MM-DD&to=YYYY-MM-DD`, `GET /api/history`
- `GET /api/notifications`, `PATCH /api/notifications/{id}/read`, `POST /api/notifications/read-all`
- `GET /api/billing`, `GET /api/billing/payments`, `POST /api/billing/checkout`, `POST /api/billing/verify`
- `GET/POST /api/support`, `PATCH /api/support/{id}`, support attachment routes
- Platform-owner-only: `GET /api/platform/overview`, `GET /api/platform/payments`, `POST /api/platform/payments/{id}/refund`
- STOMP endpoint: `/ws`, topic per board: `/topic/boards/{boardId}`

Mutating browser API requests use the Spring Security CSRF cookie/header. Do not disable CSRF globally in a hosted deployment.

## Important limits — not finished yet

These are intentionally not represented as complete features:

1. **Organization hierarchy:** one account currently resolves to one workspace. Multiple workspaces per user, departments, nested teams, invitations, invite acceptance, and email verification are not implemented.
2. **Advanced board experience:** Kanban, table/list, and a workspace calendar view are included. The calendar displays tasks with due dates. Timeline/Gantt, custom formulas, custom field types, board templates, archive/restore, dependency graphs, and advanced column types are not implemented.
3. **Collaboration scale:** board events and in-memory field locks work for a single application instance. Online-presence indicators, reconnect conflict UX, Redis-backed shared locks/pub-sub, and multi-instance testing are outstanding. The app has not been load-tested for 500 concurrent users.
4. **Analytics:** metrics are calculated from current saved tasks. Historical trend analysis, velocity, burndown, time tracking, and forecasting are not implemented; there are no fabricated forecasts.
5. **Billing operations:** checkout and full-refund requests are integrated through Razorpay when credentials are configured. Webhook reconciliation, automated renewal/dunning, proration, invoice PDFs, GST calculation, partial refunds, and a configurable multi-gateway admin UI are not implemented.
6. **Support operations:** requests are persisted, optionally emailed, and visible to the platform owner. Full ticket conversations/replies, SLA automation, and a complete attachment review workflow remain to be built.
7. **File safety:** files are stored privately outside the static web root with extension/size checks and authenticated workspace access. Malware scanning and managed object storage are not included. Do not accept untrusted uploads at scale until those controls are added.
8. **Production hardening:** this starter uses Hibernate `ddl-auto: update`; add Flyway migrations, security review, rate limits, audit logs, MFA, backup/restore tests, monitoring, and deployment secrets management. There is no independent penetration test.

## Hosting notes

GitHub Pages cannot run this Spring Boot application. Deploy the backend/UI to a Java-capable VPS or platform, use PostgreSQL, put HTTPS in front of it, and point `board.forgesoft.in` to that host. Keep `forgesoft.in` for the public marketing site if desired. Set `DEMO_USER_ENABLED=false` in production and create your real owner account through registration; then provision the platform-owner role with the one-time `PLATFORM_OWNER_ENABLED` bootstrap described above, and disable that bootstrap immediately afterward.

## Build verification status

The browser JavaScript passed `node --check`; the project YAML and POM were parsed; ZIP integrity was checked. A Maven build/test run could **not** be completed in the generation environment because Maven was not installed and Maven Central DNS/network access was unavailable. Run `mvn clean test` locally before deployment and fix any environment-specific issues it reports. This ZIP should be treated as a development MVP, not a verified production release.

## UI and board interaction update

This build includes the following board UX improvements:
- Sidebar has its own vertical scrolling area so the account/profile controls remain reachable on short laptop screens.
- Kanban groups use a horizontally scrolling track with fixed minimum widths; groups no longer compress over each other. Each group fills the available board height and its task list scrolls internally.
- Tasks can be dragged into another group and dropped before/after a specific task to persist their order. Task order is stored in the `position` column.
- Groups can be added, renamed, deleted when empty, and reordered by dragging the group header. The number of groups is not capped in the UI or API.
- Hover, focus, drag target, and responsive states have been improved throughout the interface.
- Added a ForgeSoft footer with support and company links.

### Database note
The Task entity includes position and recurrence metadata. With the default H2 database and Hibernate `ddl-auto: update`, new columns and the activity/notification tables are created automatically. For an existing production database, create and apply a proper Flyway/Liquibase migration before deployment; do not rely on Hibernate schema auto-update in production.
"# forgeboard" 
