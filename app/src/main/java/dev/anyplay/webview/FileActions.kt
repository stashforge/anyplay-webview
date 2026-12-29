package dev.anyplay.webview

import android.app.Activity
import android.content.*
import android.net.Uri
import android.os.Build
import android.provider.DocumentsContract as Docs
import android.provider.MediaStore
import android.widget.*

internal fun LibraryEntry.mediaUri(): Uri = sourceUri?.let(Uri::parse) ?: ContentUris.withAppendedId(MediaStore.Video.Media.EXTERNAL_CONTENT_URI,id)

internal class FileActions(private val host: Activity, private val finished: () -> Unit) {
    private var pending: FileJob? = null
    private fun message(s: String) = Toast.makeText(host,s,Toast.LENGTH_LONG).show()
    fun start(action: String, entries: List<LibraryEntry>, files: List<LibraryEntry>) {
        if (TransferService.job != null) {
            libraryDialog(host,"File operation in progress").apply {
                confirm("Stop transfer",true) { TransferService.cancelled = true; true }
            }.show()
            return
        }
        val ids = rootsOnly(entries.map { it.documentId })
        if (ids.any { it.isEmpty() || it.endsWith(':') }) return message("Choose items below the storage root")
        val folders = entries.any { it.count > 0 }
        val job = FileJob(ids,emptyList(),null,action,"",false,files.associate { it.documentId to it.mediaUri().toString() })
        when (action) {
            "Delete" -> {
                val title = if (folders) "Delete folders and all contents?" else "Delete ${ids.size} video(s)?"
                libraryDialog(host,title,if (folders)
                    "Permanently removes all selected items, including hidden files, subfolders and non-video files."
                    else "Permanent deletion cannot be undone.").apply {
                    if (!folders && Build.VERSION.SDK_INT >= 30 && files.size <= 2000) {
                        row("Move to trash",R.drawable.lib_trash,true) {
                            runCatching {
                                val request = MediaStore.createTrashRequest(host.contentResolver,files.map { it.mediaUri() },true)
                                host.startIntentSenderForResult(request.intentSender,97,null,0,0,0)
                            }.onFailure { message("Trash unavailable for these files") }
                        }
                    }
                    confirm("Delete permanently",true) { authorize(job); true }
                }.show()
            }
            "Rename" -> {
                val name = entries.single().name
                val (stem,suffix) = renameParts(name,folders)
                libraryDialog(host,"Rename",entries.single().path).prompt(
                    stem,"Rename",suffix = suffix,
                    label = if (folders) "Folder name" else "File name",
                    validate = { when {
                        !validLeaf(it) || !validLeaf(it + suffix) -> "Enter a valid name"
                        it == stem -> "Choose a different name"
                        else -> null
                    } }
                ) { authorize(job.copy(option = it + suffix)) }
            }
            else -> {
                var subtitles = false
                libraryDialog(host,if (action == "Cut") "Move selected items" else "Copy selected items",
                    "Choose a destination or create a folder in Files." +
                    (if (folders) " Includes all files and subfolders." else "") +
                    (if (action == "Cut") " Empty source folders may remain." else "")).apply {
                    if (entries.any { it.count == 0 }) check("Include matching subtitles",false) { subtitles = it }
                    confirm("Choose destination") {
                        pending = job.copy(subs=subtitles)
                        pick(null)
                        true
                    }
                }.show()
            }
        }
    }

    private fun pick(source: String?) {
        val intent = Intent(Intent.ACTION_OPEN_DOCUMENT_TREE).apply {
            if (source != null) putExtra(Docs.EXTRA_INITIAL_URI,document(source))
            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_GRANT_WRITE_URI_PERMISSION)
        }
        runCatching { host.startActivityForResult(intent,if (source == null) 95 else 96) }
            .onFailure { message("No system folder picker available") }
    }

    fun result(code: Int, success: Boolean, uri: Uri?) {
        if (code == 97) { if (success) finished(); return }
        val job = pending ?: return message("Selection expired. Please select the items again.")
        pending = null
        if (!success || uri == null) return
        val id = runCatching { treeId(uri) }.getOrElse { return message("Choose local storage, SD card or USB") }
        if (code == 96) {
            if (!missing(job).first().inside(id)) return message("Access must cover the requested folder")
            authorize(job.copy(sources=job.sources + uri))
        } else {
            val options = arrayOf("Keep both","Skip","Replace")
            libraryDialog(host,"Paste into ${id.substringAfter(':').ifEmpty { id }}","If names match").apply {
                options.forEachIndexed { i,option ->
                    row(option,listOf(R.drawable.lib_copy,R.drawable.ms_skip_next,R.drawable.lib_edit)[i]) {
                        val replace = option == "Replace"
                        libraryDialog(host,if (replace) "Replace matching files?" else "Paste here?",
                            if (replace) "Folders will merge. Existing files with matching names will be permanently replaced."
                            else "$id · $option").apply {
                            confirm(if (replace) "Replace" else "Paste",replace) {
                                authorize(job.copy(destination=uri,option=option))
                                true
                            }
                        }.show()
                    }
                }
            }.show()
        }
    }
    private fun missing(job: FileJob) = job.ids.filter { id -> job.sources.none { id.inside(treeId(it)) } }

    private fun authorize(job: FileJob) {
        val id = missing(job).firstOrNull()
        if (id != null) {
            val folder = if (id in job.history) id.substringBeforeLast('/',id.substringBefore(':')+":") else id
            if (folder.endsWith(':') && Build.VERSION.SDK_INT >= 30) {
                message("Android restricts root folder access. Use Files for this item.")
                return
            }
            libraryDialog(host,"Allow source access","Choose $folder or its parent in Files.").apply {
                confirm("Choose folder") { pending = job; pick(folder); true }
            }.show()
            return
        }
        if (TransferService.job != null) return message("Another transfer is running")
        TransferService.cancelled = false
        TransferService.job = job
        runCatching {
            host.startForegroundService(Intent(host,TransferService::class.java))
        }.onSuccess {
            finished()
            message("Started · Cancel from notifications or the library menu")
        }.onFailure {
            TransferService.job = null
            message("Could not start file operation")
        }
    }
}

internal fun android.app.Activity.shareVideos(uris: List<Uri>) {
    if (uris.isEmpty()) return
    val send = Intent().apply {
        type = "video/*"
        if (uris.size == 1) {
            action = Intent.ACTION_SEND
            putExtra(Intent.EXTRA_STREAM,uris.single())
        } else {
            action = Intent.ACTION_SEND_MULTIPLE
            putParcelableArrayListExtra(Intent.EXTRA_STREAM,ArrayList(uris))
        }
        addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
    }
    runCatching { startActivity(Intent.createChooser(send,"Share video")) }
        .onFailure { android.widget.Toast.makeText(this,"Could not share video",android.widget.Toast.LENGTH_SHORT).show() }
}
