package com.oneexpire.app.data

import android.content.Context
import android.net.Uri
import androidx.room.withTransaction
import com.oneexpire.app.reminders.ReminderScheduler
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.io.IOException
import java.util.zip.ZipEntry
import java.util.zip.ZipInputStream
import java.util.zip.ZipOutputStream

/** A backup is a zip with data.json and a photos/ folder. */
object Backup {
    private const val DATA = "data.json"
    private const val PHOTOS = "photos/"

    suspend fun export(context: Context, uri: Uri) = withContext(Dispatchers.IO) {
        val db = AppDatabase.get(context)
        val items = db.items().all()
        val json = encode(items, db.categories().all())
        val out = context.contentResolver.openOutputStream(uri, "wt") ?: throw IOException("Cannot open $uri")
        ZipOutputStream(out.buffered()).use { zip ->
            zip.putNextEntry(ZipEntry(DATA))
            zip.write(json.toByteArray())
            zip.closeEntry()
            items.flatMap { it.photos }.distinct().map { Photos.file(context, it) }.filter(File::exists).forEach { file ->
                zip.putNextEntry(ZipEntry(PHOTOS + file.name))
                file.inputStream().use { it.copyTo(zip) }
                zip.closeEntry()
            }
        }
    }

    /** Replaces everything with the backup. The current data is untouched if the file is invalid. */
    suspend fun import(context: Context, uri: Uri): Int = withContext(Dispatchers.IO) {
        val staging = File(context.cacheDir, "restore").apply { deleteRecursively(); mkdirs() }
        try {
            var data: String? = null
            val input = context.contentResolver.openInputStream(uri) ?: throw IOException("Cannot open $uri")
            ZipInputStream(input.buffered()).use { zip ->
                generateSequence { zip.nextEntry }.forEach { entry ->
                    when {
                        entry.name == DATA -> data = zip.readBytes().decodeToString()
                        entry.name.startsWith(PHOTOS) && !entry.isDirectory ->
                            // Only the last path segment is used, so entries cannot escape the folder.
                            File(staging, File(entry.name).name).outputStream().use { zip.copyTo(it) }
                    }
                }
            }
            val (items, categories) = decode(data ?: throw IOException("Not a OneExpire backup"))
            val db = AppDatabase.get(context)
            db.withTransaction {
                db.items().clear()
                db.categories().clear()
                db.categories().insertAll(categories)
                db.items().insertAll(items)
            }
            Photos.dir(context).listFiles()?.forEach(File::delete)
            staging.listFiles()?.forEach { it.copyTo(Photos.file(context, it.name), overwrite = true) }
            ReminderScheduler.rescheduleAfterSettingsChange(context)
            items.size
        } finally {
            staging.deleteRecursively()
        }
    }

    fun encode(items: List<Item>, categories: List<Category>): String = JSONObject()
        .put("version", 1)
        .put("categories", JSONArray(categories.map {
            JSONObject().put("id", it.id).put("name", it.name).put("icon", it.icon).put("position", it.position)
        }))
        .put("items", JSONArray(items.map {
            JSONObject().put("id", it.id).put("name", it.name).put("category", it.categoryId)
                .put("expiry", it.expiryEpochDay).putOpt("purchase", it.purchaseEpochDay).put("notes", it.notes)
                .put("usage", it.usage.name).put("alert", it.alertStyle.name).put("photos", JSONArray(it.photos))
                .putOpt("finishedAt", it.finishedAt).putOpt("snoozeUntil", it.snoozeUntil)
        }))
        .toString()

    fun decode(json: String): Pair<List<Item>, List<Category>> {
        val root = JSONObject(json)
        val categories = root.getJSONArray("categories").objects().map {
            Category(it.getLong("id"), it.getString("name"), it.getString("icon"), it.getInt("position"))
        }.let { list ->
            // "Other" has to exist: items fall back to it.
            if (list.any { it.id == AppDatabase.CAT_OTHER }) list else list + AppDatabase.DEFAULTS.last()
        }
        val known = categories.mapTo(HashSet()) { it.id }
        val items = root.getJSONArray("items").objects().map {
            Item(
                id = it.getLong("id"),
                name = it.getString("name"),
                categoryId = it.getLong("category").takeIf(known::contains) ?: AppDatabase.CAT_OTHER,
                expiryEpochDay = it.getLong("expiry"),
                purchaseEpochDay = it.longOrNull("purchase"),
                notes = it.optString("notes"),
                usage = Usage.valueOf(it.getString("usage")),
                alertStyle = AlertStyle.valueOf(it.getString("alert")),
                photos = it.getJSONArray("photos").let { a -> List(a.length()) { i -> File(a.getString(i)).name } },
                finishedAt = it.longOrNull("finishedAt"),
                snoozeUntil = it.longOrNull("snoozeUntil"),
            )
        }
        return items to categories
    }

    private fun JSONArray.objects(): List<JSONObject> = List(length()) { getJSONObject(it) }
    private fun JSONObject.longOrNull(key: String): Long? = if (isNull(key)) null else getLong(key)
}
