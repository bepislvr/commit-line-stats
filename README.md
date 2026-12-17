# Commit Line Stats

Shows line counts next to each file in IntelliJ's Commit tool window:

    Main.java  src\main\java  +12 ~3 −2

- green `+` = lines added
- blue `~` = lines modified
- red `−` = lines deleted

## Build it (once)

1. Clone this repository, or download it as a ZIP (**Code → Download ZIP**) and unzip it.
2. In IntelliJ: **File → Open…** and pick the `commit-line-stats` folder. Choose **Trust Project**.
   IntelliJ imports it as a Gradle project and downloads what it needs (the first time takes a few minutes).
3. Open the **Gradle** tool window (elephant icon on the right) and run
   **commit-line-stats → Tasks → intellij platform → buildPlugin**.
   Or, in the Terminal in that project: `gradlew buildPlugin` (Windows) / `./gradlew buildPlugin`.
4. The plugin is now at `build/distributions/commit-line-stats-1.0.0.zip`.

## Install it

1. In your normal project: **Settings (Ctrl+Alt+S) → Plugins → ⚙ → Install Plugin from Disk…**
2. Pick `commit-line-stats-1.0.0.zip` (don't unzip it) and restart IntelliJ.
3. Open the Commit tool window (Alt+0). The counts appear after a moment.

## If the build fails

- **"Unsupported class file major version"**: Gradle is running on a Java version that's too new.
  Go to **Settings → Build, Execution, Deployment → Build Tools → Gradle → Gradle JVM** and pick a
  **Java 21** JDK (use "Download JDK…" if you don't have one), then build again.

## Notes

- Counts come from IntelliJ's own diff, so they can differ slightly from `git diff --stat`.
- Binary and very large files (over ~3 MB) show no counts.
- To change the colours, edit the three `JBColor` values at the top of `LineStatsRenderer.java`.
