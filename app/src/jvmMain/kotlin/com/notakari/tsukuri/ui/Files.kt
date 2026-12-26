package com.notakari.tsukuri.ui

import java.awt.Desktop
import java.awt.Toolkit
import java.awt.datatransfer.StringSelection
import java.io.File
import java.net.URI
import javax.swing.JFileChooser
import javax.swing.UIManager
import javax.swing.filechooser.FileNameExtensionFilter

actual object Files {
    init {
        UIManager.setLookAndFeel(UIManager.getSystemLookAndFeelClassName())
    }

    actual fun pickFolder(title: String, then: (File) -> Unit) {
        chooser(title, JFileChooser.DIRECTORIES_ONLY)?.let(then)
    }

    actual fun pickFile(title: String, extension: String?, then: (File) -> Unit) {
        chooser(title, JFileChooser.FILES_ONLY, extension?.let { FileNameExtensionFilter(it, it) })?.let(then)
    }

    actual fun saveText(title: String, name: String, text: String, said: (String) -> Unit) {
        val c = JFileChooser().apply { dialogTitle = title; selectedFile = File(name) }
        if (c.showSaveDialog(null) != JFileChooser.APPROVE_OPTION) return
        said(runCatching { c.selectedFile.writeText(text) }.fold({ "Saved to ${c.selectedFile.path}" }, { "Could not save: ${it.message}" }))
    }

    actual fun copy(text: String) {
        Toolkit.getDefaultToolkit().systemClipboard.setContents(StringSelection(text), null)
    }

    actual fun browse(address: String): Boolean = runCatching {
        Desktop.isDesktopSupported() && Desktop.getDesktop().isSupported(Desktop.Action.BROWSE) && true.also { Desktop.getDesktop().browse(URI(address)) }
    }.getOrDefault(false)

    actual val showsAs: String = "Show the folder"

    actual fun show(folder: File) {
        runCatching { Desktop.getDesktop().open(folder) }
    }

    private fun chooser(title: String, mode: Int, filter: FileNameExtensionFilter? = null): File? {
        val c = JFileChooser(File(System.getProperty("user.home"))).apply {
            dialogTitle = title
            fileSelectionMode = mode
            if (filter != null) fileFilter = filter
        }
        return if (c.showOpenDialog(null) == JFileChooser.APPROVE_OPTION) c.selectedFile else null
    }
}
