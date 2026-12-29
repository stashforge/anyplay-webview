package dev.anyplay.webview.player

import android.content.ContentUris
import android.content.Context
import android.net.Uri
import android.os.Build
import android.provider.DocumentsContract as Docs
import android.provider.MediaStore
import dev.anyplay.webview.sidecarMatches

/** Query only siblings of the local video. Providers without a readable directory fall back to Files. */
internal fun Context.subtitleFiles(video: QueueVideo): Map<String,Uri> {
    val found = linkedMapOf<String,Uri>()
    if (video.name.isBlank()) return found
    var document = video.documentId
    val resolver = contentResolver
    if (video.uri.authority == MediaStore.AUTHORITY) runCatching {
        val modern = Build.VERSION.SDK_INT >= 29
        val fields = if (modern) arrayOf("relative_path","volume_name") else arrayOf("_data")
        resolver.query(video.uri,fields,null,null,null)?.use { cursor ->
            if (!cursor.moveToFirst()) return@use
            val path = cursor.getString(0) ?: return@use
            val volume = if (modern) cursor.getString(1) ?: "external" else "external"
            if (modern && document.isBlank()) document =
                (if (volume=="external_primary") "primary" else volume.uppercase())+":"+path+video.name
            val files = MediaStore.Files.getContentUri(volume)
            val filter = if (modern) "relative_path=?" else "_data LIKE ?"
            val folder = if (modern) path else path.substringBeforeLast('/')+"/"
            val args = arrayOf(if (modern) folder else folder+"%")
            resolver.query(files,arrayOf("_id","_display_name",fields.first()),filter,args,null)?.use { items ->
                while (items.moveToNext() && found.size < 32) {
                    val name = items.getString(1) ?: continue
                    if (!modern && items.getString(2)!=folder+name) continue
                    if (sidecarMatches(video.name,name)) found[name] = ContentUris.withAppendedId(files,items.getLong(0))
                }
            }
        }
    }
    if (document.isBlank() && video.uri.authority == "com.android.externalstorage.documents")
        document = runCatching { Docs.getDocumentId(video.uri) }.getOrDefault("")
    if (document.isBlank()) return found
    val parent = if ('/' in document) document.substringBeforeLast('/') else document.substringBefore(':')+":"
    for (permission in resolver.persistedUriPermissions) {
        val tree = permission.uri
        if (!permission.isReadPermission || !Docs.isTreeUri(tree) || tree.authority!="com.android.externalstorage.documents") continue
        runCatching {
            val root = Docs.getTreeDocumentId(tree)
            if (root!=parent && !parent.startsWith(if (root.endsWith(':')) root else "$root/")) return@runCatching
            resolver.query(Docs.buildChildDocumentsUriUsingTree(tree,parent),
                arrayOf(Docs.Document.COLUMN_DISPLAY_NAME,Docs.Document.COLUMN_DOCUMENT_ID),null,null,null)?.use { items ->
                while (items.moveToNext() && found.size < 32) {
                    val name = items.getString(0) ?: continue
                    if (sidecarMatches(video.name,name)) found[name] = Docs.buildDocumentUriUsingTree(tree,items.getString(1))
                }
            }
        }
    }
    return found
}
