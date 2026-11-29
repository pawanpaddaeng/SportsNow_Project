package com.example.cpen321application.ui.components

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.tween
import androidx.compose.foundation.layout.Box
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.delay

// how long each card takes to rise in, and how far behind the one above it it starts
private const val RISE_MS = 350
private const val RISE_STAGGER_MS = 50L
// later cards start together, so a long list doesn't keep the bottom ones waiting
private const val MAX_STAGGERED = 8

/*  whether a screen's cards should still rise in: true until its list has first shown some
    cards, then false for as long as the screen is kept (also after going back to it), so
    the cards only animate the first time. Pass hasItems = whether the list has cards now
 */
@Composable
fun rememberFirstLoadAnimation(hasItems: Boolean): Boolean {
    var played by rememberSaveable { mutableStateOf(false) }
    LaunchedEffect(hasItems) {
        if (hasItems) played = true
    }
    return !played
}

/*  content fades in while sliding up a little, index cards after the list's first one.
    Only when animate is true at the moment the card first appears; later it's shown as is
 */
@Composable
fun RiseIn(index: Int, animate: Boolean, content: @Composable () -> Unit) {
    val runs = remember { animate }
    if (!runs) {
        content()
        return
    }
    val progress = remember { Animatable(0f) }
    LaunchedEffect(Unit) {
        delay(index.coerceAtMost(MAX_STAGGERED) * RISE_STAGGER_MS)
        progress.animateTo(1f, tween(RISE_MS, easing = FastOutSlowInEasing))
    }
    Box(
        modifier = Modifier.graphicsLayer {
            alpha = progress.value
            translationY = (1 - progress.value) * 12.dp.toPx()
        }
    ) {
        content()
    }
}
