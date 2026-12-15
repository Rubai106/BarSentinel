# Backend — Firebase only, no custom server

BarSentinel has no custom backend code. This directory is notes only;
the backend is Firebase Authentication + Cloud Firestore, configured
in the Firebase console, with privacy enforced by the security rules
in [`docs/firestore.rules`](../docs/firestore.rules) — published in
the console on **15 Dec 2026, 00:09 Dhaka**. Setup steps are in
[`docs/auth.md`](../docs/auth.md).

## What Firestore holds

- **Buddy proposals** — watching requests and their accept/decline
  state. A proposal can never be answered by its own advocate
  (self-acceptance is refused by the rules as well as the app).
- **Timer/session mirrors** — status and end time for a buddy
  watching in the app. Location may be present only while escalating
  (SOS) or live with sharing switched on; closed records must carry
  no location. The rules enforce this, plus key allowlists and type
  validation mirroring exactly the fields the app writes.
- **Per-user phone record** — the advocate's own contact number, so
  an accepted buddy can call them. Trusted contacts' numbers are
  never uploaded for the buddy.
- **Nearby-advocate listings** — opt-in discoverability: name,
  practice areas, chamber area and a coarse ~1 km grid cell, never
  exact coordinates; phone only if separately shared; listings may
  not be future-dated.

## What the backend does not do

- **No scheduler.** There is no cloud function watching deadlines.
  A missed Watch-me deadline is handled on-device: a WorkManager
  deadline worker on the advocate's phone texts the circle (needs
  that phone on, with signal and SMS permission), and the buddy's
  phone checks watched mirrors every 15 minutes and alerts locally.
  Neither is a server guarantee, and the app says so.
- **No FCM push, no server-driven SMS.** Alerts are SMS sent from
  the advocate's phone, plus local notifications on the buddy's.
- **No web dashboard** — no Bar Association dashboard, threat
  network, responder network or Bar Council verification. Those are
  deliberately not built (see the README's honest limits).
- **No location history.** Only the latest fix during SOS/escalation
  or live sharing; deleted on close or when sharing is switched off.
- **No client or case data** — never collected.

## Secrets

No secrets are committed. `google-services.json` is added by the
developer on their own machine, is git-ignored, and is never pushed.
