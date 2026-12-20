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
import androidx.core.content.res.ResourcesCompat
import androidx.core.view.ViewCompat
import androidx.core.view.accessibility.AccessibilityNodeInfoCompat
import androidx.customview.widget.ExploreByTouchHelper
import com.neuralkey.aikeyboard.R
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
    private var unit = 1f
    private var rowHeight = 0f
    private var rowGap = 0f

    private val regular: Typeface = ResourcesCompat.getFont(context, R.font.sg_regular) ?: Typeface.DEFAULT
    private val keyPaint = Paint(Paint.ANTI_ALIAS_FLAG)
    private val shadowPaint = Paint(Paint.ANTI_ALIAS_FLAG)
    private val textPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { textAlign = Paint.Align.CENTER; typeface = Typeface.DEFAULT }
    private val smallPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { textAlign = Paint.Align.CENTER; typeface = regular }
    private val iconPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.STROKE; strokeCap = Paint.Cap.ROUND; strokeJoin = Paint.Join.ROUND }
    private val fillPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.FILL }
    private val path = Path()
    private val globe = ContextCompat.getDrawable(context, R.drawable.kb_globe)?.mutate()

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

    /** Keyboard height for a width (rows of 45 pt with 10 pt gaps on the 402 pt keyboard, capped for tablets). */
    fun heightFor(width: Int): Int {
        val u = unitFor(width)
        return (4 * (45f * u + 10f * u) + 4f * u).roundToInt()
    }

    private fun unitFor(width: Int): Float {
        val byWidth = width / KeyLayout.DESIGN_WIDTH
        // On wide screens the keys keep a phone-like height.
        return min(byWidth, density * 1.25f)
    }

    override fun onMeasure(widthMeasureSpec: Int, heightMeasureSpec: Int) {
        val w = MeasureSpec.getSize(widthMeasureSpec)
        setMeasuredDimension(w, heightFor(w))
    }

    override fun onSizeChanged(w: Int, h: Int, oldw: Int, oldh: Int) {
        place()
    }

    private fun place() {
        if (width == 0 || rows.isEmpty()) { placed = emptyList(); return }
        val xUnit = width / KeyLayout.DESIGN_WIDTH
        unit = unitFor(width)
        rowGap = 10f * unit
        rowHeight = 45f * unit
        val result = ArrayList<PlacedKey>()
        val top = 2f * unit
        rows.forEachIndexed { r, row ->
            // Rows narrower than the keyboard are centred (number rows, middle letters handle their own inset).
            val total = row.leadingInset + row.keys.sumOf { (it.width + it.gapAfter).toDouble() }.toFloat()
            val extra = 0f; @Suppress("UNUSED_EXPRESSION") total
            var x = (row.leadingInset + extra) * xUnit
            val y = top + r * (rowHeight + rowGap) + rowGap / 2
            row.keys.forEachIndexed { i, key ->
                val w = key.width * xUnit
                val rect = RectF(x, y, x + w, y + rowHeight)
                val gapBefore = if (i == 0) rect.left else (row.keys[i - 1].gapAfter * xUnit) / 2
                val gapAfter = if (i == row.keys.lastIndex) width - rect.right else key.gapAfter * xUnit / 2
                val hit = RectF(rect.left - gapBefore, y - rowGap / 2, rect.right + gapAfter, y + rowHeight + rowGap / 2)
                result += PlacedKey(key, rect, hit, r)
                x += w + key.gapAfter * xUnit
            }
        }
        placed = result
        popup.keyboardTop = top
    }

    /** The key under a point: the one whose touch area holds it, else the nearest in that row. */
    private fun keyAt(x: Float, y: Float): PlacedKey? {
        if (placed.isEmpty()) return null
        placed.firstOrNull { it.hit.contains(x, y) }?.let { return it }
        val row = ((y - rowGap / 2) / (rowHeight + rowGap)).toInt().coerceIn(0, rows.lastIndex)
        return placed.filter { it.row == row }.minByOrNull { abs(it.rect.centerX() - x) }
    }

    // ---------- Drawing ----------

    override fun onDraw(canvas: Canvas) {
        val pressed = touches.values.map { it.key }.toSet()
        val radius = 8.5f * unit
        for (p in placed) {
            val k = p.key
            if (k.style == KeyStyle.TRANSPARENT && k !in pressed.map { it.key }) {
                drawContent(canvas, p, false)
                continue
            }
            val isPressed = p in pressed
            val shiftActive = k.action == KeyAction.Shift && shift != ShiftState.OFF
            val color = when {
                k.style == KeyStyle.PRIMARY -> if (isPressed) theme.primaryPressed else theme.primary
                isPressed -> theme.keyPressed
                shiftActive -> if (theme.isDark) 0xFFE6E6E6.toInt() else 0xFFFFFFFF.toInt()
                k.style == KeyStyle.FUNCTION -> theme.functionKey
                else -> theme.key
            }
            if (!theme.isDark) {
                shadowPaint.color = 0x2E000000
                canvas.drawRoundRect(p.rect.left, p.rect.top + 1f * density, p.rect.right, p.rect.bottom + 1f * density, radius, radius, shadowPaint)
            }
            keyPaint.color = color
            canvas.drawRoundRect(p.rect, radius, radius, keyPaint)
            drawContent(canvas, p, isPressed)
        }
    }

    private fun labelColor(p: PlacedKey): Int = when {
        p.key.style == KeyStyle.PRIMARY -> 0xFFFFFFFF.toInt()
        p.key.action == KeyAction.Shift && shift != ShiftState.OFF && theme.isDark -> 0xFF000000.toInt()
        else -> theme.label
    }

    private fun drawContent(canvas: Canvas, p: PlacedKey, isPressed: Boolean) {
        val k = p.key
        val r = p.rect
        val color = labelColor(p)
        when (val a = k.action) {
            is KeyAction.Text -> {
                val value = displayText(a.value, k)
                val isLetter = layer == Layer.LETTERS && k.style == KeyStyle.CHARACTER && value.length <= 2
                val size = when {
                    layer == Layer.PHONE || layer == Layer.PHONE_SYMBOLS -> 26f * unit
                    value.length > 2 -> 16f * unit
                    isLetter -> 23f * unit * (config?.language?.letterFontScale ?: 1f)
                    k.style == KeyStyle.FUNCTION -> 18f * unit
                    else -> 22f * unit
                }
                textPaint.textSize = size
                textPaint.color = color
                textPaint.typeface = Typeface.DEFAULT
                val cy = if (k.subtitle != null) r.centerY() - 4f * unit else r.centerY()
                drawCentered(canvas, value, r.centerX(), cy, textPaint)
                k.subtitle?.let {
                    smallPaint.textSize = 9f * unit
                    smallPaint.color = theme.secondaryLabel
                    drawCentered(canvas, it, r.centerX(), r.centerY() + 12f * unit, smallPaint)
                }
            }
            KeyAction.Space -> {
                if (layer == Layer.PHONE || layer == Layer.PHONE_SYMBOLS) { drawSpaceIcon(canvas, r, color); return }
                smallPaint.textSize = 14f * unit
                smallPaint.color = theme.secondaryLabel
                drawCentered(canvas, ellipsize(spaceLabel, smallPaint, r.width() - 16f * unit), r.centerX(), r.centerY(), smallPaint)
            }
            KeyAction.Backspace -> drawBackspace(canvas, r, color)
            KeyAction.Shift -> drawShift(canvas, r, color)
            KeyAction.Return -> {
                val label = returnLabel
                if (label == null) drawReturn(canvas, r, color) else {
                    smallPaint.textSize = 15f * unit
                    smallPaint.color = color
                    drawCentered(canvas, ellipsize(label, smallPaint, r.width() - 8f * unit), r.centerX(), r.centerY(), smallPaint)
                }
            }
            KeyAction.Emoji -> {
                drawSmiley(canvas, r, color)
                if (config?.showsGlobeBadge == true) globe?.let {
                    val s = (11f * unit).roundToInt()
                    val right = (r.right - 3.5f * unit).roundToInt()
                    val top = (r.top + 3.5f * unit).roundToInt()
                    it.setBounds(right - s, top, right, top + s)
                    it.setTint(theme.secondaryLabel)
                    it.draw(canvas)
                }
            }
            is KeyAction.SwitchLayer -> {
                smallPaint.textSize = (if ((k.label?.length ?: 0) > 3) 13f else 16f) * unit
                smallPaint.color = color
                val cy = if (k.subtitle != null) r.centerY() - 5f * unit else r.centerY()
                drawCentered(canvas, k.label.orEmpty(), r.centerX(), cy, smallPaint)
                k.subtitle?.let {
                    smallPaint.textSize = 9f * unit
                    smallPaint.color = theme.secondaryLabel
                    drawCentered(canvas, it, r.centerX(), r.centerY() + 10f * unit, smallPaint)
                }
            }
            KeyAction.Blank -> {}
        }
        @Suppress("UNUSED_EXPRESSION") isPressed
    }

    fun displayText(value: String, key: Key): String {
        val language = config?.language ?: return value
        return if (layer == Layer.LETTERS && key.style == KeyStyle.CHARACTER && shift != ShiftState.OFF) language.shifted(value) else value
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

    private fun drawShift(canvas: Canvas, r: RectF, color: Int) {
        val s = 9f * unit
        val cx = r.centerX(); val cy = r.centerY() - 1f * unit
        path.reset()
        path.moveTo(cx, cy - s)
        path.lineTo(cx + s, cy + 0.5f * s * 0.2f)
        path.lineTo(cx + s * 0.45f, cy + 0.1f * s)
        path.lineTo(cx + s * 0.45f, cy + s * 0.85f)
        path.lineTo(cx - s * 0.45f, cy + s * 0.85f)
        path.lineTo(cx - s * 0.45f, cy + 0.1f * s)
        path.lineTo(cx - s, cy + 0.1f * s)
        path.close()
        if (shift == ShiftState.OFF) { stroke(color); canvas.drawPath(path, iconPaint) }
        else { fillPaint.color = color; canvas.drawPath(path, fillPaint); stroke(color); canvas.drawPath(path, iconPaint) }
        if (shift == ShiftState.CAPS_LOCK) {
            stroke(color, 1.8f)
            canvas.drawLine(cx - s * 0.5f, cy + s * 1.35f, cx + s * 0.5f, cy + s * 1.35f, iconPaint)
        }
    }

    private fun drawBackspace(canvas: Canvas, r: RectF, color: Int) {
        val h = 8.5f * unit; val w = 12f * unit
        val cx = r.centerX() + 1.5f * unit; val cy = r.centerY()
        path.reset()
        path.moveTo(cx - w - 6f * unit, cy)
        path.lineTo(cx - w, cy - h)
        path.lineTo(cx + w, cy - h)
        path.lineTo(cx + w, cy + h)
        path.lineTo(cx - w, cy + h)
        path.close()
        stroke(color)
        canvas.drawPath(path, iconPaint)
        val x = 3.6f * unit; val xc = cx + 1f * unit
        canvas.drawLine(xc - x, cy - x, xc + x, cy + x, iconPaint)
        canvas.drawLine(xc - x, cy + x, xc + x, cy - x, iconPaint)
    }

    private fun drawReturn(canvas: Canvas, r: RectF, color: Int) {
        val cx = r.centerX(); val cy = r.centerY()
        val w = 9f * unit; val h = 6f * unit
        stroke(color)
        path.reset()
        path.moveTo(cx + w, cy - h)
        path.lineTo(cx + w, cy + 1f * unit)
        path.lineTo(cx - w, cy + 1f * unit)
        canvas.drawPath(path, iconPaint)
        canvas.drawLine(cx - w, cy + 1f * unit, cx - w + 4.5f * unit, cy - 3.5f * unit, iconPaint)
        canvas.drawLine(cx - w, cy + 1f * unit, cx - w + 4.5f * unit, cy + 5.5f * unit, iconPaint)
    }

    private fun drawSmiley(canvas: Canvas, r: RectF, color: Int) {
        val cx = r.centerX(); val cy = r.centerY(); val rad = 9.5f * unit
        stroke(color, 1.6f)
        canvas.drawCircle(cx, cy, rad, iconPaint)
        fillPaint.color = color
        canvas.drawCircle(cx - 3.3f * unit, cy - 2.6f * unit, 1.3f * unit, fillPaint)
        canvas.drawCircle(cx + 3.3f * unit, cy - 2.6f * unit, 1.3f * unit, fillPaint)
        canvas.drawArc(cx - 5f * unit, cy - 3f * unit, cx + 5f * unit, cy + 5.2f * unit, 25f, 130f, false, iconPaint)
    }

    private fun drawSpaceIcon(canvas: Canvas, r: RectF, color: Int) {
        val cx = r.centerX(); val cy = r.centerY() + 3f * unit; val w = 10f * unit
        stroke(color)
        path.reset()
        path.moveTo(cx - w, cy - 4f * unit); path.lineTo(cx - w, cy); path.lineTo(cx + w, cy); path.lineTo(cx + w, cy - 4f * unit)
        canvas.drawPath(path, iconPaint)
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
                val index = popup.alternateIndexAt(x)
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
            when (val a = t.key.key.action) {
                is KeyAction.Text -> {
                    val shifted = layer == Layer.LETTERS && shift != ShiftState.OFF
                    val list = KeyLayout.alternatesFor(a.value, shifted)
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

    /** iOS-like shift: a second tap within 350 ms locks capitals. Returns the new state. */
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

    private fun showPreview(t: Touch) {
        val k = t.key.key
        if (k.action is KeyAction.Text && k.style == KeyStyle.CHARACTER && layer != Layer.PHONE && layer != Layer.PHONE_SYMBOLS &&
            layer != Layer.NUMBER_PAD) {
            popup.showPreview(t.pointerId, t.key.rect, displayText((k.action as KeyAction.Text).value, k), unit, config?.language?.letterFontScale ?: 1f)
        } else popup.hide(t.pointerId)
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
    var keyboardTop = 0f

    private class Preview(val rect: RectF, val text: String, val unit: Float, val scale: Float)
    private class Alternates(val pointerId: Int, val key: RectF, val items: List<String>, var selected: Int, val panel: RectF, val cell: Float)

    private val previews = HashMap<Int, Preview>()
    private var alternates: Alternates? = null
    private val paint = Paint(Paint.ANTI_ALIAS_FLAG)
    private val shadow = Paint(Paint.ANTI_ALIAS_FLAG)
    private val text = Paint(Paint.ANTI_ALIAS_FLAG).apply { textAlign = Paint.Align.CENTER }
    private val density = resources.displayMetrics.density

    init {
        isClickable = false
        isFocusable = false
        importantForAccessibility = IMPORTANT_FOR_ACCESSIBILITY_NO
    }

    override fun onTouchEvent(event: MotionEvent): Boolean = false

    fun showPreview(pointerId: Int, keyRect: RectF, label: String, unit: Float, scale: Float) {
        previews[pointerId] = Preview(RectF(keyRect).apply { offset(0f, keysOffsetY) }, label, unit, scale)
        invalidate()
    }

    fun showAlternates(pointerId: Int, keyRect: RectF, items: List<String>, keyboardWidth: Int) {
        previews.remove(pointerId)
        val key = RectF(keyRect).apply { offset(0f, keysOffsetY) }
        val cell = max(key.width(), 30f * density)
        val width = cell * items.size
        var left = key.centerX() - cell / 2
        if (left + width > keyboardWidth - 4 * density) left = keyboardWidth - 4 * density - width
        left = max(4 * density, left)
        val panel = RectF(left, key.top - key.height() * 1.15f, left + width, key.top - 4 * density)
        // Start on the accent nearest the finger.
        val selected = ((key.centerX() - left) / cell).toInt().coerceIn(0, items.lastIndex)
        alternates = Alternates(pointerId, key, items, selected, panel, cell)
        invalidate()
    }

    /** The accent under x (in keys-view coordinates, which share x with this view). */
    fun alternateIndexAt(x: Float): Int {
        val a = alternates ?: return -1
        return ((x - a.panel.left) / a.cell).toInt().coerceIn(0, a.items.lastIndex)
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
            val r = p.rect
            val w = r.width() * 1.45f
            val h = r.height() * 1.25f
            val bubble = RectF(r.centerX() - w / 2, r.top - h - 6f * p.unit, r.centerX() + w / 2, r.top - 6f * p.unit)
            if (bubble.left < 2 * density) bubble.offset(2 * density - bubble.left, 0f)
            if (bubble.right > width - 2 * density) bubble.offset(width - 2 * density - bubble.right, 0f)
            val radius = 10f * p.unit
            shadow.color = theme.popupShadow
            canvas.drawRoundRect(bubble.left, bubble.top + 2 * density, bubble.right, bubble.bottom + 2 * density, radius, radius, shadow)
            paint.color = theme.popup
            canvas.drawRoundRect(bubble, radius, radius, paint)
            text.color = theme.label
            text.textSize = 32f * p.unit * p.scale
            val fm = text.fontMetrics
            canvas.drawText(p.text, bubble.centerX(), bubble.centerY() - (fm.ascent + fm.descent) / 2, text)
        }
        alternates?.let { a ->
            val radius = 10f * density
            shadow.color = theme.popupShadow
            canvas.drawRoundRect(a.panel.left, a.panel.top + 2 * density, a.panel.right, a.panel.bottom + 2 * density, radius, radius, shadow)
            paint.color = theme.popup
            canvas.drawRoundRect(a.panel, radius, radius, paint)
            a.items.forEachIndexed { i, item ->
                val cell = RectF(a.panel.left + i * a.cell, a.panel.top, a.panel.left + (i + 1) * a.cell, a.panel.bottom)
                if (i == a.selected) {
                    paint.color = theme.accent
                    canvas.drawRoundRect(RectF(cell).apply { inset(2 * density, 3 * density) }, 7 * density, 7 * density, paint)
                }
                text.color = if (i == a.selected) 0xFFFFFFFF.toInt() else theme.label
                text.textSize = 22f * density
                val fm = text.fontMetrics
                canvas.drawText(item, cell.centerX(), cell.centerY() - (fm.ascent + fm.descent) / 2, text)
            }
        }
    }
}
