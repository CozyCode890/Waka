# About Audio Directory (`assets/audio/`)

This directory holds the user-supplied audio track played by Waka's **About** screen (`AudioPlayerPane` using `javafx.media`).

## Why this directory ships empty

Waka is distributed under **GPL-3.0-or-later** because it links `weka-stable` 3.8.7 in-process. Including a copyrighted master recording in a public GPLv3 repository or installer would make the distribution non-redistributable. No audio binaries are committed here (see `.gitignore`).

## How to add local audio

1. Place one supported audio file in this directory:
   - `.mp3`
   - `.wav`
   - `.m4a`
   - `.aac`
   - `.aiff`
2. Open **About** in Waka (from **Settings**, the Command Palette `Application: About`, or by clicking `Weka 3.8.7` on the status bar).

Waka checks the following locations in priority order:

1. `-Dwaka.audioDir=<path>`
2. `<installDir>/assets/audio` (when running from a packaged installation)
3. `<workingDir>/assets/audio`

If no supported audio file is found, the About audio player stays ready and offers **Open Official Video** to open the official video in your default browser.
