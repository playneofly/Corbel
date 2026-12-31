package com.example.core.ui.components

import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontWeight
import com.example.core.ui.theme.CorbelExtendedColors

/**
 * Lightweight, zero-overhead regex syntax highlighter for the Corbel code editor.
 * Runs cleanly on source files up to ~50 KB without external native libraries.
 */
object SyntaxHighlighter {
    private val kotlinKeywords = setOf(
        "package", "import", "class", "interface", "object", "fun", "val", "var", "if", "else",
        "when", "for", "while", "do", "return", "break", "continue", "true", "false", "null",
        "try", "catch", "finally", "throw", "in", "is", "as", "by", "override", "open",
        "abstract", "private", "protected", "public", "internal", "sealed", "data", "enum",
        "suspend", "inline", "companion", "this", "super", "typealias", "lateinit", "const"
    )
    private val jsKeywords = setOf(
        "import", "export", "from", "default", "function", "const", "let", "var", "return",
        "if", "else", "for", "while", "switch", "case", "break", "continue", "try", "catch",
        "finally", "throw", "new", "class", "extends", "implements", "interface", "type",
        "async", "await", "true", "false", "null", "undefined", "this", "super", "typeof", "in", "of"
    )
    private val pyKeywords = setOf(
        "def", "class", "import", "from", "as", "return", "if", "elif", "else", "for", "while",
        "break", "continue", "pass", "try", "except", "finally", "raise", "with", "yield",
        "lambda", "and", "or", "not", "in", "is", "True", "False", "None", "async", "await"
    )

    private val stringRegex = Regex(""""(?:\\.|[^"\\])*"|'(?:\\.|[^'\\])*'|`(?:\\.|[^`\\])*`""")
    private val numberRegex = Regex("""\b\d+(?:\.\d+)?[fFdDlL]?\b""")
    private val annotationRegex = Regex("""@[A-Za-z_][A-Za-z0-9_]*""")
    private val wordRegex = Regex("""\b[A-Za-z_][A-Za-z0-9_]*\b""")
    private val xmlTagRegex = Regex("""</?[A-Za-z][A-Za-z0-9_.:-]*""")
    private val xmlAttrRegex = Regex("""\b[A-Za-z_:][A-Za-z0-9_.:-]*(?=\s*=)""")

    fun highlight(code: String, filePath: String, colors: CorbelExtendedColors): AnnotatedString {
        if (code.length > 60_000) return AnnotatedString(code)
        val ext = filePath.substringAfterLast('.', "").lowercase()
        val isXml = ext in setOf("xml", "html", "htm", "svg")
        val isPython = ext == "py"
        val isJson = ext == "json"
        val isYaml = ext in setOf("yml", "yaml", "toml", "properties")
        val keywords = when (ext) {
            "kt", "kts", "java" -> kotlinKeywords
            "js", "jsx", "ts", "tsx", "mjs", "cjs" -> jsKeywords
            "py" -> pyKeywords
            "json" -> setOf("true", "false", "null")
            else -> kotlinKeywords + jsKeywords
        }

        return buildAnnotatedString {
            append(code)

            // Words / keywords / PascalCase types
            for (match in wordRegex.findAll(code)) {
                val word = match.value
                when {
                    word in keywords -> addStyle(
                        SpanStyle(color = colors.syntaxKeyword, fontWeight = FontWeight.Medium),
                        match.range.first,
                        match.range.last + 1
                    )
                    !isJson && !isYaml && word.first().isUpperCase() && word.any { it.isLowerCase() } -> {
                        addStyle(
                            SpanStyle(color = colors.syntaxType),
                            match.range.first,
                            match.range.last + 1
                        )
                    }
                }
            }

            if (isXml) {
                for (m in xmlTagRegex.findAll(code)) {
                    addStyle(SpanStyle(color = colors.syntaxKeyword), m.range.first, m.range.last + 1)
                }
                for (m in xmlAttrRegex.findAll(code)) {
                    addStyle(SpanStyle(color = colors.syntaxType), m.range.first, m.range.last + 1)
                }
            } else {
                for (m in annotationRegex.findAll(code)) {
                    addStyle(SpanStyle(color = colors.syntaxAnnotation), m.range.first, m.range.last + 1)
                }
            }

            for (m in numberRegex.findAll(code)) {
                addStyle(SpanStyle(color = colors.syntaxNumber), m.range.first, m.range.last + 1)
            }

            for (m in stringRegex.findAll(code)) {
                addStyle(SpanStyle(color = colors.syntaxString), m.range.first, m.range.last + 1)
            }

            // Comments override inner tokens cleanly
            var lineStart = 0
            while (lineStart < code.length) {
                val lineEnd = code.indexOf('\n', lineStart).let { if (it == -1) code.length else it }
                val line = code.substring(lineStart, lineEnd)
                val trimmedStart = line.indexOfFirst { !it.isWhitespace() }
                if (trimmedStart >= 0) {
                    val tokenIdx = when {
                        isPython || isYaml -> if (line[trimmedStart] == '#') trimmedStart else -1
                        else -> {
                            val idx = line.indexOf("//")
                            if (idx >= 0 && !isInsideQuotes(line, idx)) idx else -1
                        }
                    }
                    if (tokenIdx >= 0) {
                        addStyle(
                            SpanStyle(color = colors.syntaxComment),
                            lineStart + tokenIdx,
                            lineEnd
                        )
                    }
                }
                lineStart = lineEnd + 1
            }
        }
    }

    private fun isInsideQuotes(line: String, targetIdx: Int): Boolean {
        var inDouble = false
        var inSingle = false
        var i = 0
        while (i < targetIdx) {
            val c = line[i]
            if (c == '\\') {
                i += 2
                continue
            }
            if (c == '"' && !inSingle) inDouble = !inDouble
            else if (c == '\'' && !inDouble) inSingle = !inSingle
            i++
        }
        return inDouble || inSingle
    }
}
