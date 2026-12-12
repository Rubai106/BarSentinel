# BarSentinel

**A safety envelope you can audit, not a panic button you have to trust.**

[![Android unit tests](https://github.com/Rubai106/BarSentinel/actions/workflows/android.yml/badge.svg)](https://github.com/Rubai106/BarSentinel/actions/workflows/android.yml)
![Platform](https://img.shields.io/badge/platform-Android%208.0%2B-3DDC84)
![Kotlin](https://img.shields.io/badge/Kotlin-2.0.20-7F52FF)
![Compose](https://img.shields.io/badge/Jetpack%20Compose-Material%203-4285F4)
![Languages](https://img.shields.io/badge/UI-English%20%2F%20%E0%A6%AC%E0%A6%BE%E0%A6%82%E0%A6%B2%E0%A6%BE-orange)

BarSentinel is a native Android app for advocates doing off-site engagements
in Bangladesh — client meetings, site visits, hearings away from chamber.
Before an engagement, it compiles the context into explained precautions and
binds them into a time-limited **safety envelope** sent to a named buddy.
During the engagement it runs check-ins; if one is missed, the buddy's own
phone alerts them, even if the advocate's phone is dead. Location leaves the
phone only on SOS/escalation or while the advocate has explicitly switched
live sharing on for a live plan, and every event is recorded in a
hash-chained timeline that can be re-verified offline.

The app has five tabs — **Home · Plans · Buddy · Vault · You**.

Most safety apps monitor a person during an activity. BarSentinel reasons
about the engagement **before** it starts, invalidates its own precautions
when the context changes, and produces proof afterwards.

## How it works

1. **Compile** — a five-step wizard captures the engagement context (venue,
   company, timing, connectivity, counterparty). A deterministic rules engine
   (R-01…R-12) turns it into required / recommended / consider precautions,
   each with a plain-language reason, a check-in interval, and a risk tier.
2. **Propose** — the plan becomes a versioned envelope sent to a named buddy,
   who accepts or declines that exact version. Switching buddy supersedes
   (deletes) the old request and voids the old acceptance.
3. **Go live** — check-ins run on the compiled interval. When a Required
   buddy precaution is active, the plan cannot go live without the current
   buddy's acceptance; otherwise the advocate may go live without it, after
   an honest warning. The buddy watches status only; no location leaves the
   advocate's phone while things are healthy and sharing is off. A live plan
   left past its expected end plus grace expires instead of staying live.
4. **Escalate** — a missed check-in alerts the buddy from their own phone.
   SOS (3-second hold, cancel window, device-authentication gate) sends SMS
   to the buddy and trusted contacts with category, time and location, opens
   the 999 dialler, and records audio and video into the encrypted vault.
5. **Prove** — every event lands in an append-only, hash-chained timeline.
   The chain can be re-verified in the app, offline, and exported as JSON.

## Features

### Engagement safety
- **Safety compiler** — explained precautions from engagement context;
  counterfactual "what would change" preview; 33-case scenario suite in the
  unit tests, run in CI (there is no in-app scenario tester or practice
  mode).
- **Safety envelopes** — full lifecycle (draft → proposed → live →
  closed/escalating/expired; a draft can be closed before it is proposed),
  check-in, extend, close; real area and start/end times; per-account data
  scoping; one live plan at a time.
- **Context-change invalidation** — when the context changes mid-plan, the
  app diffs old vs new: changed fields, tier and interval shifts,
  precautions that fall away and new ones that become required. Revising
  creates a new version; the buddy must re-accept.
- **Assigned buddy** — proposals over Firestore, versioned accept/decline,
  buddy-side missed-check-in detection. The buddy can call the advocate on
  the number the advocate saved in their own profile; trusted contacts'
  numbers are never shared with the buddy.
- **Session-bound live location** — opt-in per envelope, off by default,
  latest fix only (no trail), visible foreground service while sharing,
  stops on close. Firestore rules reject location outside escalation/SOS or
  live-with-sharing.

### SOS and escalation
- **SOS with categories** — 3-second hold by default (one-tap optional),
  cancel window, device-authentication gate before anything is sent.
- **SMS that tells the truth** — sent only when the radio confirms;
  offline queue with retry; never reported as sent without evidence.
- **999 dialler** — opens the dialler; the app never auto-calls.
- **Audio + video capture** into the encrypted evidence vault, starting
  immediately on confirm; SOS history from the hash-chained timeline.

### Evidence and records
- **Evidence vault** — camera/gallery capture and notes, SHA-256 fingerprint
  at capture, AES-GCM encryption with a Keystore key, access log, and
  open-with-verify: the fingerprint is recomputed and shown as
  verified/mismatch.
- **Incident reporting** — guided form, vault attachments, PDF export.
  Recorded on the phone, not submitted anywhere, and labelled so.
- **Hash-chained timeline** — append-only events, chain-head anchor,
  in-app verification, JSON export of envelopes, timeline, incidents and
  evidence metadata.

### People and places
- **Nearby advocates** — opt-in discoverability (off by default). Listings
  carry name, practice areas, chamber area and a coarse ~1 km grid cell —
  never exact coordinates, enforced by Firestore rules. Search shows
  advocates closest first in distance bands up to 20 km (a fetch is capped
  at 200 listings, and the screen says when that cap may have hidden more);
  phone numbers only if separately shared; turning it off deletes the
  listing.
- **QR identity card** — self-declared profile as a vCard QR code; scan
  another advocate's card to add them as a trusted contact. Explicitly not
  Bar-Council-verified.
- **Emergency directory** — verified Bangladesh numbers only
  (999 · 109 · 1098 · 16699); tap opens the dialler.
- **Venue notes** — the advocate's own records of places they work,
  linkable to envelopes and incidents, labelled as unverified own notes.

### Account and privacy
- **Email + password auth** (Firebase Auth; passwords never touch the app's
  database), real forgot-password email, no OTP.
- **English / বাংলা** — full UI in both languages, switchable from the
  You tab.
- **Privacy centre** that matches shipped behaviour, data export, and
  delete-my-data: the Firestore copies (proposals, mirrors, phone record,
  discoverability listing) are purged first and the account is deleted only
  if that purge succeeds; local data and vault files for that account are
  then wiped. A separate local-only delete is offered if account deletion
  fails.
- **Offline-first** — Room is the source of truth; the app works without a
  signal and queues what needs one.

## Design

Bento: modular flat colour-block tiles on a cool grey canvas — deep teal
focal tiles, mustard live accents, brick and dark-slate secondary tiles,
white list tiles, chunky rounded corners, one focal tile and one obvious
action per screen. Saturated red is reserved for SOS. Every number on screen
is real state from the database; there is no demo content anywhere in the
app. Layouts are built for 360 dp phones through tablets, 200% font scale,
landscape, and gesture navigation.

## Tech stack

| Area | Choice |
|---|---|
| Language / UI | Kotlin 2.0.20, Jetpack Compose (Material 3) |
| Local data | Room (SQLite), WorkManager |
| Backend | Firebase Auth + Firestore (asia-south1), rules-enforced privacy |
| Location | Fused Location Provider, foreground service while sharing |
| Camera / QR | CameraX, ZXing |
| Security | Android Keystore, AES-GCM, SHA-256 hash chain, device-auth gate |
| Tests | 343 JVM unit tests, run in CI on every push to `main` |

## Honest limits

Read these before any claim about what the app does:

- BarSentinel **cannot guarantee an emergency-service response**. SMS
  delivery is not guaranteed, and any response would come from the buddy or
  the emergency service, not the app.
- With **no data signal and no cellular service** anywhere in the chain,
  delivery cannot be guaranteed. The app says so on screen.
- The hash chain shows the record **has not changed since it was written**.
  It does not prove the events were true, and it does not establish court
  admissibility.
- **No identity is verified.** The app does not check Bar Council membership
  or any professional credential; profiles and nearby listings are
  self-declared.
- No single mechanism here is a world first — server-side timers and
  escrowed location release have commercial precedent. The claim is the
  combination, plus the proof.
- Three items from the original feature list are deliberately **not built**:
  a threat-advisory network, a Bar Association dashboard, and protocol
  learning. They would require data that does not exist, and this app does
  not invent data.

## Getting started

Requirements: Android Studio (Ladybug or newer), or JDK 17 + Android SDK 35.

```sh
git clone https://github.com/Rubai106/BarSentinel.git
```

Firebase features (auth, buddy, nearby advocates) need `google-services.json`
from your own Firebase project in the `app/` folder — setup in
[`docs/auth.md`](docs/auth.md), security rules in
[`docs/firestore.rules`](docs/firestore.rules). The file is git-ignored;
never commit it. Without it the app still opens and the sign-in screen
explains that Firebase is not set up.

```sh
./gradlew :app:assembleDebug
./gradlew :app:testDebugUnitTest
```

`gradle/wrapper/gradle-wrapper.jar` is not committed (binary). Android Studio
regenerates it on first open; on the command line, run
`gradle wrapper --gradle-version 8.7` once.

## Project layout

```
app/        Compose UI, ViewModels, Room, domain logic
docs/       Architecture, auth setup, rules catalogue, threat model,
            Firestore rules, measurements, demo script, AI declaration
backend/    Scheduler design notes
```

Inside `app/`: `ui/` (theme, navigation, screens, components), `domain/`
(compiler, hash chain, envelope, evidence, incident, nearby — pure Kotlin,
unit-tested), `data/` (Room entities and DAOs, auth, repositories), `di/`
(explicit construction root).

## Documentation

- [Architecture](docs/architecture.md) — system design and data flow
- [Rules catalogue](docs/rules-catalogue.md) — compiler rules R-01…R-12
- [Threat model](docs/threat-model.md) — what the app does and does not defend against
- [Auth setup](docs/auth.md) — Firebase configuration
- [Firestore rules](docs/firestore.rules) — the security rules to publish
  in the Firebase console (the file's header states what is and is not yet
  published)
- [Measurements](docs/measurements.md) — evidence gates; unrun measurements
  read "Not yet measured"
- [Demo script](docs/demo-script.md) — end-to-end walkthrough
- [AI declaration](docs/AI_Declaration.txt) — coursework AI-use disclosure

## Context

Built for **CSE489 — Android Application Development, BRAC University**,
tracing to Freelancer project 40800233, *Advocate SOS Safety App Development*.
The job asked for SOS, trusted contacts, check-ins, location and incident
records; the engagement compiler, context-change invalidation, location
escrow and hash-chained timeline are the student's contributions beyond it.
