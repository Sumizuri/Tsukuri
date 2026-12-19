package com.notakari.tsukuri.core

import com.notakari.hashiri.repo.IndexEdit
import com.notakari.hashiri.repo.LocalSource
import com.notakari.hashiri.repo.RepoFolder
import java.awt.Desktop
import java.io.File

// Changes to the source files of a repository folder on disk.
object SourceFiles {
    val backups: File get() = File(AppPaths.root, "backups").apply { mkdirs() }

    fun canTrash(): Boolean = Trash.available()

    // Moves the source folder to the trash and takes its entry out of versioning.json, keeping a copy of the old index.
    fun delete(repo: RepoFolder, source: LocalSource): String {
        val folder = source.folder?.takeIf { it.isDirectory && it != repo.root && it.name == source.entry.id && it.startsWith(repo.root) }
        val text = repo.indexFile.readText()
        val edited = IndexEdit.remove(text, source.entry.id)
        if (folder != null) {
            check(canTrash()) { "This system has no ${Trash.name} that Tsukuri can use, so nothing was deleted" }
            check(Trash.move(folder)) { "Could not move ${folder.path} to the ${Trash.name}" }
        }
        if (edited != null) {
            File(backups, "${repo.root.name}-${System.currentTimeMillis()}-versioning.json").writeText(text)
            repo.indexFile.writeText(edited)
        }
        return when {
            folder != null && edited != null -> "Moved ${folder.name} to the ${Trash.name} and took it out of versioning.json"
            folder != null -> "Moved ${folder.name} to the ${Trash.name}. versioning.json did not list it"
            edited != null -> "Took ${source.entry.id} out of versioning.json. It had no folder"
            else -> "Nothing to delete for ${source.entry.id}"
        }
    }

    fun showFolder(source: LocalSource) {
        val folder = source.folder ?: return
        try {
            Desktop.getDesktop().open(folder)
        } catch (_: Exception) {
        }
    }
}
