# Mobile Studio

A VS Code-inspired IDE for Android phones and tablets. Kotlin + Jetpack Compose UI, CodeMirror 6 in a WebView, a real PTY-backed terminal, and a bundled CPython with pip.

Version 0.2.0. **This source has not been compiled yet** (it was written without an Android SDK). Expect a few compile or runtime fixes on the first build; see "First build" below.

## What is implemented

| Area | Status |
| --- | --- |
| Editor | CodeMirror 6: syntax highlighting for 25+ languages, autocomplete, bracket matching and auto-close, folding, in-file search, undo/redo, multi-tab with per-tab undo history, light/dark/extension themes, symbol key row above the keyboard |
| Files | Recursive explorer, create/rename/delete, project folders, project-wide search (plain or regex), export project as zip, autosave on pause |
| Terminal | Real `/system/bin/sh` on a pseudo-terminal (native `forkpty`-style code in `pty.cpp`), ANSI colours and cursor handling, multiple tabs, ESC/TAB/CTRL/arrow keys. Input is line-based, so full-screen TUIs (vim, htop) will not work. |
| Python | ABI detection, bundled interpreter, standard library unpacked on first run, pip via `ensurepip`, install/uninstall/upgrade/list, local `.whl` install with tag validation, separately updateable runtime package |
| Extensions | Zip with `extension.json`: themes, snippets, shell commands, file runners (this is how extra languages get a Run button) |
| Run | Run button for `.py` and `.sh`, plus any runner an extension declares |

## First build

1. `bash tools/prepare_python.sh 3.14.10` (downloads official CPython Android builds from python.org and stages them under `app/src/main/jniLibs` and `app/src/main/assets/python`).
2. Open in Android Studio (JDK 17, SDK 35, NDK + CMake 3.22.1) and sync. Gradle runs `npm install && npm run build` in `editor-web/` automatically (needs Node 18+). Pass `-PskipEditorBuild` to skip.
3. Or push to GitHub: `.github/workflows/build.yml` does all of the above and uploads a debug APK.

## Python and architectures

Official CPython Android builds exist for **arm64-v8a and x86_64 only**. On `armeabi-v7a` and `x86` the app installs and runs (editor, files, shell) but the Python panel reports Python as unavailable. No wheel or interpreter is ever executed on an ABI it was not built for.

The interpreter ships as native libraries (`libpythonbin.so` launcher built from `pyexec.c`, plus `libpython3.14.so`) because Android 10+ blocks executing downloaded binaries from app-writable folders. The standard library and pip packages are data and update at runtime.

### Runtime updates

Settings > "Python runtime update source" takes an https URL to a manifest:

```json
{
  "version": "3.14.11",
  "minor": "3.14",
  "packages": {
    "arm64-v8a": { "url": "https://.../stdlib-arm64-v8a.zip", "sha256": "..." },
    "x86_64":    { "url": "https://.../stdlib-x86_64.zip",    "sha256": "..." }
  }
}
```

The zip has the same layout as `assets/python/stdlib-<abi>.zip` (`lib/python3.14/...`). Updates are only accepted for the same minor version as the bundled interpreter and only when the SHA-256 matches. Moving to a new minor version needs an app update.

## Storage layout (and one deviation)

```
Android/media/com.mobilestudio/Projects/      projects
Android/media/com.mobilestudio/Exports/       zip exports
Android/data/com.mobilestudio/files/extensions|config|cache/
<app internal>/Python/runtime|bin|pip|site-packages/
```

`Python/` lives in app-internal storage instead of `Android/data/...` because shared storage is mounted `noexec`: native extension modules (`.so`) cannot be loaded from there. Change `StoragePaths.pythonRoot` if you want the spec path and accept pure-Python-only packages.

## Writing an extension

See `samples/sample-extension/extension.json`. Zip its contents and install from the Extensions panel.

## Known limits

- Terminal input is line-buffered; no full-screen apps.
- pip installs with `--target`, so dependencies already present are reinstalled rather than skipped.
- Wheels must carry an `android_<api>_<abi>` tag (or be pure Python); desktop manylinux wheels are rejected with an explanation.
- Language servers, debugging and git are not implemented.
