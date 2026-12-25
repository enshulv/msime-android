package app.msime.android.handwriting

enum class PointerTool { FINGER, STYLUS }

private const val PALM_SHIELD_MILLIS = 500L

class InkRecorder {
    private var width = 0f
    private var height = 0f
    private var pointer: Int? = null
    private var tool = PointerTool.FINGER
    private var points = mutableListOf<InkPoint>()
    private var stylusLiftedAt: Long? = null

    val active: Stroke? get() = if (pointer == null) null else points.toList()

    fun resize(width: Float, height: Float) {
        this.width = width
        this.height = height
    }

    fun down(id: Int, tool: PointerTool, x: Float, y: Float, timeMillis: Long) {
        val accepted = when (tool) {
            PointerTool.STYLUS -> pointer == null || this.tool == PointerTool.FINGER
            PointerTool.FINGER -> pointer == null && !shielded(timeMillis)
        }
        if (!accepted) return
        pointer = id
        this.tool = tool
        points = mutableListOf(InkPoint(x, y, timeMillis).within(width, height))
    }

    fun move(id: Int, x: Float, y: Float, timeMillis: Long) {
        if (id == pointer) points.add(InkPoint(x, y, timeMillis).within(width, height))
    }

    fun up(id: Int, timeMillis: Long): Stroke? {
        if (id != pointer) return null
        val stroke = points.toList()
        finish(timeMillis)
        return stroke
    }

    fun cancel(id: Int, timeMillis: Long) {
        if (id == pointer) finish(timeMillis)
    }

    private fun finish(timeMillis: Long) {
        if (tool == PointerTool.STYLUS) stylusLiftedAt = timeMillis
        pointer = null
    }

    private fun shielded(timeMillis: Long) = stylusLiftedAt?.let { timeMillis - it < PALM_SHIELD_MILLIS } == true
}
