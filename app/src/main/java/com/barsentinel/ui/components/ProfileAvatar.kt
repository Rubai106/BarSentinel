package com.barsentinel.ui.components

import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Matrix
import android.media.ExifInterface
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Person
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.barsentinel.ui.theme.BentoMustard
import com.barsentinel.ui.theme.BentoMustardInk

/**
 * A person's tile: their real profile photo when one is saved, otherwise
 * initials on mustard. Never a stock image — no photo means initials.
 */
@Composable
fun ProfileAvatar(
    name: String,
    photoPath: String = "",
    size: Dp = 48.dp,
    containerColor: Color = BentoMustard,
    contentColor: Color = BentoMustardInk,
    modifier: Modifier = Modifier
) {
    val bitmap = remember(photoPath) {
        if (photoPath.isBlank()) null else decodeAvatarPhoto(photoPath)
    }
    Box(
        modifier = modifier
            .size(size)
            .clip(RoundedCornerShape(size / 3))
            .background(containerColor),
        contentAlignment = Alignment.Center
    ) {
        if (bitmap != null) {
            Image(
                bitmap = bitmap.asImageBitmap(),
                contentDescription = null,
                contentScale = ContentScale.Crop,
                modifier = Modifier.size(size)
            )
        } else {
            val initials = initialsOf(name)
            if (initials.isNotEmpty()) {
                // The tile is a fixed dp size, so at a 200% font scale
                // the initials would double and clip. Cap the effective
                // size: divide by the font scale once it passes 1.
                val fontScale = LocalDensity.current.fontScale
                val initialsSp = (size.value * 0.36f) / fontScale.coerceAtLeast(1f)
                Text(
                    initials,
                    color = contentColor,
                    fontSize = initialsSp.sp,
                    fontWeight = FontWeight.ExtraBold,
                    maxLines = 1
                )
            } else {
                Icon(
                    Icons.Filled.Person,
                    contentDescription = null,
                    tint = contentColor,
                    modifier = Modifier.size(size * 0.55f)
                )
            }
        }
    }
}

/**
 * The profile photo decoded for a small avatar tile: sampled down
 * instead of loading a full camera image into memory, and rotated
 * upright per its EXIF orientation — the same decode ProfileScreen
 * uses, so the tile never shows a sideways or full-size photo.
 */
private fun decodeAvatarPhoto(path: String): Bitmap? = runCatching {
    val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
    BitmapFactory.decodeFile(path, bounds)
    if (bounds.outWidth <= 0 || bounds.outHeight <= 0) return@runCatching null
    var sample = 1
    while (bounds.outWidth / (sample * 2) >= AVATAR_DECODE_PX ||
        bounds.outHeight / (sample * 2) >= AVATAR_DECODE_PX
    ) {
        sample *= 2
    }
    val decoded = BitmapFactory.decodeFile(
        path,
        BitmapFactory.Options().apply { inSampleSize = sample }
    ) ?: return@runCatching null
    val orientation = runCatching {
        ExifInterface(path).getAttributeInt(
            ExifInterface.TAG_ORIENTATION, ExifInterface.ORIENTATION_NORMAL
        )
    }.getOrDefault(ExifInterface.ORIENTATION_NORMAL)
    val matrix = Matrix()
    when (orientation) {
        ExifInterface.ORIENTATION_ROTATE_90 -> matrix.postRotate(90f)
        ExifInterface.ORIENTATION_ROTATE_180 -> matrix.postRotate(180f)
        ExifInterface.ORIENTATION_ROTATE_270 -> matrix.postRotate(270f)
        ExifInterface.ORIENTATION_FLIP_HORIZONTAL -> matrix.postScale(-1f, 1f)
        ExifInterface.ORIENTATION_FLIP_VERTICAL -> matrix.postScale(1f, -1f)
        ExifInterface.ORIENTATION_TRANSPOSE -> {
            matrix.postRotate(90f); matrix.postScale(-1f, 1f)
        }
        ExifInterface.ORIENTATION_TRANSVERSE -> {
            matrix.postRotate(270f); matrix.postScale(-1f, 1f)
        }
        else -> return@runCatching decoded
    }
    val rotated = Bitmap.createBitmap(
        decoded, 0, 0, decoded.width, decoded.height, matrix, true
    )
    if (rotated !== decoded) decoded.recycle()
    rotated
}.getOrNull()

private const val AVATAR_DECODE_PX = 512

/** Up to two initials for avatar tiles; empty when unknown. */
fun initialsOf(name: String): String =
    name.trim()
        .split(Regex("\\s+"))
        .filter { it.isNotEmpty() }
        .take(2)
        .joinToString("") { it.first().uppercaseChar().toString() }
