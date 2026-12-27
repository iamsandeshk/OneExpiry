package com.oneexpire.app.data

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.ImageDecoder
import android.net.Uri
import android.os.Build
import androidx.core.content.FileProvider
import com.oneexpire.app.reminders.Notifications
import com.oneexpire.app.reminders.ReminderScheduler
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File
import java.util.UUID

/** Every change to items goes through here so reminders and photos stay in step with the data. */
class Repository(context: Context) {
    private val context = context.applicationContext
    private val db = AppDatabase.get(context)
    val items = db.items()
    val categories = db.categories()

    suspend fun save(item: Item): Long {
        val previous = if (item.id != 0L) items.get(item.id) else null
        // An edited date starts a fresh reminder cycle; past moments must not fire on save.
        val dateChanged = previous == null || previous.expiryEpochDay != item.expiryEpochDay
        val toStore = if (dateChanged) {
            item.copy(remindersFrom = System.currentTimeMillis(), snoozeUntil = null)
        } else item
        val id = if (previous == null) items.insert(toStore) else item.id.also { items.update(toStore) }
        previous?.photos?.minus(item.photos.toSet())?.forEach { Photos.delete(context, it) }
        if (dateChanged) Notifications.cancelItem(context, id)
        ReminderScheduler.deliverAndSchedule(context)
        return id
    }

    suspend fun setFinished(item: Item, finished: Boolean) {
        items.setFinished(item.id, if (finished) System.currentTimeMillis() else null)
        if (finished) Notifications.cancelItem(context, item.id)
        ReminderScheduler.deliverAndSchedule(context)
    }

    suspend fun delete(item: Item) {
        items.delete(item)
        item.photos.forEach { Photos.delete(context, it) }
        Notifications.cancelItem(context, item.id)
        ReminderScheduler.deliverAndSchedule(context)
    }

    /** Items of a deleted category move to "Other". */
    suspend fun deleteCategory(category: Category) {
        require(category.id != AppDatabase.CAT_OTHER)
        items.moveCategory(category.id, AppDatabase.CAT_OTHER)
        categories.delete(category)
    }
}

/** Receipts and label photos, kept in private app storage. */
object Photos {
    private const val MAX_SIDE = 2048

    fun dir(context: Context) = File(context.filesDir, "photos").apply { mkdirs() }
    fun file(context: Context, name: String) = File(dir(context), name)
    fun newName() = "${UUID.randomUUID()}.jpg"
    fun delete(context: Context, name: String) { file(context, name).delete() }

    fun uri(context: Context, name: String): Uri =
        FileProvider.getUriForFile(context, "${context.packageName}.files", file(context, name))

    suspend fun save(context: Context, bitmap: Bitmap): String = withContext(Dispatchers.IO) {
        val name = newName()
        file(context, name).outputStream().use { bitmap.compress(Bitmap.CompressFormat.JPEG, 88, it) }
        name
    }

    /** Copies a picked image in, downscaled. Returns null if it cannot be read. */
    suspend fun import(context: Context, uri: Uri): String? = withContext(Dispatchers.IO) {
        runCatching { decode(context, uri) }.getOrNull()?.let { save(context, it) }
    }

    private fun decode(context: Context, uri: Uri): Bitmap? {
        if (Build.VERSION.SDK_INT >= 28) {
            return ImageDecoder.decodeBitmap(ImageDecoder.createSource(context.contentResolver, uri)) { decoder, info, _ ->
                decoder.allocator = ImageDecoder.ALLOCATOR_SOFTWARE
                val longest = maxOf(info.size.width, info.size.height)
                if (longest > MAX_SIDE) decoder.setTargetSampleSize((longest + MAX_SIDE - 1) / MAX_SIDE)
            }
        }
        val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        context.contentResolver.openInputStream(uri)?.use { BitmapFactory.decodeStream(it, null, bounds) }
        val options = BitmapFactory.Options().apply {
            inSampleSize = (maxOf(bounds.outWidth, bounds.outHeight) / MAX_SIDE).coerceAtLeast(1)
        }
        return context.contentResolver.openInputStream(uri)?.use { BitmapFactory.decodeStream(it, null, options) }
    }

    fun thumbnail(context: Context, name: String, targetPx: Int): Bitmap? {
        val path = file(context, name).path
        val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        BitmapFactory.decodeFile(path, bounds)
        if (bounds.outWidth <= 0) return null
        return BitmapFactory.decodeFile(path, BitmapFactory.Options().apply {
            inSampleSize = (minOf(bounds.outWidth, bounds.outHeight) / targetPx).coerceAtLeast(1)
        })
    }
}
