package com.notakari.tsukuri.setup

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.window.WindowDraggableArea
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.CheckCircle
import androidx.compose.material.icons.outlined.Close
import androidx.compose.material.icons.outlined.Construction
import androidx.compose.material.icons.outlined.ErrorOutline
import androidx.compose.material.icons.outlined.FolderOpen
import androidx.compose.material.icons.outlined.HorizontalRule
import androidx.compose.material.icons.outlined.RadioButtonUnchecked
import androidx.compose.material.icons.outlined.Sync
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.vector.rememberVectorPainter
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.DpSize
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Window
import androidx.compose.ui.window.WindowPosition
import androidx.compose.ui.window.application
import androidx.compose.ui.window.rememberWindowState
import com.notakari.tsukuri.ui.Body
import com.notakari.tsukuri.ui.Corner
import com.notakari.tsukuri.ui.Files
import com.notakari.tsukuri.ui.Ink
import com.notakari.tsukuri.ui.KitButton
import com.notakari.tsukuri.ui.Mono
import com.notakari.tsukuri.ui.TsukuriTheme
import com.notakari.tsukuri.ui.settings.Toggle
import com.sun.jna.Library
import com.sun.jna.Native
import com.sun.jna.Pointer
import java.io.File
import kotlin.system.exitProcess

@Suppress("FunctionName")
private interface User32Show : Library {
    fun ShowWindow(window: Pointer, command: Int): Boolean
}

@Suppress("FunctionName")
private interface Kernel32Exit : Library {
    fun ExitProcess(code: Int)
}

// Runs the setup in its own window until it closes, does what was chosen last, such as opening the app, and ends. The setup file gives the handle of its small window, hidden once this one has drawn, and the folder it unpacks the rest into.
fun runSetup(mode: SetupMode, splash: Long? = null, later: File? = null): Nothing {
    SetupLog.info("setup", "started to ${mode.name.lowercase()}")
    var after: (() -> Unit)? = null
    application(exitProcessOnExit = false) {
        val scope = rememberCoroutineScope()
        val model = remember { SetupModel(mode, scope, later) }
        val state = rememberWindowState(size = DpSize(640.dp, 470.dp), position = WindowPosition(Alignment.Center))
        val close = {
            if (model.canClose) {
                model.finish()
                after = model.afterClose
                exitApplication()
            }
        }
        Window(onCloseRequest = close, title = "Tsukuri Setup", icon = rememberVectorPainter(Icons.Outlined.Construction), state = state, undecorated = true, resizable = false) {
            TsukuriTheme {
                Column(Modifier.fillMaxSize().background(Ink.Surface).border(1.dp, Ink.Line2)) {
                    WindowDraggableArea { Bar(model, onMinimize = { state.isMinimized = true }, onClose = close) }
                    Column(Modifier.weight(1f).fillMaxWidth().padding(horizontal = 28.dp, vertical = 10.dp)) {
                        when (model.step) {
                            SetupStep.Welcome -> Welcome(model)
                            SetupStep.Working -> Working(model)
                            SetupStep.Done -> Done(model, close)
                            SetupStep.Failed -> Failed(model, close)
                            SetupStep.Remove -> Remove(model, close)
                            SetupStep.Removed -> Removed(close)
                        }
                    }
                }
            }
            if (splash != null) {
                LaunchedEffect(Unit) {
                    withFrameNanos { }
                    hide(splash)
                }
            }
        }
    }
    runCatching { after?.invoke() }.onFailure { SetupLog.error("setup", "what was to follow the setup failed", it) }
    // Ends at once, so Java writes nothing on the way out of a temporary folder.
    if (File.separatorChar == '\\') {
        try {
            Native.load("kernel32", Kernel32Exit::class.java).ExitProcess(0)
        } catch (_: Throwable) {
        }
    }
    exitProcess(0)
}

// Hides the small window of the setup file by its handle.
private fun hide(handle: Long) {
    try {
        Native.load("user32", User32Show::class.java).ShowWindow(Pointer(handle), 0)
    } catch (_: Throwable) {
    }
}

@Composable
private fun Bar(model: SetupModel, onMinimize: () -> Unit, onClose: () -> Unit) {
    Row(Modifier.fillMaxWidth().height(40.dp).padding(start = 16.dp), verticalAlignment = Alignment.CenterVertically) {
        Icon(Icons.Outlined.Construction, null, Modifier.size(16.dp), tint = Ink.Accent)
        Text(if (model.mode == SetupMode.Uninstall) "Remove Tsukuri" else "Tsukuri Setup", Modifier.padding(start = 8.dp).weight(1f), style = Ink.small)
        BarButton(Icons.Outlined.HorizontalRule, true, onMinimize)
        BarButton(Icons.Outlined.Close, model.canClose, onClose)
    }
}

@Composable
private fun BarButton(icon: androidx.compose.ui.graphics.vector.ImageVector, enabled: Boolean, onClick: () -> Unit) {
    Box(Modifier.width(46.dp).fillMaxHeight().clickable(enabled = enabled, onClick = onClick), contentAlignment = Alignment.Center) {
        Icon(icon, null, Modifier.size(16.dp), tint = if (enabled) Ink.Text2 else Ink.Line2)
    }
}

@Composable
private fun Title(text: String, about: String) {
    Text(text, style = Ink.body.copy(fontSize = Ink.body.fontSize * 1.7f), modifier = Modifier.padding(top = 8.dp))
    Body(about, Modifier.padding(top = 4.dp, bottom = 16.dp), color = Ink.Text2)
}

@Composable
private fun ColumnScope.Buttons(content: @Composable () -> Unit) {
    Spacer(Modifier.weight(1f))
    Row(Modifier.fillMaxWidth().padding(bottom = 16.dp), horizontalArrangement = Arrangement.spacedBy(8.dp, Alignment.End), verticalAlignment = Alignment.CenterVertically) { content() }
}

private fun megabytes(bytes: Long) = if (bytes >= 10L shl 30) "${bytes shr 30} GB" else "${(bytes + 524_288) / 1_048_576} MB"

@Composable
private fun ColumnScope.Welcome(model: SetupModel) {
    val was = model.installed
    Title(
        if (was != null) "Update Tsukuri" else "Install Tsukuri",
        if (was != null) "Version ${was.version ?: "unknown"} is in ${was.folder.path}. It becomes ${model.version}. Your settings and repositories stay." else "The source maker and tester. Version ${model.version}, for you only, no admin rights needed.",
    )
    Row(Modifier.fillMaxWidth().clip(Corner).background(Ink.Raised).padding(12.dp), verticalAlignment = Alignment.CenterVertically) {
        Column(Modifier.weight(1f)) {
            Body("Install folder", color = Ink.Text3)
            Mono(model.appFolder.path, maxLines = 2)
        }
        if (was == null) KitButton("Change", Icons.Outlined.FolderOpen) { Files.pickFolder("Where should Tsukuri go?")?.let(model::pickedApp) }
    }
    Spacer(Modifier.height(10.dp))
    Toggle("Start menu shortcut", checked = model.menu) { model.menu = it }
    Toggle("Desktop shortcut", checked = model.desktop) { model.desktop = it }
    val free = model.freeSpace()
    Body("Needs ${megabytes(model.size)}" + (free?.let { ", ${megabytes(it)} free on that drive" } ?: ""), Modifier.padding(top = 6.dp), color = if (model.enoughSpace) Ink.Text3 else Ink.Bad)
    Buttons {
        KitButton(if (was != null) "Update" else "Install", primary = true, enabled = model.enoughSpace && model.source != null) { model.install() }
    }
}

@Composable
private fun ColumnScope.Working(model: SetupModel) {
    if (model.mode == SetupMode.Uninstall) {
        Title("Removing Tsukuri", "Closing any Tsukuri that is open.")
        return
    }
    Title(if (model.updating) "Updating Tsukuri" else "Installing Tsukuri", "This takes a few seconds.")
    Box(Modifier.fillMaxWidth().height(6.dp).clip(Corner).background(Ink.Raised)) {
        Box(Modifier.fillMaxWidth(model.progress()).fillMaxHeight().clip(Corner).background(Ink.Accent))
    }
    Spacer(Modifier.height(14.dp))
    SetupPhase.entries.filter { it in model.phases }.forEach { phase ->
        val state = model.phases[phase]
        Row(Modifier.padding(vertical = 4.dp), verticalAlignment = Alignment.CenterVertically) {
            Icon(
                when (state) {
                    PhaseState.Done -> Icons.Outlined.CheckCircle
                    PhaseState.Running -> Icons.Outlined.Sync
                    else -> Icons.Outlined.RadioButtonUnchecked
                },
                null,
                Modifier.size(16.dp),
                tint = when (state) {
                    PhaseState.Done -> Ink.Ok
                    PhaseState.Running -> Ink.Accent
                    else -> Ink.Line2
                },
            )
            Body(phase.title, Modifier.padding(start = 10.dp), color = if (state == PhaseState.Waiting) Ink.Text3 else Ink.Text1)
        }
    }
    if (model.phases[SetupPhase.Copy] == PhaseState.Running) {
        Text(model.file, Modifier.padding(top = 8.dp), style = Ink.code.copy(color = Ink.Text3), maxLines = 1, overflow = TextOverflow.MiddleEllipsis)
    }
}

@Composable
private fun ColumnScope.Done(model: SetupModel, close: () -> Unit) {
    Icon(Icons.Outlined.CheckCircle, null, Modifier.padding(top = 10.dp).size(34.dp), tint = Ink.Ok)
    Title(if (model.updating) "Tsukuri is up to date" else "Tsukuri is installed", "It is in ${model.appFolder.path}. Remove it any time from the apps of Windows.")
    Toggle("Open Tsukuri now", checked = model.openAfter) { model.openAfter = it }
    Buttons { KitButton("Finish", primary = true) { close() } }
}

@Composable
private fun ColumnScope.Failed(model: SetupModel, close: () -> Unit) {
    Icon(Icons.Outlined.ErrorOutline, null, Modifier.padding(top = 10.dp).size(34.dp), tint = Ink.Bad)
    Title("That did not work", model.failure ?: "Something went wrong.")
    Body("The log is in ${SetupLog.file.path}", color = Ink.Text3)
    Buttons {
        KitButton("Copy the log path") { Files.copy(SetupLog.file.path) }
        if (model.mode == SetupMode.Install) KitButton("Try again") { model.install() }
        KitButton("Close", primary = true) { close() }
    }
}

@Composable
private fun ColumnScope.Remove(model: SetupModel, close: () -> Unit) {
    Title("Remove Tsukuri", "Takes the app out of ${model.appFolder.path}, with its shortcuts. Your repositories and sources are never touched.")
    Toggle("Also remove settings and run history", "The folder ${WindowsSetup.dataFolder().path}", model.removeData) { model.removeData = it }
    Buttons {
        KitButton("Cancel") { close() }
        KitButton("Remove", primary = true) { model.remove() }
    }
}

@Composable
private fun ColumnScope.Removed(close: () -> Unit) {
    Icon(Icons.Outlined.CheckCircle, null, Modifier.padding(top = 10.dp).size(34.dp), tint = Ink.Ok)
    Title("Tsukuri will be gone in a moment", "The files go as soon as this window closes.")
    Buttons { KitButton("Close", primary = true) { close() } }
}
