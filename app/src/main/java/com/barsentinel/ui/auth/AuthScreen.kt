package com.barsentinel.ui.auth
import com.barsentinel.ui.resolve
import com.barsentinel.R
import androidx.compose.ui.res.stringResource

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBarsPadding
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
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.VisualTransformation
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
import com.barsentinel.ui.theme.Navy700
import com.barsentinel.ui.theme.Navy800
import com.barsentinel.ui.theme.Navy900
import com.barsentinel.ui.theme.Success
import com.barsentinel.ui.theme.TextFaint
import com.barsentinel.ui.theme.TextMuted
import com.barsentinel.ui.theme.TextPrimary
import com.barsentinel.ui.theme.TextSecondary

/**
 * Registration and login (spec §14). Email + password: registration
 * collects a display name first; login does not. The password is
 * stored by Firebase only — the app never sees or stores it.
 */
@Composable
fun AuthScreen(viewModel: AuthViewModel) {
    val state by viewModel.state.collectAsState()

    // Auth runs outside the Scaffold, so it owns its own insets: without
    // these, edge-to-edge draws the form under the status bar and the
    // keyboard covers the lower fields and the button with no way for the
    // form to scroll above it. The top/bottom padding shrinks to match
    // (the bars now supply the rest), so the spacing looks the same.
    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(Brush.verticalGradient(listOf(Navy700, Navy800, Navy900)))
            .statusBarsPadding()
            .navigationBarsPadding()
            .imePadding()
            .verticalScroll(rememberScrollState())
            .padding(horizontal = 22.dp)
            .padding(top = 24.dp, bottom = 24.dp)
    ) {
        Text(
            "BarSentinel",
            color = TextPrimary,
            fontSize = 30.sp,
            fontWeight = FontWeight.ExtraBold
        )
        Spacer(modifier = Modifier.height(6.dp))
        Text(
            stringResource(R.string.auth_intro),
            color = TextSecondary,
            fontSize = 14.sp
        )
        Spacer(modifier = Modifier.height(24.dp))

        if (!state.isConfigured) {
            GlassColumnCard {
                Text(
                    stringResource(R.string.auth_firebase_not_setup_title),
                    color = TextPrimary,
                    fontSize = 16.sp,
                    fontWeight = FontWeight.SemiBold
                )
                Spacer(modifier = Modifier.height(4.dp))
                Text(
                    stringResource(R.string.auth_firebase_not_setup_body),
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

        if (state.mode == AuthMode.REGISTER) {
            AuthTextField(
                value = state.displayName,
                onValueChange = viewModel::setDisplayName,
                label = stringResource(R.string.auth_name_label),
                placeholder = stringResource(R.string.auth_name_placeholder),
                keyboardType = KeyboardType.Text
            )
            Spacer(modifier = Modifier.height(12.dp))
        }
        AuthTextField(
            value = state.email,
            onValueChange = viewModel::setEmail,
            label = stringResource(R.string.auth_email_label),
            placeholder = stringResource(R.string.auth_email_placeholder),
            keyboardType = KeyboardType.Email
        )
        Spacer(modifier = Modifier.height(12.dp))
        AuthTextField(
            value = state.password,
            onValueChange = viewModel::setPassword,
            label = stringResource(R.string.auth_password_label),
            placeholder = stringResource(R.string.auth_password_placeholder),
            keyboardType = KeyboardType.Password,
            visualTransformation = PasswordVisualTransformation()
        )
        if (state.mode == AuthMode.REGISTER) {
            Spacer(modifier = Modifier.height(12.dp))
            AuthTextField(
                value = state.confirmPassword,
                onValueChange = viewModel::setConfirmPassword,
                label = stringResource(R.string.auth_confirm_password_label),
                placeholder = stringResource(R.string.auth_confirm_password_placeholder),
                keyboardType = KeyboardType.Password,
                visualTransformation = PasswordVisualTransformation()
            )
        }
        Spacer(modifier = Modifier.height(16.dp))
        GoldButton(
            text = when {
                state.isBusy && state.mode == AuthMode.REGISTER -> stringResource(R.string.auth_creating_account)
                state.isBusy -> stringResource(R.string.auth_signing_in)
                state.mode == AuthMode.REGISTER -> stringResource(R.string.auth_create_account)
                else -> stringResource(R.string.auth_sign_in)
            },
            enabled = !state.isBusy,
            onClick = { viewModel.submit() }
        )

        if (state.mode == AuthMode.LOGIN) {
            Spacer(modifier = Modifier.height(8.dp))
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.Center
            ) {
                TextButton(
                    onClick = { viewModel.forgotPassword() },
                    enabled = !state.isBusy
                ) {
                    Text(stringResource(R.string.auth_forgot_password), color = Gold, fontSize = 14.sp)
                }
            }
        }

        state.error?.let { error ->
            Spacer(modifier = Modifier.height(12.dp))
            Surface(
                shape = BarSentinelShapes.medium,
                color = DangerGlass,
                border = BorderStroke(1.dp, DangerBorder),
                modifier = Modifier.fillMaxWidth()
            ) {
                Text(
                    error.resolve(),
                    color = Danger,
                    fontSize = 14.sp,
                    modifier = Modifier.padding(horizontal = 16.dp, vertical = 12.dp)
                )
            }
        }

        state.notice?.let { notice ->
            Spacer(modifier = Modifier.height(12.dp))
            Surface(
                shape = BarSentinelShapes.medium,
                color = GoldGlass,
                border = BorderStroke(1.dp, GoldBorder),
                modifier = Modifier.fillMaxWidth()
            ) {
                Text(
                    notice.resolve(),
                    color = Success,
                    fontSize = 14.sp,
                    modifier = Modifier.padding(horizontal = 16.dp, vertical = 12.dp)
                )
            }
        }

        Spacer(modifier = Modifier.height(12.dp))
        Text(
            stringResource(R.string.auth_firebase_note),
            color = TextFaint,
            fontSize = 12.sp
        )

        Spacer(modifier = Modifier.height(24.dp))
        Text(
            stringResource(R.string.auth_sign_out_note),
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
                    text = if (option == AuthMode.REGISTER) stringResource(R.string.auth_register) else stringResource(R.string.auth_login),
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
    keyboardType: KeyboardType,
    visualTransformation: VisualTransformation = VisualTransformation.None
) {
    OutlinedTextField(
        value = value,
        onValueChange = onValueChange,
        label = { Text(label, color = TextMuted, fontSize = 14.sp) },
        placeholder = { Text(placeholder, color = TextFaint, fontSize = 14.sp) },
        singleLine = true,
        keyboardOptions = KeyboardOptions(keyboardType = keyboardType),
        visualTransformation = visualTransformation,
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
