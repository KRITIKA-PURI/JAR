# Setup Guide: Java API Rate Limiter

This guide takes you from a fresh computer to a running dashboard. It takes about
15 minutes, most of it downloads.

---

## 1. Install the JDK (Java 17 or newer)

You need a **JDK** (not just a JRE). Java 21 is recommended.

1. Go to **https://adoptium.net** and download **Temurin 21 (LTS)** for your system.
2. Run the installer.
   - **Windows:** on the "Custom Setup" screen, set **"Set JAVA_HOME variable"** and
     **"Add to PATH"** to *"Will be installed on local hard drive"*.
   - **macOS:** the `.pkg` installer sets everything up.
   - **Linux (Ubuntu/Debian):** `sudo apt install openjdk-21-jdk` works too.
3. Open a **new** terminal (Command Prompt / PowerShell on Windows) and check:
   ```
   java -version
   ```
   You should see `openjdk version "21..."` (anything 17 or higher is fine).

## 2. Install Maven

**Windows**
1. Download the **Binary zip archive** from https://maven.apache.org/download.cgi
   (e.g. `apache-maven-3.9.x-bin.zip`).
2. Unzip it to `C:\Program Files\Maven`, so that `C:\Program Files\Maven\bin\mvn.cmd`
   exists.
3. Press Start, type **"environment variables"**, and open **"Edit the system environment
   variables"**. Click **Environment Variables...**.
4. Under **System variables**:
   - If `JAVA_HOME` is missing, click **New** and set it to your JDK folder, e.g.
     `C:\Program Files\Eclipse Adoptium\jdk-21.x.x-hotspot`.
   - Select **Path**, click **Edit**, then **New**, and add `C:\Program Files\Maven\bin`.
5. Click OK, then open a **new** terminal and check:
   ```
   mvn -v
   ```

**macOS:** `brew install maven` (install Homebrew from https://brew.sh first if needed).

**Linux:** `sudo apt install maven`

`mvn -v` should print the Maven version **and** a Java version of 17 or higher. If it
shows an older Java, fix `JAVA_HOME` (see Troubleshooting).

> **Using IntelliJ IDEA?** It has Maven built in, so you can skip this step and use
> IntelliJ's Maven panel instead (see step 4B). You still need the JDK.

## 3. Get the project

1. Unzip **java-api-rate-limiter.zip** somewhere simple, e.g. `C:\Projects\` or
   `~/Projects/`.
2. Open a terminal **inside** the `java-api-rate-limiter` folder (the one that contains
   `pom.xml`).
   - **Windows:** open the folder in File Explorer, type `cmd` in the address bar and
     press Enter.
   - **macOS:** right-click the folder and choose **New Terminal at Folder**.

## 4A. Run from the terminal

**Step 1: build and run the tests.** The first run downloads JavaFX, SQLite and the
other libraries (about 50 MB), so it takes a few minutes. Later runs take seconds.
```
mvn test
```
You should see `Tests run: 119, Failures: 0, Errors: 0` and `BUILD SUCCESS`.

**Step 2: open the dashboard.**
```
mvn javafx:run
```
Or double-click `run-dashboard.bat` (Windows), or run `./run-dashboard.sh` (macOS/Linux).

**Step 3: run the comparison demo.** It runs each of the four algorithms for 10 seconds
under the same burst load, so about 45 seconds in total.
```
mvn compile exec:java "-Dexec.args=demo burst 10"
```
Or use `run-demo.bat` / `./run-demo.sh`. Other profiles: `steady`, `ramp-up`,
`ramp-down`.

> On macOS/Linux, if a `.sh` script says "permission denied", run
> `chmod +x *.sh` once.

## 4B. Run from IntelliJ IDEA

1. **File > Open**, select the `java-api-rate-limiter` folder (or its `pom.xml`), and
   choose **Open as Project**. IntelliJ detects Maven and downloads the libraries. Wait
   for the progress bar at the bottom to finish.
2. Check the JDK: **File > Project Structure > Project > SDK** should be 17 or newer.
   Pick your Temurin JDK if needed.
3. **Run the tests:** right-click `src/test/java` and choose **Run 'All Tests'**.
4. **Run the dashboard:** open the **Maven** panel (right edge), then
   **java-api-rate-limiter > Plugins > javafx**, and double-click **javafx:run**.
5. **Run the demo:**
   1. Open `src/main/java/com/ratelimiter/Main.java`.
   2. Click the green arrow next to `main`, then **Modify Run Configuration...**.
   3. Set **Program arguments** to `demo burst 10`, then run.

   Running `Main` with no arguments opens the dashboard. You may see a harmless warning:
   "Unsupported JavaFX configuration".

## 5. Try the dashboard (2-minute walkthrough)

1. Leave the defaults (Token Bucket, Burst, 5 clients) and press **Start**.
2. Watch the chart:
   - During each burst, the **red** rejected line jumps up.
   - In the quiet periods it falls back to zero. That is the server recovering.
3. While it's running, change **Algorithm** to **Sliding Window**. The status line shows
   the switch, and the counts restart for the new algorithm.
4. Type `abc` into **Limit** after the run, then press Start. An error dialog explains
   the problem.
5. Open the **History** tab:
   - Every run is listed.
   - Click one to see its traffic second by second.
   - **Export CSV...** saves the run list as a spreadsheet file.

## 6. Change the settings (optional)

Defaults live in `src/main/resources/config.properties`. To override them without
touching the source:
1. Copy that file to the project folder (next to `pom.xml`).
2. Edit the copy. It wins over the bundled one.

Every key is explained in the README.

## 7. Look inside the database (optional)

The app creates `ratelimiter.db` in the folder you ran it from.
1. Install **DB Browser for SQLite** (https://sqlitebrowser.org).
2. Open the file.
3. Browse the `simulation_run` and `request_log` tables, or run SQL such as:
   ```sql
   SELECT algorithm, total_requests, accepted, rejected FROM simulation_run ORDER BY id DESC;
   ```
Close DB Browser before starting a new simulation, so the file is not locked.

---

## Troubleshooting

| Problem | Fix |
|---------|-----|
| `'mvn' is not recognized` / `mvn: command not found` | Maven's `bin` folder is not on PATH (step 2). Open a **new** terminal after changing PATH. Or use IntelliJ (step 4B). |
| `mvn -v` shows Java 8 or 11 | `JAVA_HOME` points to an old JDK. Set it to your JDK 17+ folder and open a new terminal. |
| `error: release version 17 not supported` | Same cause: Maven is using an old JDK. Fix `JAVA_HOME`. |
| `JavaFX runtime components are missing` | Start the dashboard with `mvn javafx:run` (or run `Main`), not by running `DashboardApp` directly. |
| `Could not resolve dependencies` on first build | Needs internet for the first build. Check your connection or proxy, then run `mvn test` again. |
| Dashboard shows "Database unavailable" | The `db.url` folder doesn't exist or isn't writable. The simulation still runs; fix the path in `config.properties`. |
| `database is locked` | Close DB Browser for SQLite (or any other program using `ratelimiter.db`). |
| Tests fail only under heavy load | Some simulation tests use real time. Close heavy programs and run `mvn test` again. |

## Command cheat sheet

```
mvn test                                            run all tests
mvn javafx:run                                      open the dashboard
mvn compile exec:java "-Dexec.args=demo burst 10"   comparison demo
mvn clean                                           delete build output (target/)
```
