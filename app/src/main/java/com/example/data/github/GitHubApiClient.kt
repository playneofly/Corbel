package com.example.data.github

import com.example.data.files.SafePath
import com.example.domain.model.GitHubBranch
import com.example.domain.model.GitHubRepo
import com.example.domain.model.GitHubUser
import com.example.domain.model.LocalGitChange
import com.example.domain.model.LocalGitChangeType
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.booleanOrNull
import kotlinx.serialization.json.buildJsonArray
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.intOrNull
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.put
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import java.net.URLEncoder
import java.util.Base64

class GitHubRemoteAheadException(message: String) : Exception(message)

class GitHubApiException(val code: Int, message: String) : Exception(message)

data class RemoteRepoFile(
    val path: String,
    val sha: String,
    val content: String
)

data class RemoteTreeSnapshot(
    val commitSha: String?,
    val isEmpty: Boolean,
    val files: List<RemoteRepoFile>
)

data class PushResult(
    val newCommitSha: String,
    val usedContentsBootstrap: Boolean
)

/**
 * GitHub REST API client (HTTPS only, fine-grained PAT, zero secret logging).
 * Handles empty repositories via the Contents API before using the Git Data API,
 * checks remote HEAD before pushing, and never force pushes.
 */
class GitHubApiClient(
    private val httpClient: OkHttpClient
) {
    private val json = Json { ignoreUnknownKeys = true }
    private val jsonMediaType = "application/json; charset=utf-8".toMediaType()
    private val baseUrl = "https://api.github.com"

    suspend fun getUser(token: String): Result<GitHubUser> = withContext(Dispatchers.IO) {
        if (token.isBlank()) return@withContext Result.failure(GitHubApiException(401, "Missing GitHub token"))
        try {
            val req = baseRequest(token, "$baseUrl/user").get().build()
            httpClient.newCall(req).execute().use { resp ->
                val body = resp.body?.string().orEmpty()
                if (!resp.isSuccessful) return@withContext Result.failure(parseError(resp.code, body))
                val obj = json.parseToJsonElement(body).jsonObject
                val login = obj["login"]?.jsonPrimitive?.contentOrNull
                    ?: return@withContext Result.failure(GitHubApiException(500, "Missing login field"))
                val name = obj["name"]?.jsonPrimitive?.contentOrNull
                Result.success(GitHubUser(login = login, name = name))
            }
        } catch (e: Exception) {
            Result.failure(e)
        }
    }

    suspend fun listRepositories(token: String): Result<List<GitHubRepo>> = withContext(Dispatchers.IO) {
        try {
            val req = baseRequest(token, "$baseUrl/user/repos?per_page=100&sort=updated")
                .get()
                .build()
            httpClient.newCall(req).execute().use { resp ->
                val body = resp.body?.string().orEmpty()
                if (!resp.isSuccessful) return@withContext Result.failure(parseError(resp.code, body))
                val arr = json.parseToJsonElement(body).jsonArray
                val repos = arr.mapNotNull { elem ->
                    val obj = elem.jsonObject
                    val name = obj["name"]?.jsonPrimitive?.contentOrNull ?: return@mapNotNull null
                    val owner = obj["owner"]?.jsonObject?.get("login")?.jsonPrimitive?.contentOrNull
                        ?: return@mapNotNull null
                    val size = obj["size"]?.jsonPrimitive?.intOrNull ?: 0
                    GitHubRepo(
                        owner = owner,
                        name = name,
                        fullName = obj["full_name"]?.jsonPrimitive?.contentOrNull ?: "$owner/$name",
                        description = obj["description"]?.jsonPrimitive?.contentOrNull,
                        defaultBranch = obj["default_branch"]?.jsonPrimitive?.contentOrNull ?: "main",
                        isPrivate = obj["private"]?.jsonPrimitive?.booleanOrNull ?: false,
                        isEmpty = size == 0,
                        updatedAt = obj["updated_at"]?.jsonPrimitive?.contentOrNull
                    )
                }
                Result.success(repos)
            }
        } catch (e: Exception) {
            Result.failure(e)
        }
    }

    suspend fun listBranches(
        token: String,
        owner: String,
        repo: String
    ): Result<List<GitHubBranch>> = withContext(Dispatchers.IO) {
        try {
            val req = baseRequest(token, "$baseUrl/repos/${enc(owner)}/${enc(repo)}/branches?per_page=100")
                .get()
                .build()
            httpClient.newCall(req).execute().use { resp ->
                val body = resp.body?.string().orEmpty()
                if (!resp.isSuccessful) return@withContext Result.failure(parseError(resp.code, body))
                val arr = json.parseToJsonElement(body).jsonArray
                val branches = arr.mapNotNull { elem ->
                    val obj = elem.jsonObject
                    val name = obj["name"]?.jsonPrimitive?.contentOrNull ?: return@mapNotNull null
                    val sha = obj["commit"]?.jsonObject?.get("sha")?.jsonPrimitive?.contentOrNull
                        ?: return@mapNotNull null
                    GitHubBranch(name = name, commitSha = sha)
                }
                Result.success(branches)
            }
        } catch (e: Exception) {
            Result.failure(e)
        }
    }

    suspend fun getBranchHeadSha(
        token: String,
        owner: String,
        repo: String,
        branch: String
    ): Result<String?> = withContext(Dispatchers.IO) {
        try {
            val encodedBranch = URLEncoder.encode(branch, "UTF-8").replace("+", "%20")
            val req = baseRequest(
                token,
                "$baseUrl/repos/${enc(owner)}/${enc(repo)}/git/ref/heads/$encodedBranch"
            ).get().build()
            httpClient.newCall(req).execute().use { resp ->
                val body = resp.body?.string().orEmpty()
                if (resp.code == 404 || resp.code == 409) {
                    // 409 = Git Repository is empty; 404 = branch doesn't exist yet
                    return@withContext Result.success(null)
                }
                if (!resp.isSuccessful) return@withContext Result.failure(parseError(resp.code, body))
                val obj = json.parseToJsonElement(body).jsonObject
                val sha = obj["object"]?.jsonObject?.get("sha")?.jsonPrimitive?.contentOrNull
                Result.success(sha)
            }
        } catch (e: Exception) {
            Result.failure(e)
        }
    }

    suspend fun fetchRepoFiles(
        token: String,
        owner: String,
        repo: String,
        branch: String,
        maxFiles: Int = 150
    ): Result<RemoteTreeSnapshot> = withContext(Dispatchers.IO) {
        val headSha = getBranchHeadSha(token, owner, repo, branch)
            .getOrElse { return@withContext Result.failure(it) }
            ?: return@withContext Result.success(
                RemoteTreeSnapshot(commitSha = null, isEmpty = true, files = emptyList())
            )

        try {
            val treeReq = baseRequest(
                token,
                "$baseUrl/repos/${enc(owner)}/${enc(repo)}/git/trees/$headSha?recursive=1"
            ).get().build()
            val treeEntries = httpClient.newCall(treeReq).execute().use { resp ->
                val body = resp.body?.string().orEmpty()
                if (resp.code == 409) {
                    return@withContext Result.success(
                        RemoteTreeSnapshot(commitSha = null, isEmpty = true, files = emptyList())
                    )
                }
                if (!resp.isSuccessful) return@withContext Result.failure(parseError(resp.code, body))
                val root = json.parseToJsonElement(body).jsonObject
                root["tree"]?.jsonArray ?: JsonArray(emptyList())
            }

            val files = mutableListOf<RemoteRepoFile>()
            for (elem in treeEntries) {
                if (files.size >= maxFiles) break
                val entry = elem.jsonObject
                val type = entry["type"]?.jsonPrimitive?.contentOrNull
                val path = entry["path"]?.jsonPrimitive?.contentOrNull ?: continue
                val sha = entry["sha"]?.jsonPrimitive?.contentOrNull ?: continue
                val size = entry["size"]?.jsonPrimitive?.intOrNull ?: 0
                if (type != "blob") continue
                if (!SafePath.isSafeRelativePath(path)) continue
                if (size > MAX_IMPORT_FILE_BYTES) continue
                if (isBinaryExtension(path)) continue

                val blobReq = baseRequest(
                    token,
                    "$baseUrl/repos/${enc(owner)}/${enc(repo)}/git/blobs/$sha"
                ).get().build()
                val textContent = httpClient.newCall(blobReq).execute().use { resp ->
                    if (!resp.isSuccessful) return@use null
                    val body = resp.body?.string().orEmpty()
                    val obj = json.parseToJsonElement(body).jsonObject
                    val encType = obj["encoding"]?.jsonPrimitive?.contentOrNull
                    val raw = obj["content"]?.jsonPrimitive?.contentOrNull ?: return@use null
                    if (encType == "base64") {
                        val cleaned = raw.replace("\n", "").replace("\r", "")
                        val bytes = Base64.getDecoder().decode(cleaned)
                        if (bytes.any { it == 0.toByte() }) return@use null
                        String(bytes, Charsets.UTF_8)
                    } else {
                        raw
                    }
                }
                if (textContent != null) {
                    files.add(RemoteRepoFile(path = path, sha = sha, content = textContent))
                }
            }
            Result.success(
                RemoteTreeSnapshot(commitSha = headSha, isEmpty = false, files = files)
            )
        } catch (e: Exception) {
            Result.failure(e)
        }
    }

    /**
     * Commits and pushes selected local changes.
     * - If the repository is empty (expectedBaseSha == null and remote HEAD == null), creates the
     *   first file via the Contents API before committing any remaining files via the Git Data API.
     * - If the remote branch moved ahead of expectedBaseSha, aborts with [GitHubRemoteAheadException].
     * - Never force pushes (`force = false`).
     */
    suspend fun commitAndPush(
        token: String,
        owner: String,
        repo: String,
        branch: String,
        expectedBaseSha: String?,
        commitMessage: String,
        changes: List<LocalGitChange>
    ): Result<PushResult> = withContext(Dispatchers.IO) {
        if (changes.isEmpty()) {
            return@withContext Result.failure(IllegalArgumentException("No changes to commit"))
        }
        val currentRemoteHead = getBranchHeadSha(token, owner, repo, branch)
            .getOrElse { return@withContext Result.failure(it) }

        if (expectedBaseSha != null && currentRemoteHead != null && currentRemoteHead != expectedBaseSha) {
            return@withContext Result.failure(
                GitHubRemoteAheadException(
                    "Remote branch '$branch' has new commits. Pull before pushing (force push is disabled)."
                )
            )
        }
        if (expectedBaseSha == null && currentRemoteHead != null) {
            return@withContext Result.failure(
                GitHubRemoteAheadException(
                    "Remote branch '$branch' already contains commits. Pull first."
                )
            )
        }

        var workingBaseSha = currentRemoteHead
        var remaining = changes
        var usedBootstrap = false

        // Empty repository requires a first file via Contents API before Git Data API works.
        if (workingBaseSha == null) {
            val firstFile = changes.firstOrNull { it.type != LocalGitChangeType.DELETED }
                ?: return@withContext Result.failure(
                    IllegalArgumentException("Cannot initialize an empty repository with only deletions")
                )
            val bootstrapSha = putFileViaContentsApi(
                token = token,
                owner = owner,
                repo = repo,
                branch = branch,
                path = firstFile.path,
                content = firstFile.afterContent.orEmpty(),
                message = commitMessage
            ).getOrElse { return@withContext Result.failure(it) }
            workingBaseSha = bootstrapSha
            remaining = changes.filterNot { it.path == firstFile.path }
            usedBootstrap = true
            if (remaining.isEmpty()) {
                return@withContext Result.success(
                    PushResult(newCommitSha = bootstrapSha, usedContentsBootstrap = true)
                )
            }
        }

        // Now use Git Data API to commit all remaining changes atomically.
        try {
            val baseCommitReq = baseRequest(
                token,
                "$baseUrl/repos/${enc(owner)}/${enc(repo)}/git/commits/$workingBaseSha"
            ).get().build()
            val baseTreeSha = httpClient.newCall(baseCommitReq).execute().use { resp ->
                val body = resp.body?.string().orEmpty()
                if (!resp.isSuccessful) return@withContext Result.failure(parseError(resp.code, body))
                val obj = json.parseToJsonElement(body).jsonObject
                obj["tree"]?.jsonObject?.get("sha")?.jsonPrimitive?.contentOrNull
                    ?: return@withContext Result.failure(GitHubApiException(500, "Missing base tree SHA"))
            }

            val treeItems = mutableListOf<JsonObject>()
            for (change in remaining) {
                if (change.type == LocalGitChangeType.DELETED) {
                    treeItems.add(
                        buildJsonObject {
                            put("path", change.path)
                            put("mode", "100644")
                            put("type", "blob")
                            put("sha", JsonNull)
                        }
                    )
                } else {
                    val blobSha = createBlob(
                        token, owner, repo, change.afterContent.orEmpty()
                    ).getOrElse { return@withContext Result.failure(it) }
                    treeItems.add(
                        buildJsonObject {
                            put("path", change.path)
                            put("mode", "100644")
                            put("type", "blob")
                            put("sha", blobSha)
                        }
                    )
                }
            }

            val newTreePayload = buildJsonObject {
                put("base_tree", baseTreeSha)
                put("tree", JsonArray(treeItems))
            }.toString()
            val newTreeReq = baseRequest(
                token,
                "$baseUrl/repos/${enc(owner)}/${enc(repo)}/git/trees"
            ).post(newTreePayload.toRequestBody(jsonMediaType)).build()
            val newTreeSha = httpClient.newCall(newTreeReq).execute().use { resp ->
                val body = resp.body?.string().orEmpty()
                if (!resp.isSuccessful) return@withContext Result.failure(parseError(resp.code, body))
                json.parseToJsonElement(body).jsonObject["sha"]?.jsonPrimitive?.contentOrNull
                    ?: return@withContext Result.failure(GitHubApiException(500, "Missing new tree SHA"))
            }

            val newCommitPayload = buildJsonObject {
                put("message", commitMessage)
                put("tree", newTreeSha)
                put("parents", buildJsonArray { add(kotlinx.serialization.json.JsonPrimitive(workingBaseSha)) })
            }.toString()
            val newCommitReq = baseRequest(
                token,
                "$baseUrl/repos/${enc(owner)}/${enc(repo)}/git/commits"
            ).post(newCommitPayload.toRequestBody(jsonMediaType)).build()
            val newCommitSha = httpClient.newCall(newCommitReq).execute().use { resp ->
                val body = resp.body?.string().orEmpty()
                if (!resp.isSuccessful) return@withContext Result.failure(parseError(resp.code, body))
                json.parseToJsonElement(body).jsonObject["sha"]?.jsonPrimitive?.contentOrNull
                    ?: return@withContext Result.failure(GitHubApiException(500, "Missing new commit SHA"))
            }

            val encodedBranch = URLEncoder.encode(branch, "UTF-8").replace("+", "%20")
            val refPayload = buildJsonObject {
                put("sha", newCommitSha)
                put("force", false) // Never force push
            }.toString()
            val refReq = baseRequest(
                token,
                "$baseUrl/repos/${enc(owner)}/${enc(repo)}/git/refs/heads/$encodedBranch"
            ).patch(refPayload.toRequestBody(jsonMediaType)).build()
            httpClient.newCall(refReq).execute().use { resp ->
                val body = resp.body?.string().orEmpty()
                if (resp.code == 422) {
                    return@withContext Result.failure(
                        GitHubRemoteAheadException(
                            "Remote branch rejected non-fast-forward update. Pull first."
                        )
                    )
                }
                if (!resp.isSuccessful) return@withContext Result.failure(parseError(resp.code, body))
            }

            Result.success(PushResult(newCommitSha = newCommitSha, usedContentsBootstrap = usedBootstrap))
        } catch (e: Exception) {
            Result.failure(e)
        }
    }

    private suspend fun putFileViaContentsApi(
        token: String,
        owner: String,
        repo: String,
        branch: String,
        path: String,
        content: String,
        message: String
    ): Result<String> = withContext(Dispatchers.IO) {
        val encodedPath = path.split('/').joinToString("/") { URLEncoder.encode(it, "UTF-8").replace("+", "%20") }
        val encodedContent = Base64.getEncoder().encodeToString(content.toByteArray(Charsets.UTF_8))
        val payload = buildJsonObject {
            put("message", message)
            put("content", encodedContent)
            put("branch", branch)
        }.toString()
        val req = baseRequest(
            token,
            "$baseUrl/repos/${enc(owner)}/${enc(repo)}/contents/$encodedPath"
        ).put(payload.toRequestBody(jsonMediaType)).build()
        httpClient.newCall(req).execute().use { resp ->
            val body = resp.body?.string().orEmpty()
            if (!resp.isSuccessful) return@withContext Result.failure(parseError(resp.code, body))
            val obj = json.parseToJsonElement(body).jsonObject
            val commitSha = obj["commit"]?.jsonObject?.get("sha")?.jsonPrimitive?.contentOrNull
                ?: return@withContext Result.failure(GitHubApiException(500, "Missing bootstrap commit SHA"))
            Result.success(commitSha)
        }
    }

    private suspend fun createBlob(
        token: String,
        owner: String,
        repo: String,
        content: String
    ): Result<String> = withContext(Dispatchers.IO) {
        val b64 = Base64.getEncoder().encodeToString(content.toByteArray(Charsets.UTF_8))
        val payload = buildJsonObject {
            put("content", b64)
            put("encoding", "base64")
        }.toString()
        val req = baseRequest(
            token,
            "$baseUrl/repos/${enc(owner)}/${enc(repo)}/git/blobs"
        ).post(payload.toRequestBody(jsonMediaType)).build()
        httpClient.newCall(req).execute().use { resp ->
            val body = resp.body?.string().orEmpty()
            if (!resp.isSuccessful) return@withContext Result.failure(parseError(resp.code, body))
            val sha = json.parseToJsonElement(body).jsonObject["sha"]?.jsonPrimitive?.contentOrNull
                ?: return@withContext Result.failure(GitHubApiException(500, "Missing blob SHA"))
            Result.success(sha)
        }
    }

    private fun baseRequest(token: String, url: String): Request.Builder = Request.Builder()
        .url(url)
        .header("Authorization", "Bearer $token")
        .header("Accept", "application/vnd.github+json")
        .header("X-GitHub-Api-Version", "2022-11-28")
        .header("User-Agent", "Corbel-Android/1.0")

    private fun parseError(code: Int, body: String): GitHubApiException {
        val msg = try {
            json.parseToJsonElement(body).jsonObject["message"]?.jsonPrimitive?.contentOrNull
                ?: "GitHub HTTP $code"
        } catch (_: Exception) {
            body.take(200).ifBlank { "GitHub HTTP $code" }
        }
        return GitHubApiException(code, msg)
    }

    private fun enc(value: String): String =
        URLEncoder.encode(value, "UTF-8").replace("+", "%20")

    private fun isBinaryExtension(path: String): Boolean {
        val ext = path.substringAfterLast('.', "").lowercase()
        return ext in setOf(
            "png", "jpg", "jpeg", "gif", "webp", "ico", "bmp", "pdf",
            "zip", "tar", "gz", "jar", "apk", "aab", "so", "dex", "class",
            "ttf", "otf", "woff", "woff2", "mp3", "mp4", "wav", "ogg"
        )
    }

    companion object {
        private const val MAX_IMPORT_FILE_BYTES = 512 * 1024
    }
}
