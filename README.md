# Tally Import Manager

A plain-Java (no Spring Boot) tray application for the Tally server PC.

Every 5 minutes it asks the developer team's API which companies have orders ready.
For those companies it opens TallyPrime in NOGUI mode (2 companies at a time) and calls
your TDL function. Your TDL does the real import and tells the API; the company then
drops off the API list.

```
every 5 min -> API list -> match code in companies.json -> batches of 2
            -> tally.exe /NOGUI /NOINILOAD /LOAD:<number> /TDL:<file> /ACTION:CALL:<function>
            -> wait for BOTH -> next batch -> (cycle ends) -> wait 5 min -> repeat
```

---------------------------------------------------------------------------

## 1. Folder structure

```
tally-import-manager/
├─ pom.xml                      Maven build (Java 21, Jackson, one runnable JAR)
├─ build.bat / run.bat / run-console.bat
├─ .vscode/launch.json          "Run" button in VS Code
├─ README.md
└─ src/main/java/com/tally/backgroundservice/
   ├─ Main.java                 starts everything, single instance, exit
   ├─ model/
   │   ├─ Company.java          code + name + number
   │   └─ AppSettings.java      all settings with defaults
   ├─ config/
   │   ├─ DefaultCompanies.java your hardcoded starter list (first run only)
   │   ├─ CompanyStore.java     load / validate / save companies.json
   │   ├─ SettingsStore.java    load / validate / save settings.json
   │   └─ JsonFiles.java        safe JSON writing (temp file + backup)
   ├─ api/
   │   └─ ReadyCompanyClient.java  calls the API, parses the code list
   ├─ tally/
   │   └─ TallyLauncher.java    starts ONE Tally, waits, timeout/kill
   ├─ service/
   │   ├─ ImportScheduler.java  the 5-minute timer (cycles never overlap)
   │   ├─ BatchRunner.java      dedupe, lookup, batches of 2, parallel
   │   └─ ServiceStatus.java    live state shared with the screens
   ├─ logging/
   │   ├─ DailyLogger.java      current.log + midnight rename
   │   └─ LogCleaner.java       deletes logs older than 3 months
   ├─ ui/
   │   ├─ TrayManager.java      tray icon + right-click menu
   │   ├─ ManagerWindow.java    window with 4 tabs
   │   ├─ StatusPanel.java      Status tab
   │   ├─ CompaniesPanel.java   Companies tab
   │   ├─ LogsPanel.java        Logs tab
   │   └─ SettingsPanel.java    Settings tab
   └─ util/
       ├─ AppPaths.java         where config/ and logs/ live
       └─ SingleInstanceLock.java  blocks a second copy
```

Files the app creates by itself (next to the JAR):

```
config/settings.json        settings (edited in the Settings tab)
config/companies.json       company list (edited in the Companies tab)
config/*.bak                backup of the version before the last Save
logs/current.log            today's log
logs/29-11-2026.log         older days (renamed at midnight)
app.lock                    single-instance lock
```

---------------------------------------------------------------------------

## 2. One-time setup on the development PC (VS Code)

1. Install **JDK 21** and set `JAVA_HOME` (folder that contains `bin`, not `bin\java.exe`).
   Check: `java -version`, `javac -version`, `echo %JAVA_HOME%`.
2. Install **Extension Pack for Java** in VS Code (includes Maven for Java).
3. Open this folder in VS Code (**File > Open Folder**). Wait until Maven finishes
   downloading Jackson (bottom-right status bar).

## 3. Run from VS Code (for testing)

- Open `Main.java` and press **Run** above `main`, or press **F5** (uses `.vscode/launch.json`).
- When run from VS Code, `config/` and `logs/` are created in the project folder.
- Log lines also print in the VS Code terminal.

## 4. Build the JAR

In VS Code: Maven panel > backgroundservice > Lifecycle > **clean**, then **package**.
Or double-click `build.bat`, or run `mvn clean package`.

Result: `target/tally-import-manager.jar` (one file, includes Jackson).

## 5. Install on the server PC

1. Create a folder, for example `C:\TallyImportManager`.
2. Copy into it: `tally-import-manager.jar` and `run.bat` (and `run-console.bat` for testing).
3. The server needs **Java 21 (JRE or JDK)**. Check `java -version`.
4. Double-click `run-console.bat` the first time. The window opens on the **Settings** tab.
5. Fill in the Settings (see section 6) and press **Save**.
6. Open the **Companies** tab, enter your real companies, press **Save**.
7. Close the console version (File > Exit) and use `run.bat` from now on (no console window).

## 6. Settings to fill in (Settings tab)

| Setting | What to enter |
|---|---|
| Tally.exe path | e.g. `C:\Program Files\TallyPrime\tally.exe` |
| TDL file path | path of your TDL file, or empty if it is already loaded through Tally.ini |
| TDL function name | the function called with `/ACTION:CALL:<name>` |
| API URL | the URL that returns the ready company list |
| API key / header name | only if the list API needs a key (header name default `X-API-Key`) |
| Check interval | 5 (minutes) |
| Batch size | 2 |
| Timeout per company | 30 (minutes). Make it longer than your slowest normal import |
| Keep logs for | 3 (months) |

Until **API URL** and **function name** are filled in, the service only logs
"Setup incomplete" and does nothing.

The command that is run for each company (visible in the log):

```
"C:\Program Files\TallyPrime\tally.exe" /NOGUI /NOINILOAD /LOAD:<company number> /TDL:<tdl> /ACTION:CALL:<function>
```

## 7. Start automatically when the server starts

Option A - Startup folder: press `Win+R`, type `shell:startup`, put a shortcut to `run.bat` there.

Option B - Task Scheduler: create a task "At log on" that runs `C:\TallyImportManager\run.bat`,
"Start in" = `C:\TallyImportManager`.

The app runs in the logged-in user's session (it needs the tray). If the server is rebooted,
the user must log in (use auto-logon if needed). Disconnecting from Remote Desktop is fine;
**signing out** stops the app.

## 8. Daily use

- **Tray icon:** green = waiting, yellow = Tally running, grey = paused, red = problem.
  Double-click = open window. Right-click = Open / Check Now / Pause / Exit.
- Closing the window with **X only hides it**. To stop the app use **File > Exit** or tray > Exit.
- **Companies tab:** double-click a cell to edit, Add, Delete, then **Save**.
  Save is refused (nothing changes) if any Code/Name/Number is empty or a code is repeated.
  Saved changes are used from the next check; no restart.
- **Logs tab:** pick the day (Today = `current.log`), type a company code or any word in
  Filter, press Refresh.

## 9. How the rules are implemented

| Rule | Where |
|---|---|
| Check every 5 min; next check starts only after the whole cycle ended | `ImportScheduler` |
| Nothing ready = nothing runs | `ImportScheduler.cycle()` |
| No duplicates, unknown codes skipped, never the same company twice at once | `BatchRunner` |
| 2 Tally at a time, wait for both, then next batch | `BatchRunner.runOneBatch()` |
| Company list editable at runtime, saved only if all fields filled, else last good file stays | `CompanyStore` |
| Timeout kills a hung Tally | `TallyLauncher` |
| Day-wise log, renamed at midnight | `DailyLogger` |
| Delete logs older than 3 months (by date in file name) | `LogCleaner` |
| Only one copy running | `SingleInstanceLock` |

## 10. Things to know / adjust later

- **API format:** `ReadyCompanyClient.parse()` accepts `["C001"]`, `[{"companyCode":"C001"}]`,
  `{"companyCodes":[...]}` and `{"data":[...]}`. When you have the real sample, only that method
  needs changing (and the header name in Settings).
- **A company that failed** (timeout etc.) is still on the API list, so it is retried on the next check.
- **Pause** is not remembered after a restart (the app starts running).
- Test that **two Tally instances** can run together on your licence, that your TDL function
  shows **no GUI/message box** (otherwise Tally never exits and the timeout kills it), and that
  nobody has the same company open in a normal Tally window while the service runs.
- A Tally run that crosses midnight has its early lines in the old day's file and later lines
  in the new day's file (each line has its own time).
