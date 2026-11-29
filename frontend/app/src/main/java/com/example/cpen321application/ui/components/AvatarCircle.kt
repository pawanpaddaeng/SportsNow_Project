package com.example.cpen321application.ui.components

import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.cpen321application.R
import com.example.cpen321application.ui.theme.SportsOnPrimaryContainer
import com.example.cpen321application.ui.theme.SportsPrimaryContainer

/*  the 40dp tinted circle used as an avatar on cards and lists, with content centred in it.
    modifier is applied after the circle's clip, so e.g. a clickable ripple stays round
 */
@Composable
fun AvatarCircle(modifier: Modifier = Modifier, content: @Composable () -> Unit) {
    Box(
        contentAlignment = Alignment.Center,
        modifier = Modifier
            .size(40.dp)
            .clip(CircleShape)
            .background(SportsPrimaryContainer)
            .then(modifier)
    ) {
        content()
    }
}

// a person's or sport's initial in an AvatarCircle
@Composable
fun InitialAvatar(initial: String, modifier: Modifier = Modifier) {
    AvatarCircle(modifier) {
        Text(text = initial, color = SportsOnPrimaryContainer, fontSize = 16.sp, fontWeight = FontWeight.Medium)
    }
}

// each sport's ball, keyed by the server's sport value. The same pictures the launch animation uses
private val SPORT_BALLS = mapOf(
    "basketball" to R.drawable.ball_basketball,
    "soccer" to R.drawable.ball_soccer,
    "volleyball" to R.drawable.ball_volleyball,
    "tennis" to R.drawable.ball_tennis
)

/*  a game's sport as its ball, the same 40dp size as an AvatarCircle.
    sport can be the server's value or its label (case doesn't matter); one without a ball
    (e.g. "other") falls back to its initial
 */
@Composable
fun SportAvatar(sport: String, modifier: Modifier = Modifier) {
    val ball = SPORT_BALLS[sport.lowercase()]
    if (ball == null) {
        InitialAvatar(sport.take(1).uppercase(), modifier)
        return
    }
    Image(
        painter = painterResource(ball),
        contentDescription = sport,
        modifier = Modifier.size(40.dp).clip(CircleShape).then(modifier)
    )
}
