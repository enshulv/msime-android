/*
 * SPDX-License-Identifier: LGPL-2.1-or-later
 * SPDX-FileCopyrightText: Copyright 2025-2026 msime-android contributors
 */
package app.msime.android.skin.paint

import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.os.Handler
import android.os.Looper
import app.msime.android.skin.SkinPhoto
import app.msime.android.skin.isPhotoFile
import java.util.concurrent.Executor
import java.util.concurrent.Executors

private const val MAX_PIXELS = 16_777_216L

object SkinPhotos {
    const val MAX_SIDE = 2048

    internal var background: Executor = Executors.newSingleThreadExecutor { task ->
        Thread(task, "msime-skin-photos").apply { isDaemon = true }
    }
    internal var onDecode: () -> Unit = {}

    private val main by lazy { Handler(Looper.getMainLooper()) }
    private var last: Pair<SkinPhoto, Bitmap?>? = null
    private var awaited: SkinPhoto? = null
    private val waiting = ArrayList<() -> Unit>()

    fun shows(photo: SkinPhoto): Boolean = bounds(photo) != null

    fun decode(photo: SkinPhoto, maxSide: Int = MAX_SIDE): Bitmap? {
        onDecode()
        val options = bounds(photo) ?: return null
        val longest = maxOf(options.outWidth, options.outHeight)
        var sample = 1
        while ((longest + sample - 1) / sample > maxSide) sample *= 2
        options.inJustDecodeBounds = false
        options.inSampleSize = sample
        val bitmap = BitmapFactory.decodeByteArray(photo.bytes, 0, photo.bytes.size, options) ?: return null
        return bitmap.takeIf { maxOf(it.width, it.height) <= maxSide }
    }

    fun keepOnly(photo: SkinPhoto?) {
        if (last?.first != photo) last = null
        if (awaited != photo) {
            awaited = null
            waiting.clear()
        }
    }

    private fun bounds(photo: SkinPhoto): BitmapFactory.Options? {
        if (!isPhotoFile(photo.bytes)) return null
        val options = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        BitmapFactory.decodeByteArray(photo.bytes, 0, photo.bytes.size, options)
        if (options.outWidth <= 0 || options.outHeight <= 0) return null
        return options.takeIf { it.outWidth.toLong() * it.outHeight <= MAX_PIXELS }
    }

    fun load(photo: SkinPhoto, maxSide: Int, done: (Bitmap?) -> Unit) {
        background.execute {
            val bitmap = decode(photo, maxSide)
            main.post { done(bitmap) }
        }
    }

    fun held(photo: SkinPhoto, ready: () -> Unit): Bitmap? {
        last?.let { (kept, bitmap) -> if (kept == photo) return bitmap }
        val asked = awaited == photo
        if (!asked) {
            last = null
            awaited = photo
            waiting.clear()
        }
        waiting.add(ready)
        if (!asked) load(photo, MAX_SIDE) { keep(photo, it) }
        return null
    }

    private fun keep(photo: SkinPhoto, bitmap: Bitmap?) {
        if (awaited != photo) return
        awaited = null
        last = photo to bitmap
        val ready = waiting.toList()
        waiting.clear()
        if (bitmap != null) ready.forEach { it() }
    }
}
