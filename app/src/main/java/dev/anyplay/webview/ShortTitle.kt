package dev.anyplay.webview

private val downloadId = Regex("""[ _-]*\[(?:[0-9]{7,}|[A-Za-z0-9_-]{11})\]$""")
private val separators = Regex("""[\s_]+""")
private val repeatedBang = Regex(" *!+")

/** Display only. Preserve episode numbers, resolution, case and extension. */
internal fun shortTitle(file: String, extension: Boolean = true): String {
    val suffix = file.substringAfterLast('.',"")
    val hasExtension = suffix.length in 2..5 && suffix.all(Char::isLetterOrDigit) &&
        suffix.any(Char::isLetter) && file.contains('.')
    val stem = if (hasExtension) file.substringBeforeLast('.') else file
    val cleaned = stem.replace(downloadId,"").replace(separators," ").replace(repeatedBang,"!")
        .trim().ifEmpty { stem }.replaceFirstChar { it.titlecase() }
    return if (extension && hasExtension) "$cleaned.$suffix" else cleaned
}
