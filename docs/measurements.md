# Measurements

Spec §17. **No invented numbers.** Until a measurement below has actually
been run, it reads "Not yet measured." A single fabricated metric, discovered,
destroys the credibility the other gates built. Every published table records
its method, device and date, reports median and worst case, and includes
failures — never merged into "sent".

## Escalation timing per step (Gate G8)

Method: at least 10 logged runs per step, mixed connectivity.

| Step | Median | Worst case | Failures | Status |
|---|---|---|---|---|
| 0 — pre-due reminder | Not yet measured | | | AT RISK |
| 1 — grace alert | Not yet measured | | | AT RISK |
| 2 — buddy push + location release | Not yet measured | | | AT RISK |
| 3 — structured SMS to buddy | Not yet measured | | | AT RISK |
| 4 — second contact | Not yet measured | | | AT RISK |

## Battery — session location (Gate G7)

Method: real device, 2-hour active envelope per sampling profile; device
model and battery health noted.

| Profile | % per hour | Device | Date | Status |
|---|---|---|---|---|
| High tier (5 min) | Not yet measured | | | AT RISK |
| Standard (10–15 min) | Not yet measured | | | AT RISK |

## Envelope creation time

Method: timed task test with at least 5 users, or a scripted equivalent
stated honestly as such. Median and slowest, not just the best run.

| Result | Status |
|---|---|
| Not yet measured | AT RISK |

## Delivery success by channel (Gate G6)

Method: all test messages logged by channel and state. Queued and failed are
reported, never merged into "sent".

| Channel | Delivered | Queued | Failed | Status |
|---|---|---|---|---|
| Data / push | Not yet measured | | | AT RISK |
| Structured SMS | Not yet measured | | | AT RISK |

## Chain verification (Gate G5)

Method: verify every exported test bundle; tamper one event per bundle.
Verification must pass clean bundles and fail tampered ones at the correct
event — both results published.

| Check | Status |
|---|---|
| Unit tests: clean / tampered / deleted / reordered | Passing (see `HashChainTest`) |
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
a signed export (Phase 6) would be the next step, not a claim made
here.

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

## Compiler correctness (Gate G1)

Method: 33-case scenario suite, in CI and in-app.

| Check | Status |
|---|---|
| 33/33 unit tests (28 compile + 5 invalidation) | Passing locally; CI runs them on every push to main |
| In-app scenario tester screen | Done — ships the same 33 cases as the unit tests |

## SOS and buddy gates

Method: unit tests in the sandbox (kotlinc + JUnit); on-device timing and
delivery are not yet measured and are recorded as such below.

| Check | Status |
|---|---|
| SOS state machine (hold 3 s, cancel window, send / cancel / no-envelope / no-lock / no-SMS states) | Passing (see `SosMachineTest`, 18 tests) |
| SOS sends SMS to buddy + trusted contacts with category, time and location when available; "location unavailable" when there is no fix | Built; delivery success on a real device not yet measured |
| SOS device-auth gate (BiometricPrompt / device credential before sending; refuses to arm with no screen lock) | Built; on-device prompt behaviour not yet verified |
| SOS hold-to-send and cancel window on a real device | Not yet measured |
| Buddy proposal / accept / decline state machine, phone normalisation | Passing (see `BuddyModelsTest`, 25 tests) |
| Buddy-side missed-check-in detection (WorkManager, works even if the advocate's phone is dead) | Built; on-device detection and alert timing not yet measured |
| Settings validation and export builder (JSON export, no file bytes or passwords) | Passing (see `SettingsValidationTest`, `ExportBuilderTest`, 21 tests) |
| SMS delivery success (Gate G6, structured SMS row above) | Not yet measured |
