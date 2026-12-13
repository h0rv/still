# Still

Still is a free Android launcher. It replaces your home screen with a list of apps you choose.

## Install

[Download the signed APK](https://github.com/h0rv/still/releases/latest/download/Still.apk) or [add the Still repository to F-Droid](https://fdroid.link/#https://horv.co/still/fdroid/repo?fingerprint=6C31F1274AE56C99B84D2030289E50F155448E495474513AC19664287CC3C980). In F-Droid, search for Still after the repository syncs.

Both options install the same app on Android 9 or newer. Still hosts its own repository, separate from the official F-Droid catalog.

Open Still and tap Choose apps. On Android 10 or newer, Android asks once whether to make Still your default home app. You can skip this and use Set as default in Edit Still later. To switch back, open Android Settings > Apps > Default apps > Home app.

## Using Still

Swipe up to search. Press Search to open the first result. Pull down from the top of the list to return home. Under Preferences, you can turn on automatic launch when exactly one result remains. Motion controls the speed of the drawer transition.

Hold empty space to edit. Drag a row by its handle to move it. Tap an app to show or hide it. Tap + Space to add a gap. Gaps split the unused height equally. Swipe a gap or source to the right to remove it. Tap Undo to put it back.

When the date follows the clock, they share one line. Move the date or turn off Date beside clock to separate them. Choose System, 12 hour or 24 hour under Clock. The same setting applies to sunrise, sunset and transit times.

Tap the clock for alarms, the date for the calendar or a media title to return to its app. The player shows the controls your audio app supports. When the app allows seeking but has no skip controls, you can go back 15 seconds or forward 30 seconds. The progress bar cannot change your position. Turn on Cover art for the image your player provides. The row disappears when there is no active or paused session.

Hold an app or tap Edit beside it in Choose apps. The controls open below the app. Tap Rename and save the new name, or clear the field to restore the original. The search and notification toggles take effect immediately. Hiding an app from search does not remove pins or protect access to the app.

Hold the home screen and tap Sources. Tap + Add source if you already have some. Each source adds one row. Pick a source or paste JSON from the [catalog](https://horv.co/still/#sources). [Contribute a source](SOURCES.md).

- Search for a city under Weather or Sun. Only the city name goes to Open-Meteo for search. Still does not request GPS access.
- Under Sports, Add Philly teams adds the Eagles, Phillies, Flyers, Sixers and Union. Hide offseason teams skips scores when there is no game within 14 days of today.
- Under Device, add battery level or screen time. Tap Screen time on your home screen to see the daily breakdown since Monday. Still estimates unlocked time from local screen and lock events using Android Usage access. When Android has only part of the history, Still marks the total as partial and leaves out the average.

Still uses the internet for city searches and online sources you enable. The provider sees your IP address and the requested URL. Online rows refresh while the home screen is open. Hidden rows do not refresh. Weather and sun times come from [Open-Meteo](https://open-meteo.com/) under [CC BY 4.0](https://creativecommons.org/licenses/by/4.0/).

Backups contain app identifiers, custom names and source settings, including URLs. They exclude photos, notification data, cached responses and permission grants. Imported online sources start hidden.

Android requires notification access for playback controls and dots. This permission can expose private notifications. Still checks media sessions and uses notification metadata to show a dot for selected apps with dismissible notifications. It does not read message text. Dots are off by default.

Swipe down from the top edge for notifications. To swipe down elsewhere on the home screen, optionally enable Still in Android Accessibility settings. This separate service opens the notification shade. It does not request access to screen contents. Both permissions can be revoked in Android Settings.

## Try it on a Mac

Run `mise run site` for the website. To try the actual app, run `mise trust`, `mise install` and `mise run emulator` from the project directory. The first run downloads the Android SDK and a virtual device image. Review the license prompts and allow several gigabytes of disk space. Run `mise run emulator` again after edits to rebuild and reopen Still on the same virtual device.

## Review the screens

Run `mise run screenshots` on your Mac. Leave the Still emulator alone during the tour. The script installs a separate test build, visits each launcher page and opens `build/screenshots/index.html`. Click any screenshot to see it at full size. Use `OPEN=0 mise run screenshots` to skip opening the browser. Set `LIVE_SOURCES=true` to check three live providers. The default tour makes no requests to providers.

The tour uses the English Android 36 Still emulator. It checks for expected text and a rendered wallpaper. Review the gallery yourself for clipped text, spacing and contrast. The tour exercises playback with a local test session. It does not grant notification or accessibility access. It skips notification dots and Android system pickers. The script removes both test APKs when it finishes and leaves your regular Still settings alone.

## Build

On macOS with [mise](https://mise.jdx.dev/), run these commands from the project directory. Review the Android SDK license when prompted.

```sh
mise trust
mise install
mise run setup
mise run check
```

To open the debug build on a connected device or running emulator, run `mise run run`. A physical device needs USB debugging enabled and must authorize your computer.

On other systems, install JDK 21 and Android SDK platform 36 with build tools 36.0.0. Set `ANDROID_HOME` and run `./gradlew testDebugUnitTest assembleDebug`. The APK is in `app/build/outputs/apk/debug/`.

## Website

Run `mise run site` and open http://127.0.0.1:4342/. Try your photo previews a wallpaper and suggests two colors you can enter in Still. The browser processes the photo locally. The app does not automatically extract a palette.

## Publishing

Increment `versionCode` and `versionName` in `app/build.gradle.kts`. Commit and push to `main`. On the signing Mac, run `mise run release --publish`. This requires `gh`, `jq`, `uv` and the Android SDK. Omit `--publish` to build and verify locally without uploading anything.

The script signs the APK and the F-Droid repository with separate keys. GitHub receives only the signed APK, its checksum and the public repository files. Pages serves the latest release at `https://horv.co/still/fdroid/repo`.

Verify the SHA-256 certificate fingerprints before trusting a new installation:

- APK: `D3E1D3AA07ECEC88A185FA5B1CA21FE0130027B7CAD93C4FAA0A638DD488F17E`
- F-Droid repository: `6C31F1274AE56C99B84D2030289E50F155448E495474513AC19664287CC3C980`

## License

The code uses GPLv3. The bundled fonts use the SIL Open Font License. The [sample landscape](https://images.unsplash.com/photo-1470770841072-f978cf4d019e) is under the [Unsplash License](https://unsplash.com/license) and is not part of the Android app.
