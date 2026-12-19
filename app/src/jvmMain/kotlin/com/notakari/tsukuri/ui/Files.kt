package com.notakari.tsukuri.ui

import java.awt.Toolkit
import java.awt.datatransfer.StringSelection
import java.io.File
import javax.swing.JFileChooser
import javax.swing.UIManager
import javax.swing.filechooser.FileNameExtensionFilter

// System dialogs and the clipboard.
object Files {
    init {
        UIManager.setLookAndFeel(UIManager.getSystemLookAndFeelClassName())
    }

    fun pickFolder(title: String): File? = chooser(title, JFileChooser.DIRECTORIES_ONLY)

    // A null extension shows every file, for programs on Mac and Linux, which have none.
    fun pickFile(title: String, extension: String?): File? = chooser(title, JFileChooser.FILES_ONLY, extension?.let { FileNameExtensionFilter(it, it) })

    fun pickSourceFile(): File? = chooser("Open a source file", JFileChooser.FILES_ONLY, FileNameExtensionFilter("JavaScript", "js"))

    fun saveAs(title: String, name: String): File? {
        val c = JFileChooser().apply { dialogTitle = title; selectedFile = File(name) }
        return if (c.showSaveDialog(null) == JFileChooser.APPROVE_OPTION) c.selectedFile else null
    }

    fun copy(text: String) {
        Toolkit.getDefaultToolkit().systemClipboard.setContents(StringSelection(text), null)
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
