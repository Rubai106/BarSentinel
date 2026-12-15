package com.barsentinel.ui.buddy

import android.content.Context
import android.content.Intent
import android.net.Uri
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.WarningAmber
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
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
import com.barsentinel.ui.components.BentoButton
import com.barsentinel.ui.components.MessageRow
import com.barsentinel.ui.theme.BentoBrick
import com.barsentinel.ui.theme.BentoBrickSoft
import com.barsentinel.ui.theme.BentoSlate
import com.barsentinel.ui.theme.BentoSurfaceMuted
import com.barsentinel.ui.theme.TextMuted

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
    // Inline failure, like Nearby: true = message, false = call.
    var contactFailure by remember { mutableStateOf<Boolean?>(null) }

    Column(modifier = modifier) {
        if (availability.canCall) {
            BentoButton(
                text = stringResource(R.string.buddy_contact_call),
                onClick = {
                    contactFailure =
                        if (dial(context, availability.callPhone!!)) null else false
                }
            )
        } else {
            DisabledActionButton(
                text = stringResource(R.string.buddy_contact_call),
                reason = stringResource(R.string.buddy_contact_no_advocate_number)
            )
        }
        Spacer(modifier = Modifier.height(12.dp))
        if (availability.canMessage) {
            BentoButton(
                text = stringResource(R.string.buddy_contact_message),
                onClick = {
                    contactFailure =
                        if (textMessage(context, availability.messagePhone!!)) {
                            null
                        } else {
                            true
                        }
                },
                containerColor = BentoSlate
            )
        } else {
            // No number to message: a flat muted pill, never tappable,
            // with the plain note below saying why.
            DisabledActionButton(
                text = stringResource(R.string.buddy_contact_message),
                reason = stringResource(R.string.buddy_contact_no_trusted_number)
            )
        }
        val failure = contactFailure
        if (failure != null) {
            Spacer(modifier = Modifier.height(12.dp))
            MessageRow(
                icon = Icons.Filled.WarningAmber,
                title = stringResource(
                    if (failure) R.string.nearby_no_sms_app
                    else R.string.nearby_no_dialler
                ),
                containerColor = BentoBrickSoft,
                contentColor = BentoBrick
            )
        }
    }
}

/**
 * The disabled look for the primary action: same pill shape and
 * size as [BentoButton], but a flat muted tile with muted text, so a
 * button that cannot work never looks tappable.
 */
@Composable
private fun DisabledActionButton(text: String, reason: String) {
    Surface(
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(50),
        color = BentoSurfaceMuted
    ) {
        Box(
            modifier = Modifier
                .heightIn(min = 56.dp)
                .padding(horizontal = 20.dp, vertical = 14.dp),
            contentAlignment = Alignment.Center
        ) {
            Column(horizontalAlignment = Alignment.CenterHorizontally) {
                Text(
                    text = text,
                    color = TextMuted,
                    fontSize = 16.sp,
                    lineHeight = 20.sp,
                    fontWeight = FontWeight.ExtraBold,
                    textAlign = TextAlign.Center
                )
                Spacer(modifier = Modifier.height(2.dp))
                Text(
                    text = reason,
                    color = TextMuted,
                    fontSize = 13.sp,
                    lineHeight = 17.sp,
                    textAlign = TextAlign.Center
                )
            }
        }
    }
}

/** Opens the dialler with the number filled in. Never calls by itself. */
private fun dial(context: Context, phone: String): Boolean {
    val intent = Intent(Intent.ACTION_DIAL, Uri.parse("tel:$phone"))
    return runCatching { context.startActivity(intent) }.isSuccess
}

/** Opens the messaging app addressed to the number. Never sends by itself. */
private fun textMessage(context: Context, phone: String): Boolean {
    val intent = Intent(Intent.ACTION_SENDTO, Uri.parse("smsto:$phone"))
    return runCatching { context.startActivity(intent) }.isSuccess
}
