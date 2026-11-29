package com.example.cpen321application.ui.components

import androidx.compose.foundation.Image
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.example.cpen321application.R
import com.example.cpen321application.ui.theme.SportsOnSurfaceVariant
import com.example.cpen321application.ui.theme.SportsOutline
import com.example.cpen321application.ui.theme.SportsSurfaceContainer

/*  a sport's colours, taken from its ball: accent for the stripe on its game cards and its
    pill on the Game Details banner (with onAccent text), container for the banner and
    onContainer for text on it
 */
data class SportColors(
    val accent: Color,
    val container: Color,
    val onContainer: Color,
    val onAccent: Color = Color.White
)

private class SportLook(val ball: Int, val colors: SportColors)

// keyed by the server's sport value. The balls are the same pictures the launch animation uses
private val SPORT_LOOKS = mapOf(
    "basketball" to SportLook(
        R.drawable.ball_basketball,
        SportColors(Color(0xFFE8772E), Color(0xFFFDE6D5), Color(0xFF8A3A0B))
    ),
    "soccer" to SportLook(
        R.drawable.ball_soccer,
        SportColors(Color(0xFF2B2E35), Color(0xFFE3E5EA), Color(0xFF1A1C20))
    ),
    "volleyball" to SportLook(
        R.drawable.ball_volleyball,
        SportColors(Color(0xFF1F3A8A), Color(0xFFDCE3F7), Color(0xFF1F3A8A))
    ),
    "tennis" to SportLook(
        R.drawable.ball_tennis,
        SportColors(Color(0xFFB8C826), Color(0xFFEEF4C4), Color(0xFF4C5410), onAccent = Color(0xFF2C3108))
    )
)

// for "other" and any sport without its own look
private val OTHER_SPORT_COLORS = SportColors(SportsOutline, SportsSurfaceContainer, SportsOnSurfaceVariant)

// sport can be the server's value or its label, case doesn't matter
private fun lookOf(sport: String) = SPORT_LOOKS[sport.lowercase()]

// the sport's ball drawable, or null for "other"
fun sportBall(sport: String): Int? = lookOf(sport)?.ball

fun sportColors(sport: String): SportColors = lookOf(sport)?.colors ?: OTHER_SPORT_COLORS

/*  a game's sport as its ball, 40dp like an AvatarCircle unless size says otherwise.
    One without a ball (e.g. "other") falls back to its initial
 */
@Composable
fun SportAvatar(sport: String, modifier: Modifier = Modifier, size: Dp = 40.dp) {
    val ball = sportBall(sport)
    if (ball == null) {
        InitialAvatar(sport.take(1).uppercase(), modifier, size)
        return
    }
    Image(
        painter = painterResource(ball),
        contentDescription = sport,
        modifier = Modifier.size(size).clip(CircleShape).then(modifier)
    )
}

// a 4dp bar in the sport's accent down the left edge. Put it after the card's clip so the corners stay round
fun Modifier.sportStripe(sport: String): Modifier {
    val accent = sportColors(sport).accent
    return drawBehind { drawRect(accent, size = Size(4.dp.toPx(), size.height)) }
}
