package dev.anyplay.webview.player

import android.content.Context
import android.content.Intent
import android.net.Uri
import android.provider.DocumentsContract as Docs
import java.io.File

internal enum class MpvFolder(val request: Int,val label: String) {
    Config(86,"Configuration folder"), Lua(87,"Lua folder")
}

internal fun folderEntry(folder: MpvFolder, subdir: String, name: String): String? {
    if (subdir.isEmpty() && folder==MpvFolder.Config && name in listOf("mpv.conf","input.conf")) return name
    if (subdir=="script-opts" && name.matches(Regex("[a-zA-Z0-9_-]{1,80}\\.conf"))) return "script-opts/$name"
    if ((subdir=="scripts" || subdir.isEmpty()) && name!="anyplay_skip.lua" &&
        name.matches(Regex("[a-zA-Z0-9_-]{1,80}\\.lua"))) return name
    return null
}

/** A read-only snapshot. Publish it only after the entire tree has been read successfully. */
internal class MpvSnapshot(private val context: Context, val kind: MpvFolder) {
    private val prefs = context.getSharedPreferences("mpv-folders",0)
    private val resolver = context.contentResolver
    val uri get() = prefs.getString(kind.name,null)?.let(Uri::parse)
    val root get() = prefs.getString(kind.name+"Path",null)?.let { File(context.filesDir,it) }
    fun entries(dir: String = "") = root?.resolve(dir)?.listFiles().orEmpty().filter { it.isFile }.map { it.name }
    private fun publish(next: File?, tree: Uri?) {
        val old = root
        val previous = uri
        val permissions = context.getSharedPreferences("mpv-files",0)
        if (old!=null) permissions.edit().apply {
            old.walkTopDown().filter { it.isFile }.forEach { file ->
                val path = file.relativeTo(old).path
                val key = old.name+"/"+path
                val updated = next?.resolve(path)
                if (tree==previous && updated?.isFile==true && permissions.getBoolean(key,false) &&
                    file.readBytes().contentEquals(updated.readBytes())) putBoolean(next.name+"/"+path,true)
                remove(key)
            }
        }.apply()
        prefs.edit().putString(kind.name,tree?.toString()).putString(kind.name+"Path",next?.name).apply()
        if (old!=null && old!=next) old.deleteRecursively()
        if (previous!=null && previous!=tree) release(previous)
    }
    private fun release(tree: Uri) {
        val key = "grant:$tree"
        if (!prefs.getBoolean(key,false) || MpvFolder.values().any { prefs.getString(it.name,null)==tree.toString() }) return
        if (tree.toString() !in dev.anyplay.webview.LibrarySources(context).roots)
            runCatching { resolver.releasePersistableUriPermission(tree,Intent.FLAG_GRANT_READ_URI_PERMISSION) }
        prefs.edit().remove(key).apply()
    }
    fun disconnect() = publish(null,null)
    fun sync(tree: Uri): Int {
        require(tree.scheme=="content" && Docs.isTreeUri(tree))
        val next = File(context.filesDir,"mpv-import-"+java.util.UUID.randomUUID())
        check(next.mkdir())
        var count = 0
        var total = 0
        fun scan(parent: String,dir: String) {
            val children = Docs.buildChildDocumentsUriUsingTree(tree,parent)
            val cols = arrayOf(Docs.Document.COLUMN_DOCUMENT_ID,Docs.Document.COLUMN_DISPLAY_NAME,Docs.Document.COLUMN_MIME_TYPE)
            val dirs = mutableMapOf<String,String>()
            checkNotNull(resolver.query(children,cols,null,null,null)).use { cursor ->
                while (cursor.moveToNext()) {
                    val name = cursor.getString(1) ?: continue
                    val id = cursor.getString(0) ?: continue
                    if (cursor.getString(2)==Docs.Document.MIME_TYPE_DIR) {
                        if (dir.isEmpty() && name in listOf("scripts","script-opts")) dirs[name] = id
                        continue
                    }
                    val path = folderEntry(kind,dir,name) ?: continue
                    require(++count<=128)
                    val out = File(next,path)
                    require(!out.exists())
                    out.parentFile?.mkdirs()
                    checkNotNull(resolver.openInputStream(Docs.buildDocumentUriUsingTree(tree,id))).use { input ->
                        out.outputStream().use { stream ->
                            val buffer = ByteArray(8192)
                            var size = 0
                            while (true) {
                                val n = input.read(buffer)
                                if (n<0) break
                                size += n
                                total += n
                                require(size<=524288 && total<=8388608 && (0 until n).none { buffer[it].toInt()==0 })
                                stream.write(buffer,0,n)
                            }
                        }
                    }
                }
                check(!cursor.extras.getBoolean(Docs.EXTRA_LOADING))
            }
            dirs.forEach { (name,id) -> scan(id,name) }
        }
        try {
            scan(Docs.getTreeDocumentId(tree),"")
            val owned = resolver.persistedUriPermissions.none { it.uri==tree && it.isReadPermission }
            resolver.takePersistableUriPermission(tree,Intent.FLAG_GRANT_READ_URI_PERMISSION)
            if (owned) prefs.edit().putBoolean("grant:$tree",true).apply()
            publish(next,tree)
            return count
        } finally {
            if (root!=next) next.deleteRecursively()
        }
    }
}
