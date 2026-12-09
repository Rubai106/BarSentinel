package com.barsentinel.ui.privacy
import com.barsentinel.R
import androidx.compose.ui.res.stringResource

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.ArrowBack
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.barsentinel.ui.components.GlassColumnCard
import com.barsentinel.ui.theme.Navy700
import com.barsentinel.ui.theme.Navy800
import com.barsentinel.ui.theme.Navy900
import com.barsentinel.ui.theme.TextMuted
import com.barsentinel.ui.theme.TextPrimary
import com.barsentinel.ui.theme.TextSecondary

/**
 * Privacy centre (spec §9, §15). Shown before the first envelope and always
 * reachable. Every statement here must match the shipped system — if a
 * behaviour changes, this screen changes in the same release. What the app
 * cannot do is stated as plainly as what it can.
 */
@Composable
fun PrivacyCentreScreen(onBack: () -> Unit) {
    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(Brush.verticalGradient(listOf(Navy700, Navy800, Navy900)))
    ) {
        IconButton(onClick = onBack) {
            Icon(Icons.Filled.ArrowBack, contentDescription = stringResource(R.string.common_back), tint = TextPrimary)
        }
        Column(
            modifier = Modifier
                .fillMaxSize()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 22.dp)
                .padding(bottom = 32.dp)
                // Wide screens (600dp+): keep the text at a readable
                // line length instead of stretching edge to edge.
                .widthIn(max = 560.dp)
                .align(Alignment.CenterHorizontally)
        ) {
            Text(
                stringResource(R.string.home_privacy),
                color = TextPrimary,
                fontSize = 26.sp,
                fontWeight = FontWeight.ExtraBold
            )
            Spacer(modifier = Modifier.height(8.dp))
            Text(
                stringResource(R.string.privacy_intro),
                color = TextSecondary,
                fontSize = 14.sp
            )

            Section(stringResource(R.string.privacy_who)) {
                Body(stringResource(R.string.privacy_who_1))
                Body(stringResource(R.string.privacy_who_2))
                Body(stringResource(R.string.privacy_who_3))
            }
            Section(stringResource(R.string.privacy_location)) {
                Body(stringResource(R.string.privacy_location_body))
            }
            Section(stringResource(R.string.privacy_cannot)) {
                Body(stringResource(R.string.privacy_cannot_1))
                Body(stringResource(R.string.privacy_cannot_2))
                Body(stringResource(R.string.privacy_cannot_3))
                Body(stringResource(R.string.privacy_cannot_4))
            }
            Section(stringResource(R.string.privacy_permissions)) {
                Body(stringResource(R.string.privacy_permissions_body))
            }
            Section(stringResource(R.string.privacy_data)) {
                Body(stringResource(R.string.privacy_data_1))
                Body(stringResource(R.string.privacy_data_2))
                Body(stringResource(R.string.privacy_data_3))
                Body(stringResource(R.string.privacy_data_4))
            }
            Spacer(modifier = Modifier.height(8.dp))
            Text(
                stringResource(R.string.privacy_footer),
                color = TextMuted,
                fontSize = 12.5.sp
            )
        }
    }
}

@Composable
private fun Section(title: String, content: @Composable () -> Unit) {
    Spacer(modifier = Modifier.height(22.dp))
    GlassColumnCard(modifier = Modifier.fillMaxWidth()) {
        Text(title, color = TextPrimary, fontSize = 17.sp, fontWeight = FontWeight.Bold)
        Spacer(modifier = Modifier.height(6.dp))
        content()
    }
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
