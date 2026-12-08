package com.barsentinel.ui.buddy

import android.content.Context
import android.content.Intent
import android.net.Uri
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.barsentinel.R
import com.barsentinel.domain.buddy.BuddyContactResolver
import com.barsentinel.ui.components.GoldButton
import com.barsentinel.ui.theme.GlassSurface
import com.barsentinel.ui.theme.TextMuted
import com.barsentinel.ui.theme.TextPrimary

/**
 * Call / Message actions for one watched envelope (spec §11, screen 7).
 *
 * - Call opens the dialler for the advocate's own phone number
 *   ([Intent.ACTION_DIAL] — it never places the call by itself).
 * - Message opens the messaging app addressed to the advocate's trusted
 *   contact ([Intent.ACTION_SENDTO] — it never sends anything by itself).
 *
 * Both numbers come from the user: the advocate's phone from their
 * profile (Firestore `users/{uid}`), the trusted contact's number from
 * Room. A button whose number is missing stays off, with a plain note
 * saying so. No number is ever invented.
 *
 * @param advocatePhone the advocate's phone, or null when none is saved.
 * @param trustedContactPhone the trusted contact's phone, or null when none is saved.
 */
@Composable
fun BuddyContactActions(
    advocatePhone: String?,
    trustedContactPhone: String?,
    modifier: Modifier = Modifier
) {
    val context = LocalContext.current
    val availability = BuddyContactResolver.resolve(advocatePhone, trustedContactPhone)

    Column(modifier = modifier) {
        if (availability.canCall) {
            GoldButton(
                text = stringResource(R.string.buddy_contact_call),
                onClick = { dial(context, availability.callPhone!!) }
            )
        } else {
            DisabledActionButton(text = stringResource(R.string.buddy_contact_call))
            Spacer(modifier = Modifier.height(6.dp))
            Text(
                stringResource(R.string.buddy_contact_no_advocate_number),
                color = TextMuted,
                fontSize = 13.sp
            )
        }
        Spacer(modifier = Modifier.height(10.dp))
        if (availability.canMessage) {
            TextButton(
                onClick = { textMessage(context, availability.messagePhone!!) },
                modifier = Modifier.fillMaxWidth()
            ) {
                Text(
                    stringResource(R.string.buddy_contact_message),
                    color = TextPrimary,
                    fontSize = 14.sp,
                    fontWeight = FontWeight.Bold
                )
            }
        } else {
            // No number to message: no button at all, just the plain note
            // below — a button that cannot work never looks tappable.
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(vertical = 15.dp),
                contentAlignment = Alignment.Center
            ) {
                Text(
                    stringResource(R.string.buddy_contact_message),
                    color = TextMuted,
                    fontSize = 14.sp,
                    fontWeight = FontWeight.Bold
                )
            }
            Text(
                stringResource(R.string.buddy_contact_no_trusted_number),
                color = TextMuted,
                fontSize = 13.sp
            )
        }
    }
}

/**
 * The disabled look for the gold primary action: same pill shape and
 * size as [GoldButton], but a flat glass surface with muted text, so a
 * button that cannot work never looks tappable.
 */
@Composable
private fun DisabledActionButton(text: String) {
    Surface(
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(50),
        color = GlassSurface
    ) {
        Box(
            modifier = Modifier.padding(vertical = 15.dp),
            contentAlignment = Alignment.Center
        ) {
            Text(
                text = text,
                color = TextMuted,
                fontSize = 16.sp,
                fontWeight = FontWeight.ExtraBold,
                textAlign = TextAlign.Center
            )
        }
    }
}

/** Opens the dialler with the number filled in. Never calls by itself. */
private fun dial(context: Context, phone: String) {
    val intent = Intent(Intent.ACTION_DIAL, Uri.parse("tel:$phone"))
    runCatching { context.startActivity(intent) }
}

/** Opens the messaging app addressed to the number. Never sends by itself. */
private fun textMessage(context: Context, phone: String) {
    val intent = Intent(Intent.ACTION_SENDTO, Uri.parse("smsto:$phone"))
    runCatching { context.startActivity(intent) }
}
