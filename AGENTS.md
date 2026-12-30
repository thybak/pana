# Working on Pana

Pana is a Spanish voice assistant for Android 12 and later, including GrapheneOS.
Keep code, identifiers, comments and engineering guidance in English. Use Spanish for
the UI, spoken feedback, command examples, Spanish test inputs and README.
Keep internal plans and migration notes under the ignored `work/` directory.

## Development workflows

Use the skills under `.agents/skills/` for the corresponding workflows:

- `pana-release`: semantic version bumps, release preparation and tag publication.
- `pana-commit`: Conventional Commits and publication of reviewed Git changes.
- `pana-deploy-debug`: isolated debug builds and installation over USB ADB.
- `pana-docs`: maintain `AGENTS.md`, the public README and private maintainer notes.

After implementation, assess documentation impact. After validating functional
Android changes, offer once per task to install **Pana (pruebas)** over USB.
Skip the offer for documentation, skills and unrelated tooling changes.
Get explicit approval for each reviewed publication or installation before
executing it. Repository workflows must work without the ignored `work/`
directory; keep private GitHub setup notes in `work/RELEASING.md`.

## Stack and entry points

- Single Android application module, Kotlin, Jetpack Compose, Material 3,
  coroutines and JUnit 4. Use JDK 17 for the project build.
- Check `gradle/libs.versions.toml` for tool and library versions. Android Gradle
  Plugin supplies Kotlin. Keep the Compose compiler plugin aligned with it.
- `app/build.gradle.kts` defines SDK levels (31 minimum, 36 target and compile),
  ARM64 and x86_64 support, and recognition asset preparation. TinyASR is the
  default and the release engine; `-PpanaSpeechEngine=vosk` selects the alternative
  build under `app/build/vosk/`. The namespace is
  `es.pana` and the installed application ID is `es.pana.local`.
- `app/src/main/AndroidManifest.xml` declares the launcher and ASSIST activity,
  system-bound voice interaction service and session service, private microphone
  foreground service, permissions and package visibility.
  No Google Play Services dependency is required.

## Current architecture

Production Kotlin lives in `app/src/main/kotlin/es/pana/`. The layers below are
logical boundaries within a single package.

- **Presentation** — `PanaScreen.kt` renders Compose controls and session status.
  `Main.kt` owns the activity lifecycle, runtime permissions, favorite preferences,
  contact selection, confirmations and external intents. Typed commands go
  through `Command.parse` and `Main.execute`.
- **Domain** — `Command.kt` parses Spanish. `ExecutionPolicy.kt` checks permissions for commands. `VoiceSession.kt` defines
  `VoiceSession`, which interprets final transcripts and deadlines. Alarm values
  are minutes since midnight and timer values are seconds. `Favorite.kt` handles
  contact validation and matching. Keep the domain independent of Android.
- **Voice orchestration** — `Listen.kt` owns the foreground notification, wake
  lock and session loop. `PanaAssistant.kt` implements `VoiceInteractionService`
  and its sessions so Android can select Pana as the default digital assistant
  and invoke it, including from the lock screen where supported.
- **Adapters** — `Capture.kt` manages Android audio routing and AudioRecord,
  feeding mono PCM16 at 16 kHz into `RecognitionEngine`. The selected source set
  provides `createSpeechEngine` for Listen and LocalRecognition. Vosk can supply
  constrained wake evidence at the free decoder's utterance boundary. TinyASR
  uses free Spanish recognition and a live, model-confirmed boundary exposed
  by `app/src/tinyasr/native/turn-boundary.patch`. Predictions, committed words
  alone and silence-only fallback never finalize a command. In the fresh binary
  call reply stream, TinyASR can also deliver an exact yes/no after sustained
  silence when its end-of-turn head supplies evidence for the same short reply.
  `Weather.kt` geocodes a place and formats Open-Meteo data in local time at
  the destination. `ContactResolver.kt` shares agenda lookup between the activity
  and voice calls. `PhoneCalls.kt` submits ordinary calls to Android Telecom.

## Change guidelines

- Keep parsing, policy and session transitions deterministic. Pass in time and
  events. Keep Android lifecycle, I/O and resource ownership in adapters.
  Extract focused collaborators when responsibilities diverge. Introduce
  interfaces at boundaries that need substitution in tests.
- Direct listening accepts a command without a greeting. Wake mode accepts
  a combined phrase or a greeting followed by a 12-second command window.
  Direct mode ends after one turn. Repeating wake mode shares one deadline across all turns.
- Check visibility and lock state at dispatch and before external actions.
  Weather, background scheduling and voice calls have separate consent gates.
  Lock-screen scheduling and calling each require their own opt-in.
  A wake phrase does not authenticate a speaker. Preserve contact confirmation.
- Keep audio local and avoid logging transcripts or contact details. Weather
  sends the place and coordinates to Open-Meteo. Use offline Spanish voices.
  Ensure stop, timeout and failure paths release audio, Bluetooth routing,
  recognizers, model, speech engine and wake lock. Ignore stale callbacks.

## Verification

Run from the repository root. See README.md for Distrobox setup and device checks.

- `bash pana.sh test` runs JVM tests in `app/src/test/kotlin/es/pana/`.
  `RegressionTest` invokes `Check.kt`. `WeatherTest.kt` uses simulated responses.
  `bash test.sh` runs only the pure Kotlin checks with a local Kotlin compiler.
  Update its source list if extracting dependencies from those files.
- `bash pana.sh check` runs tests, debug assembly and Android lint. Keep generated
  outputs and downloaded models out of source changes. Pass
  `-PpanaSpeechEngine=vosk` to validate the alternative build separately.
  CI runs `scripts/verify-tinyasr-apk.py` before uploading the Debug and unsigned
  Release APKs.
- `python3 -B -m unittest discover -s .agents/tests` (Python 3.11+) tests the
  release and deployment helpers without remote publication or a phone.
- For voice changes, verify both listening modes on a device, including lock,
  background, cancellation, Bluetooth loss and missing speech data. Check
  alarms in the target clock app. JVM tests cannot verify audio or intent handling.
- `RecognitionReplay.kt` feeds raw 16 kHz mono signed PCM16 little-endian into
  a recognition stream in the same 100 ms chunks as live capture by default.
  Include trailing silence to exercise live endpointing. Keep personal clips
  out of Git. JVM tests do not run the native engines; the Android replay
  runner measures the selected engine without dispatching actions (see README).

## Time parsing

`SpanishTimeParser.kt` handles normalized alarm expressions. Resolve a non-null `Command.alternative` with the user before sending an alarm. `Voice.kt` exposes immutable session snapshots through StateFlow. For isolated device testing, build debug with `-PpanaTestInstall` to append `.validation` to the application ID.

## Voice runtime

ListeningOptions persists explicit user choices. Listen takes one snapshot per
service start. Sessions tracks the resumed activity, assistant binding and exclusive
audio lease shared by Listen and LocalRecognition. Voice is presentation state.
The assistant disables assist context and screenshots. Direct assistant invocation
uses the same Listen pipeline and lease as manual and headset starts. During wake
capture, an assistant invocation or in-app button can activate the current turn.
Scope the signal to that waiting capture, discard pre-activation audio and preserve
the original session deadline and options. LocalRecognition only returns transcripts.
Assistant selection is separate from call authorization:
`CALL_PHONE` is granted from visible settings, and Telecom does not require the dialer role.
ClockRequest owns a single callback window. Task finish alone never confirms a request. A cancellable session serializes turns on a single audio dispatcher.
Capture owns one engine per session and releases the microphone before dispatch.
Open a fresh stream for a new microphone capture, including explicit activation
and confirmations. Only deliver final utterances from the current capture.
SpanishSpeech uses Android TTS on the main dispatcher with bounded
initialization and playback. Keep settings diagnostics idle during capture.

## Background execution

- CommandDispatcher coordinates the effects of each turn. ExecutionPolicy routes
  commands to weather, foreground execution, Clock, voice call confirmation, user
  review or rejection. ClockCoordinator separates consent, assistant connectivity,
  handler compatibility and ambiguity. ExternalActions builds system intents.
  Review holds one short-lived request in memory. An immutable notification
  intent carries a random identifier. Never trust launcher command extras.
  Wait for permission, lookup, dialogs and speech before capturing another turn.
- The device's Clock app owns alarm and timer scheduling. Background voice
  dispatch requires explicit consent and a compatible handler; lock-screen
  dispatch requires separate consent. Recheck both before launch. Authorized
  ambiguous alarms use the same audio lease and model for a fresh final answer
  within the session deadline, even in tone mode. Unresolved choices can use
  manual review; explicit cancellation discards the request. Offer manual
  submission only if nothing was sent. Never retry a possible submission.
- `RetiredClockCleanup` only cancels legacy operations and removes the old clock's
  storage and channels on APK replacement. The old internal alerts are not migrated.
- `ListeningTest`, `PolicyTest` and `ClockRequestTest` cover time budgets, routes
  and callback handling. Verify dispatch and actual alerts in the target Clock app.
- `VoiceCallCoordinator` requires a single resolved telephone destination and a
  fresh, exact final answer within the shared session budget. Use the existing
  audio lease and model, start the confirmation mic after Spanish TTS ends,
  and recheck authorization, route and destination before releasing audio and
  submitting once. By default, end listening after submission; never retry or
  open the dialer automatically after a possible submission. For the opt-in
  locked-call resume path, keep the same repeating wake session and deadline,
  release capture and playback focus, and require observed off-hook activity,
  Telecom idle and a settled audio mode before restarting capture. Stop and
  expiry still cancel the session; an unobservable attempt ends it. Keep
  contact details out of notification text, and keep typed, foreground and chat
  commands on their existing interactive paths.
