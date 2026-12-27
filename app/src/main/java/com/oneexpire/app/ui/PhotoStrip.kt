package com.oneexpire.app.ui

import android.app.Activity
import android.content.ActivityNotFoundException
import android.content.Intent
import android.view.ViewOutlineProvider
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.Toast
import com.oneexpire.app.R
import com.oneexpire.app.data.Photos

/** Fills a horizontal strip with thumbnails and, when [onAdd] is given, an add tile first. */
fun LinearLayout.showPhotos(names: List<String>, onAdd: (() -> Unit)?, onClick: (String) -> Unit) {
    removeAllViews()
    val size = dp(84)
    fun tile() = ImageView(context).apply {
        setBackgroundResource(R.drawable.bg_tile)
        outlineProvider = ViewOutlineProvider.BACKGROUND
        clipToOutline = true
    }.also { addView(it, LinearLayout.LayoutParams(size, size).apply { marginEnd = dp(10) }) }

    if (onAdd != null) tile().apply {
        setImageResource(R.drawable.ic_camera)
        scaleType = ImageView.ScaleType.CENTER
        contentDescription = context.getString(R.string.add_photo)
        setOnClickListener { onAdd() }
    }
    names.forEachIndexed { i, name ->
        tile().apply {
            setImageBitmap(Photos.thumbnail(context, name, size))
            scaleType = ImageView.ScaleType.CENTER_CROP
            contentDescription = context.getString(R.string.photo_n, i + 1)
            setOnClickListener { onClick(name) }
        }
    }
}

fun Activity.openPhoto(name: String) {
    val intent = Intent(Intent.ACTION_VIEW)
        .setDataAndType(Photos.uri(this, name), "image/jpeg")
        .addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
    try {
        startActivity(intent)
    } catch (_: ActivityNotFoundException) {
        Toast.makeText(this, R.string.error_photo, Toast.LENGTH_SHORT).show()
    }
}
