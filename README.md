# BarSentinel

**A safety envelope you can audit, not a panic button you have to trust.**

BarSentinel is a native Android app (Kotlin, Jetpack Compose) for advocates
doing off-site engagements in Bangladesh. Before an engagement, it compiles
the context into explained precautions, binds them into a time-limited
envelope a named buddy must accept, escalates from the buddy side if a
check-in is missed — even if the advocate's phone is dead — releases precise
location only at that moment, and records every event in a hash-chained
timeline that can be re-verified offline.

Course: CSE489 — Android Application Development, BRAC University.

## Limits first

Read these before any claim about what the app does:

- BarSentinel **cannot guarantee an emergency-service response**. SOS is
  built: 3-second hold, cancel window, device-auth gate, SMS to the buddy
  and trusted contacts, and the 999 dialler — which opens the dialler, it
  does not call by itself. SMS delivery is not guaranteed, and the
  response would be the buddy's or the emergency service's, not the app's.
- With **no data signal and no cellular service** anywhere in the chain,
  delivery cannot be guaranteed. The app says so on screen.
- The hash chain proves the record **has not changed since it was written**.
  It does not prove the events themselves were true, and it does not
  establish court admissibility.
- **No identity is verified.** The app does not check Bar Council membership
  or any professional credential.
- No single mechanism here is claimed as a world first. Server-side timers
  and escrowed location release have commercial precedent (Then-Go, Beacon
  Safe). The claim is the combination plus the proof. See
  `docs/architecture.md` and the full specification in `docs/`.

## Status

Built to the BarSentinel specification v1.0 (the spec PDF is held outside
this repo; the diagrams in `docs/` are the wireframes and schema). Phases
follow spec §18; the current phase is marked below.

| Phase | Deliverable | Status |
|---|---|---|
| 1. Foundations | Skeleton, Room schema, navigation, design system, privacy centre | **Done — this build** |
| 2. Compiler | Rules engine, catalogue v1.0.1, wizard, precautions review, scenario suite | **Done — wizard, precautions review, scenario tester, draft save** |
| 3. Envelope + buddy | Lifecycle, versioned acceptance, backend mirror, scheduler skeleton | Registration + login done (Firebase email + password); envelope lifecycle done; buddy acceptance built — Firestore proposals, versioned accept/decline, mirror back to the advocate, buddy-side missed-check-in detection (WorkManager) |
| 4. Escalation | Check-ins, grace, steps 0–4, transport ladder, stand-down | SOS built (hold, cancel window, device-auth gate, SMS, timeline + mirror); check-in grace and the step 0–4 ladder not built |
| 5. Location escrow | Foreground service, adaptive sampling, status-only buddy view, release + deletion | Status-only buddy view enforced by Firestore rules; location written only at SOS / escalation; foreground service and adaptive sampling not built |
| 6. Timeline + vault | Hash chain UI, export + offline verify, evidence capture, access log | Chain engine + tests done; verify UI + DRAFT_CREATED writer built 24 Nov 2026 as the auth-independent half of the Milestone 2 plan (5 new tests pass; UI not compile-verified in the sandbox — first full build in Android Studio); evidence capture + vault UI built Dec 2026; JSON export + delete-my-data built in Settings Dec 2026 |
| 7. Invalidation + polish | Diff UI, offline states, Bangla pass, accessibility pass | Diff UI built Dec 2026; Bangla pass in progress in this build; offline states, accessibility still to do |
| 8. Showcase freeze | Demo build, script rehearsal, case study, measurements published | Not started |

Also built (Dec 2026, honest forms of original feature-list items):
QR identity card (self-declared profile as a vCard QR, scan to add a
trusted contact — never Bar-Council-verified), emergency resource
directory (verified Bangladesh numbers only: 999, 109, 1098, 16699;
tap opens the dialler), and venue notes (the advocate's own records,
labelled as such). Threat network, Bar dashboard, and protocol
learning remain unbuilt: they would need data that does not exist.

### Evidence gates (spec §2)

A gate stays **AT RISK** until its evidence exists. Nothing here is assumed.

| Gate | Status |
|---|---|
| G1 Compiler correctness — 33/33 scenario suite | Suite passes locally (28 compile + 5 invalidation cases); the in-app tester ships the same cases; CI runs the unit tests on every push to main |
| G2 Invalidation works | Engine + UI built Dec 2026; device check pending |
| G3 Dead-phone escalation | Buddy-side missed-check-in detection built (WorkManager on the buddy's phone); on-device timing not yet measured |
| G4 Location escrow honoured | No location while healthy, enforced by Firestore rules; location written only at SOS / escalation; on-device check pending |
| G5 Hash chain verifies | Unit tests pass (clean, tampered, deleted, reordered, tail deletion via the chain-head anchor; anchor recorded only after the Room commit, reconciled after a verified chain, and adopted from the verified head when none was recorded); live tamper demo pending |
| G6 Offline honesty | Not yet measured |
| G7 Battery measured | Not yet measured |
| G8 Escalation timing measured | Not yet measured |
| G9 Accessibility checked | Not yet measured |
| G10 Demo reproducible | Not yet measured |

All measurements live in `docs/measurements.md`. Until a measurement has
actually been run, it reads "Not yet measured."

## Build

Requirements: Android Studio (Ladybug or newer) or JDK 17 + Android SDK
(API 35). The project uses the Gradle wrapper.

Firebase email + password auth needs `google-services.json` from your Firebase
project in the `app/` folder (setup steps in `docs/auth.md`). The file
is ignored by git — never commit it. Without it the app still opens,
but the sign-in screen says Firebase isn't set up instead of working.

```sh
./gradlew :app:assembleDebug
./gradlew :app:testDebugUnitTest   # scenario suite + chain tests
```

Note: `gradle/wrapper/gradle-wrapper.jar` is not committed (binary). Android
Studio regenerates it automatically on first open; on the command line, run
`gradle wrapper --gradle-version 8.7` once to generate it.

## Layout

```
app/            Compose UI, ViewModels, Room, domain (compiler, chain)
docs/           Specification, diagrams, architecture, rules catalogue,
                threat model, measurements, demo script
backend/        Scheduler design (Phase 3) — no function yet
```

Package map inside `app/`: `ui/` (theme, navigation, screens, components),
`domain/` (compiler, chain, envelope, evidence, incident — pure Kotlin, tested),
`data/` (Room entities, DAOs, auth, drafts), `di/` (explicit construction root).

## Traceability

BarSentinel traces to Freelancer project 40800233, *Advocate SOS Safety App
Development* (₹12,500–37,500 INR; shown Open in the supplied screenshot,
Closed when opened live). It traces to the job's problem and core safety
requirements — SOS, trusted contacts, check-ins, location, incident records —
while deliberately delivering a native-Android, reduced-scope interpretation.
The compiler, escrow and hash chain are the student's contributions; the job
did not ask for them.

Differentiation statement (spec §4): "Existing safety and lone-worker apps
monitor a person during an activity. BarSentinel reasons about a legal
engagement before it starts, invalidates its own precautions when the context
changes, requires a named buddy to accept a versioned plan, escalates from the
buddy side, escrows location until failure, and produces a hash-chained
timeline that can be re-verified offline."

## Design

Bento design (direction 46, picked 12 Dec 2026): modular flat colour-block
tiles on a cool grey canvas — deep teal focal tiles, mustard live accents,
brick and dark-slate secondary tiles, white list tiles, chunky rounded
corners, one focal tile and one obvious action per screen. Saturated red is
reserved for SOS. The Home screen shows the real state from Room: no live
envelope, proposed, or live with the countdown ring; its mustard tile carries
the real evidence-vault count. There is no demo content anywhere in the app.

## Honest claims

What may and may never be said about this product is fixed in the spec §20
claims matrix and the `Say / Never say` copy rules (§12). The short version:
claim the combination and the proof, never a guarantee, never admissibility,
never endorsement.

<!-- CI re-run after GitHub cache-service outage, 12 Dec 2026 -->
<!-- CI re-run attempt 2 after cache-service outage -->
