package com.example.network

import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext
import okhttp3.FormBody
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import org.json.JSONArray
import org.json.JSONObject

data class GitHubUserProfile(
    val login: String,
    val name: String? = null,
    val avatarUrl: String? = null,
    val hasGistScopeHint: Boolean = true
)

data class GitHubDeviceCodeInfo(
    val deviceCode: String,
    val userCode: String,
    val verificationUri: String,
    val expiresInSec: Int,
    val intervalSec: Int
)

data class GitHubUploadResult(
    val gistId: String,
    val htmlUrl: String,
    val updatedAt: String,
    val bytesUploaded: Int
)

data class GitHubDownloadResult(
    val gistId: String,
    val content: String,
    val updatedAt: String
)

/**
 * GitHub Private Gist Sync & Authentication Service.
 * Uses GitHub REST API v3 + OAuth 2.0 Device Flow.
 */
object GitHubGistSyncService {

    private const val API_BASE = "https://api.github.com"
    private const val API_VERSION = "2022-11-28"
    private const val JSON_MEDIA_TYPE = "application/json; charset=utf-8"

    const val BACKUP_FILENAME = "goony_vault_backup.json"
    private const val LEGACY_BACKUP_FILENAME = "goony_vault_backup.gv2"
    private const val GIST_DESCRIPTION = "Goony Vault Private Cloud Sync (URL-Only GZIP)"

    // Opens GitHub PAT creation with the `gist` scope pre-selected for 1-tap setup
    const val QUICK_TOKEN_CREATE_URL =
        "https://github.com/settings/tokens/new?scopes=gist&description=Goony+Vault+Sync"

    private fun buildApiRequest(url: String, token: String): Request.Builder {
        return Request.Builder()
            .url(url)
            .header("Accept", "application/vnd.github+json")
            .header("Authorization", "Bearer ${token.trim()}")
            .header("X-GitHub-Api-Version", API_VERSION)
    }

    suspend fun verifyToken(rawToken: String): Result<GitHubUserProfile> = withContext(Dispatchers.IO) {
        try {
            val token = rawToken.trim()
            if (token.isEmpty()) {
                return@withContext Result.failure(IllegalArgumentException("Token is empty"))
            }
            val request = buildApiRequest("$API_BASE/user", token).get().build()
            val response = NetworkClient.apiClient.newCall(request).await()
            val code = response.code
            val scopesHeader = response.header("X-OAuth-Scopes")
            val body = response.body?.string().orEmpty()
            response.close()

            if (code == 401) {
                return@withContext Result.failure(Exception("Invalid or expired GitHub token (401)"))
            }
            if (code !in 200..299) {
                return@withContext Result.failure(Exception("GitHub API error HTTP $code"))
            }

            val obj = JSONObject(body)
            val login = obj.optString("login", "").trim()
            if (login.isEmpty()) {
                return@withContext Result.failure(Exception("Unable to read GitHub account login"))
            }
            val hasGist = if (scopesHeader == null) {
                true // Fine-grained tokens don't send X-OAuth-Scopes header
            } else {
                scopesHeader.split(",").any { it.trim().equals("gist", ignoreCase = true) }
            }
            if (!hasGist) {
                return@withContext Result.failure(
                    Exception("Token is missing the 'gist' permission. Enable 'gist' scope and retry.")
                )
            }
            Result.success(
                GitHubUserProfile(
                    login = login,
                    name = obj.optString("name").takeIf { it.isNotBlank() && it != "null" },
                    avatarUrl = obj.optString("avatar_url").takeIf { it.isNotBlank() && it != "null" },
                    hasGistScopeHint = hasGist
                )
            )
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Result.failure(e)
        }
    }

    /**
     * Step 1 of GitHub Device Flow OAuth (requires OAuth App Client ID with Device Flow enabled).
     */
    suspend fun requestDeviceCode(clientId: String): Result<GitHubDeviceCodeInfo> = withContext(Dispatchers.IO) {
        try {
            val cleanId = clientId.trim()
            if (cleanId.isEmpty()) {
                return@withContext Result.failure(IllegalArgumentException("GitHub OAuth Client ID is required for Device Code login"))
            }
            val formBody = FormBody.Builder()
                .add("client_id", cleanId)
                .add("scope", "gist")
                .build()
            val request = Request.Builder()
                .url("https://github.com/login/device/code")
                .header("Accept", "application/json")
                .post(formBody)
                .build()
            val response = NetworkClient.apiClient.newCall(request).await()
            val code = response.code
            val body = response.body?.string().orEmpty()
            response.close()

            if (code !in 200..299) {
                return@withContext Result.failure(Exception("GitHub Device Flow request failed (HTTP $code)"))
            }
            val obj = JSONObject(body)
            val err = obj.optString("error", "")
            if (err.isNotEmpty()) {
                return@withContext Result.failure(Exception(obj.optString("error_description", err)))
            }
            Result.success(
                GitHubDeviceCodeInfo(
                    deviceCode = obj.getString("device_code"),
                    userCode = obj.getString("user_code"),
                    verificationUri = obj.optString("verification_uri", "https://github.com/login/device"),
                    expiresInSec = obj.optInt("expires_in", 900),
                    intervalSec = obj.optInt("interval", 5).coerceAtLeast(5)
                )
            )
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Result.failure(e)
        }
    }

    /**
     * Step 2 of GitHub Device Flow OAuth: polls GitHub until the user completes authorization.
     */
    suspend fun pollForDeviceAccessToken(
        clientId: String,
        deviceInfo: GitHubDeviceCodeInfo
    ): Result<String> = withContext(Dispatchers.IO) {
        val cleanId = clientId.trim()
        var currentIntervalMs = (deviceInfo.intervalSec.coerceAtLeast(5)) * 1000L
        val deadlineMs = System.currentTimeMillis() + (deviceInfo.expiresInSec.coerceAtLeast(60) * 1000L)

        while (System.currentTimeMillis() < deadlineMs) {
            delay(currentIntervalMs)
            try {
                val formBody = FormBody.Builder()
                    .add("client_id", cleanId)
                    .add("device_code", deviceInfo.deviceCode)
                    .add("grant_type", "urn:ietf:params:oauth:grant-type:device_code")
                    .build()
                val request = Request.Builder()
                    .url("https://github.com/login/oauth/access_token")
                    .header("Accept", "application/json")
                    .post(formBody)
                    .build()
                val response = NetworkClient.apiClient.newCall(request).await()
                val body = response.body?.string().orEmpty()
                response.close()

                val obj = JSONObject(body)
                val accessToken = obj.optString("access_token", "").trim()
                if (accessToken.isNotEmpty()) {
                    return@withContext Result.success(accessToken)
                }

                when (val err = obj.optString("error", "")) {
                    "authorization_pending" -> continue
                    "slow_down" -> {
                        currentIntervalMs += 5000L
                        continue
                    }
                    "expired_token" -> return@withContext Result.failure(Exception("Device code expired. Please try again."))
                    "access_denied" -> return@withContext Result.failure(Exception("GitHub authorization was canceled."))
                    else -> {
                        val desc = obj.optString("error_description", err.ifEmpty { "Unknown OAuth error" })
                        return@withContext Result.failure(Exception(desc))
                    }
                }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                return@withContext Result.failure(e)
            }
        }
        Result.failure(Exception("Authorization timed out"))
    }

    private suspend fun findExistingBackupGistId(token: String): String? {
        val request = buildApiRequest("$API_BASE/gists?per_page=100", token).get().build()
        val response = NetworkClient.apiClient.newCall(request).await()
        val code = response.code
        val body = response.body?.string().orEmpty()
        response.close()
        if (code !in 200..299 || body.isBlank()) return null

        val arr = JSONArray(body)
        for (i in 0 until arr.length()) {
            val gistObj = arr.optJSONObject(i) ?: continue
            val filesObj = gistObj.optJSONObject("files") ?: continue
            if (filesObj.has(BACKUP_FILENAME) || filesObj.has(LEGACY_BACKUP_FILENAME)) {
                val gid = gistObj.optString("id", "").trim()
                if (gid.isNotEmpty()) return gid
            }
        }
        return null
    }

    suspend fun uploadBackup(
        rawToken: String,
        existingGistId: String?,
        payload: String
    ): Result<GitHubUploadResult> = withContext(Dispatchers.IO) {
        try {
            val token = rawToken.trim()
            if (token.isEmpty()) {
                return@withContext Result.failure(IllegalStateException("GitHub account is not connected"))
            }

            var targetGistId = existingGistId?.trim()?.takeIf { it.isNotEmpty() }
                ?: findExistingBackupGistId(token)

            val fileContentObj = JSONObject().put("content", payload)
            val filesObj = JSONObject().put(BACKUP_FILENAME, fileContentObj)
            val requestBodyJson = JSONObject().apply {
                put("description", GIST_DESCRIPTION)
                put("files", filesObj)
                if (targetGistId == null) {
                    put("public", false)
                }
            }.toString()

            val mediaType = JSON_MEDIA_TYPE.toMediaType()

            if (targetGistId != null) {
                val patchReq = buildApiRequest("$API_BASE/gists/$targetGistId", token)
                    .patch(requestBodyJson.toRequestBody(mediaType))
                    .build()
                val patchResp = NetworkClient.apiClient.newCall(patchReq).await()
                val patchCode = patchResp.code
                val patchBody = patchResp.body?.string().orEmpty()
                patchResp.close()

                if (patchCode in 200..299) {
                    val obj = JSONObject(patchBody)
                    return@withContext Result.success(
                        GitHubUploadResult(
                            gistId = obj.getString("id"),
                            htmlUrl = obj.optString("html_url", ""),
                            updatedAt = obj.optString("updated_at", ""),
                            bytesUploaded = payload.toByteArray(Charsets.UTF_8).size
                        )
                    )
                }
                if (patchCode != 404) {
                    return@withContext Result.failure(Exception("GitHub upload failed (HTTP $patchCode)"))
                }
                // Gist was deleted externally -> create a fresh private Gist below
                targetGistId = null
            }

            val createPayload = JSONObject().apply {
                put("description", GIST_DESCRIPTION)
                put("public", false)
                put("files", filesObj)
            }.toString()

            val postReq = buildApiRequest("$API_BASE/gists", token)
                .post(createPayload.toRequestBody(mediaType))
                .build()
            val postResp = NetworkClient.apiClient.newCall(postReq).await()
            val postCode = postResp.code
            val postBody = postResp.body?.string().orEmpty()
            postResp.close()

            if (postCode !in 200..299) {
                return@withContext Result.failure(Exception("Failed to create Private Gist (HTTP $postCode)"))
            }

            val created = JSONObject(postBody)
            Result.success(
                GitHubUploadResult(
                    gistId = created.getString("id"),
                    htmlUrl = created.optString("html_url", ""),
                    updatedAt = created.optString("updated_at", ""),
                    bytesUploaded = payload.toByteArray(Charsets.UTF_8).size
                )
            )
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Result.failure(e)
        }
    }

    suspend fun downloadBackup(
        rawToken: String,
        existingGistId: String?
    ): Result<GitHubDownloadResult> = withContext(Dispatchers.IO) {
        try {
            val token = rawToken.trim()
            if (token.isEmpty()) {
                return@withContext Result.failure(IllegalStateException("GitHub account is not connected"))
            }

            var targetGistId = existingGistId?.trim()?.takeIf { it.isNotEmpty() }
                ?: findExistingBackupGistId(token)

            if (targetGistId == null) {
                return@withContext Result.failure(
                    Exception("No cloud backup found yet on this GitHub account.")
                )
            }

            var req = buildApiRequest("$API_BASE/gists/$targetGistId", token).get().build()
            var resp = NetworkClient.apiClient.newCall(req).await()
            var code = resp.code
            var body = resp.body?.string().orEmpty()
            resp.close()

            if (code == 404) {
                // Retry lookup in case old gistId was deleted and recreated
                val refreshedId = findExistingBackupGistId(token)
                    ?: return@withContext Result.failure(Exception("Backup Gist not found (404)."))
                targetGistId = refreshedId
                req = buildApiRequest("$API_BASE/gists/$targetGistId", token).get().build()
                resp = NetworkClient.apiClient.newCall(req).await()
                code = resp.code
                body = resp.body?.string().orEmpty()
                resp.close()
            }

            if (code !in 200..299) {
                return@withContext Result.failure(Exception("GitHub download failed (HTTP $code)"))
            }

            val gistObj = JSONObject(body)
            val filesObj = gistObj.optJSONObject("files")
                ?: return@withContext Result.failure(Exception("Backup Gist has no files"))

            val fileObj = filesObj.optJSONObject(BACKUP_FILENAME)
                ?: filesObj.optJSONObject(LEGACY_BACKUP_FILENAME)
                ?: run {
                    val keys = filesObj.keys()
                    if (keys.hasNext()) filesObj.optJSONObject(keys.next()) else null
                }
                ?: return@withContext Result.failure(Exception("Backup file missing inside Gist"))

            val isTruncated = fileObj.optBoolean("truncated", false)
            var content = if (!isTruncated) fileObj.optString("content", "") else ""

            if (content.isBlank() || isTruncated) {
                val rawUrl = fileObj.optString("raw_url", "").trim()
                if (rawUrl.isNotEmpty()) {
                    val rawReq = buildApiRequest(rawUrl, token).get().build()
                    val rawResp = NetworkClient.apiClient.newCall(rawReq).await()
                    val rawCode = rawResp.code
                    val rawBody = rawResp.body?.string().orEmpty()
                    rawResp.close()
                    if (rawCode in 200..299) {
                        content = rawBody
                    }
                }
            }

            if (content.isBlank()) {
                return@withContext Result.failure(Exception("Backup file in Gist is empty"))
            }

            Result.success(
                GitHubDownloadResult(
                    gistId = gistObj.optString("id", targetGistId),
                    content = content,
                    updatedAt = gistObj.optString("updated_at", "")
                )
            )
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Result.failure(e)
        }
    }
}
