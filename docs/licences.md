# Licences

Pylon is `GPL-3.0-only`.

Checked in January 2027 for version 0.4.0. This is a developer's check, not legal advice.

## In the app

| What | Licence | Text |
| --- | --- | --- |
| Jetpack Compose and other AndroidX libraries | Apache-2.0 | `licences/apache-2.0.txt` |
| Kotlin standard library, kotlinx.coroutines, kotlinx.serialization, JetBrains annotations | Apache-2.0 | `licences/apache-2.0.txt`, `licences/kotlin.txt` |
| Inside Kotlin: ThreeTenBp | BSD-3-Clause | `licences/threetenbp.txt` |
| Inside Kotlin: parts of Boost | BSL-1.0 | `licences/boost.txt` |
| OkHttp and Okio | Apache-2.0 | `licences/apache-2.0.txt` |
| Inside OkHttp: the Public Suffix List | MPL-2.0 | `licences/publicsuffix.txt` |
| Guava `listenablefuture`, JSpecify | Apache-2.0 | `licences/apache-2.0.txt` |
| Terminal emulator of [Termux](https://github.com/termux/termux-app) 0.118.0, as source in `app/src/main/java/com/termux` | Apache-2.0 | `licences/apache-2.0.txt`, `licences/terminal.txt` |

All of these may be combined with GPL version 3. The MPL-2.0 permits it through its section 3.3.

- **Termux:** only the module `terminal-emulator` is taken, which is under Apache-2.0. The rest of the Termux app is not used.
- **Fonts:** none are shipped. The app uses the typefaces of the phone.
- **Pictures:** none are shipped. The launcher icon and the symbols are drawn for this app.
- **UI code** shared with [noteket](https://github.com/RayvenClaw/noteket) and brotikett is by the same author.
- **Protocols:** the RFB client (`core/.../api/Rfb.kt`) is written for this app from the published protocol (RFC 6143).

## In the source, not in the app

- Gradle wrapper (`gradlew`, `gradle-wrapper.jar`): Apache-2.0.

## Only for building and testing

Not part of the app and not in this repository; they are downloaded by the build.

- JUnit 4 is under the Eclipse Public License 1.0, which is not compatible with the GPL. It only runs the tests and is never
  distributed with the app. Do not offer a build of the tests together with JUnit for download.
- Robolectric (MIT), Roborazzi, AndroidX Test, MockWebServer (Apache-2.0).
- Gradle, the Android Gradle plugin and the Kotlin compiler (Apache-2.0), and the Android SDK under Google's own terms.
- The test nodes of `scripts/lab` are downloaded from Debian and Proxmox when they are set up. Nothing of them is shipped.
- The stand-in for Unraid (`scripts/lab/unraid`) is written for this repository. When it is started it downloads the schema of the
  [Unraid API](https://github.com/unraid/api) (GPL-2.0-or-later), and graphql, graphql-ws and ws (MIT) for Node.js. Nothing of them is shipped.

## Proxmox

- No code, pictures or texts of Proxmox are in this repository. The app talks to the documented HTTP API of a server.
- "Proxmox" is a registered trademark of Proxmox Server Solutions GmbH, used only to say what the app works with.
  Pylon is not made or endorsed by them.

## Unraid

- No code, pictures or texts of Unraid are in this repository. `core/.../api/Unraid.kt` is written for this app, from the published
  schema of the API that a server answers with.
- "Unraid" is a registered trademark of Lime Technology, Inc., used only to say what the app works with.
  Pylon is not made or endorsed by them.

## Passing the app on

Whoever gets the APK must also be able to get the source of that very version (GPL section 6), for example from a public
repository with a tag for each release, or a source archive next to the APK.
