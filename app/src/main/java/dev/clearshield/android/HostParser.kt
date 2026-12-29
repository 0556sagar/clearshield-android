package dev.clearshield.android

import java.util.Locale

/** Parses hosts-format files and plain domain lists without executing list content. */
object HostParser {
    private val domainRegex = Regex(
        "^(?=.{1,253}$)(?:[a-z0-9](?:[a-z0-9-]{0,61}[a-z0-9])?)(?:\\.(?:[a-z0-9](?:[a-z0-9-]{0,61}[a-z0-9])?))*$"
    )

    fun normalize(input: String): String? {
        val value = input.trim().trimEnd('.').lowercase(Locale.US)
        if (value.isBlank() || value.length > 253) return null
        if (value == "localhost" || value.endsWith(".localhost") || value.endsWith(".local")) return null
        if (!domainRegex.matches(value)) return null
        if (!value.contains('.')) return null
        return value
    }

    fun parse(text: String): Set<String> {
        val result = LinkedHashSet<String>()
        text.lineSequence().forEach { rawLine ->
            val line = rawLine.substringBefore('#').trim()
            if (line.isEmpty()) return@forEach
            val fields = line.split(Regex("\\s+"))
            val candidates = when {
                fields.size >= 2 && isAddress(fields[0]) -> fields.drop(1)
                fields.size == 1 -> listOf(fields[0])
                else -> emptyList()
            }
            candidates.forEach { candidate -> normalize(candidate)?.let(result::add) }
        }
        return result
    }

    private fun isAddress(value: String): Boolean {
        return value == "0.0.0.0" || value == "127.0.0.1" || value == "::" || value == "::1" || value == "0:0:0:0:0:0:0:0"
    }
}
