# BarSentinel — Registration & Login (Firebase email + password)

Milestone 2, Phase 3, revised Dec 2026. The advocate signs in with an
email and a password. Firebase stores the password as a hash — the app
never sees or stores a password anywhere, not in Room, not in logs.
There is no SMS code and no phone sign-in any more.

## Setup (Rubai's step — do this before building)

1. Go to [console.firebase.google.com](https://console.firebase.google.com)
   and create a project (any name; Google Analytics optional).
2. In the project, **Add app → Android**, package name
   `com.barsentinel`, then **Register app**.
3. Download `google-services.json` and put it in the `app/` folder of
   this project (next to `app/build.gradle.kts`).
4. In the Firebase console, **Build → Authentication → Sign-in method →
   Email/Password → Enable**.
5. Rebuild in Android Studio. Register with your own email first.

`google-services.json` is in `.gitignore` and is never pushed to GitHub.
Without it the app still opens, but the sign-in screen says Firebase
isn't set up instead of working. Nothing in the code crashes on a
missing file — the repository reports "not configured" and every auth
call fails with a plain message.

## How it works

- **Register** collects a display name + email + password (minimum 8
  characters, typed twice). **Log in** collects only the email and
  password. Both are Firebase calls, but they are not the same
  operation: Register refuses an email that already has an account
  ("This account already exists. Log in instead."), and Log in refuses
  an email that has none ("No account with this email. Register first.").
  Firebase enforces the distinction itself
  (`FirebaseAuthUserCollisionException` /
  `FirebaseAuthInvalidUserException`); the screens map those failures
  to plain language and never show raw error codes.
- **Forgot password?** on the login screen sends Firebase's
  password-reset email to the typed address
  (`sendPasswordResetEmail`). One call, no app-side token handling.
- Sign-in is handled by Firebase (Google): the email and password are
  sent to Google to verify them and prevent abuse. The sign-in screen
  says so. Firebase stores the password as a hash; BarSentinel does not
  share it with anyone else.
- `AuthRepository` (`data/auth/`) is the contract the screens talk to;
  `FirebaseAuthRepository` is the Firebase email/password
  implementation. A future implementation can replace it without
  touching the screens.
- The Firebase uid becomes the owner id on every envelope the advocate
  saves (`CompileViewModel.savePlan()`). Saving without a signed-in user
  fails instead of stamping a placeholder.
- The advocate's profile (uid, display name, email, language) is kept
  in Room (`users` table, `UserDao`), keyed by the Firebase uid. The
  profile holds no credential: the password lives in Firebase only, and
  this table only holds what the app displays. (The `phone` column is
  kept for compatibility with the earlier phone sign-in; it is empty
  for email accounts. Database version 2, migration 1→2 adds the
  `email` column.)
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

## What this does not do

- No phone/SMS sign-in any more, no social sign-in, no buddy accounts:
  buddies are contacts on the envelope, not accounts (spec §13).
- No Firestore mirror yet: the profile and envelopes live on the device
  only. The buddy mirror is the rest of Phase 3.
- No "verified advocate" claim anywhere: email sign-in proves the
  advocate controls the email, nothing more (spec §12).

## Versions (verified 5 Dec 2026)

- `firebase-auth` **23.2.0**, pinned directly (no BOM). The first attempt
  used Firebase BOM 35.2.0, whose firebase-auth 25.0.0 is compiled with
  Kotlin 2.4 metadata — this project uses Kotlin 2.0.20, so the build
  failed with "binary version of its metadata is 2.4.0, expected 2.0.0".
  23.2.0 was verified in the sandbox to compile clean under kotlinc
  2.0.20. Do not raise the BOM or the auth version without raising
  Kotlin first.
- google-services plugin `4.6.0` (latest). Declared in
  `gradle/libs.versions.toml`.
