package com.squadping.app.ui.theme

import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Campaign
import androidx.compose.material.icons.rounded.DirectionsBike
import androidx.compose.material.icons.rounded.DirectionsWalk
import androidx.compose.material.icons.rounded.Groups
import androidx.compose.material.icons.rounded.Handyman
import androidx.compose.material.icons.rounded.NotificationsActive
import androidx.compose.material.icons.rounded.PanTool
import androidx.compose.material.icons.rounded.PinDrop
import androidx.compose.material.icons.rounded.ReportProblem
import androidx.compose.material.icons.rounded.Train
import androidx.compose.material.icons.rounded.Warning
import androidx.compose.material.icons.rounded.WifiTethering
import androidx.compose.ui.graphics.vector.ImageVector
import com.squadping.app.model.SquadMode
import com.squadping.app.model.TacticalSignalType

object SquadIcons {
    fun forMode(mode: SquadMode): ImageVector = when (mode) {
        SquadMode.FRIENDS_HANGOUT -> Icons.Rounded.Groups
        SquadMode.CROWD_EVENT -> Icons.Rounded.WifiTethering
        SquadMode.TRAVEL_TRAIN -> Icons.Rounded.Train
        SquadMode.RIDE_TREK -> Icons.Rounded.DirectionsBike
    }

    fun forSignal(signalType: TacticalSignalType, mode: SquadMode): ImageVector = when (signalType) {
        TacticalSignalType.QUICK_ONE -> Icons.Rounded.PinDrop
        TacticalSignalType.QUICK_TWO -> when (mode) {
            SquadMode.FRIENDS_HANGOUT, SquadMode.CROWD_EVENT -> Icons.Rounded.DirectionsWalk
            SquadMode.TRAVEL_TRAIN, SquadMode.RIDE_TREK -> Icons.Rounded.Warning
        }
        TacticalSignalType.QUICK_THREE -> when (mode) {
            SquadMode.FRIENDS_HANGOUT -> Icons.Rounded.Campaign
            else -> Icons.Rounded.Handyman
        }
        TacticalSignalType.QUICK_FOUR -> Icons.Rounded.PanTool
        TacticalSignalType.SOS_EMERGENCY -> Icons.Rounded.ReportProblem
        TacticalSignalType.BUZZ_NUDGE -> Icons.Rounded.NotificationsActive
    }
}
