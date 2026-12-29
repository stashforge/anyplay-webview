package dev.anyplay.webview

internal fun String.inside(root: String) = this == root || startsWith(if (root.endsWith(':')) root else "$root/")

internal fun validLeaf(name: String) = name.isNotBlank() && name == name.trim() &&
    name !in listOf(".", "..") && name.none { it in "/\\:*?\"<>|" || it.isISOControl() }


internal fun alternative(name: String, used: Set<String>): String {
    val split = name.lastIndexOf('.').takeIf { it > 0 } ?: name.length
    return generateSequence(1) { it + 1 }.map { name.take(split) + " ($it)" + name.drop(split) }
        .first { candidate -> used.none { it.equals(candidate,true) } }
}

internal fun subtitleFor(video: String, file: String): Boolean {
    val stem = video.substringBeforeLast('.')
    return file.substringAfterLast('.').lowercase() in setOf("srt","ass","ssa","vtt","sub","idx","sup") &&
        file.substringBeforeLast('.').let { it.equals(stem,true) || it.startsWith("$stem.",true) }
}

internal fun rootsOnly(ids: Collection<String>) = ids.distinct().filter { id ->
    ids.none { it != id && id.inside(it) }
}

/** Only the final file extension is fixed. Dotfiles and folder names stay editable. */
internal fun renameParts(name: String, folder: Boolean): Pair<String,String> {
    val dot = name.lastIndexOf('.')
    return if (!folder && dot in 1 until name.lastIndex) name.take(dot) to name.drop(dot)
        else name to ""
}
