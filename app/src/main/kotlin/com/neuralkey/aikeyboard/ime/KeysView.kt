package com.neuralkey.aikeyboard.ime

import android.annotation.SuppressLint
import android.content.Context
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.Path
import android.graphics.RectF
import android.graphics.Typeface
import android.os.Bundle
import android.os.SystemClock
import android.view.HapticFeedbackConstants
import android.view.MotionEvent
import android.view.View
import androidx.core.content.ContextCompat
import androidx.core.view.ViewCompat
import androidx.core.view.accessibility.AccessibilityNodeInfoCompat
import androidx.customview.widget.ExploreByTouchHelper
import com.neuralkey.aikeyboard.R
import com.neuralkey.core.keyboard.KeyboardLanguage
import kotlin.math.abs
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt

/** What the keys view asks the keyboard to do. */
interface KeyListener {
    fun onKeyDown(key: Key)
    fun onText(text: String)
    fun onBackspace(wholeWord: Boolean)
    fun onSpace()
    fun onShift()
    fun onReturn()
    fun onLayer(layer: Layer)
    fun onEmoji()
    fun onLanguages()
    /** The space bar was slid: move the cursor by [characters] (negative is left). */
    fun onCursorSlide(characters: Int)
    fun onCursorSlideEnd()
}

/**
 * The keys, drawn on a Canvas and touched with several fingers at once (Gboard behaviour):
 * - characters type when the finger lifts, or at once when another finger lands (rollover);
 * - holding a key with accents shows them, sliding picks one;
 * - delete repeats after 450 ms, every 90 ms, and deletes words after 18 repeats;
 * - sliding on the space bar moves the cursor;
 * - holding the emoji key (with the globe) opens the keyboard languages.
 * Key previews are drawn by [KeyPopupView], which lies over the whole keyboard.
 */
@SuppressLint("ViewConstructor")
class KeysView(context: Context, private val popup: KeyPopupView) : View(context) {
    var listener: KeyListener? = null
    var hapticsEnabled = true

    var theme: KbTheme = KbTheme.LIGHT
        set(value) { field = value; popup.theme = value; invalidate() }

    private var rows: List<KeyRow> = emptyList()
    private var config: LayoutConfig? = null
    var layer: Layer = Layer.LETTERS
        private set
    var shift: ShiftState = ShiftState.OFF
        set(value) { if (field != value) { field = value; invalidate() } }
    var spaceLabel: String = ""
        set(value) { if (field != value) { field = value; invalidate() } }
    var returnLabel: String? = null
        set(value) { if (field != value) { field = value; invalidate() } }

    data class PlacedKey(val key: Key, val rect: RectF, val hit: RectF, val row: Int)
    private var placed: List<PlacedKey> = emptyList()

    private val density = resources.displayMetrics.density
    private var sizes = KeyboardMetrics.sizes(resources.displayMetrics)
    /** One dp of text and icons on this screen. */
    private var unit = density
    private var letterUnit = density

    private val keyPaint = Paint(Paint.ANTI_ALIAS_FLAG)
    private val textPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { textAlign = Paint.Align.CENTER; typeface = KeyFonts.regular }
    private val smallPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { textAlign = Paint.Align.CENTER; typeface = KeyFonts.medium }
    private val iconPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.STROKE; strokeCap = Paint.Cap.ROUND; strokeJoin = Paint.Join.ROUND }
    private val fillPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.FILL }
    private val path = Path()
    private fun icon(res: Int) = ContextCompat.getDrawable(context, res)?.mutate()
    private val globe = icon(R.drawable.kb_globe)
    private val backspaceIcon = icon(R.drawable.kb_g_backspace)
    private val spaceIcon = icon(R.drawable.kb_g_space)
    private val returnIcons = mapOf(
        ReturnKind.RETURN to icon(R.drawable.kb_g_return), ReturnKind.GO to icon(R.drawable.kb_g_go), ReturnKind.SEARCH to icon(R.drawable.kb_g_search),
        ReturnKind.SEND to icon(R.drawable.kb_g_send), ReturnKind.NEXT to icon(R.drawable.kb_g_next), ReturnKind.DONE to icon(R.drawable.kb_g_check),
        ReturnKind.PREVIOUS to icon(R.drawable.kb_back),
    )

    // ---- touch state ----
    private class Touch(val pointerId: Int, var key: PlacedKey, val downX: Float, val downY: Float, val downAt: Long) {
        var committed = false
        var sliding = false
        var slideAnchorX = 0f
        var alternates: List<String> = emptyList()
        var alternateIndex = 0
        var longPressed = false
    }
    private val touches = LinkedHashMap<Int, Touch>()
    private var lastShiftTap = 0L
    private var deleteRepeats = 0
    private val deleteRepeater = object : Runnable {
        override fun run() {
            val t = touches.values.firstOrNull { it.key.key.action == KeyAction.Backspace } ?: return
            deleteRepeats++
            listener?.onBackspace(deleteRepeats > WORD_DELETE_AFTER)
            haptic()
            postDelayed(this, REPEAT_INTERVAL)
            @Suppress("UNUSED_EXPRESSION") t
        }
    }
    private val longPressCheck = Runnable { checkLongPress() }

    private val accessibility = KeysAccessibility()

    init {
        ViewCompat.setAccessibilityDelegate(this, accessibility)
        isHapticFeedbackEnabled = true
    }

    fun setLayout(layer: Layer, config: LayoutConfig) {
        if (layer == this.layer && config == this.config && rows.isNotEmpty()) return
        cancelTouches()
        this.layer = layer
        this.config = config
        rows = KeyLayout.rows(layer, config)
        place()
        accessibility.invalidateRoot()
        invalidate()
    }

    override fun onMeasure(widthMeasureSpec: Int, heightMeasureSpec: Int) {
        sizes = KeyboardMetrics.sizes(resources.displayMetrics)
        setMeasuredDimension(MeasureSpec.getSize(widthMeasureSpec), sizes.keys.roundToInt())
    }

    override fun onSizeChanged(w: Int, h: Int, oldw: Int, oldh: Int) {
        place()
    }

    /** Each key is a cell of the 10-column grid; its visible part is the cell less half a gap on every side. */
    private fun place() {
        if (width == 0 || rows.isEmpty()) { placed = emptyList(); return }
        unit = density * sizes.textScale
        letterUnit = density * sizes.letterScale
        val column = (width - 2 * sizes.side) / KeyLayout.COLUMNS
        val gapX = sizes.keyGap / 2
        val gapY = sizes.rowGap / 2
        val pad = layer == Layer.NUMBER_PAD
        val result = ArrayList<PlacedKey>()
        rows.forEachIndexed { r, row ->
            var x = sizes.side + row.inset * column
            val y = r * sizes.row
            row.keys.forEachIndexed { i, key ->
                val w = key.width * column
                val rect = RectF(x + gapX, y + gapY, x + w - gapX, y + sizes.row - gapY)
                // The number pad's digits are taller: Gboard leaves half the usual gap between them.
                if (pad && r < rows.lastIndex) rect.bottom += gapY
                // A row narrower than the keyboard gives its empty ends to its outer keys.
                val left = if (i == 0 && !pad) 0f else x
                val right = if (i == row.keys.lastIndex) width.toFloat() else x + w
                result += PlacedKey(key, rect, RectF(left, y, right, y + sizes.row), r)
                x += w
            }
        }
        val side = KeyLayout.sideColumn(layer)
        if (side.isNotEmpty()) {
            val top = gapY
            val each = (3 * sizes.row - top) / side.size
            side.forEachIndexed { i, key ->
                val rect = RectF(sizes.side + gapX, top + i * each, sizes.side + key.width * column - gapX, top + (i + 1) * each)
                result += PlacedKey(key, rect, RectF(0f, if (i == 0) 0f else rect.top, rect.right + gapX, rect.bottom), SIDE_ROW)
            }
        }
        placed = result
    }

    /** The key under a point: the one whose touch area holds it, else the nearest in that row. */
    private fun keyAt(x: Float, y: Float): PlacedKey? {
        if (placed.isEmpty()) return null
        placed.firstOrNull { it.hit.contains(x, y) }?.let { return it }
        val row = (y / sizes.row).toInt().coerceIn(0, rows.lastIndex)
        return placed.filter { it.row == row }.minByOrNull { abs(it.rect.centerX() - x) }
    }

    // ---------- Drawing ----------

    override fun onDraw(canvas: Canvas) {
        val pressed = touches.values.map { it.key }
        val radius = 7f * density
        val side = placed.filter { it.row == SIDE_ROW }
        if (side.isNotEmpty()) {
            keyPaint.color = theme.functionKey
            canvas.drawRoundRect(side.first().rect.left, side.first().rect.top, side.first().rect.right, side.last().rect.bottom, radius, radius, keyPaint)
        }
        for (p in placed) {
            val k = p.key
            val isPressed = p in pressed
            // A key with a preview above it fades into the keyboard while it is held.
            val lifted = isPressed && hasPreview(k)
            val round = k.style == KeyStyle.PRIMARY || k.style == KeyStyle.LAYER
            val color = when {
                lifted -> theme.panel
                k.style == KeyStyle.PRIMARY -> theme.action
                k.style == KeyStyle.LAYER -> theme.layerKey
                k.style == KeyStyle.FUNCTION -> theme.functionKey
                else -> theme.key
            }
            if (p.row != SIDE_ROW || isPressed) {
                keyPaint.color = if (isPressed && !lifted) mix(color, if (round) theme.onAction else theme.label, 0.14f) else color
                val r = if (round) min(p.rect.height(), p.rect.width()) / 2 else radius
                canvas.drawRoundRect(p.rect, r, r, keyPaint)
            }
            drawContent(canvas, p, if (lifted) mix(theme.panel, theme.label, 0.3f) else if (round) theme.onAction else theme.label)
        }
    }

    private fun mix(a: Int, b: Int, t: Float) = androidx.core.graphics.ColorUtils.blendARGB(a, b, t)

    private fun drawContent(canvas: Canvas, p: PlacedKey, color: Int) {
        val k = p.key
        val r = p.rect
        val pad = layer == Layer.NUMBER_PAD || layer == Layer.PHONE || layer == Layer.PHONE_SYMBOLS
        when (val a = k.action) {
            is KeyAction.Text -> {
                val value = displayText(a.value, k)
                val corner = HeldChoices.corner(k, isShifted, config?.language ?: KeyboardLanguage.ENGLISH)
                textPaint.textSize = letterUnit * when {
                    value.length > 2 -> 15f
                    p.row == SIDE_ROW -> 18f
                    k.style == KeyStyle.FUNCTION -> 22f
                    pad -> 29f
                    (layer == Layer.SYMBOLS) && value in SMALL_SIGNS -> 19f
                    else -> 27.8f * (if (layer == Layer.LETTERS) config?.language?.letterFontScale ?: 1f else 1f)
                }
                textPaint.color = color
                // The marks beside space sit low on their key.
                val low = k.style == KeyStyle.FUNCTION && p.row == rows.lastIndex && value in LOW_MARKS
                val cy = when {
                    k.subtitle != null -> r.centerY() - 5f * unit
                    low -> r.centerY() + 4.2f * unit
                    corner != null -> r.centerY() + 0.5f * unit
                    else -> r.centerY()
                }
                // The phone's own check mark is a heavy one: use the thin check of the enter key.
                if (value == "✓") drawIcon(canvas, returnIcons[ReturnKind.DONE], r, color, 32f)
                else drawCentered(canvas, value, r.centerX(), cy, textPaint)
                k.subtitle?.let {
                    smallPaint.textSize = 9.5f * unit
                    smallPaint.color = theme.hint
                    drawCentered(canvas, it, r.centerX(), r.centerY() + 14f * unit, smallPaint)
                }
                corner?.let {
                    smallPaint.textSize = 11.5f * unit
                    smallPaint.color = if (color == theme.label) theme.hint else color
                    // In the corner; on wide keys (landscape) a little further in.
                    val inset = if (r.width() > 60f * density) 9.5f else 4f
                    // Wide letters (ओ, ص) stay inside the key.
                    val half = maxOf(inset * density, smallPaint.measureText(it) / 2 + 2f * density)
                    drawCentered(canvas, it, r.right - half, r.top + 8.5f * unit, smallPaint)
                }
            }
            KeyAction.Space -> {
                if (pad) { drawIcon(canvas, spaceIcon, r, color, 36f); return }
                if (spaceLabel.isEmpty()) return
                smallPaint.textSize = 14f * unit
                smallPaint.color = theme.hint
                drawCentered(canvas, ellipsize(spaceLabel, smallPaint, r.width() - 16f * unit), r.centerX(), r.centerY(), smallPaint)
            }
            KeyAction.Backspace -> drawIcon(canvas, backspaceIcon, r, color, 26f * letterUnit / unit)
            KeyAction.Shift -> drawShift(canvas, r, color)
            KeyAction.Return -> drawIcon(canvas, returnIcons[config?.returnKind ?: ReturnKind.RETURN], r, color, 24f)
            KeyAction.Emoji -> {
                drawSmiley(canvas, r, color)
                if (config?.showsGlobeBadge == true) globe?.let {
                    val s = (10f * unit).roundToInt()
                    val right = (r.right - 3f * density).roundToInt()
                    val top = (r.top + 3f * density).roundToInt()
                    it.setBounds(right - s, top, right, top + s)
                    it.setTint(theme.hint)
                    it.draw(canvas)
                }
            }
            is KeyAction.SwitchLayer -> {
                val lines = k.label.orEmpty().split('\n')
                smallPaint.color = color
                if (lines.size == 2) {
                    smallPaint.textSize = 15.5f * letterUnit
                    drawCentered(canvas, lines[0], r.centerX(), r.centerY() - 7f * letterUnit, smallPaint)
                    drawCentered(canvas, lines[1], r.centerX(), r.centerY() + 7f * letterUnit, smallPaint)
                } else {
                    smallPaint.textSize = letterUnit * if (k.style == KeyStyle.LAYER || k.label == "!?#") 18.5f else 16.5f
                    drawCentered(canvas, k.label.orEmpty(), r.centerX(), r.centerY(), smallPaint)
                }
            }
            KeyAction.Blank -> {}
        }
    }

    private fun drawIcon(canvas: Canvas, icon: android.graphics.drawable.Drawable?, r: RectF, color: Int, size: Float) {
        icon ?: return
        val h = size * unit / 2
        icon.setBounds((r.centerX() - h).roundToInt(), (r.centerY() - h).roundToInt(), (r.centerX() + h).roundToInt(), (r.centerY() + h).roundToInt())
        icon.setTint(color)
        icon.draw(canvas)
    }

    fun displayText(value: String, key: Key): String {
        val language = config?.language ?: return value
        return if (layer == Layer.LETTERS && key.style == KeyStyle.CHARACTER && !value.startsWith(".") && shift != ShiftState.OFF) language.shifted(value) else value
    }

    private fun drawCentered(canvas: Canvas, text: String, cx: Float, cy: Float, paint: Paint) {
        val fm = paint.fontMetrics
        canvas.drawText(text, cx, cy - (fm.ascent + fm.descent) / 2, paint)
    }

    private fun ellipsize(text: String, paint: Paint, maxWidth: Float): String {
        if (paint.measureText(text) <= maxWidth) return text
        var t = text
        while (t.isNotEmpty() && paint.measureText("$t…") > maxWidth) t = t.dropLast(1)
        return "$t…"
    }

    private fun stroke(color: Int, width: Float = 1.7f) {
        iconPaint.color = color
        iconPaint.strokeWidth = width * unit
    }

    /** Gboard's arrow: outlined, filled for one capital, with a bar below for caps lock. */
    private fun drawShift(canvas: Canvas, r: RectF, color: Int) {
        val cx = r.centerX(); val cy = r.centerY()
        val u = letterUnit
        val w = 10f * u; val stem = 5f * u; val top = cy - 9.5f * u; val shoulder = cy + 0.8f * u; val bottom = cy + 9.5f * u
        path.reset()
        path.moveTo(cx, top)
        path.lineTo(cx + w, shoulder); path.lineTo(cx + stem, shoulder)
        path.lineTo(cx + stem, bottom); path.lineTo(cx - stem, bottom)
        path.lineTo(cx - stem, shoulder); path.lineTo(cx - w, shoulder)
        path.close()
        stroke(color, 2.1f)
        if (shift != ShiftState.OFF) { fillPaint.color = color; canvas.drawPath(path, fillPaint) }
        canvas.drawPath(path, iconPaint)
        if (shift == ShiftState.CAPS_LOCK) canvas.drawLine(cx - stem, bottom + 4f * unit, cx + stem, bottom + 4f * unit, iconPaint)
    }

    private fun drawSmiley(canvas: Canvas, r: RectF, color: Int) {
        val cx = r.centerX(); val cy = r.centerY(); val rad = 9.1f * unit
        stroke(color, 1.9f)
        canvas.drawCircle(cx, cy, rad, iconPaint)
        fillPaint.color = color
        canvas.drawCircle(cx - 3.5f * unit, cy - 2f * unit, 1.5f * unit, fillPaint)
        canvas.drawCircle(cx + 3.5f * unit, cy - 2f * unit, 1.5f * unit, fillPaint)
        canvas.drawArc(cx - 4.6f * unit, cy - 4.4f * unit, cx + 4.6f * unit, cy + 4.8f * unit, 28f, 124f, false, iconPaint)
    }

    // ---------- Touch ----------

    @SuppressLint("ClickableViewAccessibility")
    override fun onTouchEvent(event: MotionEvent): Boolean {
        when (event.actionMasked) {
            MotionEvent.ACTION_DOWN, MotionEvent.ACTION_POINTER_DOWN -> {
                val i = event.actionIndex
                pointerDown(event.getPointerId(i), event.getX(i), event.getY(i))
            }
            MotionEvent.ACTION_MOVE -> for (i in 0 until event.pointerCount) pointerMove(event.getPointerId(i), event.getX(i), event.getY(i))
            MotionEvent.ACTION_UP, MotionEvent.ACTION_POINTER_UP -> {
                val i = event.actionIndex
                pointerUp(event.getPointerId(i), event.getX(i), event.getY(i))
            }
            MotionEvent.ACTION_CANCEL -> cancelTouches()
        }
        return true
    }

    private fun pointerDown(id: Int, x: Float, y: Float) {
        val key = keyAt(x, y) ?: return
        // Rollover: a new finger types what the other fingers are still holding.
        touches.values.filter { !it.committed && it.key.key.action is KeyAction.Text && it.alternates.isEmpty() }.forEach {
            commit(it)
            it.committed = true
        }
        val touch = Touch(id, key, x, y, SystemClock.uptimeMillis())
        touches[id] = touch
        haptic()
        listener?.onKeyDown(key.key)
        when (key.key.action) {
            KeyAction.Backspace -> {
                deleteRepeats = 0
                listener?.onBackspace(false)
                touch.committed = true
                removeCallbacks(deleteRepeater)
                postDelayed(deleteRepeater, REPEAT_DELAY)
            }
            KeyAction.Shift -> {
                touch.committed = true
                listener?.onShift()
            }
            else -> {}
        }
        showPreview(touch)
        removeCallbacks(longPressCheck)
        postDelayed(longPressCheck, LONG_PRESS)
        invalidate()
    }

    private fun pointerMove(id: Int, x: Float, y: Float) {
        val t = touches[id] ?: return
        when {
            t.key.key.action == KeyAction.Space && !t.committed -> {
                if (!t.sliding && abs(x - t.downX) > SLIDE_START * unit) {
                    t.sliding = true
                    t.slideAnchorX = x
                    removeCallbacks(longPressCheck)
                }
                if (t.sliding) {
                    val step = SLIDE_STEP * unit
                    val moved = ((x - t.slideAnchorX) / step).toInt()
                    if (moved != 0) {
                        t.slideAnchorX += moved * step
                        listener?.onCursorSlide(moved)
                        haptic()
                    }
                }
            }
            t.alternates.isNotEmpty() -> {
                val index = popup.alternateIndexAt(x, y)
                if (index != t.alternateIndex && index >= 0) { t.alternateIndex = index; popup.selectAlternate(index) }
            }
            t.key.key.action is KeyAction.Text && !t.committed -> {
                // Sliding to a neighbour moves the press there (until a long-press shows accents).
                val now = keyAt(x, y)
                if (now != null && now != t.key && now.key.action is KeyAction.Text) {
                    t.key = now
                    showPreview(t)
                    removeCallbacks(longPressCheck)
                    postDelayed(longPressCheck, LONG_PRESS)
                    invalidate()
                }
            }
        }
    }

    private fun pointerUp(id: Int, x: Float, y: Float) {
        val t = touches.remove(id) ?: return
        if (t.key.key.action == KeyAction.Backspace) removeCallbacks(deleteRepeater)
        if (touches.isEmpty()) removeCallbacks(longPressCheck)
        when {
            t.sliding -> listener?.onCursorSlideEnd()
            t.alternates.isNotEmpty() -> {
                t.alternates.getOrNull(t.alternateIndex)?.let { listener?.onText(it) }
            }
            t.longPressed -> {}
            !t.committed -> commit(t)
        }
        popup.hide(t.pointerId)
        invalidate()
        @Suppress("UNUSED_EXPRESSION") (x + y)
    }

    private fun commit(t: Touch) {
        val l = listener ?: return
        when (val a = t.key.key.action) {
            is KeyAction.Text -> l.onText(displayText(a.value, t.key.key))
            KeyAction.Space -> l.onSpace()
            KeyAction.Return -> l.onReturn()
            KeyAction.Emoji -> l.onEmoji()
            is KeyAction.SwitchLayer -> l.onLayer(a.layer)
            KeyAction.Shift, KeyAction.Backspace, KeyAction.Blank -> {}
        }
    }

    private fun checkLongPress() {
        val now = SystemClock.uptimeMillis()
        for (t in touches.values) {
            if (t.committed || t.sliding || t.longPressed || now - t.downAt < LONG_PRESS - 20) continue
            when (t.key.key.action) {
                is KeyAction.Text -> {
                    val list = heldChoices(t.key.key)
                    if (list.isNotEmpty()) {
                        t.alternates = list
                        t.alternateIndex = 0
                        t.longPressed = true
                        popup.showAlternates(t.pointerId, t.key.rect, list, width)
                        haptic()
                    }
                }
                KeyAction.Emoji -> {
                    t.longPressed = true
                    haptic()
                    popup.hide(t.pointerId)
                    listener?.onLanguages()
                }
                is KeyAction.SwitchLayer -> {}
                else -> {}
            }
        }
    }

    /** A second tap within 350 ms locks capitals. Returns the new state. */
    fun shiftTapped(): ShiftState {
        val now = SystemClock.uptimeMillis()
        val state = when {
            shift == ShiftState.CAPS_LOCK -> ShiftState.OFF
            now - lastShiftTap < SHIFT_DOUBLE_TAP -> ShiftState.CAPS_LOCK
            shift == ShiftState.ON -> ShiftState.OFF
            else -> ShiftState.ON
        }
        lastShiftTap = now
        shift = state
        return state
    }

    private val isShifted get() = layer == Layer.LETTERS && shift != ShiftState.OFF

    private fun heldChoices(k: Key) = HeldChoices.of(k, isShifted, config?.language ?: KeyboardLanguage.ENGLISH)

    private fun hasPreview(k: Key) = k.action is KeyAction.Text && k.style == KeyStyle.CHARACTER &&
        (layer == Layer.LETTERS || layer == Layer.NUMBERS || layer == Layer.SYMBOLS)

    private fun showPreview(t: Touch) {
        val k = t.key.key
        if (hasPreview(k)) popup.showPreview(t.pointerId, t.key.rect, displayText((k.action as KeyAction.Text).value, k), unit,
            if (layer == Layer.LETTERS) config?.language?.letterFontScale ?: 1f else 1f, heldChoices(k).isNotEmpty())
        else popup.hide(t.pointerId)
    }

    fun cancelTouches() {
        removeCallbacks(deleteRepeater)
        removeCallbacks(longPressCheck)
        touches.clear()
        popup.hideAll()
        invalidate()
    }

    override fun onDetachedFromWindow() {
        cancelTouches()
        super.onDetachedFromWindow()
    }

    private fun haptic() {
        if (hapticsEnabled) performHapticFeedback(HapticFeedbackConstants.KEYBOARD_TAP, HapticFeedbackConstants.FLAG_IGNORE_GLOBAL_SETTING)
    }

    // ---------- Accessibility: every key is a virtual view (TalkBack, and the UI tests) ----------

    fun descriptionOf(key: Key): String = when (val a = key.action) {
        is KeyAction.Text -> displayText(a.value, key)
        KeyAction.Space -> "space"
        KeyAction.Backspace -> "delete"
        KeyAction.Shift -> when (shift) { ShiftState.OFF -> "shift"; ShiftState.ON -> "shift on"; ShiftState.CAPS_LOCK -> "caps lock" }
        KeyAction.Return -> returnLabel ?: "return"
        KeyAction.Emoji -> "emoji"
        is KeyAction.SwitchLayer -> key.label?.let { if (key.subtitle == "pad") "number pad" else it } ?: "more"
        KeyAction.Blank -> ""
    }

    private inner class KeysAccessibility : ExploreByTouchHelper(this) {
        override fun getVirtualViewAt(x: Float, y: Float): Int = keyAt(x, y)?.let { placed.indexOf(it) } ?: INVALID_ID

        override fun getVisibleVirtualViews(virtualViewIds: MutableList<Int>) { placed.indices.forEach { virtualViewIds += it } }

        override fun onPopulateNodeForVirtualView(virtualViewId: Int, node: AccessibilityNodeInfoCompat) {
            val p = placed.getOrNull(virtualViewId)
            if (p == null) {
                node.contentDescription = ""
                node.setBoundsInParent(android.graphics.Rect(0, 0, 1, 1))
                return
            }
            node.contentDescription = descriptionOf(p.key)
            node.className = "android.widget.Button"
            node.viewIdResourceName = "com.neuralkey.aikeyboard:id/${p.key.id}"
            node.addAction(AccessibilityNodeInfoCompat.ACTION_CLICK)
            node.isClickable = true
            if (p.key.action == KeyAction.Emoji) node.addAction(AccessibilityNodeInfoCompat.AccessibilityActionCompat.ACTION_LONG_CLICK)
            val r = p.rect
            node.setBoundsInParent(android.graphics.Rect(r.left.toInt(), r.top.toInt(), r.right.toInt(), r.bottom.toInt()))
        }

        override fun onPerformActionForVirtualView(virtualViewId: Int, action: Int, arguments: Bundle?): Boolean {
            val p = placed.getOrNull(virtualViewId) ?: return false
            return when (action) {
                AccessibilityNodeInfoCompat.ACTION_CLICK -> {
                    listener?.onKeyDown(p.key)
                    when (p.key.action) {
                        KeyAction.Backspace -> listener?.onBackspace(false)
                        KeyAction.Shift -> listener?.onShift()
                        else -> commit(Touch(-1, p, 0f, 0f, 0L))
                    }
                    invalidateVirtualView(virtualViewId)
                    true
                }
                AccessibilityNodeInfoCompat.ACTION_LONG_CLICK -> {
                    if (p.key.action == KeyAction.Emoji) { listener?.onLanguages(); true } else false
                }
                else -> false
            }
        }
    }

    override fun dispatchHoverEvent(event: MotionEvent): Boolean =
        accessibility.dispatchHoverEvent(event) || super.dispatchHoverEvent(event)

    companion object {
        private const val SIDE_ROW = 9
        private val LOW_MARKS = setOf(",", ".", "،", "۔")
        private val SMALL_SIGNS = setOf("©", "®")
        const val LONG_PRESS = 400L
        const val REPEAT_DELAY = 450L
        const val REPEAT_INTERVAL = 90L
        const val WORD_DELETE_AFTER = 18
        const val SHIFT_DOUBLE_TAP = 350L
        const val SLIDE_START = 14f
        const val SLIDE_STEP = 9f
    }
}

/**
 * Draws the key previews and the accent picker over the whole keyboard (so a top-row preview can
 * rise over the toolbar). It never takes touches.
 */
class KeyPopupView(context: Context) : View(context) {
    var theme: KbTheme = KbTheme.LIGHT
    /** Where the keys view starts inside this view. */
    var keysOffsetY = 0f
    /** Where the keyboard itself starts: above it there is only room for the popups. */
    var keyboardTop = 0f

    private class Preview(val rect: RectF, val text: String, val unit: Float, val scale: Float, val more: Boolean)
    private class Alternates(val pointerId: Int, val items: List<String>, val cells: List<RectF>, var selected: Int, val panel: RectF)

    private val previews = HashMap<Int, Preview>()
    private var alternates: Alternates? = null
    private val paint = Paint(Paint.ANTI_ALIAS_FLAG)
    private val text = Paint(Paint.ANTI_ALIAS_FLAG).apply { textAlign = Paint.Align.CENTER; typeface = KeyFonts.regular }
    private val density = resources.displayMetrics.density

    init {
        isClickable = false
        isFocusable = false
        importantForAccessibility = IMPORTANT_FOR_ACCESSIBILITY_NO
    }

    override fun onTouchEvent(event: MotionEvent): Boolean = false

    fun showPreview(pointerId: Int, keyRect: RectF, label: String, unit: Float, scale: Float, more: Boolean) {
        previews[pointerId] = Preview(RectF(keyRect).apply { offset(0f, keysOffsetY) }, label, unit, scale, more)
        invalidate()
    }

    /**
     * Gboard's grid: at most two rows, the first choice right above the finger, the next ones beside
     * it (right first), then the row above in the same order.
     */
    fun showAlternates(pointerId: Int, keyRect: RectF, items: List<String>, keyboardWidth: Int) {
        previews.remove(pointerId)
        val key = RectF(keyRect).apply { offset(0f, keysOffsetY) }
        val rows = if (items.size > 4) 2 else 1
        val columns = (items.size + rows - 1) / rows
        val edge = 4 * density
        val pad = 12 * density
        val cell = min(44 * density, (keyboardWidth - 2 * edge - 2 * pad) / columns)
        val width = columns * cell + 2 * pad
        val anchor = (0 until columns).minByOrNull { c ->
            val left = key.centerX() - cell * (c + 0.5f) - pad
            max(0f, edge - left) + max(0f, left + width - (keyboardWidth - edge)) + abs(c - (columns - 1) / 2f) * 0.01f
        } ?: 0
        val left = (key.centerX() - cell * (anchor + 0.5f) - pad).coerceIn(edge, max(edge, keyboardWidth - edge - width))
        val height = rows * cell + 2 * pad
        val top = max(2 * density, key.top - 5 * density - height)
        val order = (0 until columns).sortedWith(compareBy({ abs(it - anchor) }, { -it }))
        val cells = items.indices.map { i ->
            val x = left + pad + order[i % columns] * cell
            val y = top + pad + (rows - 1 - i / columns) * cell
            RectF(x, y, x + cell, y + cell)
        }
        alternates = Alternates(pointerId, items, cells, 0, RectF(left, top, left + width, top + height))
        invalidate()
    }

    /** The choice nearest a finger at x, y (in keys-view coordinates). A finger still on its key counts as the bottom row. */
    fun alternateIndexAt(x: Float, y: Float): Int {
        val a = alternates ?: return -1
        val py = min(y + keysOffsetY, a.panel.bottom - 13 * density)
        return a.cells.indices.minByOrNull { i -> val c = a.cells[i]; abs(c.centerX() - x) + abs(c.centerY() - py) * 1.5f } ?: 0
    }

    fun selectAlternate(index: Int) { alternates?.selected = index; invalidate() }

    fun hide(pointerId: Int) {
        previews.remove(pointerId)
        if (alternates?.pointerId == pointerId) alternates = null
        invalidate()
    }

    fun hideAll() { previews.clear(); alternates = null; invalidate() }

    override fun onDraw(canvas: Canvas) {
        for (p in previews.values) {
            val radius = 28.5f * density
            val cx = p.rect.centerX().coerceIn(radius + density, max(radius + density, width - radius - density))
            val cy = max(radius + density, p.rect.top - 34.3f * density)
            drawRaised(canvas, RectF(cx - radius, cy - radius, cx + radius, cy + radius), radius)
            text.color = theme.label
            text.textSize = 28f * p.unit * p.scale
            val fm = text.fontMetrics
            canvas.drawText(p.text, cx, cy - (fm.ascent + fm.descent) / 2, text)
            if (p.more) { paint.color = theme.label; for (i in -1..1) canvas.drawCircle(cx + i * 4 * density, cy + 21 * density, density, paint) }
        }
        alternates?.let { a ->
            // The rest of the keyboard steps back.
            paint.color = androidx.core.graphics.ColorUtils.setAlphaComponent(theme.panel, 0x99)
            canvas.drawRect(0f, keyboardTop, width.toFloat(), height.toFloat(), paint)
            drawRaised(canvas, a.panel, min(a.panel.height() / 2, 34 * density))
            a.items.forEachIndexed { i, item ->
                val c = a.cells[i]
                val chosen = i == a.selected
                if (chosen) { paint.color = theme.action; canvas.drawCircle(c.centerX(), c.centerY(), min(c.width(), c.height()) / 2, paint) }
                text.color = if (chosen) theme.onAction else theme.label
                // A mark that sits on a letter is shown on a dotted circle.
                val shown = if (item.length == 1 && item[0] in '\u0610'..'\u0670' && Character.getType(item[0]) == Character.NON_SPACING_MARK.toInt()) "\u25CC$item" else item
                text.textSize = 24f * density
                val room = c.width() - 8 * density
                val wide = text.measureText(shown)
                if (wide > room) text.textSize *= room / wide
                val fm = text.fontMetrics
                canvas.drawText(shown, c.centerX(), c.centerY() - (fm.ascent + fm.descent) / 2, text)
            }
        }
    }

    /** A popup shape with a soft shadow below it. */
    private fun drawRaised(canvas: Canvas, r: RectF, radius: Float) {
        paint.color = theme.popup
        paint.setShadowLayer(5 * density, 0f, 1.5f * density, theme.popupShadow)
        canvas.drawRoundRect(r, radius, radius, paint)
        paint.clearShadowLayer()
    }
}

/** Gboard's typeface where the phone has it, else the phone's own. */
object KeyFonts {
    val regular: Typeface = family("google-sans-text") ?: Typeface.DEFAULT
    val medium: Typeface = family("google-sans-text-medium") ?: Typeface.create("sans-serif-medium", Typeface.NORMAL)

    /** Android answers with its default when it does not know a family. */
    private fun family(name: String): Typeface? = Typeface.create(name, Typeface.NORMAL)
        .takeIf { it != Typeface.DEFAULT && it != Typeface.create("no-such-family", Typeface.NORMAL) }
}
