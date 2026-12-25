package app.msime.android.panels

import android.annotation.SuppressLint
import android.content.Context
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.Path
import android.os.Build
import android.view.MotionEvent
import android.view.View
import app.msime.android.R
import app.msime.android.handwriting.InkRecorder
import app.msime.android.handwriting.PointerTool
import app.msime.android.handwriting.Stroke

class InkCanvasView(context: Context) : View(context) {
    var onStroke: ((Stroke) -> Unit)? = null
    var onSize: ((Float, Float) -> Unit)? = null

    var strokes: List<Stroke> = emptyList()
        set(value) {
            field = value
            invalidate()
        }

    private val recorder = InkRecorder()
    private val paint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        strokeCap = Paint.Cap.ROUND
        strokeJoin = Paint.Join.ROUND
    }

    init {
        contentDescription = context.getString(R.string.handwriting_canvas)
    }

    fun style(color: Int, widthDp: Int) {
        paint.color = color
        paint.strokeWidth = widthDp * resources.displayMetrics.density
        invalidate()
    }

    override fun onSizeChanged(width: Int, height: Int, oldWidth: Int, oldHeight: Int) {
        recorder.resize(width.toFloat(), height.toFloat())
        onSize?.invoke(width.toFloat(), height.toFloat())
    }

    @SuppressLint("ClickableViewAccessibility")
    override fun onTouchEvent(event: MotionEvent): Boolean {
        val index = event.actionIndex
        val id = event.getPointerId(index)
        when (event.actionMasked) {
            MotionEvent.ACTION_DOWN, MotionEvent.ACTION_POINTER_DOWN -> {
                parent?.requestDisallowInterceptTouchEvent(true)
                recorder.down(id, toolOf(event, index), event.getX(index), event.getY(index), event.eventTime)
            }

            MotionEvent.ACTION_MOVE -> move(event)

            MotionEvent.ACTION_UP, MotionEvent.ACTION_POINTER_UP -> if (isPalm(event)) {
                recorder.cancel(id, event.eventTime)
            } else {
                recorder.up(id, event.eventTime)?.let { onStroke?.invoke(it) }
            }

            MotionEvent.ACTION_CANCEL ->
                for (i in 0 until event.pointerCount) recorder.cancel(event.getPointerId(i), event.eventTime)
        }
        invalidate()
        return true
    }

    override fun onDraw(canvas: Canvas) {
        for (stroke in strokes) draw(canvas, stroke)
        recorder.active?.let { draw(canvas, it) }
    }

    private fun move(event: MotionEvent) {
        for (i in 0 until event.pointerCount) {
            val id = event.getPointerId(i)
            for (h in 0 until event.historySize) {
                recorder.move(
                    id,
                    event.getHistoricalX(i, h),
                    event.getHistoricalY(i, h),
                    event.getHistoricalEventTime(h)
                )
            }
            recorder.move(id, event.getX(i), event.getY(i), event.eventTime)
        }
    }

    private fun toolOf(event: MotionEvent, index: Int): PointerTool = when (event.getToolType(index)) {
        MotionEvent.TOOL_TYPE_STYLUS, MotionEvent.TOOL_TYPE_ERASER -> PointerTool.STYLUS
        else -> PointerTool.FINGER
    }

    private fun isPalm(event: MotionEvent) =
        Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU && event.flags and MotionEvent.FLAG_CANCELED != 0

    private fun draw(canvas: Canvas, stroke: Stroke) {
        val first = stroke.firstOrNull() ?: return
        if (stroke.size == 1) {
            canvas.drawPoint(first.x, first.y, paint)
            return
        }
        val path = Path()
        path.moveTo(first.x, first.y)
        for (point in stroke.drop(1)) path.lineTo(point.x, point.y)
        canvas.drawPath(path, paint)
    }
}
