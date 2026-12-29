package dev.anyplay.webview

import android.app.Activity
import android.content.Context
import android.content.Intent
import android.media.MediaMetadataRetriever as Metadata
import android.net.Uri
import android.provider.DocumentsContract as Docs
import android.provider.DocumentsContract.Document as Doc
import android.webkit.MimeTypeMap
import java.io.File
import java.util.UUID

internal class LibrarySources(private val context: Context) {
    private val prefs = context.getSharedPreferences("video-sources",0)
    private val resolver = context.contentResolver
    val roots get() = prefs.getStringSet("roots",null).orEmpty().sorted()
    fun volumes(): Map<String,String> = runCatching {
        context.getSystemService(android.os.storage.StorageManager::class.java).storageVolumes
            .filter { !it.isPrimary && it.uuid!=null }.associate {
                it.uuid!!.lowercase() to it.getDescription(context).replace('/', ' ')
            }
    }.getOrDefault(emptyMap())

    fun path(tree:Uri, volumes:Map<String,String> = volumes()):String {
        val id=Docs.getTreeDocumentId(tree)
        val provider=tree.authority.orEmpty()
        if (provider=="com.android.externalstorage.documents") {
            return (volumeName(id.substringBefore(':'),volumes)+"/"+id.substringAfter(':',"")).trimEnd('/')
        }
        if (provider.contains("termux")) return "Termux/" + when {
            "/home/" in id -> "home/"+id.substringAfter("/home/").trim('/')
            else -> id.trimEnd('/').substringAfterLast('/').ifBlank { "home" }
        }
        return provider+"/"+id.trimEnd('/').substringAfterLast('/').ifBlank { "Home" }
    }
    fun label(root:String) = path(Uri.parse(root))

    fun observe(observer:android.database.ContentObserver, indexed:Boolean, enabled:Boolean) {
        runCatching { resolver.unregisterContentObserver(observer) }
        if (!enabled) return
        if (indexed) resolver.registerContentObserver(android.provider.MediaStore.Video.Media.EXTERNAL_CONTENT_URI,true,observer)
        for (root in roots) {
            val tree=Uri.parse(root)
            val id=Docs.getTreeDocumentId(tree)
            // Providers may notify either the grant URI or the canonical children endpoint.
            for (uri in listOf(tree,Docs.buildDocumentUri(tree.authority!!,id))) {
                runCatching { resolver.registerContentObserver(uri,true,observer) }
            }
        }
    }
    fun pick(host: Activity) {
        host.startActivityForResult(Intent(Intent.ACTION_OPEN_DOCUMENT_TREE)
            .addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_GRANT_PERSISTABLE_URI_PERMISSION), REQUEST)
    }
    fun add(uri: Uri) {
        require(uri.scheme == "content" && Docs.isTreeUri(uri))
        val existing = resolver.persistedUriPermissions.any { it.uri == uri && it.isReadPermission }
        resolver.takePersistableUriPermission(uri,Intent.FLAG_GRANT_READ_URI_PERMISSION)
        val edit = prefs.edit().putStringSet("roots",roots.toSet() + uri.toString())
        if (!existing) edit.putBoolean("owned:$uri",true)
        edit.apply()
    }
    fun shareGrant(uri: Uri) {
        prefs.edit().remove("owned:$uri").apply()
    }
    fun remove(root: String) {
        // Preserve existing grants shared with subtitle folders and file operations.
        val uri = Uri.parse(root)
        if (prefs.getBoolean("owned:$root",false) && resolver.persistedUriPermissions.none { it.uri==uri && it.isWritePermission } &&
            listOf("library","subtitles","mpv-folders").none { context.getSharedPreferences(it,0).all.values.any { v -> v.toString().contains(root) } })
            runCatching { resolver.releasePersistableUriPermission(uri,Intent.FLAG_GRANT_READ_URI_PERMISSION) }
        prefs.edit().putStringSet("roots",roots.toSet()-root).remove("owned:$root").remove(root).apply()
    }
    fun status(root: String) = prefs.getString(root,"Waiting for scan").orEmpty()
    fun report(root: String, message: String) {
        if (root in roots) prefs.edit().putString(root,message).apply()
    }
    companion object {
        const val REQUEST = 104
        fun volumeName(key:String,volumes:Map<String,String>):String {
            if (key=="primary" || key=="external_primary") return "Internal storage"
            return volumes[key.lowercase()]?.takeIf { name -> name.isNotBlank() &&
                volumes.values.count { it==name }==1 && name!="Internal storage" } ?: key
        }
    }
}

internal fun isLibraryVideo(name: String, mime: String = "") =
    mime.startsWith("video/") || MimeTypeMap.getSingleton().getMimeTypeFromExtension(
        name.substringAfterLast('.',"").lowercase())?.startsWith("video/") == true ||
        name.substringAfterLast('.',"").lowercase() in setOf("mkv","webm","mp4","avi","mov","m4v","ts","flv","wmv")

/** Owned by the single library indexing worker. No supplemental media is published to MediaStore. */
internal class LibraryScanner(private val context: Context, private val storageRoots: () -> List<File> = {
    context.getExternalFilesDirs(null).filterNotNull().map {
        File(it.path.substringBefore("/Android/data/"))
    }.distinct()
}) {
    private val prefs = context.getSharedPreferences("library",0)
    private val sources = LibrarySources(context)
    private val cache = mutableMapOf<String,LibraryEntry>()
    private data class Node(val id:String,val name:String,val mime:String,val size:Long,val date:Long)
    private fun children(tree: Uri,id: String): List<Node> {
        val uri = Docs.buildChildDocumentsUriUsingTree(tree,id)
        val columns = arrayOf(Doc.COLUMN_DOCUMENT_ID,Doc.COLUMN_DISPLAY_NAME,Doc.COLUMN_MIME_TYPE,Doc.COLUMN_SIZE,Doc.COLUMN_LAST_MODIFIED)
        return checkNotNull(context.contentResolver.query(uri,columns,null,null,null)).use { c ->
            buildList {
                while (c.moveToNext()) {
                    val name = c.getString(1) ?: continue
                    if (name in listOf(".","..") || '/' in name) continue
                    add(Node(c.getString(0) ?: continue,name,c.getString(2).orEmpty(),c.getLong(3),c.getLong(4)/1000))
                }
            }
        }
    }

    private fun read(uri: Uri, key: String, path: String, node: Node): LibraryEntry {
        val saved = cache[key]
        if (saved != null && saved.added==node.date && saved.bytes==node.size && saved.duration>0 &&
            saved.sourceUri==uri.toString() && saved.path==path && saved.name==node.name) return saved
        var width = 0
        var height = 0
        var rotation = 0
        var length = 0L
        runCatching {
            val reader = Metadata()
            try {
                reader.setDataSource(context,uri)
                length = reader.extractMetadata(Metadata.METADATA_KEY_DURATION)?.toLongOrNull() ?: 0L
                fun number(k:Int) = reader.extractMetadata(k)?.toIntOrNull() ?: 0
                width = number(Metadata.METADATA_KEY_VIDEO_WIDTH)
                height = number(Metadata.METADATA_KEY_VIDEO_HEIGHT)
                rotation = number(Metadata.METADATA_KEY_VIDEO_ROTATION)
            } finally { reader.release() }
        }
        val id = UUID.nameUUIDFromBytes(key.toByteArray()).leastSignificantBits or Long.MIN_VALUE
        return LibraryEntry(id,node.name,path,length,node.date,node.size,shape=videoShape(width,height,rotation),
            documentId=key,aspect=displayAspect(width,height,rotation),sourceUri=uri.toString()).also { cache[key]=it }
    }

    fun supplement(rows: MutableList<LibraryEntry>, volumes: Map<String,String>, local: Boolean, temporary: Uri? = null, stale: () -> Boolean) {
        val hidden = prefs.getBoolean("hidden",false)
        val privateMedia = temporary != null || prefs.getBoolean("nomedia",false)
        val seen = rows.mapTo(hashSetOf()) { it.documentId }
        val blocked = mutableSetOf<String>()

        for (root in temporary?.let { listOf(it.toString()) } ?: sources.roots) {
            if (stale()) return
            val tree = Uri.parse(root)
            val external = tree.authority=="com.android.externalstorage.documents"
            val rootId = Docs.getTreeDocumentId(tree)
            val start = sources.path(tree,volumes)
            val pending = ArrayDeque<Pair<String,String>>()
            pending.add(rootId to start)
            val visited = hashSetOf<String>()
            var count = 0
            var failed = false
            while (pending.isNotEmpty()) {
                if (stale()) return
                val (id,path) = pending.removeFirst()
                if (!visited.add(id) || (temporary == null && !hidden && path.contains("/."))) continue
                val nodes = try { children(tree,id) } catch (_: Exception) { failed=true; continue }
                if (!privateMedia && nodes.any { it.name==".nomedia" }) { blocked.add(path); continue }
                for (node in nodes) {
                    if (stale()) return
                    if (!hidden && node.name.startsWith('.')) continue
                    if (node.mime==Doc.MIME_TYPE_DIR) {
                        if (path.count { it=='/' } < 96) pending.add(node.id to "$path/${node.name}")
                    } else if (isLibraryVideo(node.name,node.mime)) {
                        val key = if (external) node.id else "saf-${tree.authority}:" + Uri.encode(node.id)
                        count++
                        if (seen.add(key)) rows.add(read(Docs.buildDocumentUriUsingTree(tree,node.id),key,path,node))
                    }
                }
            }
            if (temporary == null) sources.report(root,if (failed) "Some folders unavailable · Check access" else "$count videos")
        }
        // Supplement indexed results only in readable storage, with explicit opt-in.
        if (temporary == null && local && (hidden || privateMedia)) {
            for (root in storageRoots()) {
                val key = if (root==android.os.Environment.getExternalStorageDirectory()) "primary" else root.name
                val pending = ArrayDeque<Pair<File,Boolean>>()
                pending.add(root to false)
                while (pending.isNotEmpty()) {
                    if (stale()) return
                    val (dir,inherited) = pending.removeLast()
                    val path = (LibrarySources.volumeName(key,volumes)+"/"+dir.relativeTo(root).path).trimEnd('/')
                    val marked = File(dir,".nomedia").exists()
                    if (marked && !privateMedia) { blocked.add(path); continue }
                    val extra = inherited || marked || dir.isHidden
                    for (file in dir.listFiles().orEmpty()) {
                        if (stale()) return
                        if ((!hidden && file.isHidden) || java.nio.file.Files.isSymbolicLink(file.toPath())) continue
                        if (file.isDirectory) {
                            // Android/media can contain user videos. Skip private app directories.
                            if (dir != File(root,"Android") || file.name == "media") pending.add(file to extra)
                        } else if ((extra || file.isHidden || (privateMedia && android.os.Build.VERSION.SDK_INT >= 30)) && file.canRead() && isLibraryVideo(file.name)) {
                            val doc = key+":"+file.relativeTo(root).path
                            if (seen.add(doc)) rows.add(read(Uri.fromFile(file),doc,path,Node(doc,file.name,"",file.length(),file.lastModified()/1000)))
                        }
                    }
                }
            }
        }
        if (blocked.isNotEmpty()) rows.removeAll { row -> blocked.any { row.path.inside(it) } }
        cache.keys.retainAll(rows.filter { it.sourceUri!=null }.mapTo(hashSetOf()) { it.documentId })
    }
}
