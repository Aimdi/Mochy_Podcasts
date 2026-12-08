// small text helpers: html show notes to plain words, feed dates, durations, and a cache that forgets
package io.github.aimdi.podcasts

import java.net.URLEncoder
import java.time.LocalDateTime
import java.time.OffsetDateTime
import java.time.ZoneOffset

internal object Text {

    private val Paragraphs = Regex("(?i)<\\s*/(p|h[1-6])\\s*>")
    private val Breaks = Regex("(?i)<\\s*(br|/div|/li)\\s*/?>")
    private val Tags = Regex("<[^>]{0,2000}>")
    private val NumericEntity = Regex("&#(x?)([0-9a-fA-F]{1,6});")
    private val Spaces = Regex("[ \\t\\u00A0]+")
    private val BlankLines = Regex("\\n\\s*\\n\\s*")
    private val Entities = mapOf(
        "&amp;" to "&", "&lt;" to "<", "&gt;" to ">", "&quot;" to "\"", "&apos;" to "'",
        "&nbsp;" to " ", "&ndash;" to "–", "&mdash;" to "—", "&hellip;" to "…",
        "&rsquo;" to "’", "&lsquo;" to "‘", "&rdquo;" to "”", "&ldquo;" to "“",
    )

    /** show notes come as html more often than not; mochy shows plain text */
    fun plain(html: String?, maxChars: Int = 4000): String? {
        if (html.isNullOrBlank()) return null
        var text = html.take(maxChars * 4)
        if ('<' in text) text = Tags.replace(Breaks.replace(Paragraphs.replace(text, "\n\n"), "\n"), "")
        if ('&' in text) {
            text = NumericEntity.replace(text) { m ->
                val code = m.groupValues[2].toIntOrNull(if (m.groupValues[1].isEmpty()) 10 else 16)
                if (code != null && Character.isValidCodePoint(code) && code >= 32) String(Character.toChars(code)) else " "
            }
            for ((entity, char) in Entities) text = text.replace(entity, char)
        }
        text = Spaces.replace(text.replace("\r", ""), " ")
        text = BlankLines.replace(text, "\n\n").lines().joinToString("\n") { it.trim() }.trim()
        return text.take(maxChars).takeIf { it.isNotBlank() }
    }

    /** the same link over https */
    fun https(url: String): String = if (url.startsWith("http://", ignoreCase = true)) "https://" + url.substring(7) else url

    private val BbcPlainHttp = Regex("^(https://[a-z0-9.-]*bbc\\.co\\.uk/mediaselector/.*/proto/)http(/)")

    /**
     * An episode's link the way mochy's player can follow it to the end: mochy refuses plain http on every hop, not just
     * the first. The bbc's links say in themselves which kind of link to forward to, and say plain http
     */
    fun secureAudio(url: String): String = BbcPlainHttp.replace(https(url.trim()), "$1https$2")

    /** a name the way two spellings of it compare equal: no case, no spaces or punctuation */
    fun nameKey(name: String?): String = name.orEmpty().lowercase().filter { it.isLetterOrDigit() }

    fun encode(value: String): String = URLEncoder.encode(value, "UTF-8")

    /** "1:02:03", "62:03" or plain seconds, as feeds write a length */
    fun durationSeconds(raw: String?): Int? {
        val text = raw?.trim().orEmpty()
        if (text.isEmpty()) return null
        val parts = text.split(':')
        if (parts.size > 3) return null
        var total = 0.0
        for (part in parts) {
            val n = part.trim().toDoubleOrNull() ?: return null
            if (n < 0) return null
            total = total * 60 + n
        }
        return total.toLong().takeIf { it in 1..(100 * 3600) }?.toInt()
    }

    private val Rfc822 = Regex(
        "(\\d{1,2})\\s+([A-Za-z]{3})[A-Za-z]*\\.?,?\\s+(\\d{2,4})(?:\\s+(\\d{1,2}):(\\d{2})(?::(\\d{2}))?)?\\s*(?:([+-])(\\d{2}):?(\\d{2})|([A-Za-z]{1,5}))?",
    )
    private val Months = listOf("jan", "feb", "mar", "apr", "may", "jun", "jul", "aug", "sep", "oct", "nov", "dec")
    private val Zones = mapOf(
        "EST" to -5, "EDT" to -4, "CST" to -6, "CDT" to -5, "MST" to -7, "MDT" to -6, "PST" to -8, "PDT" to -7,
        "BST" to 1, "CET" to 1, "CEST" to 2,
    )

    /** a feed's pubDate ("Tue, 03 Jun 2025 09:00:00 +0000" and its many cousins) or an iso date, as epoch millis */
    fun dateMillis(raw: String?): Long? {
        val text = raw?.trim().orEmpty()
        if (text.isEmpty()) return null
        Rfc822.find(text)?.let { m ->
            runCatching {
                val day = m.groupValues[1].toInt()
                val month = Months.indexOf(m.groupValues[2].lowercase()) + 1
                var year = m.groupValues[3].toInt()
                if (year < 100) year += if (year < 70) 2000 else 1900
                val hour = m.groupValues[4].toIntOrNull() ?: 0
                val minute = m.groupValues[5].toIntOrNull() ?: 0
                val second = m.groupValues[6].toIntOrNull() ?: 0
                val offsetMinutes = when {
                    m.groupValues[7].isNotEmpty() ->
                        (m.groupValues[8].toInt() * 60 + m.groupValues[9].toInt()) * (if (m.groupValues[7] == "-") -1 else 1)
                    else -> (Zones[m.groupValues[10].uppercase()] ?: 0) * 60
                }
                if (month in 1..12) {
                    return LocalDateTime.of(year, month, day, hour, minute, second)
                        .toInstant(ZoneOffset.ofTotalSeconds(offsetMinutes * 60)).toEpochMilli()
                }
            }
        }
        return runCatching { OffsetDateTime.parse(text).toInstant().toEpochMilli() }.getOrNull()
            ?: runCatching { LocalDateTime.parse(text.take(19)).toInstant(ZoneOffset.UTC).toEpochMilli() }.getOrNull()
    }

    fun yearOf(millis: Long?): Int? = millis?.let { java.time.Instant.ofEpochMilli(it).atOffset(ZoneOffset.UTC).year }

    fun isoDate(millis: Long?): String? = millis?.let { java.time.Instant.ofEpochMilli(it).atOffset(ZoneOffset.UTC).toLocalDate().toString() }

    /** what kind of file an episode is, from what the feed says or else from how its link ends */
    fun mimeType(declared: String?, url: String): String {
        val type = declared?.trim()?.lowercase().orEmpty()
        // feeds name the same few formats in many ways; the player is told the one name it knows
        when (type) {
            "audio/mp3", "audio/x-mp3", "audio/mpeg3", "audio/x-mpeg", "audio/mpg" -> return "audio/mpeg"
            "audio/x-m4a", "audio/m4a", "audio/mp4a-latm" -> return "audio/mp4"
            "audio/x-aac", "audio/aacp" -> return "audio/aac"
            "audio/x-wav", "audio/wave" -> return "audio/wav"
            "audio/opus", "audio/vorbis" -> return "audio/ogg"
            "video/x-m4v", "video/quicktime" -> return "video/mp4"
        }
        if (type.startsWith("audio/") || type.startsWith("video/")) return type
        return when (url.substringBefore('?').substringBefore('#').substringAfterLast('.', "").lowercase()) {
            "m4a", "m4b", "aac" -> "audio/mp4"
            "mp4", "m4v", "mov" -> "video/mp4"
            "ogg", "oga", "opus" -> "audio/ogg"
            "wav" -> "audio/wav"
            "flac" -> "audio/flac"
            else -> "audio/mpeg"
        }
    }

    /** the short name of a format, for the player's badge */
    fun codecLabel(mimeType: String): String = when (mimeType) {
        "audio/mpeg" -> "MP3"
        "audio/mp4", "video/mp4", "audio/aac" -> "AAC"
        "audio/ogg" -> "OGG"
        "audio/flac" -> "FLAC"
        "audio/wav" -> "WAV"
        else -> mimeType.substringAfter('/').uppercase()
    }

    private val ArtworkSize = Regex("/\\d{2,4}x\\d{2,4}(bb|sr|cc)?(-\\d+)?\\.(png|jpe?g|webp)$")

    /** apple's picture links end in their size, so a small one can be asked for bigger */
    fun artwork(url: String?, size: Int = 600): String? {
        val link = url?.trim()?.takeIf { it.startsWith("http") } ?: return null
        return if ("mzstatic.com" in link) ArtworkSize.replace(link, "/${size}x${size}bb.jpg") else link
    }
}

/** how an episode's day reads in a list, and the same day as a sortable stamp */
internal object Days {
    /** "7 Dec" for this year, "7 Dec 2024" for any other */
    fun label(ms: Long, locale: java.util.Locale, nowMs: Long): String {
        val zone = java.util.TimeZone.getDefault()
        val year = java.text.SimpleDateFormat("yyyy", java.util.Locale.ROOT).apply { timeZone = zone }
        val pattern = if (year.format(java.util.Date(ms)) == year.format(java.util.Date(nowMs))) "d MMM" else "d MMM yyyy"
        return java.text.SimpleDateFormat(pattern, locale).apply { timeZone = zone }.format(java.util.Date(ms))
    }

    fun stamp(ms: Long): String =
        java.text.SimpleDateFormat("yyyyMMdd", java.util.Locale.ROOT).apply { timeZone = java.util.TimeZone.getDefault() }.format(java.util.Date(ms))
}

/** a small cache that drops what's old and what hasn't been asked for in a while */
internal class Remembered<K : Any, V : Any>(private val maxEntries: Int, private val maxAgeMs: Long, private val now: () -> Long) {
    private class Kept<V>(val value: V, val at: Long)

    private val map = object : LinkedHashMap<K, Kept<V>>(16, 0.75f, true) {
        override fun removeEldestEntry(eldest: MutableMap.MutableEntry<K, Kept<V>>?): Boolean = size > maxEntries
    }

    @Synchronized
    fun get(key: K): V? {
        val kept = map[key] ?: return null
        if (now() - kept.at > maxAgeMs) {
            map.remove(key)
            return null
        }
        return kept.value
    }

    @Synchronized
    fun put(key: K, value: V) {
        map[key] = Kept(value, now())
    }

    /** everything still fresh, newest use last */
    @Synchronized
    fun values(): List<V> {
        val time = now()
        return map.values.filter { time - it.at <= maxAgeMs }.map { it.value }
    }

    @Synchronized
    fun remove(key: K) {
        map.remove(key)
    }

    @Synchronized
    fun clear() = map.clear()
}
