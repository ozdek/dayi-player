package app.dayiplayer.ui.components

import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import app.dayiplayer.data.GoalWatch

/** The goal alert, over any screen for 8 seconds. */
@Composable
fun GoalToast(goals: GoalWatch) {
    val alert by goals.alert.collectAsState()
    LaunchedEffect(alert) { if (alert != null) { kotlinx.coroutines.delay(8_000); goals.dismiss() } }
    alert?.let { app.dayiplayer.ui.player.Toast(it) }
}
