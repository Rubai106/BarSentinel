# BarSentinel — Registration & Login (Firebase phone auth)

Milestone 2, Phase 3. The advocate signs in with a mobile number:
Firebase sends a 6-digit SMS code, the code signs them in. There is no
password anywhere in the app.

## Setup (Rubai's step — do this before building)

1. Go to [console.firebase.google.com](https://console.firebase.google.com)
   and create a project (any name; Google Analytics optional).
2. In the project, **Add app → Android**, package name
   `com.barsentinel`, then **Register app**.
3. Download `google-services.json` and put it in the `app/` folder of
   this project (next to `app/build.gradle.kts`).
4. In the Firebase console, **Build → Authentication → Sign-in method →
   Phone → Enable**.
5. Rebuild in Android Studio. Sign in with your own number first — the
   lab demo depends on SMS arriving on the marker's network too, so test
   on a real phone, not only the emulator.

`google-services.json` is in `.gitignore` and is never pushed to GitHub.
Without it the app still opens, but the sign-in screen says Firebase
isn't set up instead of working. Nothing in the code crashes on a
missing file — the repository reports "not configured" and every auth
call fails with a plain message.

## How it works

- **Register** collects a display name + mobile number; **Log in**
  collects only the number. Both send the same SMS code, but they are
  not the same operation: Register refuses a number that already has an
  account ("This number already has an account. Log in instead."), and
  Log in refuses a number that has none ("No account with this number.
  Register first."). Firebase phone sign-in creates an account on first
  use, so the distinction is enforced with the sign-in result's
  `isNewUser` flag (`AuthResult.SignedIn`): a Log in that just created
  an account has the fresh, empty account deleted at once, so the
  attempt leaves no trace. Two failure modes are handled, not ignored:
  if the delete itself fails (for example no network), the app signs
  out and says the account now exists, switching back to Log in so the
  advocate can sign in with it — it never tells the user an account
  does not exist while one is still standing. And if Firebase does not
  say whether the account is new, that unknown fails closed: the app
  signs out and asks to try again, never silently reading it as an
  existing account.
- Sign-in is handled by Firebase (Google): the number is sent to Google
  to verify it and prevent abuse. The sign-in screen says so.
  BarSentinel does not share the number with anyone else.
- `AuthRepository` (`data/auth/`) is the contract the screens talk to;
  `FirebaseAuthRepository` is the Firebase phone implementation. A
  future implementation can replace it without touching the screens.
- The Firebase uid becomes the owner id on every envelope the advocate
  saves (`CompileViewModel.savePlan()`). Saving without a signed-in user
  fails instead of stamping a placeholder.
- The advocate's profile (uid, display name, phone, language) is kept
  in Room (`users` table, `UserDao`), keyed by the Firebase uid. The
  profile holds no credential: sign-in is proven by Firebase phone
  verification, and this table only holds what the app displays.
- The session persists across restarts (Firebase's own token storage)
  until the advocate signs out from the bottom of the Home screen. The
  app observes the session through Firebase's auth-state listener
  (`AuthRepository.authState`), not a one-shot read at startup:
  Firebase can report no current user while it is still restoring a
  saved session, so "still checking" is its own state, distinct from
  signed out — a returning user sees a loading screen, never briefly
  the login screen for a session that is about to be restored. The
  listener is registered only when a Firebase app exists; without
  google-services.json the state is SignedOut and nothing touches
  Firebase.
- `PhoneNumbers` (`domain/auth/`) normalizes Bangladeshi numbers
  (`01XXXXXXXXX`, `8801XXXXXXXXX`, `+8801XXXXXXXXX`) to E.164 and passes
  any other valid E.164 number through unchanged. Unit-tested
  (kotlinc + JUnit).
- Firebase may verify the number automatically (instant verification /
  auto-retrieval) without an SMS; the screen says so and signs the
  advocate in directly. The first verification on a device can also show
  a reCAPTCHA challenge — that is Firebase's own step, not BarSentinel's.

## What this does not do

- No email/password, no social sign-in, no buddy accounts: buddies are
  contacts on the envelope, not accounts (spec §13).
- No Firestore mirror yet: the profile and envelopes live on the device
  only. The buddy mirror is the rest of Phase 3.
- No "verified advocate" claim anywhere: phone verification proves the
  advocate controls the number, nothing more (spec §12).

## Versions (verified 5 Dec 2026)

- `firebase-auth` **23.2.0**, pinned directly (no BOM). The first attempt
  used Firebase BOM 35.2.0, whose firebase-auth 25.0.0 is compiled with
  Kotlin 2.4 metadata — this project uses Kotlin 2.0.20, so the build
  failed with "binary version of its metadata is 2.4.0, expected 2.0.0".
  23.2.0 was verified in the sandbox to compile clean under kotlinc
  2.0.20 (a stub using FirebaseAuth / PhoneAuthOptions / PhoneAuthProvider
  compiled; the same stub reproduces the 2.4.0 error against 25.0.0).
  Do not raise the BOM or the auth version without raising Kotlin first.
- google-services plugin `4.6.0` (latest). Declared in
  `gradle/libs.versions.toml`.
