package dev.anyplay.webview

import java.util.Locale

internal data class LanguageOption(val code: String, val name: String, val aliases: Set<String> = emptySet())

private data class LanguageTables(
    val iso2ToIso3: Map<String, String>,
    val iso3ToName: Map<String, String>,
    val nameToIso3: Map<String, String>,
    val aliasesByIso3: Map<String, Set<String>>,
    val baseOptions: List<LanguageOption>,
)

private val preferredOrder = listOf("eng", "tel", "hin", "tam", "mal", "kan", "jpn", "kor", "spa", "fra", "deu", "por", "ita", "rus", "ara", "zho")

// Build all lookup maps and the sorted base list in a single Locale pass.
private val languageTables: LanguageTables by lazy {
    val iso2Map = LinkedHashMap<String, String>(200)
    val iso3Map = LinkedHashMap<String, String>(200)
    val nameMap = LinkedHashMap<String, String>(200)
    val aliases = HashMap<String, MutableSet<String>>(200)
    for (rawIso2 in Locale.getISOLanguages()) {
        val iso2 = rawIso2.lowercase(Locale.ROOT)
        val locale = Locale.forLanguageTag(iso2)
        val iso3 = runCatching { locale.isO3Language }.getOrNull()?.lowercase(Locale.ROOT) ?: continue
        if (iso3.isBlank()) continue
        iso2Map[iso2] = iso3
        aliases.getOrPut(iso3) { LinkedHashSet() }.add(iso2)
        if (iso3 !in iso3Map) {
            val label = locale.getDisplayLanguage(Locale.ENGLISH).ifBlank { iso3 }
            iso3Map[iso3] = label
            nameMap.putIfAbsent(label.lowercase(Locale.ROOT), iso3)
        }
    }
    val ordered = LinkedHashSet<String>(iso3Map.size)
    preferredOrder.filter { it in iso3Map }.forEach(ordered::add)
    iso3Map.entries.sortedBy { it.value.lowercase(Locale.ROOT) }.forEach { ordered.add(it.key) }
    val base = ordered.map { code ->
        LanguageOption(code, iso3Map[code] ?: code.uppercase(Locale.ROOT), aliases[code].orEmpty())
    }
    LanguageTables(iso2Map, iso3Map, nameMap, aliases, base)
}

private val iso2ToIso3: Map<String, String> get() = languageTables.iso2ToIso3
private val iso3ToName: Map<String, String> get() = languageTables.iso3ToName
private val nameToIso3: Map<String, String> get() = languageTables.nameToIso3

private val customTagRegex = Regex("^[a-z]{2,3}(-[a-z0-9]{2,8})?$")

internal sealed class LanguageToken {
    data class Known(val code: String) : LanguageToken()
    data class Custom(val code: String) : LanguageToken()
    data class Invalid(val raw: String) : LanguageToken()
}

internal fun normalizeLanguageCode(raw: String): String {
    val clean = raw.trim().lowercase(Locale.ROOT).filter { it.isLetterOrDigit() || it == '-' }
    if (clean.isEmpty()) return ""
    nameToIso3[clean]?.let { return it }
    val primary = clean.substringBefore('-')
    val mapped = iso2ToIso3[primary] ?: primary
    return if ('-' in clean) "$mapped-${clean.substringAfter('-')}" else mapped
}

internal fun resolveLanguageToken(raw: String): LanguageToken {
    val trimmed = raw.trim()
    val lower = trimmed.lowercase(Locale.ROOT)
    if (lower.isEmpty()) return LanguageToken.Invalid(trimmed)
    nameToIso3[lower]?.let { return LanguageToken.Known(it) }
    val normalized = normalizeLanguageCode(lower)
    val primary = normalized.substringBefore('-')
    if (primary in iso3ToName && customTagRegex.matches(normalized)) {
        return LanguageToken.Known(normalized)
    }
    if (customTagRegex.matches(lower)) {
        return LanguageToken.Custom(lower)
    }
    return LanguageToken.Invalid(trimmed)
}

internal fun isKnownLanguageCode(code: String): Boolean =
    normalizeLanguageCode(code).substringBefore('-') in iso3ToName

internal fun parseLanguageList(raw: String): List<String> =
    parseLanguageInput(raw, commitAll = true).codes

internal data class LanguageParseResult(
    val codes: List<String>,
    val customCodes: Set<String>,
    val invalidTokens: List<String>,
    val filterQuery: String,
)

/** Exact language codes participate immediately. Keep an unfinished search editable. */
internal fun parseLanguageInput(raw: String, commitAll: Boolean = false): LanguageParseResult {
    val parts = raw.split(',')
    val tail = parts.last().trim()
    val searching = !commitAll && tail.isNotEmpty() && when (resolveLanguageToken(tail)) {
        is LanguageToken.Known -> false
        is LanguageToken.Custom -> languageTables.baseOptions.any {
            it.code.startsWith(tail, true) || it.name.startsWith(tail, true)
        }
        is LanguageToken.Invalid -> true
    }
    val committedParts = if (searching) parts.dropLast(1) else parts
    val filterQuery = if (searching) tail else ""
    val codes = LinkedHashSet<String>()
    val custom = LinkedHashSet<String>()
    val invalid = mutableListOf<String>()
    for (part in committedParts) {
        val trimmed = part.trim()
        if (trimmed.isEmpty()) continue
        when (val resolved = resolveLanguageToken(trimmed)) {
            is LanguageToken.Known -> codes.add(resolved.code)
            is LanguageToken.Custom -> {
                codes.add(resolved.code)
                custom.add(resolved.code)
            }
            is LanguageToken.Invalid -> invalid.add(resolved.raw)
        }
    }
    return LanguageParseResult(codes.toList(), custom, invalid, filterQuery)
}

internal fun invalidLanguageMessage(invalidTokens: List<String>): String? {
    if (invalidTokens.isEmpty()) return null
    val first = invalidTokens.first()
    return "Unknown language “$first” — use a 2–3 letter code or pick from the list"
}

internal fun formatLanguageList(codes: List<String>): String =
    codes.map(::normalizeLanguageCode).filter { it.isNotEmpty() }.distinct().joinToString(",")

internal fun languageDisplayName(code: String): String {
    val clean = normalizeLanguageCode(code)
    if (clean.isEmpty()) return "Auto"
    val primary = clean.substringBefore('-')
    iso3ToName[primary]?.let { return if ('-' in clean) "$it (${clean.substringAfter('-').uppercase(Locale.ROOT)})" else it }
    val fromTag = runCatching { Locale.forLanguageTag(clean).getDisplayLanguage(Locale.ENGLISH) }.getOrNull()
    return if (!fromTag.isNullOrBlank() && !fromTag.equals(clean, ignoreCase = true)) fromTag else clean.uppercase(Locale.ROOT)
}

internal fun languageSummary(raw: String): String {
    val codes = parseLanguageList(raw)
    return if (codes.isEmpty()) "Auto" else codes.joinToString(" → ", transform = ::languageDisplayName)
}

internal fun toggleLanguageCode(current: List<String>, code: String): List<String> {
    val normalized = normalizeLanguageCode(code)
    if (normalized.isEmpty()) return current
    val next = current.map(::normalizeLanguageCode).filter { it.isNotEmpty() }.distinct().toMutableList()
    if (normalized in next) next.remove(normalized) else next.add(normalized)
    return next
}

internal fun canonicalLanguageOptions(extraCodes: Iterable<String> = emptyList()): List<LanguageOption> {
    val base = languageTables.baseOptions
    val extras = extraCodes.map(::normalizeLanguageCode)
        .filter { code -> code.isNotEmpty() && code !in iso3ToName }
        .distinct()
    if (extras.isEmpty()) return base
    return base + extras.map { code -> LanguageOption(code, languageDisplayName(code)) }
}

internal fun languageOptionMatchesQuery(option: LanguageOption, query: String): Boolean {
    val q = query.trim().lowercase(Locale.ROOT)
    if (q.isEmpty()) return true
    return option.code.contains(q, ignoreCase = true) ||
        option.name.contains(q, ignoreCase = true) ||
        option.aliases.any { it.contains(q, ignoreCase = true) }
}

internal fun singleLanguageMatches(preferred: String, value: String): Boolean {
    val code = normalizeLanguageCode(preferred)
    if (code.isEmpty()) return false
    return value.split('.', ' ', ',').any { tag ->
        val parts = tag.replace('_', '-').split('-')
        val primary = normalizeLanguageCode(parts.first())
        primary == code || (parts.size > 1 && "$primary-${parts[1].lowercase(Locale.ROOT)}" == code)
    }
}

/**
 * Returns the 0-based priority index of the first preferred language matching [value],
 * or [Int.MAX_VALUE] if none match. Accepts both single codes and comma-separated lists.
 */
internal fun languagePriorityRank(preferredList: String, value: String): Int {
    val codes = parseLanguageList(preferredList)
    if (codes.isEmpty() || value.isBlank()) return Int.MAX_VALUE
    codes.forEachIndexed { index, code ->
        if (singleLanguageMatches(code, value)) return index
    }
    return Int.MAX_VALUE
}

/** Lower ranks win. Keep the embedded track when both sources tie. */
internal fun <T> bestLanguageMatch(items: Iterable<T>, preferred: String, before: Int = Int.MAX_VALUE,
                                   tag: (T) -> String): Pair<T, Int>? {
    val codes = parseLanguageList(preferred)
    if (codes.isEmpty() || before == 0) return null
    var best: Pair<T, Int>? = null
    for (item in items) {
        val value = tag(item)
        val rank = codes.indexOfFirst { singleLanguageMatches(it, value) }
        if (rank >= 0 && rank < (best?.second ?: before)) best = item to rank
        if (rank == 0) break
    }
    return best
}
