package com.example.data.files

import java.io.File
import java.io.IOException

/**
 * Thrown whenever a requested path attempts to escape the project root directory.
 */
class PathTraversalException(message: String) : SecurityException(message)

/**
 * Strictly validates that any user- or AI-supplied relative path resolves inside [projectRoot].
 * Rejects absolute paths, null bytes, backslash traversal, ".." segments, and symlink escapes.
 */
object SafePath {
    fun resolve(projectRoot: File, relativePath: String, allowRoot: Boolean = false): File {
        if (relativePath.contains('\u0000')) {
            throw PathTraversalException("Path contains null byte")
        }
        val normalizedInput = relativePath.trim().replace('\\', '/')
        if (normalizedInput.isEmpty() || normalizedInput == ".") {
            if (allowRoot) return canonicalRoot(projectRoot)
            throw PathTraversalException("Path cannot be empty")
        }
        if (normalizedInput.startsWith("/") || normalizedInput.startsWith("~")) {
            throw PathTraversalException("Absolute paths are not allowed: $relativePath")
        }
        // Reject Windows drive letters like C:/foo
        if (normalizedInput.length >= 2 && normalizedInput[1] == ':' && normalizedInput[0].isLetter()) {
            throw PathTraversalException("Drive-qualified paths are not allowed: $relativePath")
        }
        val segments = normalizedInput.split('/')
        for (segment in segments) {
            if (segment == "..") {
                throw PathTraversalException("Parent directory traversal ('..') is forbidden: $relativePath")
            }
        }
        val cleanSegments = segments.filter { it.isNotEmpty() && it != "." }
        if (cleanSegments.isEmpty()) {
            if (allowRoot) return canonicalRoot(projectRoot)
            throw PathTraversalException("Path resolves to empty: $relativePath")
        }

        val rootCanonical = canonicalRoot(projectRoot)
        val rootPath = rootCanonical.path
        val rootPrefix = if (rootPath.endsWith(File.separator)) rootPath else rootPath + File.separator

        val candidate = File(rootCanonical, cleanSegments.joinToString(File.separator))
        val candidateCanonical = try {
            candidate.canonicalFile
        } catch (e: IOException) {
            throw PathTraversalException("Unable to resolve canonical path for: $relativePath")
        }

        if (candidateCanonical.path != rootPath && !candidateCanonical.path.startsWith(rootPrefix)) {
            throw PathTraversalException("Resolved path escapes project root: $relativePath")
        }
        if (!allowRoot && candidateCanonical.path == rootPath) {
            throw PathTraversalException("File path cannot point to the project root directory")
        }
        return candidateCanonical
    }

    fun relativeToRoot(projectRoot: File, target: File): String {
        val rootCanonical = canonicalRoot(projectRoot)
        val targetCanonical = target.canonicalFile
        val rootPath = rootCanonical.path
        val rootPrefix = if (rootPath.endsWith(File.separator)) rootPath else rootPath + File.separator
        if (targetCanonical.path == rootPath) return ""
        if (!targetCanonical.path.startsWith(rootPrefix)) {
            throw PathTraversalException("File is outside project root")
        }
        return targetCanonical.path.removePrefix(rootPrefix).replace(File.separatorChar, '/')
    }

    fun isSafeRelativePath(relativePath: String, allowRoot: Boolean = false): Boolean {
        val tempRoot = File("/corbel-validation-root")
        return try {
            if (relativePath.contains('\u0000')) return false
            val norm = relativePath.trim().replace('\\', '/')
            if (norm.isEmpty() || norm == ".") return allowRoot
            if (norm.startsWith("/") || norm.startsWith("~")) return false
            if (norm.length >= 2 && norm[1] == ':' && norm[0].isLetter()) return false
            val segments = norm.split('/')
            if (segments.any { it == ".." }) return false
            val clean = segments.filter { it.isNotEmpty() && it != "." }
            if (clean.isEmpty()) return allowRoot
            File(tempRoot, clean.joinToString(File.separator)).path.startsWith(tempRoot.path + File.separator)
        } catch (_: Exception) {
            false
        }
    }

    private fun canonicalRoot(projectRoot: File): File = try {
        projectRoot.canonicalFile
    } catch (e: IOException) {
        projectRoot.absoluteFile
    }
}
