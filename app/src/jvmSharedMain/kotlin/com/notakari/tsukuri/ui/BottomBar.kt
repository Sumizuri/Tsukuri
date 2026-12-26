package com.notakari.tsukuri.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.ime
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.MoreHoriz
import androidx.compose.material.icons.outlined.Search
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.dp

// The screens a thumb reaches in one tap. The rest are behind More.
private val Near = listOf(Screen.Start, Screen.Sources, Screen.Blocks, Screen.Playground)

// The bar under a narrow screen. It makes room while the keyboard is open.
@Composable
fun BottomBar(app: AppState, badge: @Composable (Screen) -> Color?) {
    if (WindowInsets.ime.getBottom(LocalDensity.current) > 0) return
    HLine()
    Row(Modifier.fillMaxWidth().height(56.dp)) {
        Near.forEach { screen -> BarItem(screen.title, screen.icon, app.screen == screen && !app.more, badge(screen), Modifier.weight(1f)) { app.go(screen) } }
        val far = RailGroups.flatten() - Near.toSet()
        BarItem("More", Icons.Outlined.MoreHoriz, app.more || app.screen !in Near, far.firstNotNullOfOrNull { badge(it) }, Modifier.weight(1f)) { app.more = !app.more }
    }
}

@Composable
private fun BarItem(title: String, icon: ImageVector, picked: Boolean, badge: Color?, modifier: Modifier, onClick: () -> Unit) {
    val tint = if (picked) Ink.Accent else Ink.Text3
    Column(modifier.height(56.dp).clickable(onClick = onClick), horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.Center) {
        Box {
            Icon(icon, null, Modifier.size(21.dp), tint = tint)
            if (badge != null) Box(Modifier.align(Alignment.TopEnd).offset(4.dp, (-2).dp).size(7.dp).clip(CircleShape).background(badge))
        }
        Text(title, Modifier.padding(top = 3.dp), style = Ink.label.copy(color = if (picked) Ink.Text1 else Ink.Text3), maxLines = 1)
    }
}

// The other screens, over the page and just above the bar.
@Composable
fun MoreSheet(app: AppState, badge: @Composable (Screen) -> Color?) {
    Box(
        Modifier.fillMaxSize().background(Color(0x99000000)).clickable(MutableInteractionSource(), null) { app.more = false },
        contentAlignment = Alignment.BottomCenter,
    ) {
        Column(
            Modifier.fillMaxWidth().clip(RoundedCornerShape(topStart = 14.dp, topEnd = 14.dp)).background(Ink.Raised).clickable(MutableInteractionSource(), null) {}.padding(vertical = 8.dp),
        ) {
            (RailGroups.flatten() - Near.toSet() + Screen.Alerts).forEach { screen -> SheetRow(screen.title, screen.icon, app.screen == screen, badge(screen)) { app.go(screen) } }
            SheetRow("Go to anything", Icons.Outlined.Search, false, null) {
                app.more = false
                app.palette = true
            }
        }
    }
}

@Composable
private fun SheetRow(title: String, icon: ImageVector, picked: Boolean, badge: Color?, onClick: () -> Unit) {
    Row(
        Modifier.fillMaxWidth().clickable(onClick = onClick).padding(horizontal = 20.dp, vertical = 13.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(16.dp),
    ) {
        Icon(icon, null, Modifier.size(20.dp), tint = if (picked) Ink.Accent else Ink.Text2)
        Body(title, Modifier.weight(1f))
        if (badge != null) Box(Modifier.size(8.dp).clip(CircleShape).background(badge))
    }
}
