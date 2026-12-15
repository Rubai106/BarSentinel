# Measurements

**No invented numbers.** Until a measurement below has actually been
run, it reads "Not yet measured." A single fabricated metric,
discovered, destroys the credibility the other gates built. Every
published table records its method, device and date, reports median
and worst case, and includes failures — never merged into "sent".

Counts below were taken from the code on 15 Dec 2026 (after the
SOS-first redesign): **337 JVM unit tests** (`@Test` in `app/src/test`,
run in CI on every push to `main`), **14 instrumented tests**
(`@Test` in `app/src/androidTest`, run on a device/emulator, not in
CI), **1,048 English / 1,048 বাংলা strings**, Room database
**version 8**.

## SOS state machine

Method: pure-Kotlin unit tests (`SosMachineTest`, 23 tests) driving
time explicitly; on-device timing recorded separately below.

| Check | Status |
|---|---|
| Tap (default) and 3-second hold both reach the device-auth gate; neither can send before auth succeeds | Passing (unit tests) |
| Cancel countdown (default 5 s, configurable 3–10 s): cancel sends and records nothing; expiry while armed sends | Passing (unit tests) |
| No-lock / auth-failed / released-hold states return to idle without sending | Passing (unit tests) |
| Confirmation-mode normalisation (tap default, hold opt-in) | Passing (`SosConfirmationModeTest`, 4 tests) |
| Recipient rules: valid numbers only, de-duplicated, own number excluded, readiness pill claims "Protected" only when recipients + SMS + lock are all present | Passing (`SosHomeRulesTest`, 8 tests) |
| SOS device-auth prompt behaviour on a real device | Not yet measured |
| Tap-to-SMS-sent time on a real device (auth + countdown + radio) | Not yet measured |
| Audio/video recording start latency and vault save on a real device | Not yet measured |

## Watch-me timer and missed check-in

Method: unit tests for the deadline decision (`SosHomeRulesTest`
watch-deadline cases); on-device worker timing not yet run.

| Check | Status |
|---|---|
| Deadline action: alert once per exact end time; check-in extension reschedules and the old firing waits; closed/escalated timers never alert | Passing (unit tests) |
| Deadline SMS worker sends to the circle and records the outcome in the timeline | Built; on-device delivery and timing not yet measured |
| Buddy-side missed-check-in detection (WorkManager, 15-minute cadence, alerts on the buddy's phone) | Built; on-device detection and alert timing not yet measured |
| WorkManager deadline punctuality under battery optimisation / Doze | Not yet measured |

## Delivery success by channel

Method: all test messages logged by channel and state. Queued and
failed are reported, never merged into "sent".

| Channel | Delivered | Queued | Failed | Status |
|---|---|---|---|---|
| Structured SMS (SOS / Watch me / broadcast) | Not yet measured | | | AT RISK |
| Firestore mirror / proposal sync | Not yet measured | | | AT RISK |

SMS outbox behaviour itself (retry up to 5 attempts, doubling
backoff, failed state after the cap) is unit-tested
(`SmsOutboxTest`, 14 tests); that is not a delivery measurement.

## Battery — live location sharing

Method: real device, 2-hour sharing session at the shipped fixed
15-minute refresh; device model and battery health noted.

| Profile | % per hour | Device | Date | Status |
|---|---|---|---|---|
| Live sharing on (15-minute refresh, foreground service) | Not yet measured | | | AT RISK |
| Shake-to-SOS listening (opt-in foreground service) | Not yet measured | | | AT RISK |

## Chain verification

Method: verify every exported test bundle; tamper one event per
bundle. Verification must pass clean bundles and fail tampered ones
at the correct event — both results published.

| Check | Status |
|---|---|
| Unit tests: clean / tampered / deleted / reordered | Passing (see `HashChainTest`, 8 tests; `TimelineChainTest`, 19 tests) |
| Anchor: tail deletion detected | Passing (see `TimelineChainTest` — checkAnchor) |
| Anchor: recorded only after the Room commit, never inside the transaction | Passing (see `ChainHeadAnchorTest` — rollback leaves no anchor) |
| Anchor: lagging anchor advanced after a verified chain | Passing (see `TimelineChainTest` — reconciledAnchor; `ChainHeadAnchorTest` — interruption and verification) |
| Anchor: missing anchor adopted from the verified head | Passing (see `TimelineVerifyMissingAnchorTest` — the production verifier, not only the helper: a verifying chain with no anchor records its first anchor; an empty or broken chain records nothing) |
| Live tamper demo on exported bundles | Not yet measured |

The hash chain alone cannot detect events cut off the end — the
remaining prefix still verifies. The verifier also checks the stored
chain against a chain-head anchor: the (sequence, hash) of the last
event the writer recorded, kept in SharedPreferences apart from the
Room database. That catches truncation and casual tampering. It does
not rule out someone rewriting the database and the anchor together;
a signed export would be the next step, not a claim made here.

The anchor is recorded only after the Room transaction that appended
the event has committed. SharedPreferences is not part of a Room
transaction, so recording the anchor inside one could leave it
pointing at an event that was rolled back. A lagging anchor (the app
killed between committing an event and recording the anchor) is
advanced to the verified head when the chain verifies — without that,
a later deletion of the newest events would still match the stale
anchor.

A missing anchor is not a failure. Records written before anchors
existed, and records whose first anchor write was lost when the app
was killed between the Room commit and the anchor write, both record
their first anchor from the verified head on first verification — so
a later deletion of the newest events is detectable from then on.
The distinction is preserved in the treatment: a missing anchor is
never read as tampering for either kind of record, an empty chain
has nothing to anchor to, and a broken chain never gains an anchor.

## Other unit-tested behaviour

| Check | Status |
|---|---|
| Buddy proposal / accept / decline transitions, phone normalisation, missed-check-in decision | Passing (`BuddyModelsTest`, 29 tests) |
| Timer/session lifecycle transitions and expiry | Passing (`EnvelopeLifecycleTest`, 30 tests — the internal session record) |
| Nearby advocates: coarse grid, 2 / 5 / 10 km bands, staleness | Passing (`NearbyAdvocatesTest`, 15 tests) |
| Emergency directory: exactly 999 · 109 · 1098 · 16699, grouped | Passing (`EmergencyDirectoryTest`, 7 tests) |
| Vault encryption and evidence hashing | Passing (`VaultEncryptionTest`, 12 tests; `EvidenceHashTest`, 9 tests) |
| Settings validation, export builder (JSON, no file bytes or passwords), SOS confirmation mode | Passing (`SettingsValidationTest`, `ExportBuilderTest`, `SosConfirmationModeTest`, 23 tests) |
| Auth mode enforcement (register vs login refusals) | Passing on device/emulator (`AuthModeEnforcementTest`, 7 instrumented tests; not run in CI) |

The engagement-compiler correctness gate that used to sit here was
removed with the compiler itself on 15 Dec 2026; see
[rules-catalogue.md](rules-catalogue.md). Its scenario suite is not
counted in the test totals above.
