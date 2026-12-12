package com.example.rpgoverlay.domain

import com.google.re2j.Pattern
import java.security.MessageDigest

data class TextRule(val id: String, val name: String, val code: String) {
    fun compile(): Pattern {
        require(code.isNotBlank() && code.length <= 512) { "Use de 1 a 512 caracteres." }
        return try {
            Pattern.compile(code)
        } catch (error: com.google.re2j.PatternSyntaxException) {
            throw IllegalArgumentException(error.message,error)
        }
    }
}

data class FieldValue(val extracted: String?, val correction: String?) {
    val finalValue get() = correction ?: extracted
}

class Extraction(rules: List<TextRule>) {
    private val patterns = rules.associate { it.id to it.compile() }

    fun extract(area: Area, raw: String): String? {
        if (!area.text || raw.isBlank()) return null
        val id = area.ruleId ?: return raw
        if (area.listMode != null) {
            val single = area.copy(listMode = null)
            return raw.lineSequence().mapNotNull { extract(single,it) }.joinToString("\n").ifBlank { null }
        }
        val matcher = patterns[id]?.matcher(raw) ?: return null
        if (!matcher.find()) return null
        return matcher.group(if (matcher.groupCount() > 0) 1 else 0)?.takeIf { it.isNotBlank() }
    }

    fun key(area: Area, raw: String): String {
        val digest = MessageDigest.getInstance("SHA-256").digest(raw.toByteArray())
        return area.id + ":" + area.ruleId.orEmpty() + ":" + java.util.Base64.getEncoder().encodeToString(digest)
    }
}
