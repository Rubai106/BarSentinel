package com.barsentinel.ui.auth
import com.barsentinel.ui.resolve
import com.barsentinel.R
import androidx.compose.ui.res.stringResource

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.Shield
import androidx.compose.material.icons.filled.WarningAmber
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.viewmodel.compose.viewModel
import com.barsentinel.ui.components.BentoColumnCard
import com.barsentinel.ui.components.BentoButton
import com.barsentinel.ui.components.BentoShield
import com.barsentinel.ui.components.DisclosureRow
import com.barsentinel.ui.components.MessageRow
import com.barsentinel.ui.theme.BentoOnTile
import com.barsentinel.ui.theme.BarSentinelShapes
import com.barsentinel.ui.theme.Danger
import com.barsentinel.ui.theme.BentoBorder
import com.barsentinel.ui.theme.BentoBrickSoft
import com.barsentinel.ui.theme.BentoInk
import com.barsentinel.ui.theme.BentoMustard
import com.barsentinel.ui.theme.BentoSurface
import com.barsentinel.ui.theme.BentoSurfaceMuted
import com.barsentinel.ui.theme.BentoTeal
import com.barsentinel.ui.theme.BentoTealDeep
import com.barsentinel.ui.theme.BentoTealSoft
import com.barsentinel.ui.theme.BentoBackground
import com.barsentinel.ui.theme.TextFaint
import com.barsentinel.ui.theme.TextMuted
import com.barsentinel.ui.theme.TextPrimary

/**
 * Registration and login (spec §14). Email + password: registration
 * collects a display name first; login does not. The password is
 * stored by Firebase only — the app never stores it.
 */
@Composable
fun AuthScreen(viewModel: AuthViewModel) {
    val state by viewModel.state.collectAsState()

    // Auth runs outside the Scaffold, so it owns its own insets: without
    // these, edge-to-edge draws the form under the status bar and the
    // keyboard covers the lower fields and the button with no way for the
    // form to scroll above it. The top/bottom padding shrinks to match
    // (the bars now supply the rest), so the spacing looks the same.
    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(BentoBackground)
    ) {
    Column(
        modifier = Modifier
            // align/widthIn before fillMaxSize/scroll, so the 560dp
            // cap actually constrains the column on wide screens.
            .align(Alignment.TopCenter)
            .widthIn(max = 560.dp)
            .fillMaxSize()
            .statusBarsPadding()
            .navigationBarsPadding()
            .imePadding()
            .verticalScroll(rememberScrollState())
            .padding(horizontal = 22.dp)
            .padding(top = 24.dp, bottom = 32.dp)
    ) {
        // Focal tile: shield, name and intro on flat teal.
        BentoColumnCard(
            modifier = Modifier.fillMaxWidth(),
            containerColor = BentoTeal,
            contentColor = BentoOnTile
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                BentoShield(
                    modifier = Modifier.size(54.dp),
                    containerColor = BentoOnTile,
                    checkColor = BentoMustard
                )
                Spacer(modifier = Modifier.width(16.dp))
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        "BarSentinel",
                        color = BentoOnTile,
                        fontSize = 30.sp,
                        lineHeight = 34.sp,
                        fontWeight = FontWeight.ExtraBold
                    )
                }
            }
        }
        Spacer(modifier = Modifier.height(16.dp))

        if (state.pendingLocalWipe) {
            MessageRow(
                icon = Icons.Filled.WarningAmber,
                title = stringResource(R.string.pending_wipe_title),
                body = stringResource(R.string.pending_wipe_body),
                containerColor = BentoBrickSoft,
                contentColor = Danger
            )
            Spacer(modifier = Modifier.height(12.dp))
            BentoButton(
                text = if (state.pendingWipeBusy) {
                    stringResource(R.string.common_loading)
                } else {
                    stringResource(R.string.pending_wipe_retry)
                },
                onClick = { viewModel.retryPendingWipe() },
                enabled = !state.pendingWipeBusy && !state.isBusy
            )
            Spacer(modifier = Modifier.height(16.dp))
        }

        if (!state.isConfigured) {
            MessageRow(
                icon = Icons.Filled.WarningAmber,
                title = stringResource(R.string.auth_firebase_not_setup_title),
                body = stringResource(R.string.auth_firebase_not_setup_body),
                containerColor = BentoBrickSoft,
                contentColor = Danger
            )
            state.notice?.let { notice ->
                Spacer(modifier = Modifier.height(12.dp))
                MessageRow(
                    icon = Icons.Filled.CheckCircle,
                    title = notice.resolve(),
                    containerColor = BentoTealSoft,
                    contentColor = BentoTealDeep
                )
            }
            state.error?.let { error ->
                Spacer(modifier = Modifier.height(12.dp))
                MessageRow(
                    icon = Icons.Filled.WarningAmber,
                    title = error.resolve(),
                    containerColor = BentoBrickSoft,
                    contentColor = Danger
                )
            }
            return@Column
        }

        BentoColumnCard(modifier = Modifier.fillMaxWidth()) {
        ModeSwitch(
            mode = state.mode,
            enabled = !state.isBusy,
            onModeChange = { viewModel.setMode(it) }
        )
        Spacer(modifier = Modifier.height(20.dp))

        if (state.mode == AuthMode.REGISTER) {
            AuthTextField(
                value = state.displayName,
                onValueChange = viewModel::setDisplayName,
                label = stringResource(R.string.auth_name_label),
                placeholder = stringResource(R.string.auth_name_placeholder),
                keyboardType = KeyboardType.Text,
                enabled = !state.isBusy
            )
            Spacer(modifier = Modifier.height(12.dp))
        }
        AuthTextField(
            value = state.email,
            onValueChange = viewModel::setEmail,
            label = stringResource(R.string.auth_email_label),
            placeholder = stringResource(R.string.auth_email_placeholder),
            keyboardType = KeyboardType.Email,
            enabled = !state.isBusy
        )
        Spacer(modifier = Modifier.height(12.dp))
        AuthTextField(
            value = state.password,
            onValueChange = viewModel::setPassword,
            label = stringResource(R.string.auth_password_label),
            placeholder = stringResource(R.string.auth_password_placeholder),
            keyboardType = KeyboardType.Password,
            visualTransformation = PasswordVisualTransformation(),
            enabled = !state.isBusy
        )
        if (state.mode == AuthMode.REGISTER) {
            Spacer(modifier = Modifier.height(12.dp))
            AuthTextField(
                value = state.confirmPassword,
                onValueChange = viewModel::setConfirmPassword,
                label = stringResource(R.string.auth_confirm_password_label),
                placeholder = stringResource(R.string.auth_confirm_password_placeholder),
                keyboardType = KeyboardType.Password,
                visualTransformation = PasswordVisualTransformation(),
                enabled = !state.isBusy
            )
        }
        Spacer(modifier = Modifier.height(16.dp))
        BentoButton(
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
            TextButton(
                onClick = { viewModel.forgotPassword() },
                enabled = !state.isBusy,
                contentPadding = PaddingValues(0.dp),
                modifier = Modifier.heightIn(min = 48.dp)
            ) {
                Text(
                    stringResource(R.string.auth_forgot_password),
                    color = BentoTeal,
                    fontSize = 14.sp,
                    lineHeight = 20.sp,
                    fontWeight = FontWeight.Bold
                )
            }
        }

        }

        state.error?.let { error ->
            Spacer(modifier = Modifier.height(12.dp))
            MessageRow(
                icon = Icons.Filled.WarningAmber,
                title = error.resolve(),
                containerColor = BentoBrickSoft,
                contentColor = Danger
            )
        }

        state.notice?.let { notice ->
            Spacer(modifier = Modifier.height(12.dp))
            MessageRow(
                icon = Icons.Filled.CheckCircle,
                title = notice.resolve(),
                containerColor = BentoTealSoft,
                contentColor = BentoTealDeep
            )
        }

        Spacer(modifier = Modifier.height(12.dp))
        DisclosureRow(
            icon = Icons.Filled.Shield,
            text = stringResource(R.string.auth_firebase_note)
        )
    }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun ModeSwitch(mode: AuthMode, enabled: Boolean, onModeChange: (AuthMode) -> Unit) {
    // FlowRow, not a fixed Row: at 200% font the two pills wrap
    // instead of squeezing their labels into ellipses.
    FlowRow(
        horizontalArrangement = Arrangement.spacedBy(10.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp),
        modifier = Modifier
            .fillMaxWidth()
            .selectableGroup()
    ) {
        AuthMode.values().forEach { option ->
            val selected = option == mode
            Surface(
                shape = RoundedCornerShape(50),
                color = if (selected) BentoTeal else BentoSurfaceMuted,
                border = BorderStroke(1.dp, if (selected) BentoTeal else BentoBorder),
                onClick = { onModeChange(option) },
                enabled = enabled,
                modifier = Modifier
                    .weight(1f)
                    .widthIn(min = 140.dp)
                    .semantics {
                        role = Role.RadioButton
                        this.selected = selected
                    }
            ) {
                Box(
                    modifier = Modifier
                        .heightIn(min = 48.dp)
                        .padding(horizontal = 14.dp, vertical = 9.dp),
                    contentAlignment = Alignment.Center
                ) {
                    Text(
                        text = if (option == AuthMode.REGISTER) stringResource(R.string.auth_register) else stringResource(R.string.auth_login),
                        color = if (selected) BentoOnTile else BentoInk,
                        fontSize = 14.sp,
                        lineHeight = 20.sp,
                        fontWeight = FontWeight.Bold,
                        textAlign = TextAlign.Center,
                        maxLines = 2
                    )
                }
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
    visualTransformation: VisualTransformation = VisualTransformation.None,
    enabled: Boolean = true
) {
    OutlinedTextField(
        value = value,
        onValueChange = onValueChange,
        enabled = enabled,
        label = { Text(label, color = TextMuted, fontSize = 14.sp, lineHeight = 20.sp) },
        placeholder = { Text(placeholder, color = TextFaint, fontSize = 14.sp, lineHeight = 20.sp) },
        singleLine = true,
        keyboardOptions = KeyboardOptions(keyboardType = keyboardType),
        visualTransformation = visualTransformation,
        colors = OutlinedTextFieldDefaults.colors(
            focusedTextColor = TextPrimary,
            unfocusedTextColor = TextPrimary,
            focusedContainerColor = BentoSurface,
            unfocusedContainerColor = BentoSurfaceMuted,
            focusedBorderColor = BentoTeal,
            unfocusedBorderColor = BentoBorder,
            focusedLabelColor = BentoTeal,
            unfocusedLabelColor = TextMuted,
            cursorColor = BentoTeal
        ),
        shape = BarSentinelShapes.medium,
        modifier = Modifier.fillMaxWidth()
    )
}
