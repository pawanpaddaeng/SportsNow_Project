package com.example.cpen321application.ui.components

import androidx.compose.animation.core.LinearOutSlowInEasing
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.size
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Check
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.cpen321application.game.model.GameState
import com.example.cpen321application.ui.theme.SportsLive
import com.example.cpen321application.ui.theme.SportsOnSurface
import com.example.cpen321application.ui.theme.SportsOutlineVariant
import com.example.cpen321application.ui.theme.SportsPrimary

// small rounded label, with a check before the text when showCheck
@Composable
fun Pill(
    text: String,
    background: Color,
    textColor: Color,
    borderColor: Color? = null,
    showCheck: Boolean = false
) {
    Row(
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(4.dp),
        modifier = Modifier.pillBackground(background, borderColor)
    ) {
        if (showCheck) {
            Icon(Icons.Filled.Check, contentDescription = null, tint = textColor, modifier = Modifier.size(14.dp))
        }
        Text(text = text, color = textColor, fontSize = 12.sp, fontWeight = FontWeight.Medium)
    }
}

/*  the game's state as a tag, the same on every screen. Upcoming and in-progress games stand
    out in solid colour, finished ones are muted. Cancelled is outlined in red so it doesn't
    look like the organizer's solid red requests badge
 */
@Composable
fun GameStateTag(state: GameState) {
    when (state) {
        GameState.Upcoming ->
            Pill(text = "Upcoming", background = SportsPrimary, textColor = Color.White)
        GameState.InProgress -> LiveTag()
        GameState.Completed ->
            Pill(text = "Completed", background = SportsOutlineVariant, textColor = SportsOnSurface, showCheck = true)
        GameState.Cancelled -> Pill(
            text = "Cancelled",
            background = Color.White,
            textColor = MaterialTheme.colorScheme.error,
            borderColor = MaterialTheme.colorScheme.error
        )
    }
}

// "In progress" with a dot that pulses slowly, so it reads as happening now
@Composable
private fun LiveTag() {
    Row(
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(6.dp),
        modifier = Modifier.pillBackground(SportsLive, borderColor = null)
    ) {
        PulsingDot()
        Text(text = "In progress", color = Color.White, fontSize = 12.sp, fontWeight = FontWeight.Medium)
    }
}

// a white dot with a ring that grows and fades from it, over and over
@Composable
private fun PulsingDot() {
    val pulse by rememberInfiniteTransition(label = "live pulse").animateFloat(
        initialValue = 0f,
        targetValue = 1f,
        animationSpec = infiniteRepeatable(tween(durationMillis = 1600, easing = LinearOutSlowInEasing)),
        label = "live ring"
    )
    Canvas(modifier = Modifier.size(6.dp)) {
        val r = size.minDimension / 2
        drawCircle(Color.White.copy(alpha = 0.8f * (1 - pulse)), radius = r * (1 + 1.6f * pulse))
        drawCircle(Color.White, radius = r)
    }
}
