package com.example.mangaviewer

import android.content.Context
import org.json.JSONObject

data class Progress(val episodeId: String, val pageId: String, val pageIndex: Int)

/** 本棚フォルダと読書位置を端末に保存する */
class ProgressStore(context: Context) {
    private val prefs = context.getSharedPreferences("progress", Context.MODE_PRIVATE)

    var rootFolderId: String?
        get() = prefs.getString("root", null)
        set(value) = prefs.edit().putString("root", value).apply()

    /** 最後に読んでいたタイトル(起動時にここから再開する) */
    val lastTitle: DriveItem?
        get() {
            val id = prefs.getString("lastTitleId", null) ?: return null
            return DriveItem(id, prefs.getString("lastTitleName", "").orEmpty())
        }

    fun clearLastTitle() = prefs.edit().remove("lastTitleId").remove("lastTitleName").apply()

    fun progressOf(titleId: String): Progress? {
        val json = JSONObject(prefs.getString("title_$titleId", null) ?: return null)
        return Progress(json.getString("episode"), json.getString("page"), json.getInt("index"))
    }

    fun save(title: DriveItem, progress: Progress) {
        val json = JSONObject()
            .put("episode", progress.episodeId)
            .put("page", progress.pageId)
            .put("index", progress.pageIndex)
        prefs.edit()
            .putString("title_${title.id}", json.toString())
            .putString("lastTitleId", title.id)
            .putString("lastTitleName", title.name)
            .apply()
    }
}
