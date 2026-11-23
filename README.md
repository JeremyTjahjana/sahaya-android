# SAHAYA Android — Google migration checkout

Android 8+; package debug `id.sahaya.app.test`; JDK 17, SDK 36, Gradle 8.13. This checkout contains the migration source and has **not** produced a verified APK in this sandbox.

```sh
./gradlew :app:testDebugUnitTest :app:assembleDebug :app:lintDebug :app:assembleRelease
./gradlew :app:dependencies --configuration debugRuntimeClasspath
./gradlew :app:connectedDebugAndroidTest
```

Use the existing `JAVA_HOME`/`ANDROID_HOME`. The keyless build is the default. The parent supplies the restricted Android key through Gradle property `SAHAYA_MAPS_API_KEY` (or its `ORG_GRADLE_PROJECT_…` environment equivalent). No Firebase config/auth is needed. Places is gated **OFF** by default; the parent can build with `SAHAYA_PLACES_ENABLED=true` after API, UI Kit, billing and attribution verification. For local device QA only, `-PSAHAYA_USE_LOCAL_MAPS_KEY=true -PSAHAYA_PLACES_ENABLED=true` reads `MAPS_API_KEY` from the ignored root `local.properties`; the default build does not read it. Do not publish the resulting APK until the Google Cloud package/SHA-1 and API restrictions have been checked.

- Home/Maps/history use embedded Google Maps. Without key/GMS the map explains its unavailable state and community listings remain usable. Simulation uses a local canvas.
- Google Nearby searches require foreground UI, disclosure consent, and a recent location. One selected category, rounded search center, 2 km; 5 km only after tapping expand. Results live in memory. Detail selection opens Places UI Kit Essentials for media, prices, ratings and reviews when Google supplies them.
- Sorting distinguishes IDR ranges, Google price levels and unknown prices. Local attempt budgets are 4 Nearby and 6 detail/day WIB. These are not project billing caps. Nearby/SDK timeout still consumes an attempt; identical searches have a 90-second cooldown. Reinstall/multiple devices can bypass local budgets.
- Community listings, prices, photos and contributions retain their existing local storage and source labels. Google content never enters that store.
- Route capture is opt-in, local Room storage, seven WIB calendar days including today. Precise GPS observations during the scheduled shift count work, including stationary waiting; pauses and missing/invalid observations do not. Moving time is separate. Three hours offers one rest prompt per shift. Pause stops GPS; explicit resume starts a new segment. Stop suppresses automatic restart for the current shift. History supports day/all deletion after invalidating capture. Existing `movement_*` history is preserved without inventing routes.
- Optional fresh vehicle transitions can start only with consent, schedule, permissions and Android eligibility. Otherwise use a foreground tap. No boot GPS start, exact alarms, cloud route upload or force-stop workaround. Android can delay alarms/start or interrupt capture; routes can be partial.
- T−30/T−5 preparation alarms are inexact, deduplicated, and open a checklist without GPS. A WorkManager prefetch and bounded BMKG repository supply Paledang forecast slots throughout the shift, including afternoon rain/heat. Notifications themselves make no network request. PM2.5 defaults to **unavailable** with the official BMKG link because no verified machine feed is configured.
- Debug-only controls separate wall time, working time and GPS/waypoints. Demo venues, tray receiver and controls are excluded by release source sets. Debug mode cannot start real capture and does not dispatch provider requests or write real routes. Release APK inspection is still required.

Route backup/cloud/D2D exclusions are declared in the manifest and XML. Map viewport loading can reveal the viewed area to Google; no route array is sent by SAHAYA. This does not prove the contents of SDK telemetry. Retention is enforced on DB access, active capture and history entry, rather than promising deletion while the app is stopped.

## Verification in this checkout

`bash scripts/check-domain.sh` runs critical policies and compatible existing tests directly with cached Kotlin 2.3.10/JUnit, without Gradle or Android. It uses this checkout's `.gradle-user` copy of the existing toolchain cache. **37 tests passed** at the last recorded run. This is not an Android build or an instrumentation result.

Gradle tasks above were attempted with a checkout-local cache and failed before project configuration: `FileLockContentionHandler` → `Could not determine a usable wildcard IP for this machine`. Shell access to Google's Maven host also failed: `Could not resolve host: dl.google.com`. Selected APIs were checked against official documentation; downloaded binary signatures, dependency resolution, KSP schema generation, lint, debug/release APKs, device tests, UI rendering, notifications and live providers remain unverified. Do not deploy this source as a verified build.

Instrumentation tests under `app/src/androidTest` cover real Room transactions/rollback/retention, synthetic BMKG parsing, provider request mapping and durable quotas; they have not run here. Parent must complete these and real permission, foreground/background, screen-off, battery-saver and provider gates.

SDK references: [Places 6.1.0](https://developers.google.com/maps/documentation/places/android-sdk/release-notes), [Nearby fields/request](https://developers.google.com/maps/documentation/places/android-sdk/nearby-search), [Essentials fragment](https://developers.google.com/maps/documentation/places/android-sdk/reference/com/google/android/libraries/places/widget/PlaceDetailsFragment), [FLP request builder](https://developers.google.com/android/reference/com/google/android/gms/location/LocationRequest.Builder), [Room](https://developer.android.com/jetpack/androidx/releases/room), [Fragment](https://developer.android.com/jetpack/androidx/releases/fragment).

## Community data attribution

[bogor-places.json](app/src/main/assets/bogor-places.json) retains the bundled food/shop/toilet dataset. The combined database is available under [ODbL 1.0](https://opendatacommons.org/licenses/odbl/1-0/): [© OpenStreetMap contributors](https://www.openstreetmap.org/copyright), via OpenMapTiles/OpenFreeMap data extraction, and [Overture Maps Foundation](https://docs.overturemaps.org/attribution/) records under CDLA Permissive 2.0/CC0. See [audit](BOGOR-PLACES-AUDIT.md) and `scripts/import-bogor-places.py`. These data licenses are separate from Google content.

## Google Air Quality pilot (not deployed)

`services/air/handler.mjs` is a server-side handler, not a publicly reachable service. Its host must enforce pilot access and bounded server-side request quotas. Use a separate server credential limited to Air Quality API; never pass it to Gradle. The handler only queries the fixed Kota Bogor center and does not accept driver coordinates. Provide the protected HTTPS endpoint to the Android build with `SAHAYA_AIR_ENDPOINT` only after access, Google attribution, policy links, and actual endpoint behavior are verified. Without it the app shows an unavailable state. BMKG remains the weather source.
