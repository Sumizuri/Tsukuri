package com.notakari.tsukuri.ui

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.hoverable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Search
import androidx.compose.material3.Icon
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.movableContentOf
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.pointer.PointerIcon
import androidx.compose.ui.input.pointer.pointerHoverIcon
import androidx.compose.ui.unit.dp
import com.notakari.hashiri.net.ExchangeKind
import com.notakari.tsukuri.core.Change
import com.notakari.tsukuri.core.Platform
import com.notakari.tsukuri.ui.blocks.BlocksScreen
import com.notakari.tsukuri.ui.editor.EditorScreen
import com.notakari.tsukuri.ui.screens.ChangesScreen
import com.notakari.tsukuri.ui.screens.CheckAllScreen
import com.notakari.tsukuri.ui.screens.ConsoleScreen
import com.notakari.tsukuri.ui.screens.NetworkScreen
import com.notakari.tsukuri.ui.screens.PlaygroundScreen
import com.notakari.tsukuri.ui.screens.SelectorScreen
import com.notakari.tsukuri.ui.screens.SourcesScreen
import com.notakari.tsukuri.ui.screens.StartScreen
import com.notakari.tsukuri.ui.settings.SettingsScreen

// The screens of the left bar in their groups: making, checking and looking inside.
val RailGroups = listOf(
    listOf(Screen.Start, Screen.Sources, Screen.Editor, Screen.Blocks, Screen.Playground),
    listOfNotNull(Screen.CheckAll, Screen.Changes.takeIf { !Platform.phone }),
    listOf(Screen.Network, Screen.Console, Screen.Selector),
)

// The screen a number key opens with Ctrl: 1 to 9, then 0.
fun screenOfDigit(digit: Int): Screen? = RailGroups.flatten().getOrNull((digit + 9) % 10)

private fun keyOf(screen: Screen): String? = RailGroups.flatten().indexOf(screen).takeIf { it >= 0 }?.let { Keys.say("Ctrl+${(it + 1) % 10}") }

// The window: a thin bar of screen icons on the left and the picked screen beside it. A narrow one has the bar at the bottom.
@Composable
fun Shell(app: AppState) {
    val run by app.checks.run.collectAsState()
    val requests by app.network.exchanges.collectAsState()
    val badge: @Composable (Screen) -> Color? = { screen ->
        when (screen) {
            Screen.CheckAll -> when {
                run.running -> Ink.Accent
                run.rows.any { it.change == Change.NewlyBroken } -> Ink.Bad
                else -> null
            }
            Screen.Network -> Ink.Warn.takeIf {
                requests.takeLast(50).any { it.kind == ExchangeKind.Failed || it.kind == ExchangeKind.Blocked || (it.status ?: 0) >= 400 }
            }
            else -> null
        }
    }
    // The page moves between the two layouts as it is, so turning a phone or resizing a window loses nothing.
    val page = remember(app) { movableContentOf { Page(app) } }
    BoxWithConstraints(Modifier.fillMaxSize().background(Ink.Surface)) {
        val narrow = maxWidth < NarrowWidth
        CompositionLocalProvider(LocalNarrow provides narrow) {
            if (narrow) {
                Column(Modifier.fillMaxSize()) {
                    Box(Modifier.weight(1f).fillMaxWidth()) {
                        page()
                        Toast(app)
                        if (app.more) MoreSheet(app, badge)
                    }
                    BottomBar(app, badge)
                }
            } else {
                Row(Modifier.fillMaxSize()) {
                    Rail(app, badge)
                    Box(Modifier.width(1.dp).fillMaxHeight().background(Ink.Line))
                    Box(Modifier.weight(1f).fillMaxHeight()) { page() }
                }
                Toast(app)
            }
        }
    }
}

@Composable
private fun Page(app: AppState) {
    when (app.screen) {
        Screen.Start -> StartScreen(app)
        Screen.Sources -> SourcesScreen(app)
        Screen.Editor -> EditorScreen(app)
        Screen.Blocks -> BlocksScreen(app)
        Screen.Changes -> ChangesScreen(app)
        Screen.Playground -> PlaygroundScreen(app)
        Screen.CheckAll -> CheckAllScreen(app)
        Screen.Network -> NetworkScreen(app)
        Screen.Console -> ConsoleScreen(app)
        Screen.Selector -> SelectorScreen(app)
        Screen.Alerts -> SettingsScreen(app)
    }
}

@Composable
private fun Rail(app: AppState, badge: @Composable (Screen) -> Color?) {
    Column(Modifier.width(48.dp).fillMaxHeight().padding(vertical = 8.dp), horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(4.dp)) {
        Column(Modifier.weight(1f).verticalScroll(rememberScrollState()), horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(4.dp)) {
            RailGroups.forEachIndexed { at, group ->
                if (at > 0) Box(Modifier.padding(vertical = 4.dp).width(22.dp).height(1.dp).background(Ink.Line))
                group.forEach { screen ->
                    val title = keyOf(screen)?.takeIf { !Platform.phone }?.let { "${screen.title}   $it" } ?: screen.title
                    RailButton(title, screen.icon, app.screen == screen, badge(screen)) { app.screen = screen }
                }
            }
        }
        RailButton(Keys.say("Go to anything   Ctrl+K"), Icons.Outlined.Search, app.palette, null) { app.palette = true }
        RailButton(Keys.say("${Screen.Alerts.title}   Ctrl+,"), Screen.Alerts.icon, app.screen == Screen.Alerts, null) { app.screen = Screen.Alerts }
    }
}

@Composable
private fun RailButton(title: String, icon: ImageVector, picked: Boolean, badge: Color?, onClick: () -> Unit) {
    val hover = rememberHover()
    val on = hover.isOn()
    val mark by animateDpAsState(if (picked) 18.dp else if (on) 8.dp else 0.dp, tween(160), label = "mark")
    val tint by animateColorAsState(if (picked) Ink.Text1 else if (on) Ink.Text2 else Ink.Text3, tween(110), label = "tint")
    Box(Modifier.width(48.dp), contentAlignment = Alignment.Center) {
        Box(Modifier.align(Alignment.CenterStart).width(3.dp).height(mark).clip(RoundedCornerShape(topEnd = 3.dp, bottomEnd = 3.dp)).background(Ink.Accent))
        Tip(title) {
            Box(
                Modifier.size(34.dp).clip(Corner).background(if (picked) Ink.Picked else hover.fill(Color.Transparent, Ink.Neutral))
                    .hoverable(hover.source).clickable(onClick = onClick).pointerHoverIcon(PointerIcon.Hand),
                contentAlignment = Alignment.Center,
            ) {
                Icon(icon, title, Modifier.size(19.dp), tint = tint)
                if (badge != null) Box(Modifier.align(Alignment.TopEnd).offset((-5).dp, 5.dp).size(7.dp).clip(CircleShape).background(badge))
            }
        }
    }
}
