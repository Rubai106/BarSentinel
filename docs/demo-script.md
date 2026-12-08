# Demo script — 90 seconds

Spec §19. The APK must match this script exactly. Until a step is built, it
is marked pending — the script is not rehearsed against a build that cannot
do it.

| Time | Beat | What the viewer sees | Status |
|---|---|---|---|
| 0:00 | Compile | Create a home-visit envelope: first visit, alone, finishing after dark. Three precautions, each with its stated reason and rule ID. | Engine built + tested; wizard UI built (Phase 2) |
| 0:20 | Invalidate | Move the end time later. The diff shows which precautions fell, what is newly required, and the envelope dropping back to not-live. | Engine + diff UI built (Dec 2026); the revised version needs re-acceptance |
| 0:35 | Bind | Buddy accepts the revised version on the second phone. LIVE state; the buddy's status-only view — no map. | Built — Firestore proposals, versioned acceptance, mirror back to the advocate; the envelope goes live only when the advocate marks it live, and the screen says when no acceptance is recorded |
| 0:50 | Fail | Miss the check-in (shortened demo interval; advocate phone into airplane mode on camera). Buddy-side escalation fires anyway. Location appears on the buddy screen only now. | Partly built — buddy-side missed-check-in detection and alert built; location appears on SOS / escalation, and while the advocate is sharing live location for a live envelope; the full step 0–4 ladder is pending (Phase 4) |
| 1:10 | Prove | Advocate checks in late; ladder stands down. Export the bundle, verify the chain — then tamper with one event in a copy and verify again: it fails at exactly that event. | Chain engine built + tested; JSON export built in Settings (Dec 2026); stand-down ladder pending |
| 1:25 | Limits | Close on the privacy / limits screen: what the app does not promise. This ending is deliberate — it is the trust signal. | Privacy centre built (Phase 1) |

## Rehearsal rules

- Everything on screen is the user's real data. There is no demo
  content anywhere in the app — no simulated buddy, no seeded demo
  envelopes, no demo mode.
- If any step cannot be performed on the shipped APK, the script is cut to
  what the APK does — never the other way round.
