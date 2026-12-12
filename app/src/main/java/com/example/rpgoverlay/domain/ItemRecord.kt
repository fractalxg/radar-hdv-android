package com.example.rpgoverlay.domain

import java.security.MessageDigest

data class RecordedField(val id: String, val label: String, val value: String, val list: Boolean)

fun fingerprint(fields: List<RecordedField>): String {
    require(fields.isNotEmpty() && fields.none { it.value.isBlank() })
    val canonical = buildString {
        fun part(s: String) { append(s.length).append(':').append(s) }
        for (field in fields.sortedBy { it.id }) {
            part(field.id)
            val lines = field.value.lines().map { it.rowKey() }.filter { it.isNotEmpty() }
            part((if (field.list) lines.sorted() else lines).joinToString("\n"))
        }
    }
    val digest = MessageDigest.getInstance("SHA-256").digest(canonical.toByteArray())
    return java.util.Base64.getEncoder().encodeToString(digest)
}
