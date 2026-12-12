package com.barsentinel.ui.components

import android.graphics.BitmapFactory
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
        if (photoPath.isBlank()) null
        else runCatching { BitmapFactory.decodeFile(photoPath) }.getOrNull()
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
                Text(
                    initials,
                    color = contentColor,
                    fontSize = (size.value * 0.36f).sp,
                    fontWeight = FontWeight.ExtraBold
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

/** Up to two initials for avatar tiles; empty when unknown. */
fun initialsOf(name: String): String =
    name.trim()
        .split(Regex("\\s+"))
        .filter { it.isNotEmpty() }
        .take(2)
        .joinToString("") { it.first().uppercaseChar().toString() }
