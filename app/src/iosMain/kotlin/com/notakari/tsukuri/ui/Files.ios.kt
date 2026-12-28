package com.notakari.tsukuri.ui

import com.notakari.hashiri.files.*
import com.notakari.tsukuri.core.Shelves
import com.notakari.tsukuri.system.Background
import kotlinx.cinterop.ExperimentalForeignApi
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import platform.CoreGraphics.CGRectGetMidX
import platform.CoreGraphics.CGRectGetMidY
import platform.CoreGraphics.CGRectMake
import platform.Foundation.NSFileCoordinator
import platform.Foundation.NSFileCoordinatorReadingForUploading
import platform.Foundation.NSTemporaryDirectory
import platform.Foundation.NSURL
import platform.UIKit.UIActivityViewController
import platform.UIKit.UIApplication
import platform.UIKit.UIDocumentPickerDelegateProtocol
import platform.UIKit.UIDocumentPickerViewController
import platform.UIKit.UIPasteboard
import platform.UIKit.UIViewController
import platform.UIKit.UIWindow
import platform.UIKit.UIWindowScene
import platform.UIKit.popoverPresentationController
import platform.UniformTypeIdentifiers.UTTypeFolder
import platform.UniformTypeIdentifiers.UTTypeItem
import platform.darwin.NSObject

// A picked place belongs to another app, so what is picked is copied into the folder of Tsukuri.
@OptIn(ExperimentalForeignApi::class)
actual object Files {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main)

    // The picker only borrows what listens to it, so it is held here while it is open.
    private var listener: Picked? = null

    actual fun pickFolder(title: String, then: (File) -> Unit) =
        pick(UIDocumentPickerViewController(forOpeningContentTypes = listOf(UTTypeFolder))) { url -> take(url, then) { copyFolder(it) } }

    actual fun pickFile(title: String, extension: String?, then: (File) -> Unit) =
        pick(UIDocumentPickerViewController(forOpeningContentTypes = listOf(UTTypeItem), asCopy = true)) { url -> take(url, then) { copyFile(it) } }

    actual fun saveText(title: String, name: String, text: String, said: (String) -> Unit) {
        val made = runCatching { File(room("save"), name).also { it.writeText(text) } }.getOrElse { return said("Could not save: ${it.message}") }
        pick(UIDocumentPickerViewController(forExportingURLs = listOf(NSURL.fileURLWithPath(made.absolutePath)), asCopy = true)) { said("Saved $name") }
    }

    actual fun copy(text: String) {
        UIPasteboard.generalPasteboard.string = text
    }

    actual fun browse(address: String): Boolean {
        val url = NSURL.URLWithString(address) ?: return false
        UIApplication.sharedApplication.openURL(url, emptyMap<Any?, Any>(), null)
        return true
    }

    actual val showsAs: String = "Share as a zip"

    actual fun show(folder: File) {
        if (!folder.isDirectory) return
        scope.launch {
            val zip = withContext(Background) { runCatching { zipped(folder) }.getOrNull() } ?: return@launch
            val top = front() ?: return@launch
            val sheet = UIActivityViewController(listOf(NSURL.fileURLWithPath(zip.absolutePath)), null)
            // On iPad the sheet has to point at something.
            sheet.popoverPresentationController?.let { arrow ->
                arrow.sourceView = top.view
                arrow.sourceRect = CGRectMake(CGRectGetMidX(top.view.bounds), CGRectGetMidY(top.view.bounds), 1.0, 1.0)
            }
            top.presentViewController(sheet, true, null)
        }
    }

    private fun pick(picker: UIDocumentPickerViewController, then: (NSURL) -> Unit) {
        val top = front() ?: return
        listener = Picked { url ->
            listener = null
            url?.let(then)
        }
        picker.delegate = listener
        top.presentViewController(picker, true, null)
    }

    private fun front(): UIViewController? {
        val window = UIApplication.sharedApplication.connectedScenes.firstNotNullOfOrNull { (it as? UIWindowScene)?.windows?.firstOrNull() as? UIWindow }
        return generateSequence(window?.rootViewController) { it.presentedViewController }.lastOrNull()
    }

    private fun take(url: NSURL, then: (File) -> Unit, copy: (File) -> File) {
        filesCopied.value = 0
        scope.launch {
            val got = withContext(Background) {
                val opened = url.startAccessingSecurityScopedResource()
                try {
                    runCatching { copy(File(requireNotNull(url.path))) }.getOrNull()
                } finally {
                    if (opened) url.stopAccessingSecurityScopedResource()
                    filesCopied.value = null
                }
            }
            got?.let(then)
        }
    }

    private fun copyFile(from: File): File = Shelves.landing(from.name).also { it.writeBytes(from.readBytes()) }

    private fun copyFolder(from: File): File {
        val place = Shelves.landingFolder(from.name)
        var count = 0
        for (file in from.walkTopDown { it.name != "node_modules" }) {
            val to = File(place, file.relativeTo(from).invariantSeparatorsPath)
            if (file.isDirectory) {
                to.mkdirs()
            } else {
                to.writeBytes(file.readBytes())
                filesCopied.value = ++count
            }
        }
        return Shelves.settle(place)
    }

    private fun room(name: String): File = File("${NSTemporaryDirectory()}/$name").apply { deleteRecursively(); mkdirs() }

    // The system packs a folder by itself when it is read to be sent away, and takes the zip back right after.
    private fun zipped(folder: File): File? {
        val out = File(room("shared"), "${folder.name}.zip")
        NSFileCoordinator(filePresenter = null).coordinateReadingItemAtURL(NSURL.fileURLWithPath(folder.absolutePath, true), NSFileCoordinatorReadingForUploading, null) { zip ->
            zip?.path?.let { out.writeBytes(File(it).readBytes()) }
        }
        return out.takeIf { it.isFile }
    }
}

private class Picked(private val answer: (NSURL?) -> Unit) : NSObject(), UIDocumentPickerDelegateProtocol {
    override fun documentPicker(controller: UIDocumentPickerViewController, didPickDocumentsAtURLs: List<*>) = answer(didPickDocumentsAtURLs.firstOrNull() as? NSURL)

    override fun documentPickerWasCancelled(controller: UIDocumentPickerViewController) = answer(null)
}
