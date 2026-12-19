package com.notakari.tsukuri.setup

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File

// Whether the setup puts Tsukuri in or takes it away.
enum class SetupMode { Install, Uninstall }

internal enum class SetupStep { Welcome, Working, Done, Failed, Remove, Removed }

// The parts of an install, each shown in the list while it runs, with the share of the whole bar it takes.
internal enum class SetupPhase(val title: String, val weight: Float) {
    Unpack("Unpacking the rest of the app", 0.1f),
    Close("Closing Tsukuri", 0.05f),
    Copy("Copying the app", 0.7f),
    Shortcuts("Making shortcuts", 0.08f),
    Finish("Adding Tsukuri to the apps of Windows", 0.07f),
}

internal enum class PhaseState { Waiting, Running, Done }

private const val MinPhaseMs = 350L
private const val UnpackWaitMs = 120_000L

// What the setup knows and what the person chose, and the work behind the buttons.
internal class SetupModel(val mode: SetupMode, private val scope: CoroutineScope, private val later: File? = null) {
    val source: File? = WindowsSetup.appImage()
    private val laterReady: File? = later?.let { File(it.path + ".ready") }
    val installed: Installed? = if (mode == SetupMode.Install) WindowsSetup.installed() else null
    val version: String = (System.getProperty("tsukuri.version") ?: System.getProperty("jpackage.app-version")) ?: "dev"
    val updating = installed != null
    val size: Long = (source?.let(WindowsSetup::sizeOf) ?: 0L) + (later?.let(WindowsSetup::sizeOf) ?: 0L)

    var step by mutableStateOf(if (mode == SetupMode.Uninstall) SetupStep.Remove else SetupStep.Welcome)
    var appFolder by mutableStateOf(installed?.folder ?: if (mode == SetupMode.Uninstall && source != null) source else WindowsSetup.defaultAppFolder())
    var menu by mutableStateOf(true)
    var desktop by mutableStateOf(if (updating) WindowsSetup.hasShortcut("desktop") else true)
    var openAfter by mutableStateOf(true)
    var removeData by mutableStateOf(false)
    var failure by mutableStateOf<String?>(null)
    var file by mutableStateOf("")
    var copied by mutableStateOf(0L to 1L)
    val phases = mutableStateMapOf<SetupPhase, PhaseState>()

    // What to do once the window has closed: open the app, or start the removal.
    var afterClose: (() -> Unit)? = null

    val canClose: Boolean get() = step != SetupStep.Working

    private val folders: List<File> get() = listOfNotNull(appFolder, installed?.folder).distinct()

    fun freeSpace(): Long? = generateSequence(appFolder) { it.parentFile }.firstOrNull { it.exists() }?.usableSpace

    val enoughSpace: Boolean get() = (freeSpace() ?: Long.MAX_VALUE) > size

    // A folder that already holds other things gets a Tsukuri folder inside it, so the app never mixes with them.
    fun pickedApp(folder: File) {
        val empty = !folder.exists() || folder.list().isNullOrEmpty()
        appFolder = if (empty || File(folder, WindowsSetup.Exe).isFile || folder.name.equals("Tsukuri", true)) folder else File(folder, "Tsukuri")
    }

    fun install() {
        val from = source ?: run {
            failure = "This setup has no app with it to install."
            step = SetupStep.Failed
            return
        }
        failure = null
        step = SetupStep.Working
        phases.clear()
        scope.launch {
            val plan = buildList {
                if (laterReady != null && !laterReady.isFile) add(SetupPhase.Unpack)
                if (withContext(Dispatchers.IO) { WindowsSetup.running(folders).isNotEmpty() }) add(SetupPhase.Close)
                add(SetupPhase.Copy)
                add(SetupPhase.Shortcuts)
                add(SetupPhase.Finish)
            }
            plan.forEach { phases[it] = PhaseState.Waiting }
            runCatching {
                for (phase in plan) {
                    phases[phase] = PhaseState.Running
                    SetupLog.info("setup", phase.title)
                    val started = System.currentTimeMillis()
                    withContext(Dispatchers.IO) { run(phase, from) }
                    val passed = System.currentTimeMillis() - started
                    if (passed < MinPhaseMs) delay(MinPhaseMs - passed)
                    phases[phase] = PhaseState.Done
                }
            }.onSuccess {
                SetupLog.info("setup", "installed $version in ${appFolder.absolutePath}")
                step = SetupStep.Done
            }.onFailure { error ->
                SetupLog.error("setup", "the install failed", error)
                failure = error.message ?: error.toString()
                step = SetupStep.Failed
            }
        }
    }

    private fun run(phase: SetupPhase, from: File) {
        when (phase) {
            SetupPhase.Unpack -> {
                val until = System.currentTimeMillis() + UnpackWaitMs
                val failed = later?.let { File(it.path + ".failed") }
                while (laterReady?.isFile == false) {
                    failed?.takeIf { it.isFile }?.let { error("The setup file could not unpack the app: ${it.readText()}") }
                    check(System.currentTimeMillis() < until) { "The setup file did not finish unpacking the app." }
                    Thread.sleep(100)
                }
            }
            SetupPhase.Close -> WindowsSetup.close(WindowsSetup.running(folders))
            SetupPhase.Copy -> WindowsSetup.copy(listOfNotNull(from, later?.takeIf { it.isDirectory }), appFolder, { file = it }) { done, total -> copied = done to total }
            SetupPhase.Shortcuts -> WindowsSetup.shortcuts(appFolder, menu, desktop)
            SetupPhase.Finish -> WindowsSetup.register(appFolder, version, WindowsSetup.sizeOf(appFolder))
        }
    }

    // The share of the whole install done, from the parts finished and the part running.
    fun progress(): Float {
        val total = phases.keys.sumOf { it.weight.toDouble() }.toFloat().coerceAtLeast(0.01f)
        var done = 0f
        for ((phase, state) in phases) {
            done += when (state) {
                PhaseState.Done -> phase.weight
                PhaseState.Running -> if (phase == SetupPhase.Copy) phase.weight * copied.let { (a, b) -> a.toFloat() / b } else phase.weight * 0.3f
                PhaseState.Waiting -> 0f
            }
        }
        return (done / total).coerceIn(0f, 1f)
    }

    // Closes the window: opens the app when that was chosen.
    fun finish() {
        val folder = appFolder
        afterClose = if (step == SetupStep.Done && openAfter) ({ WindowsSetup.launch(folder) }) else afterClose
    }

    // Closes any other Tsukuri running from the folder, then leaves the removal to run once the window closes.
    fun remove() {
        val folder = source
        if (folder == null || !SetupRemoval.isInstall(folder)) {
            failure = "Tsukuri was not found where this uninstaller runs."
            step = SetupStep.Failed
            return
        }
        step = SetupStep.Working
        scope.launch {
            withContext(Dispatchers.IO) { WindowsSetup.close(WindowsSetup.running(listOf(folder))) }
            delay(800)
            val data = if (removeData) WindowsSetup.dataFolder() else null
            afterClose = { SetupRemoval.schedule(folder, data) }
            step = SetupStep.Removed
        }
    }
}
