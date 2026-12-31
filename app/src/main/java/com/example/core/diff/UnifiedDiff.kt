package com.example.core.diff

import kotlin.math.max
import kotlin.math.min

enum class DiffLineType {
    CONTEXT,
    ADD,
    REMOVE,
    HEADER
}

data class DiffLine(
    val type: DiffLineType,
    val content: String,
    val oldLineNumber: Int? = null,
    val newLineNumber: Int? = null
)

data class DiffResult(
    val unifiedText: String,
    val lines: List<DiffLine>,
    val additions: Int,
    val deletions: Int
)

object UnifiedDiff {
    /**
     * Generates a compact unified diff with surrounding context lines.
     * Falls back cleanly to a full replace diff for very large files to keep UI & CPU fast.
     */
    fun compute(
        path: String,
        before: String?,
        after: String?,
        contextLines: Int = 3
    ): DiffResult {
        val oldLines = if (before.isNullOrEmpty() && before == null) emptyList() else splitLines(before ?: "")
        val newLines = if (after.isNullOrEmpty() && after == null) emptyList() else splitLines(after ?: "")

        if (before == after) {
            return DiffResult(
                unifiedText = "--- a/$path\n+++ b/$path\n",
                lines = emptyList(),
                additions = 0,
                deletions = 0
            )
        }

        val rawOps = if (oldLines.size.toLong() * newLines.size.toLong() > 160_000L) {
            simplePrefixSuffixDiff(oldLines, newLines)
        } else {
            lcsDiff(oldLines, newLines)
        }

        val additions = rawOps.count { it.type == DiffLineType.ADD }
        val deletions = rawOps.count { it.type == DiffLineType.REMOVE }

        val displayLines = mutableListOf<DiffLine>()
        val sb = StringBuilder()
        sb.appendLine("--- ${if (before == null) "/dev/null" else "a/$path"}")
        sb.appendLine("+++ ${if (after == null) "/dev/null" else "b/$path"}")
        displayLines.add(DiffLine(DiffLineType.HEADER, "--- ${if (before == null) "/dev/null" else "a/$path"}"))
        displayLines.add(DiffLine(DiffLineType.HEADER, "+++ ${if (after == null) "/dev/null" else "b/$path"}"))

        // Group changed indices into hunks
        val changeIndices = rawOps.indices.filter { rawOps[it].type != DiffLineType.CONTEXT }
        if (changeIndices.isEmpty()) {
            return DiffResult(sb.toString(), displayLines, 0, 0)
        }

        val hunks = mutableListOf<IntRange>()
        var start = max(0, changeIndices.first() - contextLines)
        var end = min(rawOps.lastIndex, changeIndices.first() + contextLines)
        for (i in 1 until changeIndices.size) {
            val idx = changeIndices[i]
            val hunkStart = max(0, idx - contextLines)
            val hunkEnd = min(rawOps.lastIndex, idx + contextLines)
            if (hunkStart <= end + 1) {
                end = max(end, hunkEnd)
            } else {
                hunks.add(start..end)
                start = hunkStart
                end = hunkEnd
            }
        }
        hunks.add(start..end)

        for (range in hunks) {
            val slice = rawOps.subList(range.first, range.last + 1)
            val oldStart = slice.firstNotNullOfOrNull { it.oldLineNumber } ?: 0
            val newStart = slice.firstNotNullOfOrNull { it.newLineNumber } ?: 0
            val oldCount = slice.count { it.type != DiffLineType.ADD }
            val newCount = slice.count { it.type != DiffLineType.REMOVE }
            val header = "@@ -$oldStart,$oldCount +$newStart,$newCount @@"
            sb.appendLine(header)
            displayLines.add(DiffLine(DiffLineType.HEADER, header))
            for (line in slice) {
                val prefix = when (line.type) {
                    DiffLineType.ADD -> "+"
                    DiffLineType.REMOVE -> "-"
                    DiffLineType.CONTEXT -> " "
                    DiffLineType.HEADER -> ""
                }
                sb.appendLine("$prefix${line.content}")
                displayLines.add(line)
            }
        }

        return DiffResult(
            unifiedText = sb.toString().trimEnd(),
            lines = displayLines,
            additions = additions,
            deletions = deletions
        )
    }

    fun parseUnified(unifiedText: String): List<DiffLine> {
        if (unifiedText.isBlank()) return emptyList()
        val result = mutableListOf<DiffLine>()
        var oldNum = 0
        var newNum = 0
        for (line in unifiedText.lines()) {
            when {
                line.startsWith("@@") -> {
                    val match = Regex("""@@ -(\d+)(?:,\d+)? \+(\d+)(?:,\d+)? @@""").find(line)
                    if (match != null) {
                        oldNum = match.groupValues[1].toIntOrNull() ?: 0
                        newNum = match.groupValues[2].toIntOrNull() ?: 0
                    }
                    result.add(DiffLine(DiffLineType.HEADER, line))
                }
                line.startsWith("---") || line.startsWith("+++") -> {
                    result.add(DiffLine(DiffLineType.HEADER, line))
                }
                line.startsWith("+") -> {
                    result.add(DiffLine(DiffLineType.ADD, line.drop(1), null, newNum++))
                }
                line.startsWith("-") -> {
                    result.add(DiffLine(DiffLineType.REMOVE, line.drop(1), oldNum++, null))
                }
                line.startsWith(" ") -> {
                    result.add(DiffLine(DiffLineType.CONTEXT, line.drop(1), oldNum++, newNum++))
                }
            }
        }
        return result
    }

    private fun splitLines(text: String): List<String> {
        if (text.isEmpty()) return emptyList()
        return text.replace("\r\n", "\n").split('\n')
    }

    private fun lcsDiff(oldLines: List<String>, newLines: List<String>): List<DiffLine> {
        val m = oldLines.size
        val n = newLines.size
        val dp = Array(m + 1) { IntArray(n + 1) }
        for (i in m - 1 downTo 0) {
            for (j in n - 1 downTo 0) {
                dp[i][j] = if (oldLines[i] == newLines[j]) {
                    dp[i + 1][j + 1] + 1
                } else {
                    max(dp[i + 1][j], dp[i][j + 1])
                }
            }
        }
        val ops = mutableListOf<DiffLine>()
        var i = 0
        var j = 0
        while (i < m && j < n) {
            when {
                oldLines[i] == newLines[j] -> {
                    ops.add(DiffLine(DiffLineType.CONTEXT, oldLines[i], i + 1, j + 1))
                    i++
                    j++
                }
                dp[i + 1][j] >= dp[i][j + 1] -> {
                    ops.add(DiffLine(DiffLineType.REMOVE, oldLines[i], i + 1, null))
                    i++
                }
                else -> {
                    ops.add(DiffLine(DiffLineType.ADD, newLines[j], null, j + 1))
                    j++
                }
            }
        }
        while (i < m) {
            ops.add(DiffLine(DiffLineType.REMOVE, oldLines[i], i + 1, null))
            i++
        }
        while (j < n) {
            ops.add(DiffLine(DiffLineType.ADD, newLines[j], null, j + 1))
            j++
        }
        return ops
    }

    private fun simplePrefixSuffixDiff(oldLines: List<String>, newLines: List<String>): List<DiffLine> {
        var prefix = 0
        val minLen = min(oldLines.size, newLines.size)
        while (prefix < minLen && oldLines[prefix] == newLines[prefix]) {
            prefix++
        }
        var suffix = 0
        while (suffix < (minLen - prefix) &&
            oldLines[oldLines.lastIndex - suffix] == newLines[newLines.lastIndex - suffix]
        ) {
            suffix++
        }
        val ops = mutableListOf<DiffLine>()
        for (i in 0 until prefix) {
            ops.add(DiffLine(DiffLineType.CONTEXT, oldLines[i], i + 1, i + 1))
        }
        for (i in prefix until oldLines.size - suffix) {
            ops.add(DiffLine(DiffLineType.REMOVE, oldLines[i], i + 1, null))
        }
        for (j in prefix until newLines.size - suffix) {
            ops.add(DiffLine(DiffLineType.ADD, newLines[j], null, j + 1))
        }
        val oldTailStart = oldLines.size - suffix
        val newTailStart = newLines.size - suffix
        for (k in 0 until suffix) {
            ops.add(
                DiffLine(
                    DiffLineType.CONTEXT,
                    oldLines[oldTailStart + k],
                    oldTailStart + k + 1,
                    newTailStart + k + 1
                )
            )
        }
        return ops
    }
}
