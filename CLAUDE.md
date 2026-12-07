# Waka

Desktop ML shell (VS Code shape) over `weka-stable` 3.8.7 in-process, GPL-3.0-or-later, Windows x64.
Stack: JDK 25 LTS, JavaFX 27, AtlantaFX 3.0.0, Ikonli Feather, Maven (`core` -> `app` -> `dist`).

## Build & Test
Machine default `JAVA_HOME` is JDK 21; set JDK 25 per process before running Maven:
`$env:JAVA_HOME='C:\Program Files\Eclipse Adoptium\jdk-25.0.5.10002-hotspot'; .\mvnw.cmd verify`
GUI tests run off-screen (`-4000,-4000`). Never pass `-Dwaka.visible=true` without asking the user first.

## Where We Are
- Stage: **v1.0.0 released** (S01–S06; 198 tests + 3 visible-only benchmarks; CI = `.github/workflows/ci.yml` on windows-latest). Open: test `Waka-Setup-1.0.0.exe` on a clean Windows 10 VM (non-admin).
- Package: `.\mvnw.cmd -Ppackage clean package` -> `dist/target/app-image/Waka/Waka.exe` (launcher spawns a child process; the JVM lives there). Installer: `.\installer\build-installer.ps1` -> `installer/Output/Waka-Setup-<version>.exe`.
- Roadmap & tasks: [memory/ROADMAP.md](memory/ROADMAP.md)
- Architecture, UX specs & gotchas: [memory/SPEC.md](memory/SPEC.md)

## Rules
1. Reply in Vietnamese; write code, comments, and filenames in clear, learner-friendly English.
2. Ask multiple-choice questions (with a recommendation) before direction changes: adding/dropping dependencies, modules, v1 scope, or editing `README.md`.
3. UI workflow: code JavaFX directly and render off-screen PNGs via `ShellSnapshot` for user review before locking; only sketch quick HTML for very complex screens (e.g. `OptionsEditor`).
4. Module fence: `core` has zero JavaFX imports; `app` has zero `weka.*` imports.
5. Every visible UI string goes through `ResourceBundle` (English only in v1).
6. Tick `[x]` in `memory/ROADMAP.md` as soon as a task finishes; update `memory/SPEC.md` in place if a technical fact changes.
7. Skip reading `target/`, `*.jar`, and large `*.arff` data bodies.
