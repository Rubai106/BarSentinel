package com.barsentinel.ui.qr

import android.graphics.Bitmap
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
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
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.FilterQuality
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.viewmodel.compose.viewModel
import com.barsentinel.BarSentinelApp
import com.barsentinel.R
import com.barsentinel.domain.profile.ProfileValidation
import com.barsentinel.domain.qr.QrCard
import com.barsentinel.domain.qr.QrCardPayload
import com.barsentinel.ui.components.BentoButton
import com.barsentinel.ui.components.BentoColumnCard
import com.barsentinel.ui.components.BentoPill
import com.barsentinel.ui.profile.ProfileViewModel
import com.barsentinel.ui.profile.ProfileViewModelFactory
import com.barsentinel.ui.theme.BentoOnTile
import com.barsentinel.ui.theme.BentoBackground
import com.barsentinel.ui.theme.BentoMustardInk
import com.barsentinel.ui.theme.BentoMustardSoft
import com.barsentinel.ui.theme.BentoTeal
import com.barsentinel.ui.theme.TextMuted
import com.barsentinel.ui.theme.TextPrimary
import com.google.zxing.BarcodeFormat
import com.google.zxing.EncodeHintType
import com.google.zxing.qrcode.QRCodeWriter
import com.google.zxing.qrcode.decoder.ErrorCorrectionLevel

/**
 * My QR card: the advocate's own self-declared details as a vCard QR code,
 * for another advocate to scan in person. Read-only over the profile — the
 * details are edited in Profile, never here. Nothing on this card is
 * checked against any register, and the screen says so plainly.
 */
@Composable
fun QrCardScreen(
    onBack: () -> Unit,
    onScan: () -> Unit
) {
    val context = LocalContext.current
    val app = context.applicationContext as BarSentinelApp
    val viewModel: ProfileViewModel = viewModel(
        factory = ProfileViewModelFactory(app.container, context.applicationContext)
    )
    val state by viewModel.state.collectAsState()

    // Strictly the saved profile: no auth-name or Settings-phone
    // fallback, so the card only ever carries what was saved here.
    val card = remember(
        state.savedName,
        state.savedPhone,
        state.savedChamber,
        state.savedPracticeAreas,
        state.savedEnrolmentYear
    ) {
        QrCard(
            name = state.savedName.trim(),
            phone = state.savedPhone.trim(),
            chamber = state.savedChamber.trim(),
            practiceAreas = state.savedPracticeAreas.trim(),
            enrolmentYear = state.savedEnrolmentYear.trim()
        )
    }
    // A saved phone that no longer validates (older data, another
    // path) never becomes a QR code someone else scans in.
    val phoneValid = card.phone.isNotBlank() &&
        ProfileValidation.validatePhone(card.phone) == null
    val hasCard = card.name.isNotBlank() && phoneValid
    val qrBitmap = remember(card, hasCard) {
        if (hasCard) qrBitmap(QrCardPayload.encode(card)) else null
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(BentoBackground)
    ) {
        IconButton(onClick = onBack) {
            Icon(
                Icons.Filled.ArrowBack,
                contentDescription = stringResource(R.string.common_back),
                tint = TextPrimary
            )
        }
        Column(
            modifier = Modifier
                // weight(1f), not fillMaxSize(): a fillMaxSize child of
                // this Column measures a full screen tall, so the bottom
                // (below the back button) could never be scrolled into
                // view. widthIn/align come before the scroll so the cap
                // actually constrains the column on wide screens.
                .weight(1f)
                .align(Alignment.CenterHorizontally)
                .widthIn(max = 560.dp)
                .fillMaxWidth()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 22.dp)
                .padding(bottom = 32.dp)
        ) {
            Text(
                stringResource(R.string.qr_title),
                color = TextPrimary,
                fontSize = 30.sp,
                lineHeight = 34.sp,
                fontWeight = FontWeight.ExtraBold
            )
            Spacer(modifier = Modifier.height(14.dp))

            when {
                state.isLoading -> {
                    Text(
                        stringResource(R.string.common_loading),
                        color = TextMuted,
                        fontSize = 14.sp
                    )
                }
                state.notSignedIn -> {
                    BentoColumnCard(
                        modifier = Modifier.fillMaxWidth(),
                        containerColor = BentoMustardSoft,
                        contentColor = BentoMustardInk
                    ) {
                        Text(
                            stringResource(R.string.profile_not_signed_in),
                            color = BentoMustardInk,
                            fontSize = 14.sp,
                            lineHeight = 20.sp
                        )
                    }
                }
                !hasCard -> {
                    BentoColumnCard(
                        modifier = Modifier.fillMaxWidth(),
                        containerColor = BentoMustardSoft,
                        contentColor = BentoMustardInk
                    ) {
                        Text(
                            stringResource(
                                if (card.name.isNotBlank() && card.phone.isNotBlank()) {
                                    R.string.qr_phone_invalid
                                } else {
                                    R.string.qr_missing_details
                                }
                            ),
                            color = BentoMustardInk,
                            fontSize = 14.sp,
                            lineHeight = 20.sp
                        )
                    }
                }
                else -> {
                    // Focal tile: the name the card carries, and what it is.
                    BentoColumnCard(
                        modifier = Modifier.fillMaxWidth(),
                        containerColor = BentoTeal,
                        contentColor = BentoOnTile
                    ) {
                        Text(
                            card.name,
                            color = BentoOnTile,
                            fontSize = 22.sp,
                            lineHeight = 27.sp,
                            fontWeight = FontWeight.ExtraBold
                        )
                        Spacer(modifier = Modifier.height(10.dp))
                        BentoPill(
                            text = stringResource(R.string.qr_self_declared_pill),
                            containerColor = BentoMustardSoft,
                            contentColor = BentoMustardInk
                        )
                    }
                    Spacer(modifier = Modifier.height(12.dp))

                    BentoColumnCard(modifier = Modifier.fillMaxWidth()) {
                        if (qrBitmap != null) {
                            Box(
                                modifier = Modifier.fillMaxWidth(),
                                contentAlignment = Alignment.Center
                            ) {
                                Image(
                                    bitmap = qrBitmap.asImageBitmap(),
                                    contentDescription = stringResource(
                                        R.string.qr_code_description
                                    ),
                                    filterQuality = FilterQuality.None,
                                    modifier = Modifier
                                        .widthIn(max = 320.dp)
                                        .fillMaxWidth()
                                        .aspectRatio(1f)
                                )
                            }
                        } else {
                            Text(
                                stringResource(R.string.qr_code_failed),
                                color = TextMuted,
                                fontSize = 14.sp,
                                lineHeight = 20.sp,
                                textAlign = TextAlign.Center,
                                modifier = Modifier.fillMaxWidth()
                            )
                        }
                        Spacer(modifier = Modifier.height(12.dp))
                        Text(
                            stringResource(R.string.qr_not_verified),
                            color = TextMuted,
                            fontSize = 13.sp,
                            lineHeight = 18.sp,
                            textAlign = TextAlign.Center,
                            modifier = Modifier.fillMaxWidth()
                        )
                    }
                }
            }

            Spacer(modifier = Modifier.height(16.dp))
            BentoButton(
                text = stringResource(R.string.qr_scan_action),
                onClick = onScan
            )
        }
    }
}

/** Black modules on white with a quiet zone, large enough to scan at arm's length. */
private fun qrBitmap(payload: String): Bitmap? = try {
    val hints = mapOf(
        EncodeHintType.CHARACTER_SET to "UTF-8",
        EncodeHintType.MARGIN to 2,
        EncodeHintType.ERROR_CORRECTION to ErrorCorrectionLevel.M
    )
    val matrix = QRCodeWriter().encode(payload, BarcodeFormat.QR_CODE, 720, 720, hints)
    val pixels = IntArray(matrix.width * matrix.height)
    for (y in 0 until matrix.height) {
        for (x in 0 until matrix.width) {
            pixels[y * matrix.width + x] =
                if (matrix[x, y]) android.graphics.Color.BLACK else android.graphics.Color.WHITE
        }
    }
    Bitmap.createBitmap(matrix.width, matrix.height, Bitmap.Config.ARGB_8888).apply {
        setPixels(pixels, 0, matrix.width, 0, 0, matrix.width, matrix.height)
    }
} catch (_: Exception) {
    null
}
