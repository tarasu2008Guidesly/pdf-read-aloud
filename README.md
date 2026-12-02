# PDF Read Aloud — desktop app

A PDF viewer that reads aloud. You can pick the voice and start from any page, line, word or selection.
It runs fully offline on Windows, macOS and Linux, using the voices installed on your computer.

## Installers this project produces

| System  | File | How to install |
|---------|------|----------------|
| Windows | `PDF-Read-Aloud-1.0.0-win-x64.exe` | Setup wizard: Start menu and desktop shortcut |
| Windows | `PDF-Read-Aloud-1.0.0-portable.exe` | No install: just double-click it |
| macOS   | `PDF-Read-Aloud-1.0.0-mac-universal.dmg` | Drag to Applications (Intel and Apple Silicon) |
| Linux   | `PDF-Read-Aloud-1.0.0-linux-x86_64.AppImage` | `chmod +x` it, then run it |
| Linux   | `PDF-Read-Aloud-1.0.0-linux-amd64.deb` | `sudo apt install ./PDF-Read-Aloud-…deb` |
| Android | `PDF-Read-Aloud-1.0.0-android.apk` | Open the .apk on the phone and allow "Install unknown apps" (Android 7+) |

## Option A: build all three on GitHub (easiest, free)

Each system's installer has to be built on that system. GitHub's free build machines do all three at once.

1. Create a new GitHub repository and upload this whole folder, including `.github/workflows/build.yml`.
2. Open the repository's **Actions** tab, choose **Build installers**, and click **Run workflow**.
3. After about 10 minutes, open the finished run. Under **Artifacts**, download
   `installers-windows-latest`, `installers-macos-latest` and `installers-ubuntu-latest`.
4. To publish them as a Release instead, push a tag: `git tag v1.0.0 && git push --tags`.

## Option B: build on your own computer

Install Node.js 22 or newer (https://nodejs.org), then run this in this folder:

```
npm install
npm start          # try the app without building an installer
npm run dist       # builds the installer for the system you are on
```

The installers appear in `dist/`. A Windows PC builds the `.exe`, a Mac builds the `.dmg`, and Linux builds the `.AppImage` and `.deb`.

## First run notes

- **Windows SmartScreen:** "Windows protected your PC" shows because the app isn't code-signed. Click **More info → Run anyway**.
- **macOS:** the first time, right-click the app → **Open** → **Open** (it isn't notarized by Apple).
  If macOS says the app is "damaged", run `xattr -cr "/Applications/PDF Read Aloud.app"`.
- **Linux voices:** the app speaks through speech-dispatcher. If the voice list is empty, run
  `sudo apt install speech-dispatcher espeak-ng`. The `.deb` installs speech-dispatcher for you.

## Android app

The `android/` folder wraps the same reader (`web/`) in a native Android app:
- Speech uses Android's text-to-speech (Speech Services by Google or Samsung TTS), with word-by-word highlighting on Android 8+.
- Open PDFs with the **Open PDF** button, or from Files, Gmail or WhatsApp with **Open with / Share → PDF Read Aloud**.
- Add more voices: Settings → Accessibility (or System → Languages) → Text-to-speech output → Speech Services by Google → Install voice data.
  Google offers Hindi, Tamil, Telugu, Bengali, Marathi, Gujarati, Kannada, Malayalam, Punjabi, Urdu and many more.

**Build it:** GitHub builds the APK with the desktop installers. To build it yourself, install Android Studio, open the `android` folder and choose Build → Build APK, or run `./gradlew assembleRelease` inside `android`.

**Updates install over the old app only if every build uses the same signing key.** Without one, each build gets a new debug key and you must uninstall before installing a new version.
To fix this, create a key once:
`keytool -genkeypair -v -keystore release.jks -alias pdfreadaloud -keyalg RSA -keysize 2048 -validity 10000`
Then add four repository secrets: `ANDROID_KEYSTORE_B64` (the output of `base64 -w0 release.jks`), `ANDROID_KEYSTORE_PASSWORD`, `ANDROID_KEY_ALIAS` (`pdfreadaloud`) and `ANDROID_KEY_PASSWORD`.
Keep `release.jks` safe and never commit it.

## Languages

The Language menu lists 20 major languages and shows which ones have a voice on this computer:
English, Hindi, Tamil, Telugu, Bengali, Marathi, Gujarati, Kannada, Malayalam, Punjabi, Odia, Urdu,
Spanish, French, German, Arabic, Chinese, Japanese, Russian and Portuguese.

- **Auto** (the default) detects the language of each sentence from its script and common words, then picks a matching voice.
  Mixed PDFs work too: English, then Tamil, then Hindi, each in its own voice.
- If a language has no voice installed, the app says in English "Sorry, I can't read Tamil…", skips that text and keeps going.
- Any other installed language also appears, under "Other installed".

## More and better voices

The app lists every voice your system has. To add Tamil, Hindi or other languages:
- **Windows:** Settings → Time & language → Speech → Add voices. Then restart the app.
- **macOS:** System Settings → Accessibility → Spoken Content → System voice → Manage Voices.
- **Linux:** install `espeak-ng` (many languages). For better-sounding voices, add Piper voices through speech-dispatcher.

## Using the app

- **Open:** File → Open PDF (Ctrl/Cmd+O), drag a PDF onto the window, or set the app as your PDF "Open with" program.
- **Play** reads from where you stopped last time, or from page 1.
- **Where to start:** type a page and a line number (turn on *Show line numbers*), click any word, or select text and choose *Read from selection* or *Selection only*.
- **Space** plays and pauses. **Alt+←/→** skips back or forward a sentence.

## Project layout

```
main.js        desktop window, menu, file opening (Electron)
preload.js     safe bridge that passes opened PDF files to the page
web/           the reader (index.html) plus the offline PDF engine (pdf.js 6.2.108, Apache-2.0)
build/icon.png app icon (converted automatically for each system)
.github/workflows/build.yml   builds all installers on GitHub
```
