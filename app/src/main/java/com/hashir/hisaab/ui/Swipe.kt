package com.hashir.hisaab.ui

import androidx.compose.animation.core.Animatable
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.Orientation
import androidx.compose.foundation.gestures.draggable
import androidx.compose.foundation.gestures.rememberDraggableState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.width
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.launch
import kotlin.math.roundToInt

/**
 * Swipe a row left to show a red Delete button behind it, like in Spotify. Tapping Delete removes
 * the row (into the Recycle bin, with Undo). Swiping back or a small swipe closes it again.
 */
@Composable
fun SwipeToDelete(onDelete: () -> Unit, modifier: Modifier = Modifier, content: @Composable () -> Unit) {
    val actionWidth = 88.dp
    val actionPx = with(LocalDensity.current) { actionWidth.toPx() }
    val offset = remember { Animatable(0f) }
    val scope = rememberCoroutineScope()
    Box(modifier.fillMaxWidth()) {
        Box(
            Modifier.matchParentSize().alpha(if (offset.value < 0f) 1f else 0f),
            contentAlignment = Alignment.CenterEnd,
        ) {
            Column(
                Modifier.width(actionWidth).fillMaxHeight().background(MaterialTheme.colorScheme.error)
                    .clickable(enabled = offset.value < 0f) {
                        scope.launch { offset.snapTo(0f) }
                        onDelete()
                    },
                verticalArrangement = Arrangement.Center,
                horizontalAlignment = Alignment.CenterHorizontally,
            ) {
                Icon(Icons.Filled.Delete, null, tint = MaterialTheme.colorScheme.onError)
                Text("Delete", color = MaterialTheme.colorScheme.onError, style = MaterialTheme.typography.labelMedium)
            }
        }
        Surface(
            color = MaterialTheme.colorScheme.background,
            modifier = Modifier
                .offset { IntOffset(offset.value.roundToInt(), 0) }
                .draggable(
                    orientation = Orientation.Horizontal,
                    state = rememberDraggableState { d ->
                        scope.launch { offset.snapTo((offset.value + d).coerceIn(-actionPx * 1.3f, 0f)) }
                    },
                    onDragStopped = { v ->
                        val open = offset.value < -actionPx / 2 || v < -800f
                        offset.animateTo(if (open && v < 800f) -actionPx else 0f)
                    },
                ),
        ) { content() }
    }
}
