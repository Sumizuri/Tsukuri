package com.notakari.tsukuri.ui

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.provider.DocumentsContract
import android.provider.OpenableColumns
import androidx.activity.ComponentActivity
import androidx.activity.result.contract.ActivityResultContracts
import androidx.core.content.FileProvider
import androidx.lifecycle.lifecycleScope
import com.notakari.tsukuri.core.AndroidSystem
import com.notakari.tsukuri.core.Platform
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream

// The pickers of Android, which belong to the open window. Android gives no plain folders, so what is picked is copied into the app's own folder.
class FileDialogs(private val activity: ComponentActivity) {
    private var folder: ((File) -> Unit)? = null
    private var file: ((File) -> Unit)? = null
    private var saving: Pair<String, (String) -> Unit>? = null

    private val folders = activity.registerForActivityResult(ActivityResultContracts.OpenDocumentTree()) { uri ->
        val then = folder ?: return@registerForActivityResult
        folder = null
        if (uri != null) copyThen(then) { copyFolder(uri) }
    }
    private val files = activity.registerForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        val then = file ?: return@registerForActivityResult
        file = null
        if (uri != null) copyThen(then) { copyFile(uri) }
    }
    private val saves = activity.registerForActivityResult(ActivityResultContracts.CreateDocument("application/octet-stream")) { uri ->
        val (text, said) = saving ?: return@registerForActivityResult
        saving = null
        if (uri == null) return@registerForActivityResult
        activity.lifecycleScope.launch {
            val result = withContext(Dispatchers.IO) {
                runCatching { requireNotNull(activity.contentResolver.openOutputStream(uri, "wt")) { "the file could not be opened" }.use { it.write(text.toByteArray()) } }
            }
            said(result.fold({ "Saved ${nameOf(uri)}" }, { "Could not save: ${it.message}" }))
        }
    }

    fun use() {
        current = this
    }

    fun drop() {
        if (current === this) current = null
    }

    fun pickFolder(then: (File) -> Unit) {
        folder = then
        folders.launch(null)
    }

    fun pickFile(then: (File) -> Unit) {
        file = then
        files.launch(arrayOf("*/*"))
    }

    fun save(name: String, text: String, said: (String) -> Unit) {
        saving = text to said
        saves.launch(name)
    }

    fun share(folder: File) {
        activity.lifecycleScope.launch {
            val zip = withContext(Dispatchers.IO) { zip(folder) }
            val uri = FileProvider.getUriForFile(activity, "${activity.packageName}.files", zip)
            val send = Intent(Intent.ACTION_SEND).setType("application/zip").putExtra(Intent.EXTRA_STREAM, uri).addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
            activity.startActivity(Intent.createChooser(send, "Share ${folder.name}"))
        }
    }

    private fun copyThen(then: (File) -> Unit, copy: suspend () -> File?) {
        copied.value = 0
        activity.lifecycleScope.launch {
            val got = try {
                withContext(Dispatchers.IO) { runCatching { copy() }.getOrNull() }
            } finally {
                copied.value = null
            }
            got?.let(then)
        }
    }

    private fun nameOf(uri: Uri): String = activity.contentResolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)?.use { rows ->
        if (rows.moveToFirst()) rows.getString(0) else null
    } ?: "file"

    // A name from another app is never trusted as a path.
    private fun safe(name: String): String = name.replace(Regex("[\\\\/:*?\"<>|\\p{Cntrl}]"), "_").trim('.', ' ').ifEmpty { "file" }

    private fun fresh(parent: File, name: String): File = generateSequence(1) { it + 1 }.map { n -> File(parent, if (n == 1) name else "$name-$n") }.first { !it.exists() }

    private fun copyFile(uri: Uri): File? {
        val name = safe(nameOf(uri))
        val place = fresh(Platform.workspace, name.substringBeforeLast('.')).apply { mkdirs() }
        val out = File(place, name)
        activity.contentResolver.openInputStream(uri)?.use { from -> out.outputStream().use(from::copyTo) } ?: return null
        return out
    }

    // Android answers each file slowly but many at once, so several folders are read side by side.
    private suspend fun copyFolder(tree: Uri): File {
        val root = DocumentsContract.getTreeDocumentId(tree)
        val place = fresh(Platform.workspace, safe(root.substringAfterLast(':').substringAfterLast('/')))
        withContext(Dispatchers.IO.limitedParallelism(8)) { copyInto(tree, root, place) }
        return place
    }

    private fun CoroutineScope.copyInto(tree: Uri, id: String, place: File) {
        place.mkdirs()
        val columns = arrayOf(DocumentsContract.Document.COLUMN_DOCUMENT_ID, DocumentsContract.Document.COLUMN_DISPLAY_NAME, DocumentsContract.Document.COLUMN_MIME_TYPE)
        activity.contentResolver.query(DocumentsContract.buildChildDocumentsUriUsingTree(tree, id), columns, null, null, null)?.use { rows ->
            while (rows.moveToNext()) {
                val child = rows.getString(0)
                val name = safe(rows.getString(1) ?: continue)
                val folder = rows.getString(2) == DocumentsContract.Document.MIME_TYPE_DIR
                if (name == "node_modules") continue
                launch {
                    if (folder) return@launch copyInto(tree, child, File(place, name))
                    activity.contentResolver.openInputStream(DocumentsContract.buildDocumentUriUsingTree(tree, child))?.use { from -> File(place, name).outputStream().use(from::copyTo) }
                    copied.update { (it ?: 0) + 1 }
                }
            }
        }
    }

    private fun zip(folder: File): File {
        val place = File(activity.cacheDir, "shared").apply { deleteRecursively(); mkdirs() }
        val out = File(place, "${folder.name}.zip")
        ZipOutputStream(out.outputStream().buffered()).use { zip ->
            folder.walkTopDown().filter { it.isFile }.forEach { file ->
                zip.putNextEntry(ZipEntry("${folder.name}/${file.relativeTo(folder).invariantSeparatorsPath}"))
                file.inputStream().use { it.copyTo(zip) }
                zip.closeEntry()
            }
        }
        return out
    }

    companion object {
        internal var current: FileDialogs? = null
            private set

        // How many files are copied so far while a pick is being taken in, or null.
        val copied = MutableStateFlow<Int?>(null)
    }
}

actual object Files {
    actual fun pickFolder(title: String, then: (File) -> Unit) {
        FileDialogs.current?.pickFolder(then)
    }

    actual fun pickFile(title: String, extension: String?, then: (File) -> Unit) {
        FileDialogs.current?.pickFile(then)
    }

    actual fun saveText(title: String, name: String, text: String, said: (String) -> Unit) {
        FileDialogs.current?.save(name, text, said)
    }

    actual fun copy(text: String) {
        val board = AndroidSystem.app.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
        board.setPrimaryClip(ClipData.newPlainText("Tsukuri", text))
    }

    actual fun browse(address: String): Boolean = runCatching {
        AndroidSystem.app.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(address)).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
    }.isSuccess

    actual val showsAs: String = "Share as a zip"

    actual fun show(folder: File) {
        if (folder.isDirectory) FileDialogs.current?.share(folder)
    }
}
