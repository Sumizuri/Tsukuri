package com.notakari.tsukuri.ui.window

import androidx.compose.foundation.background
import androidx.compose.foundation.hoverable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsHoveredAsState
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.clickable
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Close
import androidx.compose.material.icons.outlined.Construction
import androidx.compose.material.icons.outlined.CropSquare
import androidx.compose.material.icons.outlined.FilterNone
import androidx.compose.material.icons.outlined.Remove
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.PointerEventType
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.WindowPlacement
import androidx.compose.ui.window.WindowState
import com.notakari.tsukuri.ui.Ink
import java.awt.Frame
import java.awt.GraphicsEnvironment

private val BarHeight = 34.dp

// Windows gets a bar drawn by the app, so the top of the window is dark like the rest. Other systems keep their own frame.
val drawnFrame: Boolean = System.getProperty("os.name").orEmpty().lowercase().contains("win")

// The bar over the top of the window: the name, what is open, and the buttons to minimize, maximize and close.
@Composable
fun WindowBar(window: Frame, state: WindowState, subtitle: String?, onClose: () -> Unit, drag: @Composable (@Composable () -> Unit) -> Unit) {
    val maximized = state.placement == WindowPlacement.Maximized
    Row(Modifier.fillMaxWidth().height(BarHeight).background(Ink.Bg), verticalAlignment = Alignment.CenterVertically) {
        Box(Modifier.weight(1f).fillMaxHeight()) {
            val bar: @Composable () -> Unit = {
                Row(
                    Modifier.fillMaxSize().onDoubleTap { toggleMaximized(window, state) }.padding(start = 14.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Icon(Icons.Outlined.Construction, null, Modifier.size(15.dp), tint = Ink.Accent)
                    Text("Tsukuri", Modifier.padding(start = 8.dp), style = Ink.small.copy(color = Ink.Text1, fontWeight = FontWeight.Medium))
                    subtitle?.let { Text(it, Modifier.padding(start = 10.dp), style = Ink.small.copy(color = Ink.Text3), maxLines = 1) }
                }
            }
            if (nativeDragAvailable) NativeDragArea(window, enabled = !maximized, bar) else drag(bar)
        }
        WindowButton(Icons.Outlined.Remove, "Minimize") { state.isMinimized = true }
        WindowButton(if (maximized) Icons.Outlined.FilterNone else Icons.Outlined.CropSquare, if (maximized) "Restore" else "Maximize") {
            toggleMaximized(window, state)
        }
        WindowButton(Icons.Outlined.Close, "Close", danger = true, onClick = onClose)
    }
    Box(Modifier.fillMaxWidth().height(1.dp).background(Ink.Line))
}

@Composable
private fun WindowButton(icon: ImageVector, label: String, danger: Boolean = false, onClick: () -> Unit) {
    val hover = remember { MutableInteractionSource() }
    val over by hover.collectIsHoveredAsState()
    val fill = when {
        !over -> Color.Transparent
        danger -> Color(0xFFC42B1C)
        else -> Ink.Raised
    }
    Box(
        Modifier.width(46.dp).fillMaxHeight().background(fill).hoverable(hover).clickable(onClick = onClick),
        contentAlignment = Alignment.Center,
    ) {
        Icon(icon, label, Modifier.size(15.dp), tint = if (over && danger) Color.White else Ink.Text2)
    }
}

// Maximizes to the work area, so the task bar stays in view, or puts the window back.
fun toggleMaximized(window: Frame, state: WindowState) {
    if (state.placement == WindowPlacement.Maximized) {
        state.placement = WindowPlacement.Floating
    } else {
        window.maximizedBounds = GraphicsEnvironment.getLocalGraphicsEnvironment().maximumWindowBounds
        state.placement = WindowPlacement.Maximized
    }
}

// A double press that does not take the press from the drag under it.
private fun Modifier.onDoubleTap(action: () -> Unit): Modifier = pointerInput(Unit) {
    var last = 0L
    awaitPointerEventScope {
        while (true) {
            val event = awaitPointerEvent(PointerEventPass.Initial)
            if (event.type != PointerEventType.Press) continue
            val now = System.currentTimeMillis()
            if (now - last <= 400) {
                last = 0L
                action()
            } else {
                last = now
            }
        }
    }
}
