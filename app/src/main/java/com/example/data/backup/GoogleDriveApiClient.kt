package com.example.data.backup

import com.example.domain.model.GoogleDriveBackupFile
import java.io.IOException
import java.net.URLEncoder
import java.text.SimpleDateFormat
import java.util.Locale
import java.util.TimeZone
import java.util.UUID
import java.util.concurrent.TimeUnit
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody
import okhttp3.RequestBody.Companion.toRequestBody
import okio.BufferedSink
import org.json.JSONObject

class DriveUnauthorizedException(message: String) : IOException(message)

class DriveTransientException(message: String) : IOException(message)

class GoogleDriveApiClient(
  private val httpClient: OkHttpClient = defaultHttpClient(),
  private val baseUrl: String = DEFAULT_BASE_URL,
) {
  companion object {
    const val DEFAULT_BASE_URL = "https://www.googleapis.com"
    const val BACKUP_FOLDER_NAME = "A-Dailer Backups"
    private const val FOLDER_MIME_TYPE = "application/vnd.google-apps.folder"
    private const val ZIP_MIME_TYPE = "application/zip"
    private const val JSON_MIME_TYPE = "application/json; charset=UTF-8"
    private const val MAX_DOWNLOAD_BYTES = 50L * 1024L * 1024L
    private val VALID_FILE_ID_REGEX = Regex("^[A-Za-z0-9_-]{3,128}$")

    fun defaultHttpClient(): OkHttpClient =
      OkHttpClient.Builder()
        .connectTimeout(20, TimeUnit.SECONDS)
        .readTimeout(45, TimeUnit.SECONDS)
        .writeTimeout(60, TimeUnit.SECONDS)
        .build()
  }

  private val normalizedBaseUrl = baseUrl.trimEnd('/')

  init {
    require(
      normalizedBaseUrl.startsWith("https://") ||
        normalizedBaseUrl.startsWith("http://localhost") ||
        normalizedBaseUrl.startsWith("http://127.0.0.1")
    ) {
      "GoogleDriveApiClient requires HTTPS base URL."
    }
  }

  suspend fun fetchUserEmail(accessToken: String): String? =
    withContext(Dispatchers.IO) {
      val request =
        Request.Builder()
          .url("$normalizedBaseUrl/oauth2/v3/userinfo")
          .header("Authorization", "Bearer $accessToken")
          .get()
          .build()
      httpClient.newCall(request).execute().use { resp ->
        if (!resp.isSuccessful) {
          if (resp.code == 401 || resp.code == 403) {
            throw DriveUnauthorizedException("Google Drive session expired (${resp.code}).")
          }
          return@withContext null
        }
        val body = resp.body?.string().orEmpty()
        if (body.isBlank()) return@withContext null
        JSONObject(body).optString("email").takeIf { it.isNotBlank() }
      }
    }

  suspend fun ensureBackupFolder(accessToken: String): String =
    withContext(Dispatchers.IO) {
      findBackupFolderId(accessToken)?.let { return@withContext it }

      val metaJson =
        JSONObject().apply {
          put("name", BACKUP_FOLDER_NAME)
          put("mimeType", FOLDER_MIME_TYPE)
          put(
            "appProperties",
            JSONObject().apply {
              put("app", "adailer")
              put("kind", "backup_folder")
            },
          )
        }
      val request =
        Request.Builder()
          .url("$normalizedBaseUrl/drive/v3/files?fields=id")
          .header("Authorization", "Bearer $accessToken")
          .post(metaJson.toString().toRequestBody(JSON_MIME_TYPE.toMediaType()))
          .build()

      executeChecked(request) { body ->
        val id = JSONObject(body).optString("id").trim()
        if (id.isEmpty()) throw IOException("Google Drive did not return a backup folder ID.")
        id
      }
    }

  suspend fun uploadBackupZip(
    accessToken: String,
    fileName: String,
    zipBytes: ByteArray,
  ): GoogleDriveBackupFile =
    withContext(Dispatchers.IO) {
      val folderId = ensureBackupFolder(accessToken)
      val safeFileName =
        fileName.replace(Regex("[^A-Za-z0-9._-]"), "_").ifBlank { "adailer_backup.zip" }

      val metadataJson =
        JSONObject().apply {
          put("name", safeFileName)
          put("mimeType", ZIP_MIME_TYPE)
          put("parents", org.json.JSONArray(listOf(folderId)))
          put(
            "appProperties",
            JSONObject().apply {
              put("app", "adailer")
              put("kind", "weekly_backup")
            },
          )
        }

      val boundary = "adailer_drive_${UUID.randomUUID().toString().replace("-", "")}"
      val multipartBody =
        createMultipartRelatedBody(
          boundary = boundary,
          metadataJson = metadataJson.toString(),
          zipBytes = zipBytes,
        )

      val request =
        Request.Builder()
          .url(
            "$normalizedBaseUrl/upload/drive/v3/files?uploadType=multipart&fields=id,name,modifiedTime,size"
          )
          .header("Authorization", "Bearer $accessToken")
          .post(multipartBody)
          .build()

      executeChecked(request) { body ->
        parseDriveFileObject(JSONObject(body))
          ?: throw IOException("Invalid Google Drive upload response.")
      }
    }

  suspend fun listBackupFiles(
    accessToken: String,
    maxResults: Int = 20,
  ): List<GoogleDriveBackupFile> =
    withContext(Dispatchers.IO) {
      val query =
        "appProperties has { key='app' and value='adailer' } and " +
          "mimeType != '$FOLDER_MIME_TYPE' and trashed = false"
      val encodedQ = URLEncoder.encode(query, "UTF-8")
      val encodedOrder = URLEncoder.encode("modifiedTime desc", "UTF-8")
      val encodedFields = URLEncoder.encode("files(id,name,modifiedTime,size)", "UTF-8")
      val url =
        "$normalizedBaseUrl/drive/v3/files?q=$encodedQ&spaces=drive&orderBy=$encodedOrder" +
          "&pageSize=${maxResults.coerceIn(1, 50)}&fields=$encodedFields"

      val request =
        Request.Builder()
          .url(url)
          .header("Authorization", "Bearer $accessToken")
          .get()
          .build()

      executeChecked(request) { body ->
        val filesArr = JSONObject(body).optJSONArray("files") ?: return@executeChecked emptyList()
        buildList {
          for (i in 0 until filesArr.length()) {
            val item = filesArr.optJSONObject(i) ?: continue
            parseDriveFileObject(item)?.let { add(it) }
          }
        }
      }
    }

  suspend fun downloadBackupFile(accessToken: String, fileId: String): ByteArray =
    withContext(Dispatchers.IO) {
      val validId = validateFileId(fileId)
      val request =
        Request.Builder()
          .url("$normalizedBaseUrl/drive/v3/files/$validId?alt=media")
          .header("Authorization", "Bearer $accessToken")
          .get()
          .build()

      httpClient.newCall(request).execute().use { resp ->
        if (!resp.isSuccessful) {
          handleErrorStatusIfNeeded(resp.code, resp.body?.string())
        }
        val body = resp.body ?: throw IOException("Empty download response from Google Drive.")
        val contentLength = body.contentLength()
        if (contentLength > MAX_DOWNLOAD_BYTES) {
          throw IOException("Backup archive exceeds 50 MB safety limit.")
        }
        val bytes = body.bytes()
        if (bytes.size.toLong() > MAX_DOWNLOAD_BYTES) {
          throw IOException("Backup archive exceeds 50 MB safety limit.")
        }
        bytes
      }
    }

  suspend fun deleteFile(accessToken: String, fileId: String) =
    withContext(Dispatchers.IO) {
      val validId = validateFileId(fileId)
      val request =
        Request.Builder()
          .url("$normalizedBaseUrl/drive/v3/files/$validId")
          .header("Authorization", "Bearer $accessToken")
          .delete()
          .build()
      httpClient.newCall(request).execute().use { resp ->
        if (resp.code == 404) return@use
        if (!resp.isSuccessful) {
          handleErrorStatusIfNeeded(resp.code, resp.body?.string())
        }
      }
    }

  suspend fun pruneOldBackups(accessToken: String, keepLatestCount: Int = 5): Int =
    withContext(Dispatchers.IO) {
      val keep = keepLatestCount.coerceAtLeast(1)
      val files = listBackupFiles(accessToken, maxResults = 40)
      if (files.size <= keep) return@withContext 0
      var deleted = 0
      for (stale in files.drop(keep)) {
        runCatching {
          deleteFile(accessToken, stale.id)
          deleted++
        }
      }
      deleted
    }

  private fun findBackupFolderId(accessToken: String): String? {
    val query =
      "name = '$BACKUP_FOLDER_NAME' and mimeType = '$FOLDER_MIME_TYPE' and trashed = false"
    val encodedQ = URLEncoder.encode(query, "UTF-8")
    val encodedFields = URLEncoder.encode("files(id,name)", "UTF-8")
    val url =
      "$normalizedBaseUrl/drive/v3/files?q=$encodedQ&spaces=drive&pageSize=1&fields=$encodedFields"
    val request =
      Request.Builder()
        .url(url)
        .header("Authorization", "Bearer $accessToken")
        .get()
        .build()

    return executeChecked(request) { body ->
      val files = JSONObject(body).optJSONArray("files") ?: return@executeChecked null
      if (files.length() == 0) return@executeChecked null
      files.optJSONObject(0)?.optString("id")?.trim()?.takeIf { it.isNotEmpty() }
    }
  }

  private fun <T> executeChecked(request: Request, parser: (String) -> T): T {
    httpClient.newCall(request).execute().use { resp ->
      val bodyString = resp.body?.string().orEmpty()
      if (!resp.isSuccessful) {
        handleErrorStatusIfNeeded(resp.code, bodyString)
      }
      return parser(bodyString)
    }
  }

  private fun handleErrorStatusIfNeeded(code: Int, errorBody: String?) {
    if (code in 200..299) return
    val apiMessage =
      runCatching {
        if (!errorBody.isNullOrBlank()) {
          JSONObject(errorBody).optJSONObject("error")?.optString("message").orEmpty()
        } else ""
      }.getOrDefault("")
    val detail = apiMessage.ifBlank { "HTTP $code" }
    when {
      code == 401 || code == 403 ->
        throw DriveUnauthorizedException("Google Drive authorization required ($detail).")
      code == 429 || code in 500..599 ->
        throw DriveTransientException("Temporary Google Drive error ($detail).")
      else -> throw IOException("Google Drive request failed ($detail).")
    }
  }

  private fun validateFileId(fileId: String): String {
    val trimmed = fileId.trim()
    require(VALID_FILE_ID_REGEX.matches(trimmed)) { "Invalid Google Drive file identifier." }
    return trimmed
  }

  private fun parseDriveFileObject(obj: JSONObject): GoogleDriveBackupFile? {
    val id = obj.optString("id").trim()
    if (id.isEmpty()) return null
    val name = obj.optString("name", "adailer_backup.zip")
    val modifiedRaw = obj.optString("modifiedTime", "")
    val sizeBytes = obj.optString("size", "0").toLongOrNull() ?: obj.optLong("size", 0L)
    return GoogleDriveBackupFile(
      id = id,
      name = name,
      modifiedTimeMillis = parseIso8601Millis(modifiedRaw),
      sizeBytes = sizeBytes.coerceAtLeast(0L),
    )
  }

  private fun parseIso8601Millis(raw: String): Long {
    if (raw.isBlank()) return 0L
    val patterns = listOf("yyyy-MM-dd'T'HH:mm:ss.SSS'Z'", "yyyy-MM-dd'T'HH:mm:ss'Z'")
    for (pattern in patterns) {
      val parsed =
        runCatching {
          SimpleDateFormat(pattern, Locale.US).apply { timeZone = TimeZone.getTimeZone("UTC") }
            .parse(raw)
            ?.time
        }.getOrNull()
      if (parsed != null) return parsed
    }
    return 0L
  }

  private fun createMultipartRelatedBody(
    boundary: String,
    metadataJson: String,
    zipBytes: ByteArray,
  ): RequestBody {
    val contentType = "multipart/related; boundary=$boundary".toMediaType()
    val metaPart =
      "--$boundary\r\nContent-Type: $JSON_MIME_TYPE\r\n\r\n$metadataJson\r\n".toByteArray(Charsets.UTF_8)
    val dataHeader =
      "--$boundary\r\nContent-Type: $ZIP_MIME_TYPE\r\n\r\n".toByteArray(Charsets.UTF_8)
    val closing = "\r\n--$boundary--\r\n".toByteArray(Charsets.UTF_8)

    return object : RequestBody() {
      override fun contentType() = contentType

      override fun contentLength(): Long =
        metaPart.size.toLong() + dataHeader.size + zipBytes.size + closing.size

      override fun writeTo(sink: BufferedSink) {
        sink.write(metaPart)
        sink.write(dataHeader)
        sink.write(zipBytes)
        sink.write(closing)
      }
    }
  }
}
