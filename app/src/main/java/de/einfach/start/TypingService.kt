package de.einfach.start

import android.annotation.SuppressLint
import android.content.Context
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.RectF
import android.graphics.drawable.GradientDrawable
import android.inputmethodservice.InputMethodService
import android.os.Handler
import android.os.Looper
import android.text.InputType
import android.text.TextUtils
import android.util.SparseArray
import android.util.TypedValue
import android.view.Gravity
import android.view.KeyEvent
import android.view.MotionEvent
import android.view.View
import android.view.inputmethod.EditorInfo
import android.view.inputmethod.InputConnection
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.TextView
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.graphics.toArgb
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.launch
import java.io.File
import java.util.concurrent.Executors

/**
 * The keyboard, in every app: "Sprechen" and large words to tap above large keys. With a real keyboard attached only
 * the upper row is there. A finger that slides still taps, because what counts is where it came down.
 * Android stores the name of this class as the chosen keyboard: do not rename it.
 */
class TypingService : InputMethodService() {
    private val main = Handler(Looper.getMainLooper())
    private val thinker = Executors.newSingleThreadExecutor()
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main)
    private lateinit var said: Said
    @Volatile private var words: Words? = null
    private var strip: LinearLayout? = null
    private var keys: KeysView? = null
    private var offered = emptyList<String>()
    private var asked = 0

    /** Our own space behind a chosen word; a full stop takes its place. */
    private var ownSpace = false
    private var before = ""
    private var learns = false
    private var pickedAt = 0L

    override fun onCreate() {
        super.onCreate()
        instance = this
        said = Said(File(noBackupFilesDir, "said.json"))
        thinker.execute {
            runCatching {
                words = Words.load(this, said)
                said.setNames(People.load(this).all.flatMap { it.name.split(' ', ',') }.filter { it.length > 2 && it[0].isLetter() }.toSet())
            }.onFailure { Diary.note("Tastatur", "KEINE WÖRTER", it) }
            main.post(::suggest)
        }
        scope.launch { snapshotFlow { Triple(Dictation.state, Dictation.problem, Dictation.of(this@TypingService)) }.collect { drawStrip() } }
        scope.launch { snapshotFlow { Keyboard.connected }.collect { showKeys() } }
        scope.launch { snapshotFlow { Dictation.level }.collect { l -> strip?.findViewWithTag<LevelView>("level")?.level = l } }
    }

    override fun onDestroy() {
        instance = null
        Dictation.cancel(this)
        scope.cancel()
        thinker.shutdown()
        super.onDestroy()
    }

    // ---------- What is shown ----------

    private fun dp(v: Int) = (v * resources.displayMetrics.density).toInt()
    private val small get() = resources.configuration.smallestScreenWidthDp < 600

    /** With a real keyboard Android would show nothing at all; our words are needed there as well. */
    override fun onEvaluateInputViewShown(): Boolean { super.onEvaluateInputViewShown(); return true }
    override fun onShowInputRequested(flags: Int, configChange: Boolean) = true
    override fun onEvaluateFullscreenMode() = false

    override fun onCreateInputView(): View = LinearLayout(this).apply {
        orientation = LinearLayout.VERTICAL
        setBackgroundColor(0xFFE3E7F0.toInt())
        strip = LinearLayout(context).apply { setPadding(dp(4), dp(5), dp(4), dp(5)) }
        addView(strip, LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, dp(if (small) 104 else 116)))
        keys = KeysView(context, ::press)
        addView(keys, LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, dp(if (small) 4 * 58 else 4 * 68)))
    }

    /** With a real keyboard nobody taps the text field first, so our row comes by itself as soon as there is one to write in. */
    override fun onStartInput(info: EditorInfo, restarting: Boolean) {
        super.onStartInput(info, restarting)
        if (!restarting) comeUp()
    }

    private fun comeUp() {
        val kind = currentInputEditorInfo?.inputType?.and(InputType.TYPE_MASK_CLASS) ?: return
        if (Keyboard.connected && !isInputViewShown && kind != InputType.TYPE_NULL) requestShowSelf(0)
    }

    /** Keys of the real keyboard. */
    override fun onKeyDown(code: Int, e: KeyEvent): Boolean {
        if (e.isPrintingKey) comeUp()
        return super.onKeyDown(code, e)
    }

    override fun onStartInputView(info: EditorInfo, restarting: Boolean) {
        super.onStartInputView(info, restarting)
        val kind = info.inputType and InputType.TYPE_MASK_CLASS
        val number = kind == InputType.TYPE_CLASS_NUMBER || kind == InputType.TYPE_CLASS_PHONE || kind == InputType.TYPE_CLASS_DATETIME
        learns = !secret && !number && info.inputType and InputType.TYPE_TEXT_FLAG_NO_SUGGESTIONS == 0 && info.imeOptions and EditorInfo.IME_FLAG_NO_PERSONALIZED_LEARNING == 0
        ownSpace = false
        before = textBefore()
        keys?.apply {
            page = if (number) Page.Signs else Page.Letters
            enter = when (info.imeOptions and (EditorInfo.IME_MASK_ACTION or EditorInfo.IME_FLAG_NO_ENTER_ACTION)) {
                EditorInfo.IME_ACTION_SEARCH -> "Suchen"
                EditorInfo.IME_ACTION_SEND -> "Senden"
                EditorInfo.IME_ACTION_GO -> "Öffnen"
                EditorInfo.IME_ACTION_NEXT -> "Weiter"
                EditorInfo.IME_ACTION_DONE -> "Fertig"
                else -> "↵"
            }
        }
        showKeys()
        capital()
        drawStrip()
        suggest()
    }

    private fun showKeys() { keys?.visibility = if (Keyboard.connected) View.GONE else View.VISIBLE }

    override fun onFinishInputView(finishing: Boolean) {
        super.onFinishInputView(finishing)
        Dictation.cancel(this)
        thinker.execute { runCatching { said.save() } }
    }

    private val secret get() = currentInputEditorInfo?.inputType?.let { t ->
        val v = t and (InputType.TYPE_MASK_CLASS or InputType.TYPE_MASK_VARIATION)
        v == InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_VARIATION_PASSWORD || v == InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_VARIATION_WEB_PASSWORD ||
            v == InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_VARIATION_VISIBLE_PASSWORD || v == InputType.TYPE_CLASS_NUMBER or InputType.TYPE_NUMBER_VARIATION_PASSWORD
    } == true

    // ---------- The upper row ----------

    private val green = Green.toArgb()

    private fun drawStrip() {
        val row = strip ?: return
        row.removeAllViews()
        val mine = Dictation.of(this)
        val first = if (small) 92 else 210
        when {
            secret -> row.addView(label("Passwort"), room(1f))
            mine && Dictation.state == Dictation.State.Listening -> {
                row.addView(button("Fertig", R.drawable.ic_done, green, Color.WHITE) { Dictation.finish() }, wide(first))
                row.addView(LevelView(this).apply { tag = "level" }, room(1f))
                row.addView(button("Abbrechen", R.drawable.ic_erase, pale(Red).toArgb(), deep(Red).toArgb()) { Dictation.cancel(this) }, wide(first))
            }
            mine && Dictation.state == Dictation.State.Working -> {
                row.addView(LinearLayout(this).apply { gravity = Gravity.CENTER; addView(circle(green), LinearLayout.LayoutParams(dp(48), dp(48))) }, wide(first))
                row.addView(label("Einen Moment bitte"), room(1f))
            }
            else -> {
                row.addView(button("Sprechen", R.drawable.ic_mic, green, Color.WHITE, ::speak), wide(first))
                val trouble = Dictation.problem?.takeIf { Dictation.troubled(this) }
                if (trouble != null) {
                    row.addView(label(trouble), room(1f))
                    if (Dictation.canRetry) row.addView(button("Noch einmal", R.drawable.ic_send, pale(Blue).toArgb(), deep(Blue).toArgb()) { Dictation.retry() }, wide(first))
                } else row.addView(LinearLayout(this).apply {
                    orientation = LinearLayout.VERTICAL
                    repeat(ROWS) { r ->
                        addView(LinearLayout(context).apply { repeat(places / ROWS) { addView(word(r * places / ROWS + it), room(1f)) } },
                            LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, 0, 1f).apply { if (r > 0) topMargin = dp(6) })
                    }
                }, LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.MATCH_PARENT, 1f))
            }
        }
        // While she speaks, a stray touch must not type.
        keys?.alpha = if (mine && Dictation.state != Dictation.State.Off) 0.35f else 1f
    }

    /** In two rows, the best first. */
    private val places get() = if (small) 4 else 8
    private fun room(weight: Float) = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.MATCH_PARENT, weight).apply { marginStart = dp(4); marginEnd = dp(4) }
    private fun wide(w: Int) = LinearLayout.LayoutParams(dp(w), LinearLayout.LayoutParams.MATCH_PARENT).apply { marginStart = dp(4); marginEnd = dp(4) }

    private fun text(size: Float, ink: Int) = TextView(this).apply {
        gravity = Gravity.CENTER
        maxLines = 1
        ellipsize = TextUtils.TruncateAt.MIDDLE
        setTextColor(ink)
        typeface = resources.getFont(R.font.open_sans)
        fontVariationSettings = "'wght' 700"
        setTextSize(TypedValue.COMPLEX_UNIT_DIP, size)
    }

    private fun label(t: String) = text(if (small) 18f else 26f, Ink.toArgb()).apply { text = t; maxLines = 2 }

    private fun face(color: Int, round: Int = 20) = GradientDrawable().apply { setColor(color); cornerRadius = dp(round).toFloat() }

    private fun word(place: Int) = text(if (small) 20f else 24f, deep(Blue).toArgb()).apply {
        tag = "word$place"
        setPadding(dp(if (small) 3 else 8), 0, dp(if (small) 3 else 8), 0)
        setAutoSizeTextTypeUniformWithConfiguration(if (small) 12 else 14, if (small) 20 else 24, 1, TypedValue.COMPLEX_UNIT_DIP)
        show(this, offered.getOrNull(place))
        tapped { offered.getOrNull(place)?.let(::pick) }
    }

    /** An empty place stays where it is, so that the others do not move under her finger. */
    private fun show(v: TextView, w: String?) {
        v.text = w.orEmpty()
        v.background = face(if (w == null) 0xFFEDF0F6.toInt() else Color.WHITE, 14)
        v.isEnabled = w != null
    }

    private fun button(name: String, icon: Int, color: Int, ink: Int, onTap: () -> Unit) = LinearLayout(this).apply {
        gravity = Gravity.CENTER
        orientation = if (small) LinearLayout.VERTICAL else LinearLayout.HORIZONTAL
        background = face(color)
        contentDescription = name
        addView(ImageView(context).apply { setImageResource(icon); setColorFilter(ink) }, LinearLayout.LayoutParams(dp(if (small) 34 else 40), dp(if (small) 34 else 40)))
        addView(text(if (small) 14f else 24f, ink).apply { text = name }, LinearLayout.LayoutParams(LinearLayout.LayoutParams.WRAP_CONTENT, LinearLayout.LayoutParams.WRAP_CONTENT).apply { if (!small) marginStart = dp(8) })
        tapped(onTap)
    }

    /** Counts wherever the finger goes before it is lifted: it often slides a little, and then nothing used to happen. */
    @SuppressLint("ClickableViewAccessibility")
    private fun View.tapped(onTap: () -> Unit) {
        setOnClickListener { onTap() } // for screen readers
        setOnTouchListener { v, e ->
            when (e.actionMasked) {
                MotionEvent.ACTION_DOWN -> v.alpha = 0.55f
                MotionEvent.ACTION_CANCEL -> v.alpha = 1f
                MotionEvent.ACTION_UP -> { v.alpha = 1f; if (v.isEnabled) v.performClick() }
            }
            true
        }
    }

    // ---------- Words ----------

    private fun textBefore() = currentInputConnection?.getTextBeforeCursor(60, 0)?.toString().orEmpty()

    override fun onUpdateSelection(oldStart: Int, oldEnd: Int, newStart: Int, newEnd: Int, from: Int, to: Int) {
        super.onUpdateSelection(oldStart, oldEnd, newStart, newEnd, from, to)
        val now = textBefore()
        if (learns) learn(before, now)
        before = now
        capital()
        suggest()
    }

    /** A word is finished once a space or full stop follows it. */
    private fun learn(old: String, now: String) {
        if (now.length != old.length + 1 && now.length < 60 || now.isEmpty() || now.last().isLetterOrDigit() || !now.dropLast(1).endsWith(old.takeLast(20))) return
        val word = typedWord(now.dropLast(1))
        if (word.isEmpty()) return
        val rest = now.dropLast(1 + word.length)
        val begins = beginsSentence(rest)
        val list = words ?: return
        // At the beginning of a sentence every word has a capital; remembered is how it is written elsewhere.
        val small = word.replaceFirstChar(Char::lowercase)
        remember(if (begins) "" else typedWord(rest.trimEnd()), if (begins && list.knows(small)) small else word)
    }

    private fun remember(last: String, word: String) = thinker.execute { said.learn(last, word) }

    private fun suggest() {
        val list = words
        val me = ++asked
        if (list == null || secret || !learns && currentInputEditorInfo?.inputType?.and(InputType.TYPE_MASK_CLASS) != InputType.TYPE_CLASS_TEXT) return offer(emptyList())
        val text = textBefore()
        runCatching {
            thinker.execute {
                if (me != asked) return@execute // already typed on
                val found = runCatching { list.suggest(text, places) }.getOrDefault(emptyList())
                main.post { if (me == asked) offer(found) }
            }
        }
    }

    private fun offer(found: List<String>) {
        if (found == offered) return
        offered = found
        repeat(places) { i -> strip?.findViewWithTag<TextView>("word$i")?.let { show(it, found.getOrNull(i)) } }
    }

    private fun pick(word: String) {
        // An unintended second tap would already hit the next word.
        val now = android.os.SystemClock.uptimeMillis()
        if (now - pickedAt < 400) return
        pickedAt = now
        val c = currentInputConnection ?: return
        val text = textBefore()
        val typed = typedWord(text)
        if (learns) text.dropLast(typed.length).let { remember(if (beginsSentence(it)) "" else typedWord(it.trimEnd()), word) }
        c.beginBatchEdit()
        if (typed.isNotEmpty()) c.deleteSurroundingText(typed.length, 0)
        c.commitText("$word ", 1)
        c.endBatchEdit()
        ownSpace = true
    }

    // ---------- Speaking ----------

    private fun speak() {
        Dictation.start(this, this) { said ->
            val c = currentInputConnection ?: return@start
            val text = textBefore()
            c.commitText((if (text.isEmpty() || text.last().isWhitespace()) "" else " ") + said + " ", 1)
            ownSpace = true
        }
    }

    // ---------- Keys ----------

    private fun capital() {
        val info = currentInputEditorInfo ?: return
        keys?.capital = info.inputType and InputType.TYPE_MASK_CLASS == InputType.TYPE_CLASS_TEXT && !secret &&
            info.inputType and InputType.TYPE_MASK_VARIATION !in setOf(InputType.TYPE_TEXT_VARIATION_URI, InputType.TYPE_TEXT_VARIATION_EMAIL_ADDRESS, InputType.TYPE_TEXT_VARIATION_WEB_EMAIL_ADDRESS) &&
            beginsSentence(textBefore())
    }

    private fun press(key: String) {
        if (Dictation.of(this) && Dictation.state != Dictation.State.Off) return
        val c = currentInputConnection ?: return
        when (key) {
            ERASE -> if (!c.getSelectedText(0).isNullOrEmpty()) c.commitText("", 1) else erase(c)
            ENTER -> enter(c)
            else -> {
                if (ownSpace && key in ".,!?" && textBefore().endsWith(" ")) {
                    c.beginBatchEdit()
                    c.deleteSurroundingText(1, 0)
                    c.commitText("$key ", 1)
                    c.endBatchEdit()
                } else if (!(ownSpace && key == " ")) c.commitText(key, 1)
                ownSpace = ownSpace && key in ".,!?"
                return
            }
        }
        ownSpace = false
    }

    private fun erase(c: InputConnection) {
        // As a key, which also works in fields that are no real text fields.
        c.sendKeyEvent(KeyEvent(KeyEvent.ACTION_DOWN, KeyEvent.KEYCODE_DEL))
        c.sendKeyEvent(KeyEvent(KeyEvent.ACTION_UP, KeyEvent.KEYCODE_DEL))
    }

    private fun enter(c: InputConnection) {
        val options = currentInputEditorInfo?.imeOptions ?: 0
        val action = options and EditorInfo.IME_MASK_ACTION
        if (options and EditorInfo.IME_FLAG_NO_ENTER_ACTION != 0 || action == EditorInfo.IME_ACTION_NONE || action == EditorInfo.IME_ACTION_UNSPECIFIED) c.commitText("\n", 1)
        else c.performEditorAction(action)
    }

    companion object {
        private const val ROWS = 2
        const val ERASE = "erase"
        const val ENTER = "enter"
        private var instance: TypingService? = null

        /** Android's "back" would only close the keyboard. The row alone is nothing she has to close first. True if there was one. */
        fun hideRow(): Boolean {
            val row = instance?.takeIf { Keyboard.connected && it.isInputViewShown } ?: return false
            row.requestHideSelf(0)
            return true
        }
    }
}

enum class Page { Letters, Signs }

/** The keys, drawn at once. The key the finger came down on counts, and there are no gaps between them. */
@SuppressLint("ViewConstructor")
class KeysView(context: Context, private val press: (String) -> Unit) : View(context) {
    private class Key(val name: String, val weight: Float = 1f, val shown: String = name)

    var page = Page.Letters
        set(value) { field = value; lay() }
    var enter = "↵"
        set(value) { field = value; lay() }
    /** The beginning of a sentence. */
    var capital = false
        set(value) { if (field != value) { field = value; turned = false; invalidate() } }

    /** She has tapped the arrow: the other way round for one letter. */
    private var turned = false
    private val upper get() = capital != turned

    private var places = emptyList<Pair<Key, RectF>>()
    private val fingers = SparseArray<Key>()
    private val density = resources.displayMetrics.density
    private val small = resources.configuration.smallestScreenWidthDp < 600
    private val face = Paint(Paint.ANTI_ALIAS_FLAG)
    private val ink = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        textAlign = Paint.Align.CENTER
        typeface = resources.getFont(R.font.open_sans)
        fontVariationSettings = "'wght' 600"
    }

    /** Letters from the font would be too thin for these. */
    private val pictures = mapOf("⇧" to R.drawable.ic_shift, "↵" to R.drawable.ic_enter, "⌫" to R.drawable.ic_erase).mapValues { context.getDrawable(it.value)!!.mutate() }

    private fun lay() {
        if (width == 0) return
        val side = if (small) 1.5f else 1.4f
        val rows = if (page == Page.Letters) listOf(
            "qwertzuiopü".map { Key(it.toString()) },
            "asdfghjklöä".map { Key(it.toString()) },
            listOf(Key(SHIFT, side, "⇧")) + "yxcvbnmß".map { Key(it.toString()) } + Key(TypingService.ERASE, side, "⌫"),
            listOf(Key(OTHER, 1.7f, "123"), Key(","), Key(" ", 4.6f, "Leerzeichen"), Key("."), Key("?"), Key(TypingService.ENTER, 1.9f, enter)),
        ) else listOf(
            "1234567890".map { Key(it.toString()) },
            "@€%&/()+-_".map { Key(it.toString()) },
            listOf("\"", "'", ":", ";", "!", "?", "*", "#", "=").map { Key(it) } + Key(TypingService.ERASE, side, "⌫"),
            listOf(Key(OTHER, 1.7f, "ABC"), Key(","), Key(" ", 4.6f, "Leerzeichen"), Key("."), Key(TypingService.ENTER, 1.9f, enter)),
        )
        val high = height / rows.size.toFloat()
        places = rows.flatMapIndexed { r, row ->
            val one = width / row.map { it.weight }.sum()
            var x = 0f
            row.map { k -> (k to RectF(x, r * high, x + k.weight * one, (r + 1) * high)).also { x += k.weight * one } }
        }
        invalidate()
    }

    override fun onSizeChanged(w: Int, h: Int, oldw: Int, oldh: Int) = lay()

    override fun onDraw(c: Canvas) {
        val gap = (if (small) 2.5f else 4f) * density
        val round = (if (small) 9 else 14) * density
        val held = (0 until fingers.size()).map { fingers.valueAt(it) }
        places.forEach { (k, r) ->
            val special = k.name.length > 1
            val on = k.name == SHIFT && upper
            face.color = if (k in held) 0xFF9DB8EA.toInt() else if (on || k.name == TypingService.ENTER) Blue.toArgb() else if (special) 0xFFC3CCDD.toInt() else Color.WHITE
            c.drawRoundRect(r.left + gap, r.top + gap, r.right - gap, r.bottom - gap, round, round, face)
            val t = if (k.shown.length == 1 && !special && upper && k.name != "ß") k.shown.uppercase() else k.shown
            ink.color = if (on || k.name == TypingService.ENTER) Color.WHITE else Ink.toArgb()
            pictures[t]?.let { d ->
                val half = ((if (small) 14 else 19) * density).toInt()
                d.setTint(ink.color)
                d.setBounds(r.centerX().toInt() - half, r.centerY().toInt() - half, r.centerX().toInt() + half, r.centerY().toInt() + half)
                d.draw(c)
                return@forEach
            }
            ink.textSize = (if (t.length > 2) (if (small) 15 else 22) else if (small) 25 else 32) * density
            if (t.length > 2) while (ink.measureText(t) > r.width() - 3 * gap && ink.textSize > 9 * density) ink.textSize *= 0.93f
            c.drawText(t, r.centerX(), r.centerY() - (ink.ascent() + ink.descent()) / 2, ink)
        }
    }

    private fun at(x: Float, y: Float) = places.firstOrNull { (_, r) -> r.contains(x.coerceIn(0f, width - 1f), y.coerceIn(0f, height - 1f)) }?.first

    private val again = object : Runnable {
        override fun run() { press(TypingService.ERASE); postDelayed(this, 90) }
    }

    @SuppressLint("ClickableViewAccessibility")
    override fun onTouchEvent(e: MotionEvent): Boolean {
        val i = e.actionIndex
        when (e.actionMasked) {
            MotionEvent.ACTION_DOWN, MotionEvent.ACTION_POINTER_DOWN -> {
                val k = at(e.getX(i), e.getY(i)) ?: return true
                fingers.put(e.getPointerId(i), k)
                // Held down it goes on erasing, as every keyboard does.
                if (k.name == TypingService.ERASE) { press(k.name); postDelayed(again, 500) }
            }
            // Where it came down counts, not where it slid to.
            MotionEvent.ACTION_UP, MotionEvent.ACTION_POINTER_UP -> {
                val k = fingers.get(e.getPointerId(i))
                fingers.remove(e.getPointerId(i))
                removeCallbacks(again)
                when (k?.name) {
                    null, TypingService.ERASE -> Unit
                    SHIFT -> turned = !turned
                    OTHER -> page = if (page == Page.Letters) Page.Signs else Page.Letters
                    else -> {
                        val letter = k.name.length == 1 && k.name[0].isLetter()
                        press(if (letter && upper && k.name != "ß") k.name.uppercase() else k.name)
                        if (letter) turned = false
                    }
                }
            }
            MotionEvent.ACTION_CANCEL -> { fingers.clear(); removeCallbacks(again) }
        }
        invalidate()
        return true
    }

    private companion object {
        const val SHIFT = "shift"
        const val OTHER = "other"
    }
}

/** Bars that rise with her voice, as on our own pages. */
class LevelView(context: Context) : View(context) {
    var level = 0f
        set(value) { field = value; invalidate() }
    private val paint = Paint(Paint.ANTI_ALIAS_FLAG)

    override fun onDraw(c: Canvas) {
        val d = resources.displayMetrics.density
        val shape = floatArrayOf(0.35f, 0.55f, 0.75f, 0.9f, 1f, 0.9f, 0.75f, 0.55f, 0.35f)
        paint.color = if (level > 0.03f) Green.toArgb() else 0xFF8A909C.toInt()
        val step = minOf(22 * d, width / 9.5f)
        shape.forEachIndexed { i, s ->
            val x = width / 2f + (i - 4) * step
            val h = (10 * d + (height - 26 * d) * s * level) / 2
            val half = step * 0.27f
            c.drawRoundRect(x - half, height / 2f - h, x + half, height / 2f + h, half, half, paint)
        }
    }
}
