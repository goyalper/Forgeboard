# ForgeBoard 2.0 — Spring Boot workspace MVP

ForgeBoard is a single-application project management workspace built with **Java 21, Spring Boot 3.5, Thymeleaf, vanilla JavaScript, Spring Security, JPA, and WebSocket/STOMP**. It does not use React or a separate Node frontend.

This revision replaces the earlier UI prototype with a server-backed application. It is an **expanded MVP**, not a fully production-certified SaaS. The core flows below are implemented; production integrations and several advanced roadmap items are still outstanding.

## What works in this build

- Account registration, sign-in with a password or Google, optional two-factor authentication, BCrypt password storage, logout, profile details, and password changes.
- A workspace is created for each new account, with a 30-day trial. Trial expiry is checked on the server for write operations.
- Workspace membership and roles (`OWNER`, `ADMIN`, `MANAGER`, `MEMBER`). Tech admins manage everyone; managers manage the employees of their department. See **Who can do what**.
- Workspace-scoped boards, dynamic groups/columns, task creation/editing/deletion, task movement by drag and drop, and a table/list view.
- Default subtasks per group, drag-and-drop group order, and several boards on one screen.
- Task priority, several assignees, due date, description, subtasks (checklists), comments, and private task attachments.
- WebSocket board-change broadcasts and temporary 90-second field locks. JPA optimistic versioning helps reject stale task updates.
- Workspace dashboard and live-data analytics for task counts, completion, overdue tasks, priority and assignee workload.
- Support ticket creation, status tracking, optional private attachments, and optional SMTP notification to the configured support address.
- Razorpay order creation, checkout signature verification, server-side confirmation that the payment is captured, workspace plan activation, payment history, and full-refund requests from the platform-owner console.
- A separate platform-owner overview and payment/refund panel. Platform-owner access is distinct from customer workspace admin roles.
- Calendar view across active workspace boards, searchable activity history, recurring tasks (daily/weekly/monthly/yearly), one-day-ahead in-app reminders, optional SMTP email reminders, and a keyboard shortcut guide.
- Responsive UI with light and dark themes, reduced-motion support, a command palette, and a keyboard shortcut for every action.
- Designed HTML emails for task activity, reminders, account security, and support.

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

This account is a development-only **workspace owner** account, not a ForgeSoft platform-owner account. It is **off by default**. To create it for local evaluation, set this environment variable before starting the app:

```powershell
$env:DEMO_USER_ENABLED = "true"
mvn spring-boot:run
```

Or start it with the setting already on:

```powershell
powershell -ExecutionPolicy Bypass -File .\start-demo.ps1
```

To keep it on for this computer however the app is started, put `app.demo.enabled=true` in `config/application.properties` (ignored by git). Delete that file to turn it off.

The same setting also creates one login for each sign-in type, all with the demo password, and a "Demo Company" with sample tasks:

| Sign-in type | Email | Company code |
|---|---|---|
| Application owner | `owner@demo.test` | none |
| Company tech admin | `admin@demo.test` | `demo-company` |
| Company manager | `manager@demo.test` | `demo-company` |
| Employee / executive | `employee@demo.test` | `demo-company` |

The application owner login can see every company in the database and its password is public. These four therefore work only while the app runs with `DEMO_USER_ENABLED=true` on a local H2 database. On PostgreSQL, the three company logins also work if `DEMO_USER_PASSWORD` is a private password of at least 16 characters; the application owner login never does. Any other start disables them.

On Render, the password is generated and shown under **Environment** as `DEMO_USER_PASSWORD`. Changing it later does not change the password of demo accounts that already exist.

Turning the setting off does not disable `owner@forgesoft.in` if an earlier run already created it. Disable that account from the platform console, or change its password, before exposing the database publicly.

You can also create a normal customer account from the **Create an account** link on the sign-in page. New registrations receive a 30-day workspace trial.

### Configure your real ForgeSoft platform-owner account

For a non-demo owner account, leave the demo user disabled and bootstrap a separate platform owner with a long password. Run this once against the database you intend to keep:

```powershell
$env:DEMO_USER_ENABLED = "false"
$env:PLATFORM_OWNER_ENABLED = "true"
$env:PLATFORM_OWNER_EMAIL = "your-owner-email@forgesoft.in"
$env:PLATFORM_OWNER_PASSWORD = "use-a-unique-password-of-at-least-16-characters"
mvn spring-boot:run
```

If an account with that email already exists, it is promoted only when `PLATFORM_OWNER_PASSWORD` matches its current password. Otherwise the app refuses to start, because sign-up does not verify who owns an email address.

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

A workspace owner/admin can then open **Plans & billing** and start checkout. ForgeBoard creates the order on the server, verifies the checkout signature, and calls Razorpay to confirm the payment is captured before switching the workspace to `ACTIVE`. The platform owner can request a full refund for a captured payment from **Platform console**. A successful refund takes back the plan that payment bought.

The starting prices (₹299 and ₹799 per workspace/month, editable by the application owner) are examples, not a final commercial commitment. Configure tax invoicing, legal business details, webhook operations, and a tested production payment setup before accepting live payments. No payment is marked successful when the gateway keys are missing or the provider cannot confirm capture.

## Enable Google sign-in

The **Continue with Google** button appears only when Google credentials are configured. In the Google Cloud console, create an OAuth client ID of type **Web application** and add this authorized redirect URI (plus the same path on your public domain):

`http://localhost:8080/login/oauth2/code/google`

```powershell
$env:GOOGLE_CLIENT_ID = "....apps.googleusercontent.com"
$env:GOOGLE_CLIENT_SECRET = "..."
mvn spring-boot:run
```

- A new Google user gets an account and workspace with a 30-day trial, the same as registration. The account has no password.
- If the email already has a ForgeBoard account, the user signs in with their password once to connect Google. Sign-up does not verify email ownership, so the two are never connected automatically.
- Behind an HTTPS proxy, set `SERVER_FORWARD_HEADERS_STRATEGY=framework` and have the proxy set `X-Forwarded-Proto` and `X-Forwarded-Host`. Otherwise the redirect URI is sent as `http://` and Google rejects it.

## Sign-in types and company sign-in pages

`/login` offers four sign-in types, each with its own screen and start page:

| Sign-in type | Stored role | Start page |
|---|---|---|
| Application owner | platform role `PLATFORM_OWNER` | Platform console |
| Company tech admin | `OWNER` or `ADMIN` | Company code, sign-in links, and people per role |
| Company manager | `MANAGER` | Open, late, and done work per person |
| Employee / executive | `MEMBER` | Their own tasks |

Company types first ask for the company code, for example `/login?as=manager&company=acme`. Tech admins copy these links, or change the code, from their Overview. An account is refused on another role's or company's screen. Every company gets a code from its name; companies from before this feature get one at the next start. A tech admin who doesn't know the code can sign in without it.

The screen never grants anything: permissions come from the stored role. Whether managers can change boards and groups, and whether they can let employees change groups, depends on the company's plan.

## Who can do what

| | Tech admin | Manager | Employee / executive |
| --- | --- | --- | --- |
| Own profile and photo | Yes | Yes | Yes |
| Company profile, logo and code | Yes | No | No |
| People | Everyone except the company owner; roles and departments | Add, edit and remove employees of their department | No |
| Tasks they see | All | General tasks, their own, their department's, and those they created | General tasks and those assigned to them |
| Create, edit, assign, delete tasks | Yes, to anyone | Yes, to themselves and their department | No |
| Move tasks, subtasks, comments, files | Yes | Yes | Yes, on tasks they see |
| Groups (columns) | Yes | Yes, if the plan allows | Only if their manager or a tech admin allows it, and the plan does |
| Boards | Yes | Yes, if the plan allows | No |

- **Departments:** a department is a manager and their employees. Tech admins set it under **People > Edit**. Until someone has a department, only tech admins manage them and see their tasks.
- **General tasks** have nobody assigned; everyone in the company sees them.
- The rules also apply to search, calendar, activity, log downloads, analytics, files and notifications. A task someone can't see answers "not found".
- Tasks of a removed person go to their manager, or to whoever removed them, unless others share the task.
- Assignees are linked by account. Older tasks that only had a name are linked at the first start; if the name matches nobody, only tech admins and the manager who created the task see it.

## Undo and redo

Use the arrows on the board, `Ctrl+Z` and `Ctrl+Y` for your own task changes: creating, editing, moving and deleting. The list is kept until the page is closed or reloaded, and holds 50 steps. A step is refused if somebody has changed the same thing since. Subtasks added by a group, or a repeat created by finishing a task, are not taken back.

Deleted tasks are kept for 7 days with their comments, subtasks and files. The person who deleted one, or a tech admin, can also restore it from **Activity > Task history**. Deleting a board is final.

## Plans and limits

The application owner manages plans under **Platform console > Plans**: name, description, monthly price, how many people and boards are allowed, whether managers can change boards and groups, whether they can let chosen employees change groups, and whether the plan is on sale. Tech admins can always change boards, and every role can work on tasks. Plans are hidden rather than deleted.

- **A purchase keeps its terms.** The limits are copied when a plan is bought and stay the same until its validity ends, whatever the application owner changes later. Companies that paid before this feature keep the terms in force at the first start with it.
- **After validity ends**, the company can still read its work but must buy a plan that is on sale to keep editing.
- **Buying early** queues the new plan. It starts when the current one ends, and only one plan can be queued.
- **Plans paid by cash or bank transfer:** the application owner uses **Set plan** next to a company to give it any plan, including a hidden one, with a last day and the amount received. It replaces the current plan at once and appears in payments as `Manual`. A plan already queued still follows it.
- **Free trials** follow the current trial plan, so changes to it apply to them straight away.
- **Lower limits** never remove people or boards; they only stop new ones.
- **Refunds** take back only the plan that payment bought. If a queued plan is left, it starts at once.

The three original plans start without limits. Validity dates are shown as `27 Jan 2027`.

## Two-factor authentication

Each person can turn this on under **Your profile**. They scan a QR code with any authenticator app and get 10 single-use recovery codes. It applies to Google sign-in as well.

- Turning it on or off signs out the person's other devices.
- Five wrong codes lock code entry for that account for 15 minutes. The count is kept in memory, so it is per server and resets on restart.
- The authenticator secret is stored unencrypted in `app_users.totp_secret`, so protect database backups. If someone loses both their phone and their recovery codes, set that column and `recovery_codes` to `NULL` for their account.

## Enable email

Without SMTP, activity still appears under **Notifications** in the app and support requests are still saved. To send email, set:

```powershell
$env:MAIL_HOST = "smtp.your-provider.com"
$env:MAIL_PORT = "587"
$env:MAIL_USERNAME = "smtp-user"
$env:MAIL_PASSWORD = "smtp-password"
$env:MAIL_FROM = "board@forgesoft.in"          # defaults to MAIL_USERNAME
$env:APP_BASE_URL = "https://board.forgesoft.in" # used for links in emails
$env:SUPPORT_EMAIL = "support@forgesoft.in"
mvn spring-boot:run
```

People are emailed when a task is assigned to them, when a task they own or created changes, is completed, or is deleted, when someone comments on a task they follow, and the day before a task is due. Nobody is emailed about their own actions, and each kind can be turned off under **Your profile**. Welcome, account security, and support emails are always sent.

The design is one template, `templates/email/message.html`; the wording is in `ActivityNotifier`. Running the tests saves a sample of each email in `target/emails`.

If mail delivery fails, the change itself is kept and a warning is logged; the email is not retried. Configure SPF, DKIM, sender identity, and delivery monitoring for production.

## Groups, subtasks, and several boards

- **Default subtasks:** A group can hold a list of default subtasks, set when adding the group or later under **Edit group**. A task receives them when it enters the group: by drag, by keyboard, from its edit form, when it is created there, or as the next recurring task. Moving a task within its group adds nothing.
- **Changing subtasks on a task:** Tick, rename, add, or remove them freely; the group's defaults stay as they are. Each card shows how many are ticked, such as 1/3. Changing the defaults does not touch tasks already in the group.
- **Returning to a group:** Each group gives each default to a task only once, so ticks, renames, and removals are kept. Only defaults that are new since the last visit are added. A default is also skipped while the task has an unticked subtask with the same text.
- **Order of groups:** Drag a group by its header and drop it anywhere along the row, press `{` or `}`, or choose a position under **Edit group** (useful on touch screens). Everyone viewing the board sees the new order.
- **Done tasks:** A task is done when it is in the last group of its board. Groups named like `Done`, `Completed`, or `Closed` also count wherever they stand. This drives the tick on cards, analytics, overdue and reminder checks, completion emails, and repeats. It follows the current order, so reordering groups or adding one at the end changes which tasks are done. On a board with one group, only the name counts.
- **Several boards:** Press `S` on the Boards page and tick the boards to show together. Each one stays live and fully editable, and the choice is remembered in that browser. Board shortcuts apply to the outlined board, which is the one last used. Tasks cannot be moved between boards.

## Calendar, history, recurring tasks, and shortcuts

- **Calendar:** The Calendar view shows due-dated tasks from all active boards in the current workspace. Select a task chip to open its task details. Tasks without a due date do not appear in the month grid.
- **Activity history:** The workspace timeline stores board, group, task, move, comment, and checklist actions. It displays the latest 100 recorded events, for all boards or the one chosen. Existing activity from before this version is not backfilled.
- **Task history:** Each task shows its full lifecycle: who changed what (old and new values), and how long it spent in each group. History stays available from the Activity history page after a task is deleted. Tasks from before this version show only what was recorded at the time.
- **Log downloads:** The Activity history page downloads CSV logs for one board or all boards. *Task-wise* logs list every event task by task; *column-wise* logs list every event group by group, showing when tasks entered and left. A single task's log can be downloaded from its details. Times use `APP_TIME_ZONE`. Events recorded before this version have no group, so column-wise logs list them under "Not recorded".
- **Recurring tasks:** A task can repeat daily, weekly, monthly, or yearly, with an interval and optional end date. The next occurrence is created when the current instance is done (see **Done tasks** above). This is completion-driven recurrence; an overdue, unfinished occurrence does not automatically spawn its successor.
- **One-day reminder:** Reminder is enabled by default on tasks. The scheduler checks hourly for tasks due tomorrow and creates a persistent in-app notification for everyone assigned to the task. For a general task it notifies the person who created it.
- **Keyboard shortcuts:** Every action has one. Press `?` for the full list or `Ctrl/⌘ + K` to search tasks and commands. On a board, the arrow keys select a task and `Shift` with an arrow moves it. Single-key shortcuts pause while typing. They are all defined in `static/js/shortcuts.js`.

To enable email reminders, see the Enable email section above. In-app notifications do not require SMTP.

## Main API routes

- `GET /api/dashboard` returns the start page data for the signed-in role; `GET|PUT /api/company` reads and saves the company profile (name, address, phone, email, website, GST number), `PATCH /api/company` changes the company code and `POST|DELETE /api/company/logo` the logo (tech admins only).
- `POST|DELETE /api/me/photo` sets your photo; `GET|POST /api/members`, `PATCH|DELETE /api/members/{id}` manage people.
- Tasks take `assigneeIds` (user ids; an empty list makes a general task). `POST /api/tasks/{id}/restore` undoes a delete.
- `GET /api/platform/plans`, `POST /api/platform/plans`, `PUT /api/platform/plans/{id}`, `PUT /api/platform/workspaces/{id}/plan` (application owner only)
- `GET /api/health`, `GET /api/me`, `PATCH /api/me`, `POST /api/me/password`, `DELETE /api/me/google`
- `POST /api/me/two-factor/setup`, `/enable`, `/disable`, `/recovery-codes`
- `GET /api/search?q=`, `GET /api/due`
- `GET/POST /api/boards`, `PATCH/DELETE /api/boards/{id}`
- `GET/POST /api/boards/{id}/columns`, `PATCH/DELETE /api/columns/{id}` (`name`, `defaultSubtasks`: a list of texts)
- `PUT /api/boards/{id}/columns/order` (`columnIds`: every group on the board, left to right)
- `GET/POST /api/boards/{id}/tasks`, `GET/PATCH/DELETE /api/tasks/{id}`, `POST /api/tasks/{id}/move`
- `GET /api/tasks/{id}/history`, `GET /api/tasks/{id}/history/export`, `GET /api/history/export?by=task|column&boardId={optional}`
- `GET/POST /api/tasks/{id}/comments`
- `GET/POST /api/tasks/{id}/checklist`, `PATCH/DELETE /api/checklist/{id}`
- `GET/POST /api/tasks/{id}/attachments`, `GET /api/files/task/{id}`
- `GET/POST /api/members`, `PATCH/DELETE /api/members/{id}`
- `GET /api/analytics`, `GET /api/calendar?from=YYYY-MM-DD&to=YYYY-MM-DD`, `GET /api/history?boardId={optional}`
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
8. **Production hardening:** this starter uses Hibernate `ddl-auto: update`; add Flyway migrations, security review, rate limits on sign-in, audit logs, backup/restore tests, monitoring, and deployment secrets management. There is no independent penetration test.

## Deploy to Render

`render.yaml` describes the whole setup: the web app (built from `Dockerfile`), PostgreSQL, and `forgeboard.forgesoft.in`.

- **CI/CD:** every push builds and tests the app, then starts the Docker image against PostgreSQL with 512 MB of memory. Render deploys `main` only when both checks pass, and keeps the old version running if the new one fails its health check.
- **Work flow:** push a branch, wait for the green tick, then merge it to `main`.
- **Secrets:** add mail, Google, Razorpay and `PLATFORM_OWNER_` values in Render under **forgeboard > Environment**, never in `render.yaml`. This repository is public.
- **Free plan limits:** the app sleeps after 15 minutes without visitors and takes a minute or more to wake. Uploaded files are lost on every restart. SMTP ports 25, 465 and 587 are blocked. The free database expires 30 days after it is created. Move to paid plans and add a disk for uploads before real customers use it.

## Hosting notes

GitHub Pages cannot run this Spring Boot application. Deploy the backend/UI to a Java-capable VPS or platform, use PostgreSQL, put HTTPS in front of it, and point `board.forgesoft.in` to that host. Keep `forgesoft.in` for the public marketing site if desired. Set `DEMO_USER_ENABLED=false` before real customers use the site. Create the platform owner with the one-time `PLATFORM_OWNER_ENABLED` bootstrap described above **before** opening registration to the public, and disable that bootstrap immediately afterward.

## Build verification status

The browser JavaScript passed `node --check`; the project YAML and POM were parsed; ZIP integrity was checked. A Maven build/test run could **not** be completed in the generation environment because Maven was not installed and Maven Central DNS/network access was unavailable. Run `mvn clean test` locally before deployment and fix any environment-specific issues it reports. This ZIP should be treated as a development MVP, not a verified production release.

## UI and board interaction update

This build includes the following board UX improvements:
- Sidebar has its own vertical scrolling area so the account/profile controls remain reachable on short laptop screens.
- Kanban groups use a horizontally scrolling track with fixed minimum widths; groups no longer compress over each other. Each group fills the available board height and its task list scrolls internally.
- Tasks can be dragged into another group and dropped before/after a specific task to persist their order. Task order is stored in the `position` column.
- Groups can be added, renamed, deleted when empty, and reordered by dragging the group header, with the keyboard, or under **Edit group**. The number of groups is not capped in the UI or API.
- Hover, focus, drag target, and responsive states have been improved throughout the interface.
- Added a ForgeSoft footer with support and company links.

### Database note
The Task entity includes position and recurrence metadata. With the default H2 database and Hibernate `ddl-auto: update`, new columns and the activity/notification tables are created automatically. For an existing production database, create and apply a proper Flyway/Liquibase migration before deployment; do not rely on Hibernate schema auto-update in production.
"# forgeboard" 
