# Rules catalogue — retired

The engagement compiler and its rules catalogue (R-01…R-12) were
**removed on 15 Dec 2026** in the SOS-first redesign. The app no
longer captures engagement context, generates precautions, or asks
the advocate to complete a wizard before SOS and the Watch-me timer
will work. This file is kept only so existing links do not break;
there is no current ruleset to catalogue.

What remains in the code is storage, not compilation: the Room
database (version 8) still has `compiler_inputs` and `precautions`
tables so records created before the redesign keep their stored
data. A legacy record's detail screen can still show its stored
precautions, and data export still carries them. Nothing new is
compiled, no precaution is generated for a new timer or SOS, and the
compiler's scenario suite is gone from the tests.

For what replaced it, see the [README](../README.md) and
[architecture.md](architecture.md).
