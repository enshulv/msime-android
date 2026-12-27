/*
 * SPDX-License-Identifier: LGPL-2.1-or-later
 * SPDX-FileCopyrightText: Copyright 2025-2026 msime-android contributors
 */
package app.msime.android.skin.paint

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.LinearGradient
import android.graphics.Paint
import android.graphics.Path
import android.graphics.RectF
import android.graphics.Shader
import android.util.LruCache
import app.msime.android.skin.KeyMaterial
import app.msime.android.skin.SkinDesign
import kotlin.math.ceil
import kotlin.math.roundToInt

private const val INSET_DP = 1f
private const val DEPTH_DP = 3f
private const val SIDE_SHADE = 0.28f
private const val SHEEN_END = 0.48f
private const val TRIANGLE_HEIGHT = 0.6f
private const val PAPER_FIRST_DP = 3f
private const val PAPER_STEP_DP = 4f
private const val PAPER_WIDTH_DP = 0.5f
private const val PAPER_SLANT_DP = 1f
private const val CACHE_BYTES = 8 * 1024 * 1024
private const val LEAST_FACE_DP = 2f

class KeyArt(val design: SkinDesign, private val density: Float) {
    private data class Rendering(val width: Int, val height: Int, val face: KeyFace)

    var rendered = 0
        private set

    val inkMargin: Float = ((design.borderWidth + 1) * density).toFloat()

    private val raised = design.keyMaterial == KeyMaterial.RAISED
    private val depth = if (raised) (DEPTH_DP * density).roundToInt() else 0
    private val stroke = (design.borderWidth * density).toFloat()
    private val overhang = ceil(stroke / 2f).toInt() + 1

    private val cache = object : LruCache<Rendering, Bitmap>(CACHE_BYTES) {
        override fun sizeOf(key: Rendering, value: Bitmap): Int = value.byteCount
    }

    private val outlines = HashMap<Long, KeyOutline>()
    private val scratch = RectF()

    fun face(cell: RectF, out: RectF): RectF {
        val inset = INSET_DP * density
        out.set(
            (cell.left + inset).roundToInt().toFloat(),
            (cell.top + inset).roundToInt().toFloat(),
            (cell.right - inset).roundToInt().toFloat(),
            (cell.bottom - inset).roundToInt().toFloat() - depth
        )
        val least = ceil(LEAST_FACE_DP * density)
        if (out.width() < least) widen(out, least)
        if (out.height() < least) heighten(out, least)
        return out
    }

    private fun widen(rect: RectF, width: Float) {
        rect.left = (rect.centerX() - width / 2f).roundToInt().toFloat()
        rect.right = rect.left + width
    }

    private fun heighten(rect: RectF, height: Float) {
        rect.top = (rect.centerY() - height / 2f).roundToInt().toFloat()
        rect.bottom = rect.top + height
    }

    fun outline(width: Float, height: Float): KeyOutline =
        outlines.getOrPut((width.toRawBits().toLong() shl 32) or height.toRawBits().toLong()) {
            KeyOutline(design.keyShape, width, height, (design.cornerRadius * density).toFloat())
        }

    fun draw(canvas: Canvas, cell: RectF, face: KeyFace) {
        val area = face(cell, scratch)
        val width = area.width().toInt()
        val height = area.height().toInt()
        if (width <= 0 || height <= 0) return
        val key = Rendering(width, height, face)
        val bitmap = cache.get(key) ?: render(key).also { cache.put(key, it) }
        canvas.drawBitmap(bitmap, area.left - overhang, area.top - overhang, null)
    }

    private fun render(key: Rendering): Bitmap {
        rendered++
        val width = key.width.toFloat()
        val height = key.height.toFloat()
        val bitmap = Bitmap.createBitmap(
            key.width + 2 * overhang,
            key.height + depth + 2 * overhang,
            Bitmap.Config.ARGB_8888
        )
        val canvas = Canvas(bitmap)
        canvas.translate(overhang.toFloat(), overhang.toFloat())
        val path = outline(width, height).path()
        val alpha = (key.face.opacity * 255).roundToInt()
        val fill = Paint(Paint.ANTI_ALIAS_FLAG)
        if (raised) {
            canvas.save()
            canvas.translate(0f, depth.toFloat())
            fill.color = argb(alpha, key.face.color)
            canvas.drawPath(path, fill)
            fill.color = argb((key.face.opacity * SIDE_SHADE * 255).roundToInt(), 0)
            canvas.drawPath(path, fill)
            canvas.restore()
        }
        fill.color = argb(alpha, key.face.color)
        canvas.drawPath(path, fill)
        texture(canvas, path, width, height)
        if (stroke > 0f) {
            val border = Paint(Paint.ANTI_ALIAS_FLAG)
            border.style = Paint.Style.STROKE
            border.strokeWidth = stroke
            border.color = argb(255, design.customBorderColor ?: design.accent)
            canvas.drawPath(path, border)
        }
        bitmap.prepareToDraw()
        return bitmap
    }

    private fun texture(canvas: Canvas, path: Path, width: Float, height: Float) {
        if (design.keyMaterial == KeyMaterial.FLAT) return
        canvas.save()
        canvas.clipPath(path)
        val paint = Paint(Paint.ANTI_ALIAS_FLAG)
        when (design.keyMaterial) {
            KeyMaterial.RAISED -> sheen(canvas, paint, width, height, top = 0.13f, bottom = 0.10f)

            KeyMaterial.GLASS -> {
                sheen(canvas, paint, width, height, top = 0.24f, bottom = 0.03f)
                paint.color = argb(alphaOf(0.09f), 0xFFFFFF)
                val triangle = Path()
                triangle.moveTo(0f, 0f)
                triangle.lineTo(width, 0f)
                triangle.lineTo(0f, height * TRIANGLE_HEIGHT)
                triangle.close()
                canvas.drawPath(triangle, paint)
            }

            KeyMaterial.PAPER -> ruled(canvas, paint, width, height)

            KeyMaterial.FLAT -> Unit
        }
        canvas.restore()
    }

    private fun sheen(canvas: Canvas, paint: Paint, width: Float, height: Float, top: Float, bottom: Float) {
        paint.color = argb(255, 0)
        paint.shader = LinearGradient(
            0f,
            0f,
            0f,
            height,
            intArrayOf(argb(alphaOf(top), 0xFFFFFF), 0x00FFFFFF, 0, argb(alphaOf(bottom), 0)),
            floatArrayOf(0f, SHEEN_END, SHEEN_END, 1f),
            Shader.TileMode.CLAMP
        )
        canvas.drawRect(0f, 0f, width, height, paint)
        paint.shader = null
    }

    private fun ruled(canvas: Canvas, paint: Paint, width: Float, height: Float) {
        paint.color = argb(alphaOf(0.08f), 0)
        paint.strokeWidth = PAPER_WIDTH_DP * density
        val slant = PAPER_SLANT_DP * density
        var y = PAPER_FIRST_DP * density
        while (y < height + slant) {
            canvas.drawLine(0f, y, width, y - slant, paint)
            y += PAPER_STEP_DP * density
        }
    }

    private fun alphaOf(share: Float): Int = (share * 255).roundToInt()

    private fun argb(alpha: Int, rgb: Int): Int = (alpha shl 24) or (rgb and 0xFFFFFF)
}
