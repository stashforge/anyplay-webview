package dev.anyplay.webview

internal data class LibraryEntry(
    val id: Long, val name: String, val path: String, val duration: Long,
    val added: Long, val bytes: Long, val count: Int = 0, val shape: String = "Unknown",
    val documentId: String = "", val unwatched: Int = 0, val aspect: Float = 0f,
    val sourceUri: String? = null
)

internal fun libraryRows(
    videos: List<LibraryEntry>, mode: String, path: String?, query: String,
    sort: String, descending: Boolean
): List<LibraryEntry> {
    val folders = mutableMapOf<String, LibraryEntry>()
    val files = mutableListOf<LibraryEntry>()
    val prefix = path?.let { "$it/" }.orEmpty()
    val words = query.trim().split(Regex("""\s+""")).filter { it.isNotEmpty() }
    fun matches(text: String) = words.all { text.contains(it,ignoreCase = true) }

    fun addFolder(key: String, video: LibraryEntry) {
        val old = folders[key]
        folders[key] = LibraryEntry(-1, key.substringAfterLast('/'), key,
            (old?.duration ?: 0) + video.duration, maxOf(old?.added ?: 0, video.added),
            (old?.bytes ?: 0) + video.bytes, (old?.count ?: 0) + 1,
            documentId = video.documentId.substringBefore(':') + ":" + key.substringAfter('/',""),
            unwatched = (old?.unwatched ?: 0) + video.unwatched)
    }
    for (video in videos) {
        if (words.isNotEmpty()) {
            // A file match is always playable, even while browsing a folder tree.
            if (path != null && video.path != path &&
                (mode != "Tree" || !video.path.startsWith(prefix))) continue
            if (matches(video.name) || (mode == "Library" && matches(video.path))) files.add(video)
            if (mode == "Folders" && path == null && matches(video.path.substringAfterLast('/'))) {
                addFolder(video.path,video)
            } else if (mode == "Tree" && video.path != path) {
                var key = video.path
                while (key.isNotEmpty() && key != path) {
                    if (matches(key.substringAfterLast('/'))) addFolder(key,video)
                    key = key.substringBeforeLast('/',"")
                }
            }
            continue
        }
        when {
            mode == "Folders" && path == null -> addFolder(video.path,video)
            mode == "Tree" && video.path.startsWith(prefix) && video.path != path ->
                addFolder(prefix + video.path.removePrefix(prefix).substringBefore('/'),video)
            mode == "Library" || video.path == path -> files.add(video)
        }
    }
    val byName = compareBy<LibraryEntry, String>(String.CASE_INSENSITIVE_ORDER) { it.name }
    val order = when (sort) {
        "Name" -> byName
        "Duration" -> compareBy { it.duration }
        "Size" -> compareBy { it.bytes }
        else -> compareBy { it.added }
    }.then(byName)
    val comparator = if (descending) order.reversed() else order
    val sortedFolders = folders.values.sortedWith(comparator)
    val sortedFiles = files.sortedWith(comparator)
    return if (words.isEmpty()) sortedFolders + sortedFiles else sortedFiles + sortedFolders
}

internal fun isShortVideo(durationMs: Long, width: Int, height: Int, rotation: Int): Boolean {
    return durationMs in 1L..180000L && videoShape(width,height,rotation) == "Portrait"
}

internal fun videoShape(width: Int, height: Int, rotation: Int): String = when {
    width <= 0 || height <= 0 -> "Unknown"
    width == height -> "Square"
    (height > width) xor (rotation % 180 != 0) -> "Portrait"
    else -> "Landscape"
}

internal fun LibraryEntry.qualifies(seconds: Int, orientation: String, squares: Boolean) =
    duration in 1L..seconds*1000L && (orientation == "All" || shape == orientation || (shape == "Square" && squares))

/** Search spans the indexed library even when opened inside a folder. */
internal fun searchLibrary(videos: List<LibraryEntry>, mode: String, query: String,
                           sort: String, descending: Boolean): List<LibraryEntry> {
    if (query.isBlank()) return emptyList()
    val scope = if (mode == "Tree") "Tree" else "Folders"
    return libraryRows(videos,scope,null,query,sort,descending)
}
