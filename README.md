# Packaging Wizard for Maven

`pkgwiz` is an interactive installer builder for Maven projects that remembers your answers between runs.

Run it from any directory: it asks a few questions, shows a summary, and on confirmation runs `mvn clean package`, bundles the jar with a trimmed Java runtime using `jpackage`, and wraps the result in a native installer for the platform it runs on.

| Platform | Output                                           | Status    |
| -------- | ----------------------------------------------------- | --------- |
| Windows  | `<app-name>-<version>-windows-setup.exe` (Inno Setup) | supported |
| Linux    | `.deb` / `.rpm`                                       | planned   |
| macOS    | `.dmg` / `.pkg`                                       | planned   |

## Features

- Builds the project and picks the right jar (fat jar first).
- Bundles its own Java runtime: the people installing the app don't need Java.
- Per-user or all-users installs, an optional PATH entry, shortcuts and icons.
- Shows the project's `LICENSE` in the installer automatically.
- Optional add-on (e.g. an `engines/` folder) with a name you choose, shown as a checkbox in the installer.
- New installers upgrade old installations of the same project in place.
- Remembers your answers per project and offers them as defaults on the next run.

## Requirements

- **Java 21** or later to run the wizard.
- **JDK 17+** with `jpackage`, found through `JAVA_HOME`, the JDK running the wizard, or `PATH`.
- **Maven** on `PATH`, `MAVEN_HOME`, or a Maven wrapper (`mvnw`) in the project.
- **Windows:** [Inno Setup 6.3+](https://jrsoftware.org/isdl.php). `ISCC.exe` is looked up on `PATH` and in the default install folders; otherwise the wizard asks for its location once and remembers it.

Missing tools are reported before any prompt is shown.

## Installation

Get the latest Windows installer from the [Releases page](https://github.com/lacavel/packaging-wizard/releases/latest) and run it:

```bash
packaging-wizard-0.1.0-windows-setup.exe
```

Alternatively, download the raw release folder and add it to your `PATH`.

## Usage

```bash
pkgwiz [new|clean] [options]

    new                 Build an installer for the Maven project (default)
    clean               Forget the saved answers for the project
    -p, --path <dir>    Project directory (default: current directory)
        --all           With clean: forget everything, for all projects
    -h, --help          Show this help
```

The installer is created in `./pkgwiz/` in the current directory, whichever project `--path` points to.

## Prompts

Defaults come from your saved answers for the project first, then from its `pom.xml`.

| Prompt              | Default                                                                   | Notes                                                                                                                                                 |
| ------------------- | ------------------------------------------------------------------------- | ----------------------------------------------------------------------------------------------------------------------------------------------------- |
| App name            | `<name>` from the pom                                                     | Shown in the installer, Start menu and Apps & Features. Also sets the install folder (`my_app`) and installer file (`my-app-…`) names                 |
| Version             | pom version without qualifier                                             | Always read from the pom. Numeric only: `1.2.0-SNAPSHOT` becomes `1.2.0`                                                                              |
| Publisher           | pom `<organization><name>`, else the first developer's `<name>` or `<id>` |                                                                                                                                                       |
| App type            | `console`                                                                 | `console` or `gui`                                                                                                                                    |
| Command name        | artifactId                                                                | Console apps only: the executable name users type                                                                                                     |
| Add to PATH         | console: always offered                                                   | GUI apps: asked. The installer shows a checkbox, checked by default for console apps and unchecked for GUI apps. Uninstalling removes the PATH entry. |
| Install for         | `user`                                                                    | `user`, `all-users`, or `ask` (the end user chooses when installing)                                                                                  |
| App icon            | none                                                                      | `.ico` on Windows                                                                                                                                     |
| Installer icon      | the app icon                                                              |                                                                                                                                                       |
| Trim Java runtime   | yes                                                                       | Uses `jdeps` to bundle only the modules the app uses. Answer no if the app loads JDK modules by reflection.                                           |
| Add-on              | none                                                                      | A file or folder (relative to the project), installed as-is into the install dir. Blank, `none` or a path that doesn't exist means no add-on.         |
| Add-on name         | the add-on's file or folder name                                          | Asked only when there is an add-on. Shown in the installer's component list, e.g. `Third-party engines`                                               |

After reviewing the summary, confirm to build the installer.

## Output

```text
pkgwiz/
├── my-app-1.2.0-windows-setup.exe
└── build/              intermediate files (app image, generated setup.iss), wiped on each run
```

### Install locations

| Scope       | Windows                                                     |
| ----------- | ----------------------------------------------------------- |
| `user`      | `%LOCALAPPDATA%\Programs\<folder>` (no admin rights needed) |
| `all-users` | `%ProgramFiles%\<folder>`                                   |

`<folder>` is the app name in snake_case: `My App` installs to `my_app`. The end user can still change the folder in the installer.

### Installer extras

These need no prompt:

- **License page:** shown when the project root has a `LICENSE`, `LICENSE.txt` or `LICENSE.md` file.
- **License files:** every file or folder in the project root whose name starts with `LICENSE`, `LICENCE`, `COPYING`, `NOTICE` or `THIRD-PARTY` (any case, e.g. `THIRD-PARTY-LICENSES.txt`, `NOTICE.md`, `LICENSES/`) is installed as-is into the install dir, as part of the main application. Add-ons can't use these names.
- **Add-on:** when set, the installer shows a checkbox list: _Main application_ (always installed, can't be unchecked) and the add-on under the name you gave it (checked by default). A folder such as `engines/` installs to `<install dir>\engines`, next to the app's `.exe`, under whatever path the user picked. The names `app` and `runtime` are reserved by the app image, and license file names are reserved too.
- **GUI apps:** get a Start menu shortcut, an optional desktop shortcut, and a "Launch" checkbox at the end of the install.

### Which jar is packaged

1. `target/*-fat.jar`, if present.
2. Otherwise, a jar the shade plugin replaced in place (it has an `original-*.jar` sibling).
3. Otherwise, the plain jar, plus `target/lib/` if that folder exists.

The main class is read from the jar manifest, falling back to the pom's `exec.mainClass` property.

## Saved answers

Answers are saved per project, keyed by `groupId.artifactId`, after each successful build:

- **Linux / macOS**: `~/.config/pkgwiz/`
- **Windows**: `%APPDATA%\pkgwiz\`

`pkgwiz clean` deletes the current project's answers; `pkgwiz clean --all` deletes everything.

The installer's identity (the Inno Setup AppId) is derived from `groupId:artifactId`. It never needs to be stored, and every build of the same project upgrades the previous installation, on any machine, even after `pkgwiz clean`.

## Licensing

This project is licensed under the MIT License - see [`LICENSE`](LICENSE) for details.

This tool bundles [JLine](https://github.com/jline/jline3), distributed under the BSD 3-Clause License. See [`THIRD-PARTY-LICENSES.txt`](THIRD-PARTY-LICENSES.txt) for the full notice.

## Author

- **lacavel**
