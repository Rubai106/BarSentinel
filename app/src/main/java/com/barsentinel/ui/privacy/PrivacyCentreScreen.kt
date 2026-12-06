package com.barsentinel.ui.privacy

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.ArrowBack
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.barsentinel.ui.theme.TextMuted
import com.barsentinel.ui.theme.TextPrimary
import com.barsentinel.ui.theme.TextSecondary

/**
 * Privacy centre (spec §9, §15). Shown before the first envelope and always
 * reachable. Every statement here must match the shipped system — if a
 * behaviour changes, this screen changes in the same release. Anything
 * the app does not do yet is labelled "planned", never stated as if it
 * already ran.
 */
@Composable
fun PrivacyCentreScreen(onBack: () -> Unit) {
    Column(modifier = Modifier.fillMaxSize()) {
        IconButton(onClick = onBack) {
            Icon(Icons.Filled.ArrowBack, contentDescription = "Back", tint = TextPrimary)
        }
        Column(
            modifier = Modifier
                .fillMaxSize()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 22.dp)
                .padding(bottom = 32.dp)
        ) {
            Text(
                "Privacy centre",
                color = TextPrimary,
                fontSize = 26.sp,
                fontWeight = FontWeight.ExtraBold
            )
            Spacer(modifier = Modifier.height(8.dp))
            Text(
                "BarSentinel is built so you can check what it does. This screen " +
                    "states what the app does with your information today. Anything " +
                    "marked “planned” is not in this build yet.",
                color = TextSecondary,
                fontSize = 14.sp
            )

            Section("Who sees what") {
                Body("Your plans, drafts and timelines stay on this phone — no server copy, no buddy view yet, nobody else can see them.")
                Body("One thing does leave the phone: sign-in. Your email and password are sent to Firebase (Google) to verify them and prevent abuse — along with the connection and device details Firebase collects automatically for sign-in: your IP address, user-agent and device information, and the Firebase app ID. Depending on the flow, a Play Integrity or reCAPTCHA token is also collected to check the sign-in is genuine. Firebase stores your password as a hash — the app never sees or stores it. That is everything that leaves the device for sign-in; your plans, drafts and timelines stay on the phone.")
                Body("Planned: when buddy sharing lands, your buddy will see status only — for example, “Checked in 12 minutes ago, on schedule” — with no map, no coordinates and no history. Your second contact will see nothing until the buddy has not acknowledged an escalation.")
            }
            Section("Location — planned, not built") {
                Body("BarSentinel does not collect your location yet. The design, when it lands, is: precise location collected only while an envelope is active or SOS has fired; only the latest fix kept, no history built; released to your buddy only when a check-in is missed or SOS fires, with the release written to your timeline; deleted on safe closure, with the deletion logged.")
            }
            Section("What BarSentinel cannot do") {
                Body("It cannot guarantee an emergency-service response. SOS is not built yet: nothing in this build sends an alert. Planned: SOS will notify your buddy and offer the 999 dialler, and the response is theirs, not the app's.")
                Body("Planned: with no data signal and no cellular service anywhere in the chain, delivery cannot be guaranteed. The app does not handle that case yet — offline delivery states, and the honest on-screen wording for them, arrive with the escalation ladder (Phase 4).")
                Body("The timeline's hash chain proves the stored events link together unchanged, and a separate record of the last event's hash — kept apart from the database — catches events cut off the end. It does not prove the events themselves were true, it does not establish court admissibility, and it cannot rule out someone rewriting the database and that separate record together.")
                Body("No identity is verified. BarSentinel does not check Bar Council membership or any professional credential.")
            }
            Section("Permissions, when they are asked") {
                Body("The app asks for camera permission only when you take a photo for the vault, and it says what happens if you say no. Location, notifications and SMS will each be asked in context, with a plain-language explanation, when the feature that needs them arrives.")
            }
            Section("Your data") {
                Body("No client names, case numbers or matter details are required by any screen, and the app discourages entering them.")
                Body("Your data lives in the app's on-device database, and the app does not back it up anywhere: Android backup is off, so your records stay on this phone.")
                Body("Planned: export and deletion of your data, from Settings, with the consequences stated before you confirm. Settings is a placeholder in this build.")
                Body("Sign-in is handled by Firebase (Google): your email and password are sent to Google to verify them. BarSentinel does not share them with anyone else.")
            }
            Spacer(modifier = Modifier.height(8.dp))
            Text(
                "This screen describes the app as built today. When a behaviour " +
                    "lands, this screen changes in the same release.",
                color = TextMuted,
                fontSize = 12.5.sp
            )
        }
    }
}

@Composable
private fun Section(title: String, content: @Composable () -> Unit) {
    Spacer(modifier = Modifier.height(22.dp))
    Text(title, color = TextPrimary, fontSize = 17.sp, fontWeight = FontWeight.Bold)
    Spacer(modifier = Modifier.height(6.dp))
    content()
}

@Composable
private fun Body(text: String) {
    Text(
        text,
        color = TextSecondary,
        fontSize = 14.sp,
        modifier = Modifier.padding(bottom = 8.dp)
    )
}
