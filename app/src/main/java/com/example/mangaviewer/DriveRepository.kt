package com.example.mangaviewer

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.HttpUrl.Companion.toHttpUrl
import okhttp3.OkHttpClient
import okhttp3.Request
import org.json.JSONObject
import java.io.IOException
import java.util.concurrent.ConcurrentHashMap

private const val FILES_URL = "https://www.googleapis.com/drive/v3/files"

/** Drive上のフォルダまたはファイル。version は内容が変わるとキャッシュを作り直すための値 */
data class DriveItem(val id: String, val name: String, val version: String = "") {
    val downloadUrl: String get() = "$FILES_URL/$id?alt=media"
    val cacheKey: String get() = "$id-$version"
}

class DriveRepository(private val http: OkHttpClient) {
    private val listings = ConcurrentHashMap<String, List<DriveItem>>()

    suspend fun folders(parentId: String): List<DriveItem> =
        list(parentId, listOf("application/vnd.google-apps.folder"))

    suspend fun images(parentId: String): List<DriveItem> = list(parentId, listOf("image/jpeg", "image/png"))

    fun clearCache() = listings.clear()

    private suspend fun list(parentId: String, mimeTypes: List<String>): List<DriveItem> =
        withContext(Dispatchers.IO) {
            val key = "$parentId|${mimeTypes.joinToString()}"
            val mimeQuery = mimeTypes.joinToString(" or ", "(", ")") { "mimeType='$it'" }
            listings[key]?.let { return@withContext it }

            val items = mutableListOf<DriveItem>()
            var pageToken: String? = null
            do {
                val url = FILES_URL.toHttpUrl().newBuilder()
                    .addQueryParameter(
                        "q",
                        "'$parentId' in parents and $mimeQuery and trashed=false",
                    )
                    .addQueryParameter("fields", "nextPageToken,files(id,name,md5Checksum)")
                    .addQueryParameter("pageSize", "1000")
                    .apply { pageToken?.let { addQueryParameter("pageToken", it) } }
                    .build()

                http.newCall(Request.Builder().url(url).build()).execute().use { response ->
                    val body = response.body?.string().orEmpty()
                    if (!response.isSuccessful) {
                        throw IOException("Drive APIエラー ${response.code}\n${body.take(400)}")
                    }
                    val json = JSONObject(body)
                    val files = json.getJSONArray("files")
                    for (i in 0 until files.length()) {
                        val file = files.getJSONObject(i)
                        items += DriveItem(
                            file.getString("id"),
                            file.getString("name"),
                            file.optString("md5Checksum"),
                        )
                    }
                    pageToken = json.optString("nextPageToken").ifEmpty { null }
                }
            } while (pageToken != null)

            items.sortedWith(compareBy(NaturalOrder) { it.name }).also { listings[key] = it }
        }
}
