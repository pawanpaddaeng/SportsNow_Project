package com.example.cpen321application.ui.components

import androidx.compose.foundation.Image
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.cpen321application.R
import com.example.cpen321application.ui.theme.SportsOnSurfaceVariant

// shown in place of an empty list: the logo's three balls above the message
@Composable
fun EmptyState(text: String, modifier: Modifier = Modifier) {
    Column(
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(12.dp),
        modifier = modifier
            .fillMaxWidth()
            .padding(vertical = 16.dp)
    ) {
        BallCluster()
        Text(text = text, color = SportsOnSurfaceVariant, fontSize = 14.sp, textAlign = TextAlign.Center)
    }
}

// basketball in front, soccer and tennis balls tucked behind it, like the launch logo
@Composable
private fun BallCluster() {
    Box(modifier = Modifier.size(width = 104.dp, height = 56.dp)) {
        Ball(R.drawable.ball_soccer, size = 30.dp, x = 0.dp, y = 2.dp)
        Ball(R.drawable.ball_tennis, size = 24.dp, x = 76.dp, y = 28.dp)
        Ball(R.drawable.ball_basketball, size = 48.dp, x = 28.dp, y = 6.dp)
    }
}

@Composable
private fun Ball(drawable: Int, size: Dp, x: Dp, y: Dp) {
    Image(
        painter = painterResource(drawable),
        contentDescription = null,
        modifier = Modifier
            .offset(x = x, y = y)
            .size(size)
    )
}
