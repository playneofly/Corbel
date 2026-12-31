package com.example.data.files

import com.example.domain.model.ProjectFileNode
import com.example.domain.model.SearchMatch
import java.io.File
import java.io.IOException

/**
 * Manages files inside private app storage for all Corbel projects.
 * Every operation validates paths via [SafePath] before touching the filesystem.
 */
class ProjectFileManager(
    private val projectsBaseDir: File
) {
    init {
        if (!projectsBaseDir.exists()) {
            projectsBaseDir.mkdirs()
        }
    }

    fun getProjectRoot(rootDirName: String): File {
        val root = SafePath.resolve(projectsBaseDir, rootDirName, allowRoot = false)
        if (!root.exists()) {
            root.mkdirs()
        }
        return root
    }

    fun deleteProjectRoot(rootDirName: String) {
        val root = SafePath.resolve(projectsBaseDir, rootDirName, allowRoot = false)
        if (root.exists()) {
            root.deleteRecursively()
        }
    }

    fun listFiles(
        rootDirName: String,
        relativeDir: String = "",
        recursive: Boolean = true
    ): List<ProjectFileNode> {
        val projectRoot = getProjectRoot(rootDirName)
        val startDir = SafePath.resolve(projectRoot, relativeDir, allowRoot = true)
        if (!startDir.exists() || !startDir.isDirectory) return emptyList()

        val result = mutableListOf<ProjectFileNode>()
        fun walk(dir: File, depth: Int) {
            val children = dir.listFiles()
                ?.filterNot { it.name == ".git" }
                ?.sortedWith(compareBy<File>({ !it.isDirectory }, { it.name.lowercase() }))
                ?: return
            for (child in children) {
                val rel = SafePath.relativeToRoot(projectRoot, child)
                result.add(
                    ProjectFileNode(
                        path = rel,
                        name = child.name,
                        isDirectory = child.isDirectory,
                        sizeBytes = if (child.isFile) child.length() else 0L,
                        depth = depth
                    )
                )
                if (recursive && child.isDirectory) {
                    walk(child, depth + 1)
                }
            }
        }
        walk(startDir, 0)
        return result
    }

    fun listAllFilePaths(rootDirName: String): List<String> =
        listFiles(rootDirName, "", recursive = true)
            .filter { !it.isDirectory }
            .map { it.path }

    fun countFiles(rootDirName: String): Int = listAllFilePaths(rootDirName).size

    fun readFile(rootDirName: String, relativePath: String): String {
        val projectRoot = getProjectRoot(rootDirName)
        val file = SafePath.resolve(projectRoot, relativePath, allowRoot = false)
        if (!file.exists() || !file.isFile) {
            throw IOException("File not found: $relativePath")
        }
        if (isBinaryFile(file)) {
            throw BinaryFileException("Binary file cannot be read as text: $relativePath")
        }
        return file.readText(Charsets.UTF_8)
    }

    fun readFileOrNull(rootDirName: String, relativePath: String): String? {
        val projectRoot = getProjectRoot(rootDirName)
        val file = SafePath.resolve(projectRoot, relativePath, allowRoot = false)
        if (!file.exists() || !file.isFile || isBinaryFile(file)) return null
        return file.readText(Charsets.UTF_8)
    }

    fun readFileBytes(rootDirName: String, relativePath: String): ByteArray {
        val projectRoot = getProjectRoot(rootDirName)
        val file = SafePath.resolve(projectRoot, relativePath, allowRoot = false)
        if (!file.exists() || !file.isFile) {
            throw IOException("File not found: $relativePath")
        }
        return file.readBytes()
    }

    fun readFileLines(
        rootDirName: String,
        relativePath: String,
        startLine: Int? = null,
        endLine: Int? = null
    ): String {
        val text = readFile(rootDirName, relativePath)
        val lines = text.replace("\r\n", "\n").split('\n')
        val from = ((startLine ?: 1) - 1).coerceIn(0, (lines.size - 1).coerceAtLeast(0))
        val to = (endLine ?: lines.size).coerceIn(from + 1, lines.size)
        return lines.subList(from, to).mapIndexed { index, line ->
            "${from + index + 1}| $line"
        }.joinToString("\n")
    }

    fun fileExists(rootDirName: String, relativePath: String): Boolean {
        val projectRoot = getProjectRoot(rootDirName)
        return SafePath.resolve(projectRoot, relativePath, allowRoot = false).exists()
    }

    fun writeFile(rootDirName: String, relativePath: String, content: String): String {
        val projectRoot = getProjectRoot(rootDirName)
        val target = SafePath.resolve(projectRoot, relativePath, allowRoot = false)
        target.parentFile?.let { parent ->
            if (!parent.exists()) parent.mkdirs()
        }
        target.writeText(content, Charsets.UTF_8)
        return SafePath.relativeToRoot(projectRoot, target)
    }

    fun writeBytes(rootDirName: String, relativePath: String, bytes: ByteArray): String {
        val projectRoot = getProjectRoot(rootDirName)
        val target = SafePath.resolve(projectRoot, relativePath, allowRoot = false)
        target.parentFile?.let { parent ->
            if (!parent.exists()) parent.mkdirs()
        }
        target.writeBytes(bytes)
        return SafePath.relativeToRoot(projectRoot, target)
    }

    fun createDirectory(rootDirName: String, relativePath: String): String {
        val projectRoot = getProjectRoot(rootDirName)
        val target = SafePath.resolve(projectRoot, relativePath, allowRoot = false)
        if (!target.exists() && !target.mkdirs()) {
            throw IOException("Failed to create folder: $relativePath")
        }
        return SafePath.relativeToRoot(projectRoot, target)
    }

    fun rename(rootDirName: String, oldRelativePath: String, newRelativePath: String): String {
        val projectRoot = getProjectRoot(rootDirName)
        val source = SafePath.resolve(projectRoot, oldRelativePath, allowRoot = false)
        val dest = SafePath.resolve(projectRoot, newRelativePath, allowRoot = false)
        if (!source.exists()) {
            throw IOException("Source does not exist: $oldRelativePath")
        }
        if (dest.exists()) {
            throw IOException("Destination already exists: $newRelativePath")
        }
        dest.parentFile?.let { if (!it.exists()) it.mkdirs() }
        if (!source.renameTo(dest)) {
            throw IOException("Failed to rename $oldRelativePath to $newRelativePath")
        }
        return SafePath.relativeToRoot(projectRoot, dest)
    }

    fun delete(rootDirName: String, relativePath: String): Boolean {
        val projectRoot = getProjectRoot(rootDirName)
        val target = SafePath.resolve(projectRoot, relativePath, allowRoot = false)
        if (!target.exists()) return false
        return if (target.isDirectory) target.deleteRecursively() else target.delete()
    }

    fun search(
        rootDirName: String,
        query: String,
        relativeDir: String = "",
        caseSensitive: Boolean = false,
        maxResults: Int = 80
    ): List<SearchMatch> {
        if (query.isBlank()) return emptyList()
        val projectRoot = getProjectRoot(rootDirName)
        val startDir = SafePath.resolve(projectRoot, relativeDir, allowRoot = true)
        if (!startDir.exists()) return emptyList()

        val matches = mutableListOf<SearchMatch>()
        fun scan(dir: File) {
            if (matches.size >= maxResults) return
            val children = dir.listFiles()
                ?.filterNot { it.name == ".git" }
                ?.sortedBy { it.name.lowercase() }
                ?: return
            for (child in children) {
                if (matches.size >= maxResults) return
                if (child.isDirectory) {
                    scan(child)
                } else if (child.isFile && child.length() <= MAX_SEARCH_FILE_BYTES && !isBinaryFile(child)) {
                    val rel = SafePath.relativeToRoot(projectRoot, child)
                    val lines = child.readLines(Charsets.UTF_8)
                    for (idx in lines.indices) {
                        if (lines[idx].contains(query, ignoreCase = !caseSensitive)) {
                            matches.add(
                                SearchMatch(
                                    path = rel,
                                    lineNumber = idx + 1,
                                    lineContent = lines[idx].trim().take(200)
                                )
                            )
                            if (matches.size >= maxResults) return
                        }
                    }
                }
            }
        }
        scan(startDir)
        return matches
    }

    /**
     * Applies an exact single-occurrence replacement in memory and returns the updated text.
     */
    fun computeEditReplacement(
        currentContent: String,
        oldText: String,
        newText: String
    ): Result<String> {
        if (oldText.isEmpty()) {
            return Result.failure(IllegalArgumentException("old_text cannot be empty"))
        }
        val firstIdx = currentContent.indexOf(oldText)
        if (firstIdx == -1) {
            return Result.failure(IllegalArgumentException("old_text was not found in the file"))
        }
        val secondIdx = currentContent.indexOf(oldText, startIndex = firstIdx + oldText.length)
        if (secondIdx != -1) {
            return Result.failure(
                IllegalArgumentException("old_text matched multiple locations; include more surrounding context")
            )
        }
        val updated = currentContent.substring(0, firstIdx) + newText +
            currentContent.substring(firstIdx + oldText.length)
        return Result.success(updated)
    }

    fun writeStarterFiles(
        rootDirName: String,
        projectName: String,
        language: String,
        framework: String,
        description: String
    ) {
        val readme = buildString {
            appendLine("# $projectName")
            if (description.isNotBlank()) {
                appendLine()
                appendLine(description)
            }
            appendLine()
            appendLine("- Language: $language")
            if (framework.isNotBlank()) {
                appendLine("- Framework: $framework")
            }
        }
        writeFile(rootDirName, "README.md", readme)

        when (language.lowercase()) {
            "kotlin" -> {
                writeFile(
                    rootDirName,
                    "src/Main.kt",
                    """
                    fun main() {
                        println("Hello from $projectName")
                    }
                    """.trimIndent() + "\n"
                )
            }
            "python" -> {
                writeFile(
                    rootDirName,
                    "main.py",
                    """
                    def main() -> None:
                        print("Hello from $projectName")


                    if __name__ == "__main__":
                        main()
                    """.trimIndent() + "\n"
                )
            }
            "typescript", "javascript" -> {
                val ext = if (language.lowercase() == "typescript") "ts" else "js"
                writeFile(
                    rootDirName,
                    "src/index.$ext",
                    """
                    export function greet(name = "$projectName") {
                      return `Hello from ${'$'}{name}`;
                    }

                    console.log(greet());
                    """.trimIndent() + "\n"
                )
            }
            "html", "web" -> {
                writeFile(
                    rootDirName,
                    "index.html",
                    """
                    <!doctype html>
                    <html lang="en">
                    <head>
                      <meta charset="utf-8" />
                      <meta name="viewport" content="width=device-width, initial-scale=1" />
                      <title>$projectName</title>
                    </head>
                    <body>
                      <h1>$projectName</h1>
                      <p>${description.ifBlank { "Workspace initialized with Corbel." }}</p>
                    </body>
                    </html>
                    """.trimIndent() + "\n"
                )
            }
            else -> {
                writeFile(rootDirName, "notes.txt", "$projectName\n")
            }
        }
    }

    private fun isBinaryFile(file: File): Boolean {
        val ext = file.extension.lowercase()
        if (ext in BINARY_EXTENSIONS) return true
        return try {
            val sample = ByteArray(512)
            val read = file.inputStream().use { it.read(sample) }
            for (i in 0 until read) {
                if (sample[i] == 0.toByte()) return true
            }
            false
        } catch (_: Exception) {
            false
        }
    }

    companion object {
        private const val MAX_SEARCH_FILE_BYTES = 512 * 1024L
        private val BINARY_EXTENSIONS = setOf(
            "png", "jpg", "jpeg", "gif", "webp", "ico", "bmp", "pdf",
            "zip", "tar", "gz", "jar", "apk", "aab", "so", "dex", "class",
            "ttf", "otf", "woff", "woff2", "mp3", "mp4", "wav", "ogg"
        )
    }
}

class BinaryFileException(message: String) : IOException(message)
