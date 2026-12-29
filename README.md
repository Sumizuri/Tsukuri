# Tsukuri

Tsukuri is an app for making and testing sources in the Inkstone format, on a computer, an Android phone or an iPhone.
You open a repository folder, edit or build sources, run them, and check that they still work.

Tsukuri ships no sources and names no sites. You bring your own repository.

It runs on the Hashiri engine, which lives in its own repository and comes along as a submodule.

## What it does

**Make**

- **Start**: open a folder, or get a repository from GitHub or a link. It is cloned or downloaded as your own folder.
- **Sources**: every source in the repository, with filters, sorts, the last check result and actions per row.
  Delete moves a folder to the trash and takes it out of `versioning.json`.
- **Editor**: file tree, tabs, colors, line numbers, autocomplete, find and replace, live syntax check and auto save.
- **Blocks**: build a source without writing code.
  Paste a site address and Tsukuri reads the site by itself, from the list of titles to the pages of a chapter. It follows clear rules and uses no AI.
  It shows how sure it is of each part. What it could not find you pick by clicking on the page. Then it writes a plain `index.js`,
  which runs anywhere with no Tsukuri needed.
- **Repair**: when a site changes, Tsukuri finds which part broke, reads the site again and mends only that part.
  You see each change before it is used.
- **Extension**: open an extension made of Java code from its JAR, or install one, some or all from a list on the web. The list shows what is new, installed or has an update, by language. This is for testing only, for now.
  Hashiri turns its code into JavaScript, so it runs in the Playground, the console settings and the checks like a source.
  It can not be edited here. See [Extensions in a JAR](#extensions-in-a-jar).
- **Playground**: run any method of a source and see the result drawn and as JSON.
  Bad fields are marked, and an error line opens the editor at that line.

**Check**

- **Check all sources**: runs every source at once, each one alone with a time limit.
  One broken source never stops the rest.
  Each run is saved, so you see what newly broke, what got fixed and what is flaky.
  A full check walks a source like an app would: every feed, page 2, search, filters, settings, details, chapters and pages.
- **Changes and git**: status, a diff with line numbers, commit, fetch, pull, push and discard.

**Look inside**

- **Network**: every request a source made, with replay and copy as curl.
- **JS console**: run JavaScript inside a loaded source.
- **Selector tester**: try a CSS selector on any page.

**Also**

- A hidden browser for sites with a bot check, and a window to pass one by hand.
- Alerts when a source breaks: a desktop notice, or a message through ntfy or a Discord webhook.
- A command palette on Ctrl+K and keys for every screen.
- A command line and a local MCP server, so scripts and AI tools on your computer can use it.
  There is no AI inside the app.

## Systems

| System | Package | Hidden browser | Tested |
| --- | --- | --- | --- |
| Windows 10 and 11 | Setup file | WebView2, already on Windows | Yes |
| macOS on Apple chips | DMG | WebKit, already on the Mac | Not yet |
| Linux, Debian and Ubuntu | DEB | WebKitGTK, see below | Not yet |
| Android 8 and newer | Test APK from each GitHub build | Android System WebView, already on the phone | On an emulator |
| iPhone and iPad, iOS 15 and newer | None yet, build it on a Mac | WebKit, already on the phone | Not yet |

Mac and Linux builds come from the GitHub build. They have not been run on a real Mac or Linux computer yet.

## On a phone

The Android and iPhone apps have the same screens: reading a site by itself, blocks, repair, the editor, the playground, checks, network, console and selector tester.
Pages open inside the app, where you tap a part to pick it and hold it to see every choice.

What is different:

- A folder you open is copied into Tsukuri, since a phone gives no plain access to it. Share sends it back out as a zip.
- There is no git, no command line and no MCP server. Get from a link works, and downloads the files.
- A bot check opens as a page inside the app. Pass it, then press Done.
- Scheduled checks run only while Tsukuri is open.
- The phone asks once before Tsukuri may reach sites on your home network.

## Install

**Windows**: download `Tsukuri-<version>-setup.exe` from the [releases](https://github.com/Sumizuri/Tsukuri/releases) and run it.
It installs for your user only and needs no admin rights.
The app goes to `%LOCALAPPDATA%\Programs\Tsukuri`.

**Mac**: open `Tsukuri-<version>-mac-arm64.dmg` and drag Tsukuri to Applications.
The app is not signed, so the first time, right click it and pick Open.
If the Mac says the app is damaged, run this once:

```sh
xattr -dr com.apple.quarantine /Applications/Tsukuri.app
```

**Linux**: install the DEB.
The hidden browser needs WebKitGTK:

```sh
sudo apt install ./Tsukuri-<version>-linux-amd64.deb libwebkit2gtk-4.1-0
```

The app goes to `/opt/tsukuri`, with its launcher in `/opt/tsukuri/bin`.

Your settings and saved runs live here:

| System | Folder |
| --- | --- |
| Windows | `%APPDATA%\Tsukuri` |
| Mac | `~/Library/Application Support/Tsukuri` |
| Linux | `~/.config/tsukuri` |

## Your files

What you get or make goes into the Tsukuri folder, which is `~/Tsukuri` unless you pick another one in Settings, Files and data. On a phone it is the folder Tsukuri has on the shared storage, and on an iPhone it shows in the Files app.

| Folder | What goes in |
| --- | --- |
| `Repositories` | Repositories you downloaded |
| `Sources` | Sources on their own, each in a folder with its `index.js` |
| `Extensions` | Extensions in a JAR |

You do not have to keep to these folders. Tsukuri finds repositories, sources and extensions up to five folders deep, wherever you put them, and shows them under Your files on the Start page. There you can make folders and move things. What you moved keeps its place in the recent list, its saved runs and where it was downloaded from.

- Files from before stay where they are. Tidy up puts everything that is not in a folder yet into the folder of its kind.
- What already lies in a folder of yours is never moved by Tidy up, and nothing is ever written over.
- Do not want the three folders? Turn off Sort new things into folders in Settings.

On a Mac every Ctrl key in this file is Cmd.

## Extensions in a JAR

This part is for testing only, for now. Most extensions work, some do not, and how it behaves can change.

An extension is a program somebody else wrote, so Tsukuri checks it before any of its code runs.

- It has to be signed, and nothing in it may have changed since. Otherwise it is refused with the reason.
- The first time you open one by a new signer, Tsukuri shows the key and asks. No key is trusted from the start.
- A list on the web can be the JSON file (`index.json`) or the packed one (`index.pb`). It can name the key it uses. Tsukuri then says if the extension really has that key.
- Settings, Engine lists the signers you trust, and has the switch for the check. With the check off any JAR runs.

An extension that opens web pages needs the hidden browser, which has its switch in Settings, Engine.

Tsukuri comes with no list and no extension. Downloaded ones go into the `Extensions` folder of your Tsukuri folder.
In a terminal a JAR works in place of `<file>`, once you have trusted its signer in the window.

## Command line

Every check the window does also works in a terminal.
Add `--json` to get JSON.

```text
tsukuri                                   open the window
tsukuri list <repo>                       list the sources of a repository
tsukuri run <repo|file> <id> browse [feed]
tsukuri run <repo|file> <id> search <words>
tsukuri run <repo|file> <id> details <mangaId>
tsukuri run <repo|file> <id> chapters <mangaId>
tsukuri run <repo|file> <id> pages <mangaId> <chapterId>
tsukuri run <repo|file> <id> videos <mangaId> <chapterId>
tsukuri run <repo|file> <id> genres | feeds
tsukuri run <repo|file> <id> call <method> '<json list of arguments>'
tsukuri eval <repo|file> <id> <javascript>
tsukuri check <repo|file> <id> [--quick]
tsukuri check-all <repo> [--parallel 8] [--quick] [--only a,b] [--alert]
tsukuri select <url> <css selector> [--attr href] [--repo <repo> --source <id>]
tsukuri history [repo] [--last 10]
tsukuri files [--tidy]
tsukuri get <github page | owner/name | link> [--into <folder>]
tsukuri update <repo>
tsukuri render <url> [--wait css] [--script js] [--html]
tsukuri solve <url>
tsukuri hashes <repo> [--fix]
tsukuri delete <repo> <id> --yes
tsukuri blocks auto <site> [--into <folder> | --repo <folder> [--category <name>]] [--json]
tsukuri blocks repair <folder> [--apply]
tsukuri blocks new <folder> <site> [--template auto|plain|madara|themesia|json]
tsukuri blocks run <folder> browse [feed] | search <words> [--genre <id>] | details <id> | chapters <id> | pages <id> <chapter>
                             genres | sorts | videos <id> <episode> | genre <id> [feed] | sort <id> [feed]
tsukuri blocks code <folder>
tsukuri blocks write <folder>
tsukuri blocks suggest <url> <search|details|chapters|pages|genres|videos> <text on the page>
tsukuri ci <repo> [--changed <git base>] [--quick] [--files-only] [--format text|github|json] [--junit <file>] [--fail-on warn]
tsukuri ci init <repo>
tsukuri ai list | add <app> | remove <app> | test | tools
tsukuri guide [workflow|format|api|example|checks|blocks]
tsukuri mcp                               local MCP server on stdin and stdout
```

## MCP

`tsukuri mcp` is a local MCP server for AI apps such as Claude, Cursor, VS Code and Codex.
It talks over stdin and stdout and never opens a port.

### Add it to an AI app

Open Settings, then AI and command line.
Each AI app found on the computer has an Add button.
Tsukuri writes its entry into that app's MCP list and keeps the old file beside it as `.bak`.
Restart the AI app after.

The same from a terminal:

```powershell
tsukuri ai list
tsukuri ai add claudedesktop
```

Known apps: `claudedesktop`, `claudecode`, `cursor`, `vscode`, `windsurf`, `codex`, `gemini` and `lmstudio`.
A config file with comments in it is left alone, and Tsukuri says so.
Test MCP in Settings, or `tsukuri ai test`, starts the server once and counts its tools.

By hand, the entry looks like this on Windows:

```json
{
  "mcpServers": {
    "tsukuri": {
      "command": "C:\\Users\\you\\AppData\\Local\\Programs\\Tsukuri\\Tsukuri.exe",
      "args": ["mcp"]
    }
  }
}
```

On a Mac the command is `/Applications/Tsukuri.app/Contents/MacOS/Tsukuri`. On Linux it is the launcher in `/opt/tsukuri/bin`. Settings always shows the right one.

### What AI apps may do

Reading and running are always allowed.
Three switches in Settings decide the rest.
A tool that is off is not shown to the AI app at all.

| Switch | Default | Tools |
| --- | --- | --- |
| Change files | on | write and edit files, new and copied sources, entries, versions, hashes, block sources, downloads |
| Use git | off | commit, pull, push |
| Delete sources | off | delete a source, which still needs `confirm` |

Tools only open files inside a folder with `versioning.json`, and never inside `.git`.
Tools that change things run one at a time, in the order they came.

### Tools

| Group | Tools |
| --- | --- |
| Guide | `guide` |
| Run | `list_sources`, `source_info`, `source_settings`, `set_source_setting`, `run_method`, `call_method`, `eval_js`, `shape_check` |
| Check | `check_source`, `check_all`, `ci_check`, `last_run`, `run_history`, `source_history` |
| Files | `list_files`, `read_file`, `write_file`, `edit_file`, `undo_change`, `search_code`, `syntax_check` |
| Entries | `get_entry`, `update_entry`, `bump_version`, `hashes`, `fix_hashes`, `new_source`, `copy_source`, `delete_source` |
| Web | `fetch_url`, `test_selector`, `find_search`, `render_page`, `solve_check`, `browser_log` |
| Repositories | `recent_repos`, `get_repo`, `update_repo` |
| Git | `git_status`, `git_diff`, `git_log`, `git_commit`, `git_pull`, `git_push` |
| Blocks | `blocks_auto`, `blocks_repair`, `blocks_new`, `blocks_run`, `blocks_code`, `blocks_write`, `blocks_suggest` |

Most tools take `repo`. Left out, it is the repository last opened in the window.
`check_source` and `check_all` send progress while they run, and stop when the AI app cancels them.
Long lists are cut to 40 items and long texts are cut, with a note saying so. `max_items` or `full: true` shows more.
Tools give text, and JSON results also come as structured content.

`edit_file` takes many changes at once, which all apply or none do. It keeps Windows line ends as they are and says the line of each change.
Every file a tool changes is copied first, and `undo_change` puts it back, one change at a time.
A read waits for the changes sent before it.

### Guide, resources and prompts

The guide tells an AI app how to work: which tools to call for each job, the source format, the App API, a whole example source, checks and blocks.
The API part is made from the same list the editor suggests from.
Read it with the `guide` tool, as `tsukuri://guide/<topic>` resources, or with `tsukuri guide` in a terminal. Topics: `workflow`, `format`, `api`, `example`, `checks`, `blocks`.

Apps that ask for suggestions while a prompt is filled in get source ids, topics and repositories.

Other resources: `tsukuri://source/<id>` for a source's code and `tsukuri://run/last` for the last check run.

Prompts: `fix_source`, `new_source`, `review_source`, `triage_run` and `blocks_source`.

Every tool call is written to `tool-use.log` in the settings folder, and Settings shows the last ones.

## CI

`tsukuri ci` checks a repository the way a pull request needs.

- File checks: `versioning.json` parses, ids are not used twice, every `index.js` parses, sha256 matches, name and version are there, the hosts list is not empty.
- With `--changed <base>`, only the sources changed since that git base are checked, and a changed `index.js` must come with a new version.
- Then the sources run, as in Check all. `--quick` runs only the main steps, `--files-only` skips this.

Inside GitHub Actions the problems show as notes on the files, at the line of the entry in `versioning.json` or of the syntax error, and a table goes to the run's summary.
`--junit <file>` writes a test report.
It ends with exit code 1 when something is broken. `--fail-on warn` also fails on warnings.
AI apps get the same checks through the `ci_check` tool.

`tsukuri ci init <repo>` writes `.github/workflows/tsukuri.yml` into a source repository.
That workflow installs the Linux build of Tsukuri from this project's releases, checks the changed sources on every pull request, and checks every source once a day.
It needs a release with the Linux file first.

## Build

You need git and a JDK 17 or newer to start Gradle, on Windows, Mac or Linux.
Gradle downloads the Java 25 it packages with by itself.

The engine, Hashiri, is a submodule in the `engine` folder. Clone both together, then run the app:

```powershell
git clone --recurse-submodules https://github.com/Sumizuri/Tsukuri
cd Tsukuri
./gradlew :app:run
```

In a folder you already have, run `git submodule update --init` once.

To work on the engine as well, use a clone of your own. Name it with `-Phashiri=<folder>`, or leave `engine` empty and put the clone beside this folder as `hashiri`.

Other tasks:

| Task | What it makes |
| --- | --- |
| `:app:run` | Opens the window from the build. |
| `:app:writeLauncher` | `app/build/tsukuri.args`, so `java @app/build/tsukuri.args help` runs the command line. |
| `:app:createDistributable` | The app folder in `app/build/compose/binaries`. |
| `:app:packageSetup` | Windows: `app/build/installer/Tsukuri-<version>-setup.exe`. |
| `:app:packageDmg` | Mac: a DMG in `app/build/compose/binaries/main/dmg`. |
| `:app:packageDeb` | Linux: a DEB in `app/build/compose/binaries/main/deb`. |
| `:android:assembleDebug` | A test APK in `android/build/outputs/apk/debug`. |

Each system can only build its own package. The APK builds on all of them, with the Android SDK installed and its path in `ANDROID_HOME`, or in `local.properties` of this folder and of the engine.

For iPhone you need a Mac with Xcode and XcodeGen. Run `xcodegen` in the `ios` folder, open `Tsukuri.xcodeproj` and pick your own team to put it on a phone.

The version comes from `app.version` in `gradle.properties`.
A Mac bundle needs a first number above zero, so a 0.x version is written as 1.0.0 inside the bundle. The app still shows the real version.

### The browser helper

The hidden browser is a small Rust program in `engine/webhelper`.
With Rust installed, the build makes it by itself.
On Linux it also needs `libwebkit2gtk-4.1-dev`, `libgtk-3-dev` and `libsoup-3.0-dev`.
Without Rust, everything else works and pages that need a browser fail with a clear message.

The Windows setup file needs Rust too, since its launcher is a Rust program in `app/launcher`.

### GitHub build

`.github/workflows/build.yml` builds every package on each push to `main`. A pull request leaves the Mac and iPhone packages out and only compiles the iPhone code.
Each build then runs the app: `help`, `guide`, an MCP start with its tool list, and the made-up source in `.github/smoke`.
A tag like `v0.2.0` or `0.2.0` also makes a release with the version of the tag, once every file is built.

Each commit names the engine commit it is built with, so an old version can be built again. Dependabot opens a pull request when the engine moved on.

## Files

| Place | What is there |
| --- | --- |
| `app/src/jvmMain/.../cli` | Command line and MCP server |
| `app/src/jvmSharedMain/.../core` | Repositories, checks, history, git, alerts, the browser |
| `app/src/jvmSharedMain/.../core/blocks` | Blocks: the model, the code it writes, page picking |
| `app/src/jvmSharedMain/.../core/auto` | Reads a whole site by itself, and mends a source |
| `app/src/jvmSharedMain/.../ui` | Every screen |
| `app/src/jvmMain/.../setup` | The Windows setup and uninstall |
| `app/launcher` | The Rust launcher of the setup file |

## License

MIT. See [LICENSE](LICENSE).
