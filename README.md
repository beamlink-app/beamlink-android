# BeamLink for Android

<a href="https://play.google.com/store/apps/details?id=com.getbeamlink"><img src="docs/google-play-badge.png" height="56" alt="Get it on Google Play"></a>

See and control your Mac from your phone, and keep working in its terminals.
This is the phone side of [BeamLink](https://getbeamlink.com). The
[Mac app](https://github.com/beamlink-app/beamlink) must be installed and running
on the Mac.

The phone connects straight to the Mac over QUIC, on the same network or over
Tailscale. There is no account and no screen relay. Only agent alerts go through
a push service, and their content is encrypted for the phone.

## Install

Get it on
[Google Play](https://play.google.com/store/apps/details?id=com.getbeamlink).
Free, for Android 8.0 or later. What changed in each version is in the
[changelog](https://getbeamlink.com/changelog).

## Build from source

Requirements:

- macOS (the MsQuic build script uses the macOS NDK toolchain)
- JDK 17
- Android SDK 37, NDK 28.2.13676358, CMake 3.22.1 (all from the SDK manager)
- `cmake` on the `PATH`, for the MsQuic build script

```bash
export ANDROID_NDK_HOME="$ANDROID_HOME/ndk/28.2.13676358"
scripts/fetch-msquic.sh           # MsQuic source into third_party/ (not committed)
scripts/build-msquic-android.sh   # libmsquic.so for arm64-v8a and armeabi-v7a
./gradlew assembleDebug
```

Push alerts need a Firebase project. Put its `google-services.json` in `app/` to
turn them on. Without the file the app builds and runs, and only alerts while
the app is closed are missing.

Release signing is read from `keystore.properties` (`storeFile`,
`storePassword`, `keyAlias`, `keyPassword`), which is never committed.

## Tests

```bash
./gradlew testDebugUnitTest
./gradlew lintDebug
```

## Repository layout

| Path | What it holds |
|---|---|
| `app/src/main/java/com/getbeamlink/` | The app: screens, connection, video and audio, files, push |
| `app/src/main/java/com/getbeamlink/terminal/` | Terminal sessions and screens |
| `app/src/main/cpp/` | JNI bridge to MsQuic |
| `beamlink-terminal/` | Terminal engine and view |
| `docs/protocol/` | The protocol between the phone and the Mac |

## Support

BeamLink is free. If it helps you, you can
[sponsor its development](https://github.com/sponsors/wjchoi87).

## License

Apache-2.0, see [`LICENSE`](LICENSE). Third-party components are listed in
[`THIRD_PARTY_NOTICES.md`](THIRD_PARTY_NOTICES.md).
