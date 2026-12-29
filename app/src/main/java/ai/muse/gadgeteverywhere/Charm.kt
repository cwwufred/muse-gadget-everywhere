package ai.muse.gadgeteverywhere

import android.animation.ValueAnimator
import android.annotation.SuppressLint
import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.ColorFilter
import android.graphics.Paint
import android.graphics.Path
import android.graphics.LinearGradient
import android.graphics.PixelFormat
import android.graphics.RadialGradient
import android.graphics.Rect
import android.graphics.Shader
import android.graphics.Typeface
import android.graphics.drawable.Drawable
import android.graphics.drawable.GradientDrawable
import android.graphics.drawable.LayerDrawable
import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import android.util.Log
import android.view.Gravity
import android.view.HapticFeedbackConstants
import android.view.MotionEvent
import android.view.PixelCopy
import android.view.SurfaceView
import android.view.View
import android.view.animation.DecelerateInterpolator
import android.view.animation.OvershootInterpolator
import android.widget.Button
import android.widget.FrameLayout
import android.widget.TextView
import ai.muse.gadgeteverywhere.Ui.dp
import java.io.File
import kotlin.math.sin

/**
 * The pieces of the call screen for a small cover screen: Muse as wide as the screen, one big button to talk, the state in
 * words with a moving sign, and End. [CallActivity] puts them together; nothing here starts or ends a call by itself.
 */
internal object Charm {
    /** What stays free on each side of Muse on a cover screen: the state and Hang up stand there, and Muse's hands must not go under them. */
    const val SIDE_DP = 112
    /** On a nearly square cover screen Muse stands this much higher, so that its belly is above the cameras in the lowest quarter. */
    private const val COVER_LIFT = 0.05f
    /** Muse's usual picture, for the button's place before there is a still. */
    const val USUAL_WIDTH = 354
    const val USUAL_HEIGHT = 608

    /** The size of a picture of [pw] x [ph], whole, in a room of [width] x [height]. A cover screen keeps [side] free left and right. */
    fun fit(width: Int, height: Int, pw: Int, ph: Int, side: Int = 0): Pair<Int, Int> {
        val wide = if (height <= width * 5 / 4) (width - 2 * side).coerceAtLeast(width / 3) else width
        return if (wide.toLong() * ph <= height.toLong() * pw) wide to (wide.toLong() * ph / pw).toInt()
        else (height.toLong() * pw / ph).toInt() to height
    }

    /** How far Muse moves up on a screen of [width] x [height]. */
    fun lift(width: Int, height: Int): Float =
        if (width > 0 && height in (width * 9 / 10)..(width * 5 / 4)) height * COVER_LIFT else 0f

    const val CREAM = 0xFFFFF8EE.toInt()
    const val COCOA = 0xFF5B3A29.toInt()
    const val PEACH = 0xFFFFB59A.toInt()
    const val PEACH_EDGE = 0xFFE98C6E.toInt()
    const val BERRY = 0xFFDB3F66.toInt()
    const val BERRY_EDGE = 0xFFA92A4C.toInt()
    const val CREAM_EDGE = 0xFFEBD9C3.toInt()

    /** A soft sweet: [color] on a thicker lower edge, with a light spot along the top. */
    fun sweet(context: Context, color: Int, edge: Int, shine: Boolean = true): LayerDrawable {
        fun round(c: Int) = GradientDrawable().apply { setColor(c); cornerRadius = context.dp(60).toFloat() }
        val thick = context.dp(5)
        val layers = if (shine) arrayOf(round(edge), round(color), round(0x59FFFFFF)) else arrayOf(round(edge), round(color))
        return LayerDrawable(layers).apply {
            setLayerInset(1, 0, 0, 0, thick)
            if (shine) {
                setLayerInset(2, context.dp(22), context.dp(5), context.dp(22), 0)
                setLayerHeight(2, context.dp(5))
                setLayerGravity(2, Gravity.TOP or Gravity.FILL_HORIZONTAL)
            }
        }
    }

    /** Gives way under the finger and springs back. */
    @SuppressLint("ClickableViewAccessibility")   // it only watches: the click stays the button's own
    fun squish(view: View) = view.setOnTouchListener { v, event ->
        when (event.actionMasked) {
            MotionEvent.ACTION_DOWN -> v.animate().scaleX(0.93f).scaleY(0.88f).setDuration(80).setInterpolator(DecelerateInterpolator())
            MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL -> v.animate().scaleX(1f).scaleY(1f).setDuration(380).setInterpolator(OvershootInterpolator(4f))
        }
        false
    }

    fun button(context: Context, text: String, color: Int, edge: Int, ink: Int, sizeSp: Float): Button = Button(context).apply {
        this.text = text
        isAllCaps = false
        textSize = sizeSp
        setTextColor(ink)
        typeface = Typeface.create("sans-serif-rounded", Typeface.BOLD)
        background = sweet(context, color, edge)
        stateListAnimator = null
        minHeight = context.dp(50); minimumHeight = context.dp(50)
        squish(this)
    }
}

/** A speech bubble that smiles, for the big button. */
internal class SmileBubble(private val size: Int) : Drawable() {
    private val paint = Paint(Paint.ANTI_ALIAS_FLAG)
    private val tail = Path()
    override fun getIntrinsicWidth() = size
    override fun getIntrinsicHeight() = size
    override fun draw(canvas: Canvas) {
        val u = bounds.width() / 24f
        canvas.save(); canvas.translate(bounds.left.toFloat(), bounds.top.toFloat())
        paint.style = Paint.Style.FILL; paint.color = Color.WHITE
        canvas.drawRoundRect(1 * u, 2 * u, 23 * u, 19 * u, 8.5f * u, 8.5f * u, paint)
        tail.rewind(); tail.moveTo(6 * u, 17 * u); tail.lineTo(5 * u, 23 * u); tail.lineTo(12 * u, 18.5f * u); tail.close()
        canvas.drawPath(tail, paint)
        paint.color = 0xFFFFC2B8.toInt()
        canvas.drawCircle(5.6f * u, 12.4f * u, 1.7f * u, paint); canvas.drawCircle(18.4f * u, 12.4f * u, 1.7f * u, paint)
        paint.color = Charm.COCOA
        canvas.drawCircle(8.4f * u, 9.4f * u, 1.3f * u, paint); canvas.drawCircle(15.6f * u, 9.4f * u, 1.3f * u, paint)
        paint.style = Paint.Style.STROKE; paint.strokeWidth = 1.3f * u; paint.strokeCap = Paint.Cap.ROUND
        canvas.drawArc(9.6f * u, 9.4f * u, 14.4f * u, 14.2f * u, 20f, 140f, false, paint)
        canvas.restore()
    }
    override fun setAlpha(alpha: Int) {}
    override fun setColorFilter(filter: ColorFilter?) {}
    @Deprecated("Deprecated in Java") override fun getOpacity() = PixelFormat.TRANSLUCENT
}

/** A see-through bubble with a light rim. It fills [part] of its bounds, so that the belly around it takes the press, too. */
internal class FloatingBubble(private val part: Float) : Drawable() {
    private val fill = Paint(Paint.ANTI_ALIAS_FLAG)
    private val rim = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.STROKE; color = 0xE6FFFFFF.toInt() }
    private val spot = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = 0xB3FFFFFF.toInt() }
    private var radius = 0f

    override fun onBoundsChange(bounds: Rect) {
        radius = bounds.width() * part / 2f
        if (radius <= 0f) return
        rim.strokeWidth = radius * 0.045f
        fill.shader = RadialGradient(bounds.exactCenterX() - radius * 0.25f, bounds.exactCenterY() - radius * 0.35f, radius * 1.35f,
            intArrayOf(0xB3FFF6EF.toInt(), 0xA6FFCDB8.toInt(), 0xCCFFA98C.toInt()), floatArrayOf(0f, 0.55f, 1f), Shader.TileMode.CLAMP)
    }

    override fun draw(canvas: Canvas) {
        if (radius <= 0f) return
        val x = bounds.exactCenterX(); val y = bounds.exactCenterY()
        canvas.drawCircle(x, y, radius, fill)
        canvas.drawCircle(x, y, radius - rim.strokeWidth / 2, rim)
        canvas.save(); canvas.rotate(-38f, x, y)
        canvas.drawOval(x - radius * 0.26f, y - radius * 0.86f, x + radius * 0.26f, y - radius * 0.72f, spot)
        canvas.restore()
    }

    override fun setAlpha(alpha: Int) {}
    override fun setColorFilter(filter: ColorFilter?) {}
    @Deprecated("Deprecated in Java") override fun getOpacity() = PixelFormat.TRANSLUCENT
}

/** The bubble's soft shadow on the fur, darkest in the middle. */
internal class SoftShadow : Drawable() {
    private val paint = Paint(Paint.ANTI_ALIAS_FLAG)
    override fun onBoundsChange(bounds: Rect) {
        if (bounds.isEmpty) return
        paint.shader = RadialGradient(0f, 0f, 1f, intArrayOf(0x995B3A29.toInt(), 0x735B3A29, 0x005B3A29), floatArrayOf(0f, 0.6f, 1f), Shader.TileMode.CLAMP)
    }
    override fun draw(canvas: Canvas) {
        if (bounds.isEmpty) return
        canvas.save()
        canvas.translate(bounds.exactCenterX(), bounds.exactCenterY()); canvas.scale(bounds.width() / 2f, bounds.height() / 2f)
        canvas.drawCircle(0f, 0f, 1f, paint)
        canvas.restore()
    }
    override fun setAlpha(alpha: Int) {}
    override fun setColorFilter(filter: ColorFilter?) {}
    @Deprecated("Deprecated in Java") override fun getOpacity() = PixelFormat.TRANSLUCENT
}

/** Who waits on the screen until the first video call has brought Muse: a small cloud, asleep. In the size of Muse's usual picture. */
internal object SleepyCloud {
    val bitmap: Bitmap by lazy {
        Bitmap.createBitmap(Charm.USUAL_WIDTH, Charm.USUAL_HEIGHT, Bitmap.Config.ARGB_8888).also { draw(Canvas(it)) }
    }

    private fun draw(canvas: Canvas) {
        val paint = Paint(Paint.ANTI_ALIAS_FLAG)
        canvas.drawColor(Color.WHITE)
        fun puffs(color: Int, down: Float) {
            paint.color = color
            for ((x, y, r) in listOf(Triple(177f, 195f, 92f), Triple(105f, 240f, 66f), Triple(249f, 240f, 66f), Triple(103f, 350f, 88f),
                Triple(251f, 350f, 88f), Triple(177f, 330f, 110f), Triple(130f, 430f, 78f), Triple(224f, 430f, 78f))) canvas.drawCircle(x, y + down, r, paint)
        }
        puffs(0xFFCFC2EE.toInt(), 9f)
        puffs(0xFFE9E1FB.toInt(), 0f)
        paint.color = 0xFFFFC7D1.toInt()
        canvas.drawOval(106f, 214f, 138f, 234f, paint); canvas.drawOval(216f, 214f, 248f, 234f, paint)
        paint.color = 0xFF5A4B7A.toInt(); paint.style = Paint.Style.STROKE; paint.strokeWidth = 5f; paint.strokeCap = Paint.Cap.ROUND
        canvas.drawArc(124f, 184f, 154f, 208f, 15f, 150f, false, paint); canvas.drawArc(200f, 184f, 230f, 208f, 15f, 150f, false, paint)
        canvas.drawArc(167f, 212f, 187f, 226f, 20f, 140f, false, paint)
        paint.style = Paint.Style.FILL; paint.typeface = Typeface.DEFAULT_BOLD; paint.color = 0xFFB7A6E3.toInt()
        for ((x, y, size) in listOf(Triple(262f, 140f, 30f), Triple(288f, 108f, 38f), Triple(318f, 70f, 48f))) { paint.textSize = size; canvas.drawText("z", x, y, paint) }
    }
}

/** Lets the live picture's sides end softly: Muse's hands can reach beyond what Muse's servers send, and a hard edge would cut them off. */
internal class SoftEdges(context: Context, private val picture: View) : View(context) {
    private val paint = Paint()
    init { importantForAccessibility = IMPORTANT_FOR_ACCESSIBILITY_NO }
    override fun onDraw(canvas: Canvas) {
        val left = picture.left.toFloat(); val right = picture.right.toFloat()
        val soft = (right - left) * 0.055f
        if (soft < 1f || picture.visibility != VISIBLE) return
        val clear = 0x00FFFFFF
        paint.shader = LinearGradient(left, 0f, left + soft, 0f, intArrayOf(Color.WHITE, 0xB0FFFFFF.toInt(), clear), floatArrayOf(0f, 0.4f, 1f), Shader.TileMode.CLAMP)
        canvas.drawRect(left - 2f, 0f, left + soft, height.toFloat(), paint)
        paint.shader = LinearGradient(right, 0f, right - soft, 0f, intArrayOf(Color.WHITE, 0xB0FFFFFF.toInt(), clear), floatArrayOf(0f, 0.4f, 1f), Shader.TileMode.CLAMP)
        canvas.drawRect(right - soft, 0f, right + 2f, height.toFloat(), paint)
    }
}

/** What the sign and the words tell. A video call has no sign of thinking: Muse does not send one. */
internal enum class CharmState(val color: Int, val label: Int) {
    CONNECTING(0xFFF5A623.toInt(), R.string.charm_connecting),
    LISTENING(0xFF4DB380.toInt(), R.string.charm_listening),
    SPEAKING(0xFFEF5F83.toInt(), R.string.charm_speaking),
}

/** Three beads: they hop while it connects, swell with the user's voice while Muse listens, and are hopping hearts while it speaks. */
internal class StateSign(context: Context) : View(context) {
    var state = CharmState.CONNECTING
        set(value) { if (field != value) { field = value; invalidate() } }
    /** The microphone, 0 to 1. */
    var level = 0f
    private var shown = 0f
    private val paint = Paint(Paint.ANTI_ALIAS_FLAG)
    private val heart = Path()

    init { importantForAccessibility = IMPORTANT_FOR_ACCESSIBILITY_NO }

    override fun onDraw(canvas: Canvas) {
        val t = SystemClock.uptimeMillis() % 3_600_000 / 1000f
        shown += ((level * 6f).coerceIn(0f, 1f) - shown) * 0.25f
        paint.color = state.color
        val step = width / 3f
        for (i in 0 until 3) {
            val hop = maxOf(0f, sin(t * (if (state == CharmState.SPEAKING) 8f else 6f) - i * 0.9f)) * height * 0.28f
            val x = step * (i + 0.5f)
            when (state) {
                CharmState.CONNECTING -> canvas.drawCircle(x, height * 0.62f - hop, step * 0.32f, paint)
                CharmState.LISTENING -> canvas.drawCircle(x, height / 2f, step * (0.24f + 0.24f * shown * (if (i == 1) 1f else 0.7f)), paint)
                CharmState.SPEAKING -> heart(canvas, x, height * 0.6f - hop, step * 0.46f)
            }
        }
        if (isShown) postInvalidateOnAnimation()
    }

    private fun heart(canvas: Canvas, x: Float, y: Float, r: Float) {
        heart.rewind()
        heart.moveTo(x, y + r)
        heart.cubicTo(x - r * 1.5f, y, x - r * 0.9f, y - r * 1.2f, x, y - r * 0.4f)
        heart.cubicTo(x + r * 0.9f, y - r * 1.2f, x + r * 1.5f, y, x, y + r)
        heart.close()
        canvas.drawPath(heart, paint)
    }
}

/** The last still of the user's own Muse, in the size and place of the live picture. */
internal class PosterView(context: Context) : View(context) {
    private var picture: Bitmap? = null
    private val paint = Paint(Paint.FILTER_BITMAP_FLAG)
    private val whole = Rect()
    init { importantForAccessibility = IMPORTANT_FOR_ACCESSIBILITY_NO }

    fun show(bitmap: Bitmap?) {
        if (bitmap === picture) return
        picture = bitmap
        requestLayout()
        invalidate()
    }

    override fun onMeasure(widthMeasureSpec: Int, heightMeasureSpec: Int) {
        val bitmap = picture ?: return setMeasuredDimension(0, 0)
        val (w, h) = Charm.fit(MeasureSpec.getSize(widthMeasureSpec), MeasureSpec.getSize(heightMeasureSpec), bitmap.width, bitmap.height, context.dp(Charm.SIDE_DP))
        setMeasuredDimension(w, h)
    }

    /** It breathes and sways a little: slowly while it waits for the user, faster while it connects. */
    private var beat = 0f
    fun live(perSecond: Float) { beat = perSecond; invalidate() }
    /** Follows the swaying, so that what lies on Muse moves with it: scale across, scale up, degrees. */
    var onSway: ((Float, Float, Float) -> Unit)? = null
    /** How far the belly is pressed in, 0 to 1; a little below 0 while it springs back. */
    var press = 0f
        set(value) { field = value; invalidate() }

    override fun onDraw(canvas: Canvas) {
        val bitmap = picture ?: return
        if (beat > 0f) {
            val t = SystemClock.uptimeMillis() % 3_600_000 / 1000f * beat
            val wave = sin(t * 6.2832f)
            val turn = 0.7f * sin(t * 3.1416f)
            val across = 1f + 0.006f * wave + 0.03f * press
            val up = 1f + 0.014f * wave - 0.045f * press
            canvas.scale(across, up, width / 2f, height * FEET)
            canvas.rotate(turn, width / 2f, height * FEET)
            onSway?.invoke(across, up, turn)
        }
        whole.set(0, 0, width, height)
        canvas.drawBitmap(bitmap, null, whole, paint)
        if (beat > 0f && isShown) postInvalidateOnAnimation()
    }

    companion object {
        /** Where it stands, as a part of its height: the point that does not move. */
        const val FEET = 0.85f
    }
}

/**
 * Keeps one still of Muse from the user's own video call, so that the cover screen shows it between calls. It lies in the
 * app's private files, is made anew in every video call, and is never sent anywhere.
 */
internal object CharmStill {
    private const val TAG = "CharmStill"
    @Volatile var bitmap: Bitmap? = null; private set
    private var asked = false
    private var read = false
    /** What to show between calls: Muse's still, or the cloud once it is known that there is none. */
    val shown: Bitmap? get() = bitmap ?: if (read) SleepyCloud.bitmap else null
    private val main = Handler(Looper.getMainLooper())
    private fun file(context: Context) = File(context.filesDir, "charm_still.jpg")

    /** Main thread; [then] runs there once it has been read. */
    fun load(context: Context, then: () -> Unit) {
        if (asked) return
        asked = true
        val file = file(context.applicationContext)
        Thread({
            val found = try { if (file.isFile) BitmapFactory.decodeFile(file.path) else null } catch (_: Exception) { null }
            main.post { read = true; if (bitmap == null) bitmap = found; then() }
        }, "charm-still").start()
    }

    /** Copies what [view] shows now. Main thread. */
    fun take(view: SurfaceView, pictureWidth: Int, pictureHeight: Int) {
        if (pictureWidth <= 0 || pictureHeight <= 0 || !view.holder.surface.isValid) return
        val high = minOf(pictureHeight, 1440)
        val copy = Bitmap.createBitmap((pictureWidth.toLong() * high / pictureHeight).toInt().coerceAtLeast(1), high, Bitmap.Config.ARGB_8888)
        val file = file(view.context.applicationContext)
        try {
            PixelCopy.request(view, copy, { result ->
                if (result == PixelCopy.SUCCESS && !blank(copy)) {
                    bitmap = copy
                    Thread({
                        try { file.outputStream().use { copy.compress(Bitmap.CompressFormat.JPEG, 92, it) } }
                        catch (e: Exception) { Log.w(TAG, "not saved: ${e.javaClass.simpleName}") }
                    }, "charm-still").start()
                }
            }, main)
        } catch (e: IllegalArgumentException) { Log.w(TAG, "no still: ${e.javaClass.simpleName}") }
    }

    /** One colour all over, as before the first picture. */
    private fun blank(b: Bitmap): Boolean {
        val first = b.getPixel(b.width / 2, b.height / 2)
        for (y in 1..11) for (x in 1..7) if (b.getPixel(b.width * x / 8, b.height * y / 12) != first) return false
        return true
    }
}

/**
 * Between calls: Muse's still with a bubble that floats over its belly, and one line when something is wrong. A press anywhere on
 * the belly counts: the bubble sinks in, and Muse gives way.
 */
@SuppressLint("ClickableViewAccessibility")   // the touch listener only watches: the click stays the button's own
internal class CharmIdle(context: Context, onTalk: () -> Unit, onMore: () -> Unit) {
    val poster = PosterView(context).apply { live(0.25f) }
    val talk: Button = Charm.button(context, context.getString(R.string.charm_talk_short), Charm.PEACH, Charm.PEACH_EDGE, Charm.COCOA, 19f).apply {
        tag = "charm_talk"
        contentDescription = context.getString(R.string.charm_talk)
        background = FloatingBubble(BUBBLE)
        includeFontPadding = false
        setCompoundDrawablesRelativeWithIntrinsicBounds(null, SmileBubble(context.dp(42)), null, null)
        compoundDrawablePadding = context.dp(1)
        gravity = Gravity.TOP or Gravity.CENTER_HORIZONTAL   // the word right under the face, not in the middle of what is left
        minWidth = 0; minimumWidth = 0
        setOnClickListener { onTalk() }
        setOnTouchListener { v, event ->
            when (event.actionMasked) {
                MotionEvent.ACTION_DOWN -> { v.performHapticFeedback(HapticFeedbackConstants.VIRTUAL_KEY); sink(1f) }
                MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL -> sink(0f)
            }
            false
        }
    }
    val message: TextView = TextView(context).apply {
        tag = "charm_message"
        textSize = 14f
        setTextColor(Charm.COCOA)
        background = Charm.sweet(context, Charm.CREAM, Charm.CREAM_EDGE, shine = false)
        setPadding(context.dp(16), context.dp(7), context.dp(16), context.dp(12))
        maxLines = 3
        accessibilityLiveRegion = View.ACCESSIBILITY_LIVE_REGION_POLITE
        visibility = View.GONE
    }
    /** To the ordinary call screen, with voice calls and the transcript. */
    private val more = Charm.button(context, "⋯", Charm.CREAM, Charm.CREAM_EDGE, Charm.COCOA, 20f).apply {
        tag = "charm_more"
        contentDescription = context.getString(R.string.charm_more)
        minWidth = context.dp(56); minimumWidth = context.dp(56)
        setPadding(0, 0, 0, context.dp(5))
        setOnClickListener { onMore() }
    }
    private val shadow = View(context).apply { background = SoftShadow(); importantForAccessibility = View.IMPORTANT_FOR_ACCESSIBILITY_NO }
    /** Lies over the still and moves as it does. */
    private val belly = FrameLayout(context).apply {
        clipChildren = false
        addView(shadow, FrameLayout.LayoutParams(0, 0))
        addView(talk, FrameLayout.LayoutParams(0, 0))
    }
    private var pressing: ValueAnimator? = null
    /** The bubble hovers by itself, also before there is a still that sways. */
    private val hover = ValueAnimator.ofFloat(0f, 1f).apply {
        duration = 1700; repeatCount = ValueAnimator.INFINITE; repeatMode = ValueAnimator.REVERSE
        addUpdateListener { float(it.animatedValue as Float) }
    }

    private fun sink(to: Float) {
        pressing?.cancel()
        pressing = ValueAnimator.ofFloat(poster.press, to).apply {
            duration = if (to > 0f) 90 else 420
            interpolator = if (to > 0f) DecelerateInterpolator() else OvershootInterpolator(3f)
            addUpdateListener { poster.press = it.animatedValue as Float; if (!hover.isRunning) float(0.5f) }
            start()
        }
    }

    /** [up], 0 to 1: the higher the bubble, the wider and fainter its shadow. Pressed, it lies on the fur. */
    private fun float(up: Float) {
        val press = poster.press
        val high = (0.35f + 0.65f * up) * (1f - press)
        talk.translationY = -talk.height * 0.06f * high
        val size = 1f + 0.02f * high - 0.08f * press
        talk.scaleX = size; talk.scaleY = size
        shadow.scaleX = 0.92f + 0.12f * high; shadow.scaleY = shadow.scaleX
        shadow.alpha = 1f - 0.3f * high
    }
    val root = FrameLayout(context).apply {
        tag = "charm_idle"
        setBackgroundColor(Color.WHITE)
        addView(poster, FrameLayout.LayoutParams(-2, -2, Gravity.CENTER))
        addView(belly, FrameLayout.LayoutParams(-1, -1))
        clipChildren = false
        addView(message, FrameLayout.LayoutParams(-2, -2, Gravity.TOP or Gravity.START).apply { topMargin = context.dp(12); marginStart = context.dp(14); marginEnd = context.dp(84) })
        addView(more, FrameLayout.LayoutParams(-2, -2, Gravity.TOP or Gravity.END).apply { topMargin = context.dp(12); marginEnd = context.dp(14) })
        addOnLayoutChangeListener { _, _, _, _, _, _, _, _, _ -> place() }
    }

    init {
        root.addOnAttachStateChangeListener(object : View.OnAttachStateChangeListener {
            override fun onViewAttachedToWindow(v: View) { hover.start() }
            override fun onViewDetachedFromWindow(v: View) { hover.cancel(); pressing?.cancel(); poster.press = 0f }
        })
    }

    init { poster.onSway = { across, up, turn -> belly.scaleX = across; belly.scaleY = up; belly.rotation = turn } }

    /** Puts the button on the belly of the picture as it is on this screen. */
    private fun place() {
        val width = root.width; val height = root.height
        if (width == 0 || height == 0) return
        val still = CharmStill.shown
        val (pw, ph) = Charm.fit(width, height, still?.width ?: Charm.USUAL_WIDTH, still?.height ?: Charm.USUAL_HEIGHT, root.context.dp(Charm.SIDE_DP))
        val lift = Charm.lift(width, height)
        val top = (height - ph) / 2f - lift
        poster.translationY = -lift
        belly.pivotX = width / 2f; belly.pivotY = top + ph * PosterView.FEET
        val size = (pw * SIZE).toInt().coerceIn(root.context.dp(124), root.context.dp(200))
        val x = (width / 2f + pw * (BELLY_X - 0.5f) - size / 2f).toInt()
        val y = (top + ph * BELLY_Y - size / 2f).toInt()
        val at = talk.layoutParams as FrameLayout.LayoutParams
        if (at.width == size && at.leftMargin == x && at.topMargin == y) return
        root.post {
            at.width = size; at.height = size; at.leftMargin = x; at.topMargin = y
            val content = root.context.dp(42 + 1 + 22)
            talk.setPadding(0, ((size - content) / 2).coerceAtLeast(0), 0, 0)
            talk.layoutParams = at
            val wide = (size * BUBBLE * 1.12f).toInt(); val flat = (size * BUBBLE * 0.98f).toInt()
            shadow.layoutParams = FrameLayout.LayoutParams(wide, flat).apply { leftMargin = x + (size - wide) / 2; topMargin = y + (size - flat) / 2 + (size * 0.12f).toInt() }
        }
    }

    fun update(canTalk: Boolean, text: String) {
        talk.isEnabled = canTalk
        talk.alpha = if (canTalk) 1f else 0.55f
        if (message.text.toString() != text) message.text = text
        message.visibility = if (text.isEmpty()) View.GONE else View.VISIBLE
        poster.show(CharmStill.shown)
        place()
    }

    private companion object {
        /** The belly's middle and the button's width, as parts of Muse's picture. */
        const val BELLY_X = 0.515f
        const val BELLY_Y = 0.60f
        const val SIZE = 0.60f
        /** The bubble itself is smaller than what takes the press. */
        const val BUBBLE = 0.80f
    }
}
