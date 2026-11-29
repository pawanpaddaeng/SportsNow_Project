package com.example.cpen321application.ui.screens.games

import androidx.compose.foundation.layout.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.cpen321application.game.model.GameDetails
import com.example.cpen321application.game.model.GameLocation
import com.example.cpen321application.game.model.GamePlayer
import com.example.cpen321application.game.model.GameRole
import com.example.cpen321application.ui.components.BackTitleBar
import com.example.cpen321application.ui.components.BottomTab
import com.example.cpen321application.ui.components.RetryMessage
import com.example.cpen321application.ui.components.ScrollingTabScreen
import com.example.cpen321application.ui.components.noAction
import com.example.cpen321application.ui.components.noActionWith
import com.example.cpen321application.ui.theme.*

// the Game Details actions that wait for the server, each with its own button and what's shown once it's done
enum class GameAction(val doneMessage: String, val buttonLabel: String) {
    Cancel("Game cancelled", "Cancel Game"),
    Complete("Game completed", "Mark as Completed"),
    Leave("You left the game", "Leave Game")
}

/*  what the Game Details screen shows. details is null until the game loads; isLoading
    shows a spinner and errorMessage a problem. busyAction shows progress on that
    action's button, removingPlayerId on that player's Remove button. selectedTab is
    highlighted in the bottom bar: Discover when the game was opened from there, otherwise Home
 */
data class GameDetailsUiState(
    val details: GameDetails?,
    val isLoading: Boolean = false,
    val errorMessage: String? = null,
    val busyAction: GameAction? = null,
    val removingPlayerId: Int? = null,
    val selectedTab: BottomTab = BottomTab.Home
)

/*  onRetry is null when retrying won't help. onGameAction (cancel or leave),
    onCompleteGame and onRemovePlayer are only called after the user confirms
 */
data class GameDetailsActions(
    val onBack: () -> Unit,
    val onRetry: (() -> Unit)? = null,
    val onEdit: () -> Unit = noAction,
    val onDirections: (GameLocation) -> Unit = noActionWith,
    val onJoinRequests: () -> Unit = noAction,
    val onOpenChat: () -> Unit = noAction,
    val onInviteFriends: () -> Unit = noAction,
    val onGameAction: (GameAction) -> Unit = noActionWith,
    val onCompleteGame: (noShowUserIds: List<Int>) -> Unit = noActionWith,
    val onRatePlayers: () -> Unit = noAction,
    val onRemovePlayer: (GamePlayer) -> Unit = noActionWith,
    val onOpenProfile: (Int) -> Unit = noActionWith,
    val onRequestToJoin: () -> Unit = noAction,
    val onTabSelected: (BottomTab) -> Unit = noActionWith
)

/*
    Game Details screen from the Figma mockups, one screen for the three versions:
    the organizer sees Edit, pending join requests, Remove next to each player and Invite
    Friends until the game starts, and Cancel Game (Mark as Completed once it started,
    Leave Game once it's cancelled or completed), a joined player sees
    "You're in" and Leave Game, anyone else sees the spots left and Request to Join
 */
@Composable
fun GameDetailsScreen(state: GameDetailsUiState, actions: GameDetailsActions, modifier: Modifier = Modifier) {
    val details = state.details
    val dialogs = remember { OpenDialogs() }

    ScrollingTabScreen(selectedTab = state.selectedTab, onTabSelected = actions.onTabSelected, modifier = modifier) {
        // a cancelled, completed or started game can't be changed any more
        val canEdit = details?.role == GameRole.Organizer &&
            !details.isCancelled && !details.isCompleted && !details.hasStarted
        // the title bar and the hero sit on the sport's banner
        SportBanner(sport = details?.sport) {
            BackTitleBar(title = "Game Details", onBack = actions.onBack) {
                if (canEdit) {
                    TextButton(onClick = actions.onEdit) {
                        Text(text = "Edit", color = SportsPrimary, fontSize = 16.sp, fontWeight = FontWeight.Medium)
                    }
                }
            }
            if (details != null) Hero(details)
        }

        if (details == null) {
            LoadingOrError(isLoading = state.isLoading, errorMessage = state.errorMessage, onRetry = actions.onRetry)
        } else {
            LoadedDetails(
                details = details,
                state = state,
                actions = actions,
                onSeeAllPlayers = { dialogs.showPlayers = true },
                onGameAction = { action -> dialogs.confirmAction = action }
            )
        }
    }

    if (details != null) {
        GameDetailsPopups(details = details, removingPlayerId = state.removingPlayerId, actions = actions, dialogs = dialogs)
    }
}

// which of the Game Details dialogs is open
private class OpenDialogs {
    var showPlayers by mutableStateOf(false)
    // the action whose confirmation dialog is open
    var confirmAction by mutableStateOf<GameAction?>(null)
    // the player the organizer is asked to confirm removing
    var confirmRemove by mutableStateOf<GamePlayer?>(null)
}

// the players list and the confirmations, shown while dialogs says they're open
@Composable
private fun GameDetailsPopups(
    details: GameDetails,
    removingPlayerId: Int?,
    actions: GameDetailsActions,
    dialogs: OpenDialogs
) {
    if (dialogs.showPlayers) {
        PlayersDialog(
            details = details,
            removingPlayerId = removingPlayerId,
            onRemove = { player -> dialogs.confirmRemove = player },
            onOpenProfile = { player -> actions.onOpenProfile(player.userId) },
            onDismiss = { dialogs.showPlayers = false }
        )
    }

    val playerToRemove = dialogs.confirmRemove
    if (playerToRemove != null) {
        ConfirmRemovePlayerDialog(
            player = playerToRemove,
            gameTitle = details.title,
            onConfirm = {
                dialogs.confirmRemove = null
                actions.onRemovePlayer(playerToRemove)
            },
            onDismiss = { dialogs.confirmRemove = null }
        )
    }

    val pendingAction = dialogs.confirmAction
    if (pendingAction == GameAction.Complete) {
        CompleteGameDialog(
            details = details,
            onConfirm = { noShowUserIds ->
                dialogs.confirmAction = null
                actions.onCompleteGame(noShowUserIds)
            },
            onDismiss = { dialogs.confirmAction = null }
        )
    } else if (pendingAction != null) {
        ConfirmActionDialog(
            action = pendingAction,
            details = details,
            onConfirm = {
                dialogs.confirmAction = null
                actions.onGameAction(pendingAction)
            },
            onDismiss = { dialogs.confirmAction = null }
        )
    }
}

/*  the loaded game's sections under the hero, down to the action buttons. onGameAction asks
    the user to confirm the action first, onSeeAllPlayers opens the players dialog
 */
@Composable
private fun LoadedDetails(
    details: GameDetails,
    state: GameDetailsUiState,
    actions: GameDetailsActions,
    onSeeAllPlayers: () -> Unit,
    onGameAction: (GameAction) -> Unit
) {
    // a refresh failed, the last loaded details stay visible
    if (state.errorMessage != null) {
        Text(
            text = state.errorMessage,
            color = MaterialTheme.colorScheme.error,
            style = MaterialTheme.typography.bodySmall
        )
    }

    InfoCard(details)
    LocationCard(location = details.location, onDirections = { actions.onDirections(details.location) })

    // only the organizer answers requests, and only while the game is still open
    val isOrganizer = details.role == GameRole.Organizer
    val hasPendingRequests = details.pendingRequests > 0
    val isGameOpen = !details.isCancelled && !details.isCompleted
    val showJoinRequestsBanner = isOrganizer && hasPendingRequests && isGameOpen
    if (showJoinRequestsBanner) {
        JoinRequestsBanner(count = details.pendingRequests, onClick = actions.onJoinRequests)
    }

    PlayersSection(details = details, onSeeAll = onSeeAllPlayers)

    if (details.description != null) {
        Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
            Text(text = "About", color = SportsOnSurface, fontSize = 18.sp, fontWeight = FontWeight.SemiBold)
            Text(text = details.description, color = SportsOnSurfaceVariant, fontSize = 14.sp)
        }
    }

    ActionButtons(
        details = details,
        busyAction = state.busyAction,
        onOpenChat = actions.onOpenChat,
        onInviteFriends = actions.onInviteFriends,
        onGameAction = onGameAction,
        onRatePlayers = actions.onRatePlayers,
        onRequestToJoin = actions.onRequestToJoin
    )
}

// a spinner while the game loads, or the problem with Retry when onRetry is given
@Composable
internal fun LoadingOrError(isLoading: Boolean, errorMessage: String?, onRetry: (() -> Unit)?) {
    when {
        isLoading -> Column(
            horizontalAlignment = Alignment.CenterHorizontally,
            modifier = Modifier
                .fillMaxWidth()
                .padding(top = 48.dp)
        ) {
            CircularProgressIndicator(color = SportsPrimary)
        }
        errorMessage != null -> RetryMessage(message = errorMessage, onRetry = onRetry, modifier = Modifier.padding(top = 48.dp))
    }
}
