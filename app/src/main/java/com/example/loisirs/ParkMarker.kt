package com.example.loisirs

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Star
import androidx.compose.material3.*
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

internal data class ClusterStatus(val state: Condition, val open: Int, val total: Int) {
    val mixed get() = open in 1 until total
    val label get() = if (mixed) "$open/$total" else total.toString()
}

internal fun groupStatus(pins: List<Pin>): ClusterStatus {
    val open = pins.count { it.state == Condition.OPEN }
    val state = when {
        open > 0 -> Condition.OPEN
        pins.any { it.state == Condition.UNKNOWN } -> Condition.UNKNOWN
        pins.all { it.state == Condition.OUTSIDE } -> Condition.OUTSIDE
        else -> Condition.CLOSED
    }
    return ClusterStatus(state, open, pins.size)
}

@Composable
internal fun ParkMarker(modifier: Modifier, pins: List<Pin>, stars: Set<String>, muted: Boolean,
    click: () -> Unit) {
    val pin = pins.first()
    val key = pin.item.parkKey
    val multiple = pins.size > 1
    val favorite = pins.any { it.item.parkKey in stars }
    val status = groupStatus(pins)
    val description = buildString {
        if (muted) append("Hors filtre. ")
        if (multiple) {
            append("Agrandir · ${pins.size} parcs · ")
            append(pins.groupingBy { it.state }.eachCount().entries.joinToString { (state, n) ->
                "$n " + state.label.lowercase()
            })
        } else {
            append(pin.item.park + " · " + pin.surfaces.joinToString { it.shortName + " " + it.condition.label })
        }
        if (favorite) append(if (multiple) " · contient un favori" else " · favori")
    }
    // Only the badge is round. Clipping the whole hit target also clips the favorite star.
    Box(modifier.size(52.dp).semantics { contentDescription = description }
        .testTag(if (multiple) "cluster_$key" else "pin_$key")
        .clickable(role = Role.Button, onClick = click), contentAlignment = Alignment.Center) {
        MarkerBadge(status, muted, if (multiple) status.state else pin.state)
        if (favorite) FavoriteBadge(Modifier.align(Alignment.TopEnd).testTag("favorite_$key"), muted)
    }
}

// Share the same shapes, colors and symbols between the map and the legend.
@Composable
internal fun MarkerBadge(status: ClusterStatus, muted: Boolean = false, iconState: Condition = status.state) {
    val multiple = status.total > 1
    val color = when {
        muted -> Color(0xFF686D74)
        status.mixed -> Color(0xFF104C36)
        status.state == Condition.OPEN -> Color(0xFF106A40)
        status.state == Condition.CLOSED -> Color(0xFFAF3039)
        status.state == Condition.OUTSIDE -> Color(0xFF874809)
        else -> Color(0xFF44536B)
    }
    Surface(shape = CircleShape, color = color, contentColor = Color.White,
        border = androidx.compose.foundation.BorderStroke(2.dp, Color.White), shadowElevation = 3.dp) {
        Row(Modifier.height(34.dp).width(if (multiple) 49.dp else 34.dp),
            horizontalArrangement = Arrangement.Center, verticalAlignment = Alignment.CenterVertically) {
            Icon(statusIcon(iconState), null,
                Modifier.size(if (multiple) 15.dp else 19.dp),
                tint = if (status.mixed && !muted) Color(0xFF95F6BA) else Color.White)
            if (multiple) {
                Spacer(Modifier.width(2.dp))
                Text(status.label, fontSize = if (status.label.length > 2) 11.sp else 14.sp,
                    fontWeight = FontWeight.Bold, maxLines = 1)
            }
        }
    }
}

@Composable
internal fun FavoriteBadge(modifier: Modifier = Modifier, muted: Boolean = false) {
    Box(modifier.size(19.dp)
        .background(Color(0xFF30220A), CircleShape).border(1.dp, Color.White, CircleShape), contentAlignment = Alignment.Center) {
        Icon(Icons.Rounded.Star, null, Modifier.size(15.dp),
            tint = if (muted) Color(0xFFDDD7BD) else Color(0xFFFFD556))
    }
}
