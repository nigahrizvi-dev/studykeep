# StudyKeep

A Google-Keep-style notes app for students. Create notes and checklists, pin them, sort them into categories by dragging, and search across everything.

Deadlines in your text ("submit by Friday 5pm") are detected automatically, and you can accept or dismiss reminders for them. An Urgent view and banner keep upcoming deadlines visible. The app also has 8 colour themes (4 light, 4 dark) and Windows tray notifications.

StudyKeep works offline. Notes are saved on your computer right away and sync to the cloud when you're back online.

Built with Java 21, JavaFX and Supabase.

## How it works

```
Screen (FXML + CSS)         Login, Register, ForgotPassword, StudentDashboard
Controller (ui/controller)  reads the form and calls a service
Service (service)           checks the rules, then calls the DAO
DAO (dao)                   Supabase implementation (online) and local file (offline)
SupabaseClient (api)        the only class that talks to the internet
Supabase                    SQL functions + PostgreSQL tables with Row Level Security
```

Each note is saved to `~/.studykeep/` first, then `SyncService` sends it to Supabase within seconds (and checks again every 10 seconds). If there is no internet, the status shows *Offline · N unsynced*, and the changes upload when the connection returns. If two edits conflict, the most recent save wins.

Accounts and password emails are handled by Supabase Auth. Row Level Security and the SQL functions ensure each student sees only their own notes.

## Project structure

```
StudyKeep/
├── pom.xml                       Maven build (Java 21, JavaFX 21, Gson)
├── build-installer.bat           builds the Windows installer
├── database/                     SQL files, run in order in Supabase
│   ├── 01_tables.sql
│   ├── 02_security_and_functions.sql
│   └── 03_seed_data.sql
├── packaging/
│   ├── studykeep.ico             app icon
│   └── install-startup.ps1       optional: start StudyKeep with Windows
└── src/main/
    ├── resources/
    │   ├── supabase.properties   your Supabase settings (not in Git, see below)
    │   └── com/studykeep/        FXML screens, CSS and themes, icon
    └── java/com/studykeep/
        ├── Launcher.java         entry point used by the installer
        ├── StudyKeepApp.java     start-up, tray, first screen
        ├── api/                  SupabaseClient
        ├── dao/                  database and offline interfaces and implementations
        ├── model/                Note, Category, CheckItem, User and other data classes
        ├── service/              NoteService, SyncService, AuthService, reminders
        ├── security/             saved sign-in
        └── ui/                   screens, controllers, themes, tray notifications
```

## Setup

### 1. Create a Supabase project

1. Create a project at [supabase.com](https://supabase.com).
2. In **SQL Editor**, run these files in order: `database/01_tables.sql`, `database/02_security_and_functions.sql`, `database/03_seed_data.sql`. They are safe to run again.
3. In **Authentication > Sign In / Providers > Email**, keep **Confirm email** on and set the minimum password length to 8.
4. In **Authentication > Email Templates**, make sure each email contains `{{ .Token }}`, because the app asks for a code:
   * *Confirm signup*: `<h2>Welcome to StudyKeep</h2><p>Your code is <b>{{ .Token }}</b></p>`
   * *Reset Password*: `<h2>Reset your StudyKeep password</h2><p>Your code is <b>{{ .Token }}</b></p>`
5. In **Authentication > Emails > SMTP Settings**, add your own SMTP provider, such as Gmail with an app password, Brevo, or Resend. Supabase's built-in sender only allows a few emails per hour.

### 2. Create `supabase.properties`

`supabase.properties` is not included in this repository, because it holds your project's private settings. Create the file at `src/main/resources/supabase.properties`:

```
supabase.url=https://YOUR-PROJECT-REF.supabase.co
supabase.anonKey=YOUR-ANON-KEY
http.timeoutSeconds=10
```

Find both values in **Project Settings > API** in Supabase. Use the `anon` public key. Never put the `service_role` key in this file.

## Run in development

Requires JDK 21 and Maven:

```
mvn javafx:run
```

App data is stored in `~/.studykeep/`.

## Build the Windows installer

```
build-installer.bat
```

The script checks for Java, jpackage, and Maven, then builds the app. It creates:

* `dist\StudyKeep-1.0.0.exe` if WiX Toolset 3.14 is installed, or
* `dist\StudyKeep-1.0.0-portable.zip` if it isn't.

The script stops if `supabase.properties` is missing or still has placeholder values.

To start StudyKeep in the tray every time Windows starts, run:

```
powershell -ExecutionPolicy Bypass -File packaging\install-startup.ps1
```

## Accounts

* **Sign up**: enter your name, email, and a password of at least 8 characters. A code is emailed to you. Type it to activate the account.
* **Sign in**: stays saved on your computer, storing only tokens and never your password. StudyKeep opens straight to your notes, even offline.
* **Forgot password**: a code is emailed to you. Enter it with a new password. Your other sign-ins end, and your notes stay.
* Each student sees only their own notes.
