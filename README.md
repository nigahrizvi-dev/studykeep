# StudyKeep (Java 21, JavaFX, Supabase)

A Google-Keep-style notes app for students: notes and checklists, pinning, categories (drag a card onto one),
search, deadlines found in the text ("submit by Friday 5pm") with reminders you accept, an Urgent view and banner,
8 colour themes (4 light, 4 dark), Windows tray notifications, and offline use with automatic sync.

This version follows the **Desktop app template (Java, JavaFX and Supabase)**. The old embedded sync server,
its SMTP mailer and its JSON database are gone: Supabase Auth handles accounts and emails, and PostgreSQL
functions handle the notes.

## 1. How a click travels

```
Screen (FXML + CSS)              Login, Register, ForgotPassword, StudentDashboard
Controller (ui/controller)       reads the form, calls a service (UiTask for anything online)
Service (service)                Guard.requireRole + Validator, then the DAO
DAO interface (dao)              SyncDao, ProfileDao, NoteCacheDao
DAO implementation               dao/supabase (RPC calls), dao/local (offline copy on this computer)
SupabaseClient (api)             the ONLY class that uses the internet
Supabase SQL function            sync_changes, get_my_profile, set_my_theme: check the role again
PostgreSQL tables + RLS          locked: the app can never read or write a table directly
```

StudyKeep is **offline first**: a note is saved on the computer at once (`~/.studykeep/users/<account>.json`),
then `SyncService` sends it to Supabase within seconds (and every 10 s). Without internet the status pill
says *Offline · N unsynced* and everything still works; the changes go up when the connection is back.
Conflicts: last save wins (by `updated_at`), exactly as before.

## 2. Folder structure

```
StudyKeep/
├── pom.xml                       Maven (Java 21, JavaFX 21 controls + fxml, Gson)
├── build-installer.bat           builds the Windows installer with jpackage
├── README.md   .gitignore
├── packaging/studykeep.ico       app icon
├── packaging/install-startup.ps1 optional: start in the tray with Windows
├── docs/                         UML of the old version (update it for the report)
├── database/                     run in order in Supabase > SQL Editor
│   ├── 01_tables.sql             profiles, categories, notes, note_items (+ CHECKs)
│   ├── 02_security_and_functions.sql   RLS, app_private helpers, the RPC functions
│   └── 03_seed_data.sql          repairs accounts made before 02 was run
└── src/main/
    ├── resources/
    │   ├── supabase.properties   project URL + anon key
    │   └── com/studykeep/
    │       ├── fxml/             Login, Register, ForgotPassword, StudentDashboard
    │       ├── css/app.css       layout and shapes
    │       ├── css/themes/       the 8 colour themes (unchanged)
    │       └── images/icon.png
    └── java/com/studykeep/
        ├── Launcher.java         needed for jpackage, don't remove
        ├── StudyKeepApp.java     start-up, safety net, tray, first screen
        ├── config/AppConfig      reads supabase.properties
        ├── api/                  SupabaseClient, AuthTokens
        ├── security/Session      who is signed in (saved sign-in, no password)
        ├── exception/            AppException + Validation, BusinessRule, Network, SessionExpired, Server
        ├── util/                 Json, Validator, Alerts, AppLog
        ├── ui/                   SceneRouter, UiTask, ErrorHandler, Animations, EnumConverter, Theme, TrayNotifier
        ├── ui/controller/        Login, Register, ForgotPassword, DashboardController (abstract), StudentDashboard
        ├── model/                User (abstract) > Student, UserFactory, Role, Note, Category, CheckItem, enums
        ├── dao/                  interfaces; dao/supabase and dao/local implement them
        └── service/              AuthService, Guard, NoteService, SyncService, ProfileService, reminder/
```

Left out from the template on purpose: `TableStyler` and `Money` (StudyKeep has no tables or prices) and the
moving colour blobs behind the screens (they would change StudyKeep's look).

## 3. Set up Supabase (once)

1. Create a project at supabase.com.
2. **SQL Editor**: run `database/01_tables.sql`, then `02_security_and_functions.sql`, then `03_seed_data.sql`.
   All three are safe to run again.
3. **Project Settings > API**: copy the Project URL and the `anon` public key into
   `src/main/resources/supabase.properties`. Keep **Enable Data API** on.
4. **Authentication > Sign In / Providers > Email**:
   * keep **Confirm email ON** (StudyKeep checks that the email address is real, like the old version did),
   * set **Minimum password length** to 8.
5. **Authentication > Email Templates**. The app asks for a code, so each email must contain `{{ .Token }}`:
   * *Confirm signup*: e.g. `<h2>Welcome to StudyKeep</h2><p>Your code is <b>{{ .Token }}</b></p>`
   * *Reset Password*: e.g. `<h2>Reset your StudyKeep password</h2><p>Your code is <b>{{ .Token }}</b></p>`
6. **Authentication > Emails > SMTP Settings**: add your own SMTP (Gmail app password, Brevo, Resend, ...).
   Supabase's built-in sender only mails your own team members and allows very few emails per hour, so
   students would not get their codes without it.

To block a student: `UPDATE profiles SET status = 'BLOCKED' WHERE email = '...';`

## 4. Run while developing

    mvn javafx:run

Requires JDK 21 and Maven. Data lives in `~/.studykeep/` (saved sign-in, offline notes, `logs/`).
A local Supabase (`supabase start`, http://127.0.0.1:54321) is also accepted in `supabase.properties`.

## 5. Build the installer

    build-installer.bat

It checks for java, jpackage and mvn, refuses to build while `supabase.properties` still has placeholders,
runs `mvn clean package`, and then:
* with **WiX Toolset 3.14** on PATH: `dist\StudyKeep-1.0.0.exe` (desktop shortcut, Start menu, folder chooser,
  per-user install, Java bundled inside);
* without WiX: `dist\StudyKeep-1.0.0-portable.zip`.

`UPGRADE_ID` in the script was generated once for StudyKeep. Keep it for every new version, so a new
installer replaces the old one. Raise `APP_VERSION` for each release.

Optional: `powershell -ExecutionPolicy Bypass -File packaging\install-startup.ps1` starts StudyKeep in the tray
at every Windows sign-in, so reminders pop up even when the window is closed.

## 6. Accounts

* **Create account**: name, email, password (8+). Supabase emails a code; the account is usable only after
  the code is typed. *Send me a new code* resends it. Signing in before confirming sends a new code and
  opens the code step.
* **Sign in** stays saved on the computer (tokens only, never the password), so StudyKeep opens straight to
  the notes, also offline. Tokens refresh by themselves.
* **Forgot password?**: Supabase emails a code; type it with a new password. Every sign-in of the account
  ends, the notes stay, and you sign in again with the new password.
* Too many tries are slowed down by Supabase's own rate limits (this replaces the old 5-try lockout).
* Each student sees only their own notes: every SQL function uses `auth.uid()`, and a note id that belongs to
  another account is ignored.

## 7. What changed from the old version

| Before | Now |
|---|---|
| `server` module (JDK HTTP server), `server-data.json`, PBKDF2 hashes, own tokens | Supabase Auth + PostgreSQL |
| SMTP settings on the server, emailed link for password reset | Supabase email templates, a code typed in the app |
| ⚙ server address button | gone: the Supabase URL is built in |
| Sign-in pop-up dialog | Login, Register and Forgot password screens in the same style |
| `common` module with public fields | `model` package with private fields and getters |
| `Repository` | `NoteService` (rules) + `NoteCacheDao` (offline file) |
| `.bat` launchers + `build-windows.ps1` | `build-installer.bat` with jpackage (.exe installer) |
| Theme saved only on one computer | also saved in the profile, so it follows the student |

Notes, checklists, pins, categories, drag and drop, search, deadline detection, reminder rules and choices,
Accept / Dismiss / Mark done, Urgent view, banner, themes, tray notifications and offline use work as before.
Notes saved by the old version are not moved over automatically.
