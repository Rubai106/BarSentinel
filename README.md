# BarSentinel

**SOS first for advocates: one tap to alert your circle, a check-in timer
that speaks up if you don't, and records you can verify afterwards.**

[![Android unit tests](https://github.com/Rubai106/BarSentinel/actions/workflows/android.yml/badge.svg)](https://github.com/Rubai106/BarSentinel/actions/workflows/android.yml)
![Platform](https://img.shields.io/badge/platform-Android%208.0%2B-3DDC84)
![Kotlin](https://img.shields.io/badge/Kotlin-2.0.20-7F52FF)
![Compose](https://img.shields.io/badge/Jetpack%20Compose-Material%203-4285F4)
![Languages](https://img.shields.io/badge/UI-English%20%2F%20%E0%A6%AC%E0%A6%82%E0%A6%B2%E0%A6%BE-orange)

BarSentinel is a native Android app for advocates doing off-site work in
Bangladesh — client meetings, site visits, hearings away from chamber.
It is built around the moment things go wrong, not a form you fill in
beforehand: a giant SOS button is always on Home, a full-width SOS bar
is pinned above the bottom bar on the other tabs, and sending an alert
takes a tap, your device unlock, and a short cancel countdown. A
**Watch me** check-in timer covers the quieter case — start a timer,
and if it runs out without you checking in, your phone texts your
circle. Everything that happens is recorded on the phone in a
hash-chained timeline that can be re-verified offline.

The app has four tabs — **Home · Circle · Records · You**.

There is no demo mode, no practice run and no seeded content: every
number on screen is real state from the database, and an empty app
says so plainly.

## How it works

1. **Set up your circle** — add trusted contacts (name + phone) in
   Circle / You. SOS readiness is shown honestly: "Protected" appears
   only when at least one valid recipient, SMS permission and a device
   screen lock are all in place; otherwise Home names what is missing.
2. **SOS** — tap the giant SOS circle on Home (or the pinned SOS bar on
   Circle, Records and You). A single tap is the default; a 3-second
   press-and-hold is an option in You. Either way the device-auth gate
   (biometric or device credential) runs next, then a cancel countdown
   — 5 seconds by default, configurable from 3 to 10 — during which
   cancelling sends nothing and records nothing. When the countdown
   expires, the app texts your buddy and trusted contacts with the
   category (Unsafe / Medical / Other), the time and a location link
   (or "location unavailable" — never a stale or invented fix), offers
   the 999 dialler, and records audio and video into the encrypted
   evidence vault. No plan or timer needs to be running first.
3. **Watch me** — pick a duration (30 minutes to 4 hours) and start.
   Your circle is texted the end time. "Check in now" extends the
   timer; "I'm safe — end" texts the circle that all is well. If the
   deadline passes with no check-in, a WorkManager deadline worker on
   your phone texts the circle that the check-in was missed, and a
   buddy watching in the app also gets a missed-check-in alert from
   their own phone. The deadline text needs your phone on, with signal
   and SMS permission, at the deadline — the app states that limit
   instead of promising delivery.
4. **Prove it afterwards** — SOS events, check-ins and timer events
   land in an append-only, hash-chained timeline. The chain can be
   re-verified in the app, offline, from Records, and your data can be
   exported as JSON from You.

## The four tabs

- **Home** — readiness pill, the giant SOS circle, and three tiles:
  call 999 (dialler), Watch me, and Broadcast (text your whole circle
  at once). A running Watch-me timer and an active SOS are shown as
  separate cards, each with its obvious next action.
- **Circle** — your people: broadcast, advocates near you, and QR scan
  actions on top; below, the buddy system (who is watching you,
  requests for you, who you watch) and the trusted-contacts door.
- **Records** — everything kept on this phone, filterable by kind:
  SOS history, the evidence vault, incident notes (including unfiled
  reports that need no timer), saved places with a map pin, and the
  latest check-in timer record, from which timeline verification
  opens.
- **You** — profile and self-declared ID card with QR code, trusted
  contacts, SOS settings (tap vs hold, cancel-window length),
  shake-to-SOS toggle, home-screen widget, nearby-advocate
  discoverability, privacy centre, emergency directory
  (999 · 109 · 1098 · 16699), language (English / বাংলা), data
  export, sign out and delete-my-data.

## Features

### SOS and check-in

- **Always-armed SOS** — giant button on Home, pinned SOS bar on the
  other three tabs, optional shake-to-SOS and home-screen widget
  (both only open the SOS screen; the auth gate and countdown still
  decide whether anything sends).
- **Tap or hold, then auth, then countdown** — single tap by default,
  3-second hold optional; device-auth gate before anything can send,
  and SOS refuses to arm on a phone with no screen lock. Cancel
  window 5 seconds by default (3–10 configurable); cancelling sends
  and records nothing.
- **SMS that tells the truth** — sent only when the radio confirms;
  offline queue with retry (up to 5 attempts, doubling backoff);
  never reported as sent without evidence. Recipients are
  de-duplicated and invalid or own numbers are excluded and shown as
  blocked, not silently counted.
- **999 dialler** — opens the dialler; the app never auto-calls.
- **Audio + video capture** into the encrypted evidence vault,
  starting when SOS confirms; SOS history from the hash-chained
  timeline.
- **Watch-me check-in timer** — 30/60/120/240-minute durations,
  check-in extension, safe-end text, deadline SMS worker on this
  phone, and buddy-side missed-check-in detection (15-minute
  WorkManager cadence on the buddy's phone).
- **Broadcast** — one message to every valid circle number, with an
  honest all/partial/none outcome.

### People

- **Trusted contacts + buddy** — contacts are texted directly; a buddy
  additionally accepts a watching request in the app (Firestore
  proposals, accept/decline, self-acceptance refused in the app and
  in the published Firestore rules) and sees timer status. Trusted
  contacts' numbers are never shared with the buddy.
- **Session-bound live location** — opt-in per timer, off by default,
  latest fix only (no trail), visible foreground service while
  sharing, stops on close. Firestore rules reject location outside
  escalation/SOS or live-with-sharing. No location leaves the phone
  while things are healthy and sharing is off.
- **Nearby advocates** — opt-in discoverability (off by default).
  Listings carry name, practice areas, chamber area and a coarse
  ~1 km grid cell — never exact coordinates, enforced by Firestore
  rules. Results are closest first in distance bands (within 2 km,
  2–5 km, 5–10 km; nothing beyond 10 km is shown), a fetch is capped
  at 200 listings and the screen says when that cap may have hidden
  more; phone numbers only if separately shared; turning it off
  deletes the listing.
- **QR identity card** — self-declared profile as a vCard QR code;
  scan another advocate's card to add them as a trusted contact.
  Explicitly not Bar-Council-verified.

### Evidence and records

- **Evidence vault** — camera/gallery capture and notes, SHA-256
  fingerprint at capture, AES-GCM encryption with a Keystore key,
  access log, and open-with-verify: the fingerprint is recomputed and
  shown as verified/mismatch.
- **Incident reporting** — guided form, vault attachments, PDF
  export, including unfiled reports with no timer attached. Recorded
  on the phone, not submitted anywhere, and labelled so.
- **Saved places** — the advocate's own venue notes, linkable to
  timer records and incidents, with an OpenStreetMap pin picker and
  saved coordinates; labelled as unverified own notes.
- **Hash-chained timeline** — append-only events, chain-head anchor,
  in-app verification, JSON export of records, timeline, incidents
  and evidence metadata.
- **Emergency directory** — verified Bangladesh numbers only
  (999 · 109 · 1098 · 16699); tap opens the dialler.

### Account and privacy

- **Email + password auth** (Firebase Auth; passwords never touch the
  app's database), real forgot-password email, no OTP.
- **English / বাংলা** — full UI in both languages (1,048 strings in
  each), switchable from the You tab.
- **Privacy centre** that matches shipped behaviour, data export, and
  delete-my-data: the Firestore copies (proposals, mirrors, phone
  record, discoverability listing) are purged first and the account
  is deleted only if that purge succeeds; local data and vault files
  for that account are then wiped. A separate local-only delete is
  offered if account deletion fails.
- **Offline-first** — Room is the source of truth; the app works
  without a signal and queues what needs one.

### Removed in the 15 Dec 2026 SOS-first redesign

The engagement compiler, its five-step wizard, generated precautions,
the Plans tab and the one-account practice/demo run were removed: the
app no longer asks for engagement context before it will protect you.
Timer and SOS sessions still use the internal envelope record as
storage, and records created before the redesign keep their stored
data (including any stored precautions, shown on that record and
carried in export) — but nothing new is compiled and there is no
practice mode. See [docs/rules-catalogue.md](docs/rules-catalogue.md)
for the retirement note.

## Design

Bento: modular flat colour-block tiles on a cool grey canvas — deep
teal focal tiles, mustard live accents, brick and dark-slate secondary
tiles, white list tiles, chunky rounded corners, one focal tile and
one obvious action per screen. Saturated red is reserved for SOS: the
giant circle on Home and the pinned bar elsewhere. Layouts are built
for 360 dp phones through tablets, 200% font scale, landscape, and
gesture navigation.

## Tech stack

| Area | Choice |
|---|---|
| Language / UI | Kotlin 2.0.20, Jetpack Compose (Material 3) |
| Local data | Room (SQLite, database version 8), WorkManager |
| Backend | Firebase Auth + Firestore, rules-enforced privacy |
| Location | Fused Location Provider, foreground service while sharing |
| Camera / QR / maps | CameraX, ZXing, osmdroid (OpenStreetMap tiles) |
| Security | Android Keystore, AES-GCM, SHA-256 hash chain, device-auth gate |
| Tests | 337 JVM unit tests in CI on every push to `main`, plus 14 instrumented tests run on a device/emulator |
| Strings | 1,048 English / 1,048 বাংলা |

## Honest limits

Read these before any claim about what the app does:

- BarSentinel **cannot guarantee an emergency-service response**. SMS
  delivery is not guaranteed, and any response would come from your
  circle or the emergency service, not the app.
- With **no data signal and no cellular service** anywhere in the
  chain, delivery cannot be guaranteed. The app says so on screen.
  The Watch-me deadline text additionally needs this phone on, with
  signal and SMS permission, at the deadline.
- The hash chain shows the record **has not changed since it was
  written**. It does not prove the events were true, and it does not
  establish court admissibility.
- **No identity is verified.** The app does not check Bar Council
  membership or any professional credential; profiles, ID cards and
  nearby listings are self-declared.
- Items from the original feature list that are deliberately **not
  built**: a threat-advisory network, a Bar Association dashboard,
  protocol learning, Bar Council verification, and a responder
  network. They would require data, authority or people that do not
  exist for this app, and this app does not invent them.

## Getting started

Requirements: Android Studio (Ladybug or newer), or JDK 17 + Android
SDK 35.

```sh
git clone https://github.com/Rubai106/BarSentinel.git
```

Firebase features (auth, buddy, nearby advocates) need
`google-services.json` from your own Firebase project in the `app/`
folder — setup in [`docs/auth.md`](docs/auth.md), security rules in
[`docs/firestore.rules`](docs/firestore.rules). The file is
git-ignored; never commit it. Without it the app still opens and the
sign-in screen explains that Firebase is not set up.

```sh
./gradlew :app:assembleDebug
./gradlew :app:testDebugUnitTest
```

`gradle/wrapper/gradle-wrapper.jar` is not committed (binary). Android
Studio regenerates it on first open; on the command line, run
`gradle wrapper --gradle-version 8.7` once.

## Project layout

```
app/        Compose UI, ViewModels, Room, domain logic
docs/       Architecture, auth setup, threat model, Firestore rules,
            measurements, demo script, AI declaration, CSE489 document
backend/    Backend notes (Firebase only; no custom server)
```

Inside `app/`: `ui/` (theme, navigation, screens for Home, Circle,
Records, You, SOS and Watch me, components), `domain/` (SOS machine,
hash chain, evidence, incident, nearby, directory — pure Kotlin,
unit-tested), `data/` (Room entities and DAOs, auth, repositories,
workers), `di/` (explicit construction root), `widget/` (SOS
home-screen widget).

## Documentation

- [Architecture](docs/architecture.md) — system design and data flow
- [Threat model](docs/threat-model.md) — what the app does and does not defend against
- [Auth setup](docs/auth.md) — Firebase configuration
- [Firestore rules](docs/firestore.rules) — the security rules
  published in the Firebase console on 15 Dec 2026
- [Measurements](docs/measurements.md) — evidence gates; unrun
  measurements read "Not yet measured"
- [Demo script](docs/demo-script.md) — 90-second SOS-first walkthrough
- [Rules catalogue](docs/rules-catalogue.md) — retirement note for the
  removed compiler rules
- [AI declaration](docs/AI_Declaration.txt) — coursework AI-use disclosure

## Context

Built for **CSE489 — Android Application Development, BRAC
University**, tracing to Freelancer project 40800233, *Advocate SOS
Safety App Development*. The job asked for SOS, trusted contacts,
check-ins, location and incident records. BarSentinel's shape today —
SOS-first with a pinned SOS bar, the Watch-me timer, the safety
circle, the encrypted vault and the hash-chained timeline — is the
student's design after testing earlier, form-first versions and
cutting everything that slowed the alert down.
