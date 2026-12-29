package dev.anyplay.webview

import android.content.Context
import android.net.Uri
import android.provider.DocumentsContract as Docs
import android.provider.DocumentsContract.Document as Col
import java.io.IOException
import java.security.MessageDigest

internal const val STORAGE = "com.android.externalstorage.documents"
internal fun document(id: String) = Docs.buildDocumentUri(STORAGE,id)
internal fun treeId(tree: Uri): String {
    require(tree.authority == STORAGE) { "Choose a folder on device storage, SD or USB." }
    return Docs.getTreeDocumentId(tree)
}

internal class LibraryFiles(private val context: Context, private val keys: Map<String,String>, private val cancelled: () -> Boolean,
                            private val update: (String,Int) -> Unit) {
    private val resolver = context.contentResolver
    private val history = context.getSharedPreferences("resume",0)
    private val library = context.getSharedPreferences("library",0)
    private fun checkActive() {
        if (cancelled()) throw InterruptedException()
    }
    private data class Node(val uri: Uri, val name: String, val mime: String, val size: Long?) {
        val id get() = Docs.getDocumentId(uri)
        val directory get() = mime == Col.MIME_TYPE_DIR
    }
    private fun read(uri: Uri, children: Boolean = false): List<Node> {
        val id = Docs.getDocumentId(uri)
        val target = if (children) Docs.buildChildDocumentsUriUsingTree(uri,id) else uri
        return resolver.query(target,arrayOf(Col.COLUMN_DOCUMENT_ID,Col.COLUMN_DISPLAY_NAME,
            Col.COLUMN_MIME_TYPE,Col.COLUMN_SIZE),null,null,null)?.use { c ->
            buildList {
                while (c.moveToNext()) {
                    val key = c.getString(0)
                    require(if (children) key != id && key.inside(id) else key == id)
                    add(Node(Docs.buildDocumentUriUsingTree(uri,key),c.getString(1),c.getString(2),
                        if (c.isNull(3)) null else c.getLong(3)))
                }
            }
        } ?: throw IOException("Cannot read folder")
    }
    private fun remove(file: Node) {
        check(!file.directory) // Never issue a recursive delete during a transfer.
        check(Docs.deleteDocument(resolver,file.uri)) { "Could not remove ${file.name}" }
    }
    private fun migrate(from: String, to: String?) {
        val edit = history.edit()
        val pins = library.getStringSet("pins",null).orEmpty().toMutableSet()
        val map = if (from in keys) emptySet() else keys.keys
        for (id in map + pins + from) {
            if (!id.inside(from)) continue
            val next = to?.plus(id.removePrefix(from))
            if (pins.remove(id) && next != null) pins.add(next)
            val key = keys[id] ?: continue
            if (next != null) {
                edit.putString("moved:$next",key)
            } else {
                edit.remove(key).remove("seen:$key").remove("played:$key")
                if (history.getString("lastLocal",null) == key) edit.remove("lastLocal")
            }

        }
        edit.apply()
        library.edit().putStringSet("pins",pins).apply()
    }
    private fun stream(source: Uri, target: Uri? = null, size: Long?, title: String): Pair<Long,List<Byte>> {
        val hash = MessageDigest.getInstance("SHA-256")
        var bytes = 0L
        resolver.openInputStream(source)!!.use { input ->
            (target?.let { requireNotNull(resolver.openOutputStream(it,"w")) }).use { output ->
                val buf = ByteArray(128 * 1024)
                while (true) {
                    checkActive()
                    val length = input.read(buf)
                    if (length < 0) break
                    output?.write(buf,0,length)
                    hash.update(buf,0,length)
                    bytes += length
                    if (size != null && size > 0) update(title,(bytes * 100 / size).toInt().coerceIn(0,100))
                }
            }
        }
        return bytes to hash.digest().toList()
    }

    private var skipped = 0
    private fun transfer(src: Node, parent: Node, move: Boolean, conflict: String): Boolean {
        checkActive()
        update(src.name,-1)
        require(validLeaf(src.name)) { "Unsupported name in this folder" }
        val listing = read(parent.uri,true)
        val old = listing.find { it.name.equals(src.name,true) }
        require(old?.id != src.id || (!move && conflict == "Keep both")) { "Choose a different destination" }
        if (old != null && conflict == "Skip") { skipped++; return false }
        val name = if (old != null && conflict == "Keep both") alternative(src.name,listing.map { it.name }.toSet()) else src.name
        val replace = old != null && conflict == "Replace"
        if (replace) require(old!!.directory == src.directory) { "File and folder names conflict" }
        fun create(label: String): Node {
            val uri = Docs.createDocument(resolver,parent.uri,src.mime,label) ?: throw IOException("Cannot create $label")
            require(Docs.getDocumentId(uri) != src.id && listing.none { it.id == Docs.getDocumentId(uri) })
            return read(uri).single()
        }
        if (move && old == null && src.id.substringBefore(':') == parent.id.substringBefore(':') &&
            src.id.contains('/') && src.id.substringBeforeLast('/').inside(treeId(src.uri))) {
            // A parent grant allows an atomic provider move on the same volume.
            val from = Docs.buildDocumentUriUsingTree(src.uri,src.id.substringBeforeLast('/'))
            val moved = Docs.moveDocument(resolver,src.uri,from,parent.uri)
                ?: throw IOException("Move failed. Check folder access.")
            migrate(src.id,Docs.getDocumentId(moved))
            return true
        }
        if (src.directory) {
            val dest = if (replace) old!! else create(name)
            var complete = true
            for (child in read(src.uri,true)) {
                if (!transfer(child,dest,move,conflict)) complete = false
            }
            // The framework has no atomic empty-directory delete. Leave empty source directories.
            return complete
        }
        var out = create(if (replace) alternative(name,listing.map { it.name }.toSet()) else name)
        try {
            val written = stream(src.uri,out.uri,src.size,src.name)
            check(src.size == null || written.first == src.size) { "Source size changed" }
            check(stream(out.uri,size=written.first,title="Verifying ${src.name}") == written) { "Copy verification failed" }
            checkActive()
        } catch (e: Exception) {
            runCatching { remove(out) }
            throw e
        }
        if (replace) {
            remove(old!!)
            migrate(old.id,null)
            val renamed = Docs.renameDocument(resolver,out.uri,name) ?: throw IOException("Copy kept as ${out.name}")
            out = read(renamed).single()
        }
        if (move) {
            checkActive()
            remove(src)
            migrate(src.id,out.id)
        }
        return true
    }

    fun run(ids: List<String>, trees: List<Uri>, destination: Uri?, action: String, option: String, subs: Boolean): Int {
        val dest = destination?.let { read(Docs.buildDocumentUriUsingTree(it,treeId(it))).single() }
        val pending = linkedMapOf<String,Node>()
        for (id in rootsOnly(ids)) {
            checkActive()
            require(!id.endsWith(':')) { "Select a folder below the storage root" }
            val tree = trees.first { id.inside(treeId(it)) }
            val file = read(Docs.buildDocumentUriUsingTree(tree,id)).single()
            check(file.directory == (id !in keys)) { "Library changed. Refresh and select again." }
            pending[id] = file
            if (subs && !file.directory) {
                val parent = id.substringBeforeLast('/',id.substringBefore(':') + ":")
                read(Docs.buildDocumentUriUsingTree(tree,parent),true).filter {
                    !it.directory && subtitleFor(file.name,it.name)
                }.forEach { pending[it.id] = it }
            }
        }
        require(dest == null || pending.keys.none { dest.id.lowercase().inside(it.lowercase()) }) {
            "Cannot paste a folder into itself"
        }
        if (dest != null && option == "Replace") {
            val targets = pending.values.map { it.name.lowercase() }
            require(targets.distinct().size == targets.size) { "Duplicate source names. Choose Keep both." }
            require(pending.keys.none { it.substringBeforeLast('/',"").equals(dest.id,true) }) {
                "Cannot replace a source file"
            }
        }
        for ((index,file) in pending.values.withIndex()) {
            checkActive()
            update("${index+1} of ${pending.size} · ${file.name}",-1)
            when (action) {
                "Delete" -> {
                    check(Docs.deleteDocument(resolver,file.uri)) { "Delete failed" }
                    migrate(file.id,null)
                }
                "Rename" -> {
                    require(validLeaf(option) && pending.size == 1)
                    val uri = Docs.renameDocument(resolver,file.uri,option) ?: throw IOException("Rename failed")
                    migrate(file.id,Docs.getDocumentId(uri))
                }
                "Cut","Copy" -> transfer(file,requireNotNull(dest),action == "Cut",option)
                else -> error("Unknown operation")
            }
        }
        return skipped
    }
}
