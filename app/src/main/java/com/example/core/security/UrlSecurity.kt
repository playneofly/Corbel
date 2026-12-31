package com.example.core.security

import java.net.URI

/**
 * Enforces HTTPS globally. Plain HTTP is allowed only when the user explicitly
 * opts in AND the host is a local loopback or RFC1918 private LAN address.
 */
object UrlSecurity {
    fun validateAndNormalizeBaseUrl(rawUrl: String, allowHttpLocal: Boolean): Result<String> {
        val trimmed = rawUrl.trim().trimEnd('/')
        if (trimmed.isEmpty()) {
            return Result.failure(IllegalArgumentException("Base URL cannot be empty"))
        }
        val uri = try {
            URI(trimmed)
        } catch (e: Exception) {
            return Result.failure(IllegalArgumentException("Invalid URL syntax"))
        }
        val scheme = uri.scheme?.lowercase()
        val host = uri.host?.lowercase()
        if (host.isNullOrBlank()) {
            return Result.failure(IllegalArgumentException("URL must include a valid host"))
        }
        return when (scheme) {
            "https" -> Result.success(trimmed)
            "http" -> {
                if (allowHttpLocal && isLocalOrPrivateHost(host)) {
                    Result.success(trimmed)
                } else {
                    Result.failure(InsecureUrlException(trimmed))
                }
            }
            else -> Result.failure(IllegalArgumentException("Only HTTPS URLs are permitted"))
        }
    }

    fun isLocalOrPrivateHost(rawHost: String): Boolean {
        val host = rawHost.lowercase().trim('[', ']')
        if (host == "localhost" || host == "127.0.0.1" || host == "10.0.2.2" || host == "::1") {
            return true
        }
        val ipv4 = host.split('.')
        if (ipv4.size == 4) {
            val octets = ipv4.map { it.toIntOrNull() ?: return false }
            if (octets.any { it !in 0..255 }) return false
            val (a, b) = octets[0] to octets[1]
            if (a == 10) return true
            if (a == 127) return true
            if (a == 192 && b == 168) return true
            if (a == 172 && b in 16..31) return true
        }
        return false
    }
}

class InsecureUrlException(val url: String) :
    SecurityException("Plain HTTP is blocked unless explicitly allowed for a local address")
