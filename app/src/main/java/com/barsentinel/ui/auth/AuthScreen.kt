package com.barsentinel.ui.auth

import android.app.Activity
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TextFieldDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.viewmodel.compose.viewModel
import com.barsentinel.ui.components.GlassColumnCard
import com.barsentinel.ui.components.GoldButton
import com.barsentinel.ui.theme.BarSentinelShapes
import com.barsentinel.ui.theme.Danger
import com.barsentinel.ui.theme.DangerBorder
import com.barsentinel.ui.theme.DangerGlass
import com.barsentinel.ui.theme.GlassBorder
import com.barsentinel.ui.theme.Gold
import com.barsentinel.ui.theme.GoldBorder
import com.barsentinel.ui.theme.GoldGlass
import com.barsentinel.ui.theme.TextFaint
import com.barsentinel.ui.theme.TextMuted
import com.barsentinel.ui.theme.TextPrimary
import com.barsentinel.ui.theme.TextSecondary

/**
 * Registration and login (spec §14, Milestone 2). Phone verification only:
 * the advocate types a mobile number, Firebase sends a 6-digit SMS code,
 * the code signs them in. Registration collects a display name first;
 * login does not. No password exists anywhere in the app.
 */
@Composable
fun AuthScreen(viewModel: AuthViewModel) {
    val state by viewModel.state.collectAsState()
    val context = LocalContext.current
    val activity = context as Activity

    Column(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(horizontal = 22.dp)
            .padding(top = 48.dp, bottom = 32.dp)
    ) {
        Text(
            "BarSentinel",
            color = TextPrimary,
            fontSize = 30.sp,
            fontWeight = FontWeight.ExtraBold
        )
        Spacer(modifier = Modifier.height(6.dp))
        Text(
            "Sign in with your mobile number. BarSentinel is for advocates " +
                "— your account is how your envelopes know who they belong to.",
            color = TextSecondary,
            fontSize = 14.sp
        )
        Spacer(modifier = Modifier.height(24.dp))

        if (!state.isConfigured) {
            GlassColumnCard {
                Text(
                    "Firebase isn't set up on this build yet.",
                    color = TextPrimary,
                    fontSize = 16.sp,
                    fontWeight = FontWeight.SemiBold
                )
                Spacer(modifier = Modifier.height(4.dp))
                Text(
                    "Add google-services.json from your Firebase project to the " +
                        "app folder, then rebuild. Registration and login cannot " +
                        "work until then.",
                    color = TextSecondary,
                    fontSize = 14.sp
                )
            }
            return@Column
        }

        ModeSwitch(
            mode = state.mode,
            onModeChange = { viewModel.setMode(it) }
        )
        Spacer(modifier = Modifier.height(20.dp))

        when (state.step) {
            AuthStep.ENTER_PHONE -> {
                if (state.mode == AuthMode.REGISTER) {
                    AuthTextField(
                        value = state.displayName,
                        onValueChange = viewModel::setDisplayName,
                        label = "Your name",
                        placeholder = "e.g. Rahim Uddin",
                        keyboardType = KeyboardType.Text
                    )
                    Spacer(modifier = Modifier.height(12.dp))
                }
                AuthTextField(
                    value = state.phone,
                    onValueChange = viewModel::setPhone,
                    label = "Mobile number",
                    placeholder = "01XXXXXXXXX",
                    keyboardType = KeyboardType.Phone
                )
                Spacer(modifier = Modifier.height(16.dp))
                GoldButton(
                    text = if (state.isBusy) "Sending…" else "Send code by SMS",
                    enabled = !state.isBusy,
                    onClick = { viewModel.sendCode(activity) }
                )
                Spacer(modifier = Modifier.height(12.dp))
                Text(
                    "We send a 6-digit code by SMS to prove the number is yours. " +
                        "Sign-in is handled by Firebase (Google): your number is sent " +
                        "to Google to verify it and prevent abuse, along with the " +
                        "connection and device details Firebase collects for sign-in " +
                        "(IP address, user-agent, app ID, and a Play Integrity or " +
                        "reCAPTCHA check when used). BarSentinel does not share it " +
                        "with anyone else. SMS delivery depends on your network.",
                    color = TextFaint,
                    fontSize = 12.sp
                )
            }
            AuthStep.ENTER_CODE -> {
                Text(
                    "Code sent to ${state.codeSentTo ?: "your number"}.",
                    color = TextPrimary,
                    fontSize = 16.sp,
                    fontWeight = FontWeight.SemiBold
                )
                Spacer(modifier = Modifier.height(4.dp))
                Text(
                    "It can take a minute to arrive. If Firebase verified your " +
                        "number automatically, you will be signed in without typing it.",
                    color = TextSecondary,
                    fontSize = 14.sp
                )
                Spacer(modifier = Modifier.height(16.dp))
                AuthTextField(
                    value = state.code,
                    onValueChange = viewModel::setCode,
                    label = "6-digit code",
                    placeholder = "••••••",
                    keyboardType = KeyboardType.Number
                )
                Spacer(modifier = Modifier.height(16.dp))
                GoldButton(
                    text = if (state.isBusy) {
                        "Verifying…"
                    } else if (state.mode == AuthMode.REGISTER) {
                        "Verify & create account"
                    } else {
                        "Verify & sign in"
                    },
                    enabled = !state.isBusy,
                    onClick = { viewModel.confirmCode() }
                )
                Spacer(modifier = Modifier.height(8.dp))
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    TextButton(onClick = { viewModel.resendCode(activity) }) {
                        Text("Resend code", color = Gold, fontSize = 14.sp)
                    }
                    TextButton(onClick = { viewModel.useDifferentNumber() }) {
                        Text("Use a different number", color = TextMuted, fontSize = 14.sp)
                    }
                }
            }
        }

        state.error?.let { error ->
            Spacer(modifier = Modifier.height(12.dp))
            Surface(
                shape = BarSentinelShapes.medium,
                color = DangerGlass,
                border = BorderStroke(1.dp, DangerBorder)
            ) {
                Text(
                    error,
                    color = Danger,
                    fontSize = 14.sp,
                    modifier = Modifier.padding(horizontal = 16.dp, vertical = 12.dp)
                )
            }
        }

        Spacer(modifier = Modifier.height(24.dp))
        Text(
            "No password to forget. Signing out is on the Home screen, at the bottom.",
            color = TextFaint,
            fontSize = 12.sp,
            textAlign = TextAlign.Center,
            modifier = Modifier.fillMaxWidth()
        )
    }
}

@Composable
private fun ModeSwitch(mode: AuthMode, onModeChange: (AuthMode) -> Unit) {
    Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
        AuthMode.values().forEach { option ->
            val selected = option == mode
            Surface(
                shape = BarSentinelShapes.medium,
                color = if (selected) GoldGlass else com.barsentinel.ui.theme.GlassSurface,
                border = BorderStroke(1.dp, if (selected) GoldBorder else GlassBorder),
                onClick = { onModeChange(option) },
                modifier = Modifier.weight(1f)
            ) {
                Text(
                    text = if (option == AuthMode.REGISTER) "Register" else "Log in",
                    color = if (selected) Gold else TextPrimary,
                    fontSize = 15.sp,
                    fontWeight = FontWeight.SemiBold,
                    textAlign = TextAlign.Center,
                    modifier = Modifier.padding(vertical = 12.dp)
                )
            }
        }
    }
}

@Composable
private fun AuthTextField(
    value: String,
    onValueChange: (String) -> Unit,
    label: String,
    placeholder: String,
    keyboardType: KeyboardType
) {
    OutlinedTextField(
        value = value,
        onValueChange = onValueChange,
        label = { Text(label, color = TextMuted, fontSize = 14.sp) },
        placeholder = { Text(placeholder, color = TextFaint, fontSize = 14.sp) },
        singleLine = true,
        keyboardOptions = KeyboardOptions(keyboardType = keyboardType),
        colors = TextFieldDefaults.colors(
            focusedTextColor = TextPrimary,
            unfocusedTextColor = TextPrimary,
            focusedContainerColor = com.barsentinel.ui.theme.GlassSurface,
            unfocusedContainerColor = com.barsentinel.ui.theme.GlassSurface,
            focusedIndicatorColor = Gold,
            unfocusedIndicatorColor = GlassBorder,
            cursorColor = Gold
        ),
        shape = BarSentinelShapes.medium,
        modifier = Modifier.fillMaxWidth()
    )
}
