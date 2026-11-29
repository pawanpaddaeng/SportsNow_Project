package com.example.cpen321application.ui.components

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.cpen321application.ui.theme.SportsOnPrimaryContainer
import com.example.cpen321application.ui.theme.SportsPrimaryContainer

/*  the tinted circle (40dp unless size says otherwise) used as an avatar on cards and lists,
    with content centred in it. modifier is applied after the circle's clip, so e.g. a
    clickable ripple stays round
 */
@Composable
fun AvatarCircle(modifier: Modifier = Modifier, size: Dp = 40.dp, content: @Composable () -> Unit) {
    Box(
        contentAlignment = Alignment.Center,
        modifier = Modifier
            .size(size)
            .clip(CircleShape)
            .background(SportsPrimaryContainer)
            .then(modifier)
    ) {
        content()
    }
}

// a person's or sport's initial in an AvatarCircle, the letter scaled to the circle
@Composable
fun InitialAvatar(initial: String, modifier: Modifier = Modifier, size: Dp = 40.dp) {
    AvatarCircle(modifier, size) {
        Text(text = initial, color = SportsOnPrimaryContainer, fontSize = (size.value * 0.4f).sp, fontWeight = FontWeight.Medium)
    }
}
