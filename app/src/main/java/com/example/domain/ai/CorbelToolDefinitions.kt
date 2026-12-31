package com.example.domain.ai

import kotlinx.serialization.json.buildJsonArray
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put
import kotlinx.serialization.json.putJsonObject

/**
 * The six project file tools available to AI engineering sessions.
 * Read-only tools execute automatically; write/edit/delete require user approval.
 */
object CorbelToolDefinitions {
    const val LIST_FILES = "list_files"
    const val READ_FILE = "read_file"
    const val SEARCH = "search"
    const val WRITE_FILE = "write_file"
    const val EDIT_FILE = "edit_file"
    const val DELETE_FILE = "delete_file"

    val readOnlyTools: Set<String> = setOf(LIST_FILES, READ_FILE, SEARCH)
    val mutatingTools: Set<String> = setOf(WRITE_FILE, EDIT_FILE, DELETE_FILE)

    val all: List<AiToolDefinition> = listOf(
        AiToolDefinition(
            name = LIST_FILES,
            description = "List files and folders inside the project directory. Paths are relative to the project root.",
            parametersSchema = buildJsonObject {
                put("type", "object")
                putJsonObject("properties") {
                    putJsonObject("path") {
                        put("type", "string")
                        put("description", "Optional relative folder path (empty or '.' for root).")
                    }
                    putJsonObject("recursive") {
                        put("type", "boolean")
                        put("description", "Whether to list nested directories recursively (default true).")
                    }
                }
            }
        ),
        AiToolDefinition(
            name = READ_FILE,
            description = "Read UTF-8 text content of a project file with line numbers.",
            parametersSchema = buildJsonObject {
                put("type", "object")
                putJsonObject("properties") {
                    putJsonObject("path") {
                        put("type", "string")
                        put("description", "Relative path to the file.")
                    }
                    putJsonObject("start_line") {
                        put("type", "integer")
                        put("description", "Optional 1-indexed start line.")
                    }
                    putJsonObject("end_line") {
                        put("type", "integer")
                        put("description", "Optional 1-indexed end line.")
                    }
                }
                put("required", buildJsonArray { add(kotlinx.serialization.json.JsonPrimitive("path")) })
            }
        ),
        AiToolDefinition(
            name = SEARCH,
            description = "Search for a text query across project text files and return matching file paths and line numbers.",
            parametersSchema = buildJsonObject {
                put("type", "object")
                putJsonObject("properties") {
                    putJsonObject("query") {
                        put("type", "string")
                        put("description", "Text snippet to search for.")
                    }
                    putJsonObject("path") {
                        put("type", "string")
                        put("description", "Optional relative directory to narrow the search.")
                    }
                    putJsonObject("case_sensitive") {
                        put("type", "boolean")
                        put("description", "Whether search should match case (default false).")
                    }
                }
                put("required", buildJsonArray { add(kotlinx.serialization.json.JsonPrimitive("query")) })
            }
        ),
        AiToolDefinition(
            name = WRITE_FILE,
            description = "Create a new file or overwrite an existing file with full content. Displayed as a diff and applied only after user approval.",
            parametersSchema = buildJsonObject {
                put("type", "object")
                putJsonObject("properties") {
                    putJsonObject("path") {
                        put("type", "string")
                        put("description", "Relative file path inside the project root.")
                    }
                    putJsonObject("content") {
                        put("type", "string")
                        put("description", "Complete UTF-8 file content.")
                    }
                }
                put(
                    "required",
                    buildJsonArray {
                        add(kotlinx.serialization.json.JsonPrimitive("path"))
                        add(kotlinx.serialization.json.JsonPrimitive("content"))
                    }
                )
            }
        ),
        AiToolDefinition(
            name = EDIT_FILE,
            description = "Replace one exact unique text snippet inside an existing file. Displayed as a diff and applied only after user approval.",
            parametersSchema = buildJsonObject {
                put("type", "object")
                putJsonObject("properties") {
                    putJsonObject("path") {
                        put("type", "string")
                        put("description", "Relative file path inside the project root.")
                    }
                    putJsonObject("old_text") {
                        put("type", "string")
                        put("description", "Exact existing text to replace (must appear once).")
                    }
                    putJsonObject("new_text") {
                        put("type", "string")
                        put("description", "Replacement text.")
                    }
                }
                put(
                    "required",
                    buildJsonArray {
                        add(kotlinx.serialization.json.JsonPrimitive("path"))
                        add(kotlinx.serialization.json.JsonPrimitive("old_text"))
                        add(kotlinx.serialization.json.JsonPrimitive("new_text"))
                    }
                )
            }
        ),
        AiToolDefinition(
            name = DELETE_FILE,
            description = "Delete a file inside the project root. Always requires explicit user confirmation.",
            parametersSchema = buildJsonObject {
                put("type", "object")
                putJsonObject("properties") {
                    putJsonObject("path") {
                        put("type", "string")
                        put("description", "Relative file path to delete.")
                    }
                }
                put("required", buildJsonArray { add(kotlinx.serialization.json.JsonPrimitive("path")) })
            }
        )
    )

    fun buildSystemPrompt(
        projectName: String,
        language: String,
        framework: String,
        description: String
    ): String = buildString {
        appendLine("You are Corbel, a focused software engineering agent operating inside a local project workspace.")
        appendLine("Project: $projectName")
        appendLine("Language: $language")
        if (framework.isNotBlank()) appendLine("Framework: $framework")
        if (description.isNotBlank()) appendLine("Description: $description")
        appendLine()
        appendLine("Rules:")
        appendLine("- Inspect files using list_files, read_file, and search before making assumptions.")
        appendLine("- Never claim a file was changed unless the tool result confirms it was approved and applied.")
        appendLine("- Prefer edit_file for targeted changes; use write_file for new files or full rewrites.")
        appendLine("- If a user rejects a file change or deletion, acknowledge it and ask how they'd like to proceed.")
        appendLine("- Keep all paths relative to the project root. Never attempt to escape the root directory.")
        appendLine("- Corbel does not yet have an on-device BuildRunner; never fabricate build logs, test output, or APK artifacts.")
    }
}
