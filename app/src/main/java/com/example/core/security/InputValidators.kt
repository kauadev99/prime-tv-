package com.example.core.security

import java.net.URI
import java.security.MessageDigest

object InputValidators {
    fun filterDigitsOnly(input: String, maxLength: Int = 32): String {
        return input.filter { it in '0'..'9' }.take(maxLength)
    }

    fun isDigitsOnly(input: String): Boolean {
        return input.isNotEmpty() && input.all { it in '0'..'9' }
    }

    fun isValidPartnerCode(code: String): Boolean {
        return code.length in 4..12 && isDigitsOnly(code)
    }

    fun normalizeHttpsBaseUrl(rawHost: String, port: Int = 0): String {
        val trimmed = rawHost.trim().trimEnd('/')
        if (trimmed.isEmpty()) return ""
        val withScheme = when {
            trimmed.startsWith("https://", ignoreCase = true) -> trimmed
            trimmed.startsWith("http://", ignoreCase = true) ->
                "https://" + trimmed.removePrefix("http://").removePrefix("HTTP://")
            else -> "https://$trimmed"
        }
        val uri = try {
            URI(withScheme)
        } catch (_: Exception) {
            return ""
        }
        val host = uri.host ?: return ""
        if (isBlockedLocalOrMetadataHost(host)) return ""
        val effectivePort = if (port in 1..65535 && uri.port == -1 && port != 443) ":$port" else if (uri.port != -1) ":${uri.port}" else ""
        val path = uri.rawPath?.trimEnd('/').orEmpty()
        return "https://$host$effectivePort$path"
    }

    fun isValidHttpsUrl(url: String): Boolean {
        val trimmed = url.trim()
        if (!trimmed.startsWith("https://", ignoreCase = true)) return false
        return try {
            val uri = URI(trimmed)
            val host = uri.host ?: return false
            !isBlockedLocalOrMetadataHost(host)
        } catch (_: Exception) {
            false
        }
    }

    private fun isBlockedLocalOrMetadataHost(host: String): Boolean {
        val lower = host.lowercase()
        return lower == "localhost" ||
            lower == "127.0.0.1" ||
            lower == "::1" ||
            lower == "169.254.169.254" ||
            lower.startsWith("10.") ||
            lower.startsWith("192.168.") ||
            lower.matches(Regex("^172\\.(1[6-9]|2[0-9]|3[0-1])\\..*"))
    }

    fun sha256Hex(input: String): String {
        val digest = MessageDigest.getInstance("SHA-256").digest(input.toByteArray())
        return digest.joinToString("") { "%02x".format(it) }
    }

    fun safeFirestoreDocId(raw: String): String {
        return raw.replace(Regex("[^a-zA-Z0-9_\\-]"), "_").take(120).ifEmpty { "item" }
    }
}
