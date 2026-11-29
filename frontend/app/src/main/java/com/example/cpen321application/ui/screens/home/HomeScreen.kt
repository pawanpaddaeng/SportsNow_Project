package com.example.cpen321application.ui.screens.home

import androidx.compose.foundation.Image
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.KeyboardArrowDown
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.cpen321application.R
import com.example.cpen321application.game.model.GameState
import com.example.cpen321application.game.model.GameSummary
import com.example.cpen321application.ui.components.BottomTab
import com.example.cpen321application.ui.components.EmptyState
import com.example.cpen321application.ui.components.GameStateTag
import com.example.cpen321application.ui.components.LazyTabScreen
import com.example.cpen321application.ui.components.Pill
import com.example.cpen321application.ui.components.RiseIn
import com.example.cpen321application.ui.components.SportAvatar
import com.example.cpen321application.ui.components.cardBackground
import com.example.cpen321application.ui.components.noAction
import com.example.cpen321application.ui.components.noActionWith
import com.example.cpen321application.ui.components.rememberFirstLoadAnimation
import com.example.cpen321application.ui.components.sportStripe
import com.example.cpen321application.ui.theme.*

// faded look for completed and cancelled games
private const val FINISHED_GAME_ALPHA = 0.6f

/*  what the Home screen shows. isRefreshing shows a loading bar while the list updates,
    errorMessage is shown above the games when an update failed (the last loaded games stay visible)
 */
data class HomeUiState(
    val joinedGames: List<GameSummary>,
    val organizedGames: List<GameSummary>,
    val isRefreshing: Boolean = false,
    val errorMessage: String? = null
)

// what the Home screen's controls do
data class HomeActions(
    val onCreateGame: () -> Unit = noAction,
    val onRefresh: () -> Unit = noAction,
    val onGameClick: (GameSummary) -> Unit = noActionWith,
    val onTabSelected: (BottomTab) -> Unit = noActionWith
)

/*
    Home screen for SportsNow:
    Shows the games the user joined and organized with the bottom navigation bar.
    The actions connect it to other screens through AppNavigation
 */
@Composable
fun HomeScreen(state: HomeUiState, actions: HomeActions, modifier: Modifier = Modifier) {
    var joinedExpanded by rememberSaveable { mutableStateOf(true) }
    var organizedExpanded by rememberSaveable { mutableStateOf(true) }
    val animateCards = rememberFirstLoadAnimation(
        hasItems = state.joinedGames.isNotEmpty() || state.organizedGames.isNotEmpty()
    )
    // the organized cards rise in after the joined ones that are showing
    val joinedShown = if (joinedExpanded) state.joinedGames.size else 0

    // swiping down the list refreshes it like the refresh button, with the spinner at the top
    LazyTabScreen(
        selectedTab = BottomTab.Home,
        onTabSelected = actions.onTabSelected,
        modifier = modifier,
        isRefreshing = state.isRefreshing,
        onRefresh = actions.onRefresh
    ) {
        item { HomeHeader(isRefreshing = state.isRefreshing, onRefresh = actions.onRefresh) }

        refreshError(errorMessage = state.errorMessage)

        gameSection(
            title = "Joined Games",
            games = state.joinedGames,
            expanded = joinedExpanded,
            onToggle = { joinedExpanded = !joinedExpanded },
            emptyText = "You haven't joined any games yet. Check Discover for games near you.",
            onGameClick = actions.onGameClick,
            animation = CardAnimation(animate = animateCards, firstIndex = 0)
        )

        item { Spacer(modifier = Modifier.height(4.dp)) }

        gameSection(
            title = "Organized Games",
            games = state.organizedGames,
            expanded = organizedExpanded,
            onToggle = { organizedExpanded = !organizedExpanded },
            emptyText = "You haven't organized any games yet.",
            onGameClick = actions.onGameClick,
            animation = CardAnimation(animate = animateCards, firstIndex = joinedShown)
        )

        item { CreateGameButton(onClick = actions.onCreateGame) }
    }
}

// the "SportsNow" wordmark like the launch logo, with the refresh button
@Composable
private fun HomeHeader(isRefreshing: Boolean, onRefresh: () -> Unit) {
    Row(
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(8.dp),
        modifier = Modifier.fillMaxWidth()
    ) {
        Image(
            painter = painterResource(R.drawable.ball_basketball),
            contentDescription = null,
            modifier = Modifier.size(28.dp)
        )
        Text(
            text = buildAnnotatedString {
                append("Sports")
                withStyle(SpanStyle(color = SportsPrimary)) { append("Now") }
            },
            color = SportsOnSurface,
            fontFamily = SportsWordmark,
            fontSize = 32.sp,
            modifier = Modifier.weight(1f)
        )
        IconButton(onClick = onRefresh, enabled = !isRefreshing) {
            Icon(
                imageVector = Icons.Filled.Refresh,
                contentDescription = "Refresh",
                tint = if (isRefreshing) SportsOutlineVariant else SportsOnSurface
            )
        }
    }
}

// the error of a failed update, the current list stays visible
private fun LazyListScope.refreshError(errorMessage: String?) {
    if (errorMessage != null) {
        item(key = "error") {
            Text(
                text = errorMessage,
                color = MaterialTheme.colorScheme.error,
                style = MaterialTheme.typography.bodySmall
            )
        }
    }
}

// collapsible section with a header, its game cards, or a message when empty
private fun LazyListScope.gameSection(
    title: String,
    games: List<GameSummary>,
    expanded: Boolean,
    onToggle: () -> Unit,
    emptyText: String,
    onGameClick: (GameSummary) -> Unit,
    animation: CardAnimation
) {
    item(key = "header_$title") {
        SectionHeader(title = title, count = games.size, expanded = expanded, onToggle = onToggle)
    }
    if (!expanded) return

    if (games.isEmpty()) {
        item(key = "empty_$title") {
            EmptyState(text = emptyText)
        }
    } else {
        itemsIndexed(games, key = { _, game -> "${title}_${game.id}" }) { index, game ->
            RiseIn(index = animation.firstIndex + index, animate = animation.animate) {
                GameCard(game = game, onClick = { onGameClick(game) })
            }
        }
    }
}

/*  whether a section's cards rise in (only the first time Home shows games), and the
    position of its first card on the screen so the sections rise in one after the other
 */
private class CardAnimation(val animate: Boolean, val firstIndex: Int)

@Composable
private fun SectionHeader(
    title: String,
    count: Int,
    expanded: Boolean,
    onToggle: () -> Unit
) {
    Row(
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(8.dp),
        modifier = Modifier
            .clip(RoundedCornerShape(8.dp))
            .clickable(onClick = onToggle)
            .padding(vertical = 4.dp)
    ) {
        Text(text = title, color = SportsOnSurface, fontSize = 22.sp, fontWeight = FontWeight.SemiBold)
        Pill(text = count.toString(), background = SportsSurfaceContainer, textColor = SportsOnSurfaceVariant)
        Icon(
            imageVector = Icons.Filled.KeyboardArrowDown,
            contentDescription = if (expanded) "Collapse $title" else "Expand $title",
            tint = SportsOnSurface,
            modifier = Modifier.rotate(if (expanded) 0f else -90f)
        )
    }
}

// a coloured stripe for the sport; completed and cancelled games are faded so upcoming ones stand out
@Composable
private fun GameCard(game: GameSummary, onClick: () -> Unit) {
    val finished = game.state == GameState.Completed || game.state == GameState.Cancelled
    Row(
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp),
        modifier = Modifier
            .alpha(if (finished) FINISHED_GAME_ALPHA else 1f)
            .cardBackground(SportsSurfaceContainer)
            .sportStripe(game.sport)
            .border(1.dp, SportsOutlineVariant, RoundedCornerShape(12.dp))
            .clickable(onClick = onClick)
            .padding(horizontal = 16.dp, vertical = 12.dp)
    ) {
        // the sport's ball as the avatar
        SportAvatar(game.sport)

        Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
            Text(text = game.title, color = SportsOnSurface, fontSize = 16.sp, fontWeight = FontWeight.Medium)
            Text(text = game.dateTime, color = SportsOnSurfaceVariant, fontSize = 14.sp)
            Text(text = game.location, color = SportsOnSurfaceVariant, fontSize = 12.sp)
        }

        Column(horizontalAlignment = Alignment.End, verticalArrangement = Arrangement.spacedBy(6.dp)) {
            Pill(
                text = "${game.playerCount}/${game.maxPlayers}",
                background = Color.White,
                textColor = SportsOnSurfaceVariant,
                borderColor = SportsOutlineVariant
            )
            if (game.pendingRequests > 0) {
                val label = if (game.pendingRequests == 1) "1 request" else "${game.pendingRequests} requests"
                Pill(text = label, background = MaterialTheme.colorScheme.error, textColor = Color.White)
            }
            GameStateTag(game.state)
        }
    }
}

// dashed outline button under the organized games
@Composable
private fun CreateGameButton(onClick: () -> Unit) {
    Row(
        horizontalArrangement = Arrangement.Center,
        verticalAlignment = Alignment.CenterVertically,
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(12.dp))
            .drawBehind {
                drawRoundRect(
                    color = SportsOutlineVariant,
                    cornerRadius = CornerRadius(12.dp.toPx()),
                    style = Stroke(
                        width = 1.dp.toPx(),
                        pathEffect = PathEffect.dashPathEffect(floatArrayOf(6.dp.toPx(), 4.dp.toPx()))
                    )
                )
            }
            .clickable(onClick = onClick)
            .padding(vertical = 16.dp)
    ) {
        Icon(
            imageVector = Icons.Filled.Add,
            contentDescription = null,
            tint = SportsPrimary,
            modifier = Modifier.size(18.dp)
        )
        Spacer(modifier = Modifier.width(8.dp))
        Text(
            text = "Organize a new game",
            color = SportsPrimary,
            fontSize = 14.sp,
            fontWeight = FontWeight.Medium,
            textAlign = TextAlign.Center
        )
    }
}
