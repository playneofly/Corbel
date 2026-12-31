package com.example.core.util

import java.security.MessageDigest
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

object HashUtils {
    fun sha256Hex(content: String): String {
        val digest = MessageDigest.getInstance("SHA-256")
            .digest(content.toByteArray(Charsets.UTF_8))
        return digest.joinToString("") { "%02x".format(it) }
    }

    /** Computes Git's blob SHA-1 ("blob <byteLen>\0<bytes>"). */
    fun gitBlobSha1(bytes: ByteArray): String {
        val header = "blob ${bytes.size}\u0000".toByteArray(Charsets.UTF_8)
        val md = MessageDigest.getInstance("SHA-1")
        md.update(header)
        md.update(bytes)
        return md.digest().joinToString("") { "%02x".format(it) }
    }
}

object FormatUtils {
    fun formatTimestamp(epochMs: Long, isRtl: Boolean = false): String {
        val now = System.currentTimeMillis()
        val diffSec = ((now - epochMs) / 1000L).coerceAtLeast(0L)
        return when {
            diffSec < 60 -> if (isRtl) "همین الان" else "just now"
            diffSec < 3600 -> {
                val m = diffSec / 60
                if (isRtl) "$m دقیقه پیش" else "${m}m ago"
            }
            diffSec < 86_400 -> {
                val h = diffSec / 3600
                if (isRtl) "$h ساعت پیش" else "${h}h ago"
            }
            diffSec < 604_800 -> {
                val d = diffSec / 86_400
                if (isRtl) "$d روز پیش" else "${d}d ago"
            }
            else -> SimpleDateFormat("yyyy-MM-dd", Locale.US).format(Date(epochMs))
        }
    }

    fun formatBytes(bytes: Long): String = when {
        bytes < 1024 -> "$bytes B"
        bytes < 1024 * 1024 -> "${"%.1f".format(Locale.US, bytes / 1024.0)} KB"
        else -> "${"%.1f".format(Locale.US, bytes / (1024.0 * 1024.0))} MB"
    }

    fun sanitizeDirName(name: String): String {
        val base = name.lowercase(Locale.US)
            .replace(Regex("""[^a-z0-9_-]+"""), "-")
            .trim('-')
            .take(36)
        return base.ifEmpty { "project" }
    }
}
