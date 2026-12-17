package com.example.musicplayer

import android.Manifest
import android.animation.ObjectAnimator
import android.animation.PropertyValuesHolder
import android.animation.ValueAnimator
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.ServiceConnection
import android.content.pm.PackageManager
import android.content.res.ColorStateList
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Outline
import android.graphics.Paint
import android.graphics.Path
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.media.audiofx.Visualizer
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.os.Handler
import android.os.IBinder
import android.os.Looper
import android.provider.DocumentsContract
import android.provider.OpenableColumns
import android.text.Editable
import android.text.InputType
import android.text.TextUtils
import android.text.TextWatcher
import android.view.Gravity
import android.view.MotionEvent
import android.view.View
import android.view.ViewGroup
import android.view.ViewOutlineProvider
import android.view.animation.DecelerateInterpolator
import android.widget.*
import androidx.activity.OnBackPressedCallback
import androidx.activity.result.contract.ActivityResultContracts
import androidx.appcompat.app.AlertDialog
import androidx.appcompat.app.AppCompatActivity
import org.json.JSONArray
import org.json.JSONObject

private class Song(val name: String, val uri: String, val modified: Long)

private class Row(val kind: Int, val title: String, val sub: String = "", val uri: String = "")

private class Thumb(val box: FrameLayout, val text: TextView, val img: ImageView) {
    fun show(b: Bitmap?) {
        if (b != null) {
            img.setImageBitmap(b)
            img.visibility = View.VISIBLE
            text.visibility = View.GONE
        } else {
            img.setImageDrawable(null)
            img.visibility = View.GONE
            text.visibility = View.VISIBLE
        }
    }
}

private class H(
    val thumb: Thumb, val col: LinearLayout, val title: TextView, val sub: TextView,
    val heart: TextView, val more: TextView
) {
    var animPos = -1
    var boundUri: String? = null
}

private class VizView(ctx: Context) : View(ctx) {
    private val n = 48
    private val vals = FloatArray(n)
    private val d = ctx.resources.displayMetrics.density
    private val paint = Paint(Paint.ANTI_ALIAS_FLAG)
    private val base = Paint(Paint.ANTI_ALIAS_FLAG)
    private val path = Path()

    var mode = 0
        set(v) {
            field = v
            invalidate()
        }

    init {
        paint.color = Color.parseColor("#EDE6DA")
        paint.style = Paint.Style.STROKE
        paint.strokeCap = Paint.Cap.ROUND
        paint.strokeJoin = Paint.Join.ROUND
        base.color = Color.parseColor("#4A453F")
        base.strokeWidth = d
    }

    fun feed(fft: ByteArray) {
        val half = fft.size / 2 - 1
        val maxK = minOf(96, half)
        val per = maxOf(1, maxK / n)
        for (i in 0 until n) {
            var sum = 0f
            var cnt = 0
            for (j in 0 until per) {
                val k = 1 + i * per + j
                if (k > half) break
                val re = fft[2 * k].toFloat()
                val im = fft[2 * k + 1].toFloat()
                sum += Math.sqrt((re * re + im * im).toDouble()).toFloat()
                cnt++
            }
            val m = if (cnt > 0) sum / cnt else 0f
            val v = minOf(1f, Math.sqrt((m / 90f).toDouble()).toFloat())
            vals[i] = maxOf(v, vals[i] * 0.85f)
        }
        postInvalidate()
    }

    override fun onDraw(c: Canvas) {
        val w = width.toFloat()
        val h = height.toFloat()
        c.drawLine(0f, h - d, w, h - d, base)
        if (mode == 0) {
            paint.strokeWidth = 1.6f * d
            paint.alpha = 190
            for (i in 0 until n) {
                val x = (i + 0.5f) * w / n
                val bh = maxOf(2f * d, vals[i] * (h - 4f * d))
                c.drawLine(x, h - d, x, h - d - bh, paint)
            }
        } else if (mode == 1) {
            paint.strokeWidth = 1.5f * d
            paint.alpha = 230
            path.reset()
            val step = w / (n - 1)
            var lastY = 0f
            for (i in 0 until n) {
                val x = i * step
                val y = h - d - maxOf(d, vals[i] * (h - 6f * d))
                if (i == 0) {
                    path.moveTo(x, y)
                } else {
                    val px = (i - 1) * step
                    path.quadTo(px, lastY, (px + x) / 2f, (lastY + y) / 2f)
                }
                lastY = y
            }
            path.lineTo(w, lastY)
            c.drawPath(path, paint)
        }
    }
}

class MainActivity : AppCompatActivity() {

    private val ACCENT = Color.parseColor("#C9A96E")
    private val BG = Color.parseColor("#141210")
    private val SURFACE = Color.parseColor("#1F1C19")
    private val IVORY = Color.parseColor("#EDE6DA")
    private val MUTED = Color.parseColor("#8F877C")
    private val DIM = Color.parseColor("#4A453F")
    private val DEFAULT_TINT = Color.parseColor("#2A231D")
    private val LIGHT: Typeface = Typeface.create("sans-serif-light", Typeface.NORMAL)
    private val MEDIUM: Typeface = Typeface.create("sans-serif-medium", Typeface.NORMAL)
    private val REGULAR: Typeface = Typeface.create("sans-serif", Typeface.NORMAL)

    private val K_SONG = 0
    private val K_PLAYLIST = 1
    private val K_ACTION = 2
    private val K_HEADER = 3

    private val T_HOME = 0
    private val T_SONGS = 1
    private val T_LISTS = 2
    private val T_FAVS = 3

    private var svc: PlaybackService? = null
    private val handler = Handler(Looper.getMainLooper())

    private val songs = ArrayList<Song>()
    private val songNames = HashMap<String, String>()
    private val playlists = LinkedHashMap<String, ArrayList<String>>()
    private val favs = HashSet<String>()
    private val recent = ArrayList<String>()
    private val counts = HashMap<String, Int>()
    private val rows = ArrayList<Row>()
    private val pills = ArrayList<TextView>()

    private var tab = T_HOME
    private var openList: String? = null
    private var query = ""
    private var maxAnimated = -1
    private var dragging = false
    private var barShown = false
    private var loading = false
    private var synced = false
    private var lastPlaying: Boolean? = null
    private var npOpen = false
    private var shownUri: String? = null
    private var ambient = DEFAULT_TINT
    private var ambAnim: ValueAnimator? = null
    private var viz: Visualizer? = null
    private var vizSession = -1

    private lateinit var rootFrame: FrameLayout
    private lateinit var root: LinearLayout
    private lateinit var np: LinearLayout
    private lateinit var libTitle: TextView
    private lateinit var searchBox: EditText
    private lateinit var emptyText: TextView
    private lateinit var listFrame: FrameLayout

    // mini bar
    private lateinit var bar: LinearLayout
    private lateinit var miniThumb: Thumb
    private lateinit var miniTitle: TextView
    private lateinit var miniSub: TextView
    private lateinit var miniPlay: ImageButton
    private lateinit var miniProgress: ProgressBar

    // now playing
    private lateinit var npThumb: Thumb
    private lateinit var npTitle: TextView
    private lateinit var npSub: TextView
    private lateinit var npHeart: TextView
    private lateinit var vizView: VizView
    private lateinit var npSeek: SeekBar
    private lateinit var npNow: TextView
    private lateinit var npTotal: TextView
    private lateinit var npPlay: ImageButton
    private lateinit var npShuffle: TextView
    private lateinit var npRepeat: TextView

    private val store by lazy { getSharedPreferences("lib", MODE_PRIVATE) }
    private val settings by lazy { getSharedPreferences("settings", MODE_PRIVATE) }

    private val backCb = object : OnBackPressedCallback(false) {
        override fun handleOnBackPressed() {
            if (npOpen) {
                closeNp()
            } else if (openList != null) {
                openList = null
                rebuild()
            }
        }
    }

    private fun updateBack() {
        backCb.isEnabled = npOpen || (tab == T_LISTS && openList != null)
    }

    private fun dp(x: Int) = (x * resources.displayMetrics.density).toInt()

    private fun rounded(color: Int, radius: Int) = GradientDrawable().apply {
        setColor(color)
        cornerRadius = dp(radius).toFloat()
    }

    private fun fmt(ms: Int): String {
        val s = ms / 1000
        return (s / 60).toString() + ":" + (s % 60).toString().padStart(2, '0')
    }

    // ---------- motion ----------

    private fun scaleTo(v: View, s: Float) {
        ObjectAnimator.ofPropertyValuesHolder(
            v,
            PropertyValuesHolder.ofFloat(View.SCALE_X, s),
            PropertyValuesHolder.ofFloat(View.SCALE_Y, s)
        ).setDuration(120).start()
    }

    private fun pressable(v: View) {
        v.setOnTouchListener { view, e ->
            when (e.actionMasked) {
                MotionEvent.ACTION_DOWN -> scaleTo(view, 0.97f)
                MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL -> scaleTo(view, 1f)
            }
            false
        }
    }

    private fun pop(v: View) {
        v.animate().scaleX(1.12f).scaleY(1.12f).setDuration(120).withEndAction {
            v.animate().scaleX(1f).scaleY(1f).setDuration(220)
                .setInterpolator(DecelerateInterpolator()).start()
        }.start()
    }

    // ---------- ambient color ----------

    private fun applyAmbient(c: Int) {
        ambient = c
        rootFrame.setBackgroundColor(c)
        root.background = GradientDrawable(GradientDrawable.Orientation.TOP_BOTTOM, intArrayOf(c, BG))
        np.background = GradientDrawable(GradientDrawable.Orientation.TOP_BOTTOM, intArrayOf(c, BG))
        window.statusBarColor = c
    }

    private fun setAmbient(to: Int) {
        ambAnim?.cancel()
        val a = ValueAnimator.ofArgb(ambient, to)
        a.duration = 800
        a.addUpdateListener { applyAmbient(it.animatedValue as Int) }
        ambAnim = a
        a.start()
    }

    private fun tintFrom(b: Bitmap?): Int {
        if (b == null) return DEFAULT_TINT
        val s = Bitmap.createScaledBitmap(b, 16, 16, true)
        var r = 0L
        var g = 0L
        var bl = 0L
        for (x in 0 until 16) {
            for (y in 0 until 16) {
                val p = s.getPixel(x, y)
                r += Color.red(p)
                g += Color.green(p)
                bl += Color.blue(p)
            }
        }
        val avg = Color.rgb((r / 256).toInt(), (g / 256).toInt(), (bl / 256).toInt())
        val hsv = FloatArray(3)
        Color.colorToHSV(avg, hsv)
        hsv[1] = (hsv[1] * 0.7f).coerceIn(0f, 0.55f)
        hsv[2] = hsv[2].coerceIn(0.16f, 0.30f)
        return Color.HSVToColor(hsv)
    }

    // ---------- pickers and service ----------

    private val notifPerm = registerForActivityResult(
        ActivityResultContracts.RequestPermission()
    ) { }

    private val vizPerm = registerForActivityResult(
        ActivityResultContracts.RequestPermission()
    ) { ok -> if (ok) startViz() else vizView.visibility = View.GONE }

    private val folderPicker = registerForActivityResult(
        ActivityResultContracts.OpenDocumentTree()
    ) { tree: Uri? ->
        if (tree == null) return@registerForActivityResult
        try {
            contentResolver.takePersistableUriPermission(
                tree, Intent.FLAG_GRANT_READ_URI_PERMISSION
            )
        } catch (e: Exception) { }
        settings.edit().putString("folder", tree.toString()).apply()
        loadFolder(tree)
    }

    private val conn = object : ServiceConnection {
        override fun onServiceConnected(n: ComponentName, b: IBinder) {
            val s = (b as PlaybackService.LocalBinder).service
            svc = s
            s.onChange = { runOnUiThread { refresh() } }
            refresh()
        }

        override fun onServiceDisconnected(n: ComponentName) {
            svc = null
        }
    }

    private val ticker = object : Runnable {
        override fun run() {
            val s = svc
            if (s != null) {
                val d = s.duration
                val p = s.position
                miniProgress.max = if (d > 0) d else 1
                miniProgress.progress = p
                if (!dragging) {
                    npSeek.max = if (d > 0) d else 1
                    npSeek.progress = p
                    npNow.text = fmt(p)
                    npTotal.text = fmt(d)
                }
            }
            handler.postDelayed(this, 500)
        }
    }

    // ---------- visualizer ----------

    private fun startViz() {
        stopViz()
        if (!npOpen) return
        if (checkSelfPermission(Manifest.permission.RECORD_AUDIO) != PackageManager.PERMISSION_GRANTED) {
            vizView.visibility = View.GONE
            return
        }
        val sid = svc?.sessionId ?: 0
        if (sid == 0) return
        try {
            val v = Visualizer(sid)
            v.captureSize = minOf(1024, Visualizer.getCaptureSizeRange()[1])
            v.setDataCaptureListener(object : Visualizer.OnDataCaptureListener {
                override fun onWaveFormDataCapture(vis: Visualizer?, w: ByteArray?, rate: Int) {}
                override fun onFftDataCapture(vis: Visualizer?, f: ByteArray?, rate: Int) {
                    if (f != null) vizView.feed(f)
                }
            }, Visualizer.getMaxCaptureRate() / 2, false, true)
            v.enabled = true
            viz = v
            vizSession = sid
            vizView.visibility = View.VISIBLE
        } catch (e: Exception) {
            viz = null
            vizView.visibility = View.GONE
        }
    }

    private fun stopViz() {
        try {
            viz?.enabled = false
            viz?.release()
        } catch (e: Exception) { }
        viz = null
        vizSession = -1
    }

    // ---------- list adapter ----------

    private val adapter: BaseAdapter = object : BaseAdapter() {
        override fun getCount() = rows.size
        override fun getItem(p: Int): Any = rows[p]
        override fun getItemId(p: Int): Long = p.toLong()

        override fun getView(pos: Int, cv: View?, parent: ViewGroup): View {
            val v = cv ?: makeRow()
            val h = v.tag as H
            val row = rows[pos]
            val cur = currentUri()

            h.thumb.box.visibility = View.VISIBLE
            v.setPadding(0, dp(6), 0, dp(6))
            h.title.textSize = 16f
            h.title.letterSpacing = 0f
            val lp = h.col.layoutParams as LinearLayout.LayoutParams
            lp.leftMargin = if (row.kind == K_HEADER) 0 else dp(14)
            h.col.layoutParams = lp

            when (row.kind) {
                K_HEADER -> {
                    v.setPadding(0, dp(22), 0, dp(6))
                    h.boundUri = null
                    h.thumb.box.visibility = View.GONE
                    h.title.text = row.title.uppercase()
                    h.title.setTextColor(MUTED)
                    h.title.textSize = 11f
                    h.title.letterSpacing = 0.18f
                    h.title.typeface = MEDIUM
                    h.sub.visibility = View.GONE
                    h.heart.visibility = View.GONE
                    h.more.visibility = View.GONE
                }
                K_SONG -> {
                    val isCur = row.uri == cur
                    h.boundUri = row.uri
                    h.thumb.box.background = rounded(SURFACE, 8)
                    h.thumb.text.text = "♪"
                    h.thumb.text.setTextColor(if (isCur) ACCENT else MUTED)
                    val cached = Art.get(row.uri)
                    h.thumb.show(cached)
                    if (cached == null && !Art.has(row.uri)) {
                        Art.load(this@MainActivity, row.uri) { b ->
                            if (b != null && h.boundUri == row.uri) h.thumb.show(b)
                        }
                    }
                    h.title.text = row.title
                    h.title.setTextColor(if (isCur) ACCENT else IVORY)
                    h.title.typeface = if (isCur) MEDIUM else REGULAR
                    val showSub = isCur || row.sub.isNotEmpty()
                    h.sub.visibility = if (showSub) View.VISIBLE else View.GONE
                    h.sub.text = if (isCur) {
                        if (svc?.isPlaying == true) "Now playing" else "Paused"
                    } else row.sub
                    h.heart.visibility = View.VISIBLE
                    h.heart.setTextColor(if (favs.contains(row.uri)) ACCENT else DIM)
                    h.more.visibility = View.VISIBLE
                    h.heart.setOnClickListener {
                        val now = !favs.contains(row.uri)
                        if (now) favs.add(row.uri) else favs.remove(row.uri)
                        saveFavs()
                        h.heart.setTextColor(if (now) ACCENT else DIM)
                        pop(h.heart)
                        updateHearts()
                        if (tab == T_FAVS && !now) handler.postDelayed({ rebuild(false) }, 250)
                    }
                    h.more.setOnClickListener { showSongMenu(row) }
                }
                K_PLAYLIST -> {
                    h.boundUri = null
                    h.thumb.show(null)
                    h.thumb.box.background = rounded(SURFACE, 8)
                    h.thumb.text.text = "♫"
                    h.thumb.text.setTextColor(MUTED)
                    h.title.text = row.title
                    h.title.setTextColor(IVORY)
                    h.title.typeface = REGULAR
                    h.sub.visibility = View.VISIBLE
                    h.sub.text = row.sub
                    h.heart.visibility = View.GONE
                    h.more.visibility = View.VISIBLE
                    h.more.setOnClickListener { showPlaylistMenu(row.title) }
                }
                else -> {
                    h.boundUri = null
                    h.thumb.show(null)
                    h.thumb.box.background = rounded(ACCENT, 8)
                    h.thumb.text.text = "+"
                    h.thumb.text.setTextColor(BG)
                    h.title.text = row.title
                    h.title.setTextColor(IVORY)
                    h.title.typeface = MEDIUM
                    h.sub.visibility = View.GONE
                    h.heart.visibility = View.GONE
                    h.more.visibility = View.GONE
                }
            }

            if (pos > maxAnimated) {
                maxAnimated = pos
                h.animPos = pos
                v.animate().cancel()
                v.alpha = 0f
                v.translationY = dp(14).toFloat()
                v.animate().alpha(1f).translationY(0f).setDuration(320)
                    .setStartDelay((pos % 6) * 30L)
                    .setInterpolator(DecelerateInterpolator(1.5f)).start()
            } else if (h.animPos != pos) {
                h.animPos = pos
                v.animate().cancel()
                v.alpha = 1f
                v.translationY = 0f
            }
            return v
        }
    }

    private fun makeThumb(radius: Int, ts: Float, lp: ViewGroup.LayoutParams): Thumb {
        val tv = TextView(this).apply {
            text = "♪"
            textSize = ts
            gravity = Gravity.CENTER
            setTextColor(MUTED)
        }
        val iv = ImageView(this).apply {
            scaleType = ImageView.ScaleType.CENTER_CROP
            visibility = View.GONE
        }
        val box = FrameLayout(this).apply {
            background = rounded(SURFACE, radius)
            clipToOutline = true
            outlineProvider = object : ViewOutlineProvider() {
                override fun getOutline(view: View, o: Outline) {
                    o.setRoundRect(0, 0, view.width, view.height, dp(radius).toFloat())
                }
            }
            addView(tv, FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT))
            addView(iv, FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT))
            layoutParams = lp
        }
        return Thumb(box, tv, iv)
    }

    private fun makeRow(): View {
        val th = makeThumb(8, 20f, LinearLayout.LayoutParams(dp(52), dp(52)))
        val title = TextView(this).apply {
            textSize = 16f
            isSingleLine = true
            ellipsize = TextUtils.TruncateAt.END
        }
        val sub = TextView(this).apply {
            textSize = 12f
            setTextColor(MUTED)
            isSingleLine = true
        }
        val col = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            layoutParams = LinearLayout.LayoutParams(
                0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f
            ).apply { leftMargin = dp(14) }
            addView(title)
            addView(sub)
        }
        val heart = TextView(this).apply {
            text = "♥"
            textSize = 20f
            gravity = Gravity.CENTER
            layoutParams = LinearLayout.LayoutParams(dp(40), dp(40))
        }
        val more = TextView(this).apply {
            text = "⋮"
            textSize = 20f
            setTextColor(MUTED)
            gravity = Gravity.CENTER
            layoutParams = LinearLayout.LayoutParams(dp(36), dp(40))
        }
        val r = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            setPadding(0, dp(6), 0, dp(6))
            descendantFocusability = ViewGroup.FOCUS_BLOCK_DESCENDANTS
            addView(th.box)
            addView(col)
            addView(heart)
            addView(more)
            tag = H(th, col, title, sub, heart, more)
        }
        pressable(r)
        return r
    }

    // ---------- small view helpers ----------

    private fun chip(label: String, onClick: () -> Unit) = TextView(this).apply {
        text = label
        setTextColor(IVORY)
        textSize = 13f
        typeface = REGULAR
        gravity = Gravity.CENTER
        setPadding(dp(14), dp(8), dp(14), dp(8))
        background = rounded(SURFACE, 20)
        setOnClickListener { onClick() }
        pressable(this)
    }

    private fun iconBtn(res: Int, size: Int, onClick: () -> Unit) = ImageButton(this).apply {
        setImageResource(res)
        setColorFilter(IVORY)
        setBackgroundColor(Color.TRANSPARENT)
        scaleType = ImageView.ScaleType.CENTER_INSIDE
        setPadding(dp(8), dp(8), dp(8), dp(8))
        layoutParams = LinearLayout.LayoutParams(dp(size), dp(size))
        setOnClickListener { onClick() }
        pressable(this)
    }

    private fun smallLabel(label: String, onClick: () -> Unit) = TextView(this).apply {
        text = label
        textSize = 12f
        gravity = Gravity.CENTER
        setTextColor(MUTED)
        setPadding(0, dp(8), 0, dp(8))
        layoutParams = LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f)
        setOnClickListener { onClick() }
        pressable(this)
    }

    private fun playButton(size: Int, pad: Int) = ImageButton(this).apply {
        setImageResource(android.R.drawable.ic_media_play)
        setColorFilter(BG)
        background = GradientDrawable().apply {
            shape = GradientDrawable.OVAL
            setColor(IVORY)
        }
        scaleType = ImageView.ScaleType.CENTER_INSIDE
        setPadding(dp(pad), dp(pad), dp(pad), dp(pad))
        layoutParams = LinearLayout.LayoutParams(dp(size), dp(size)).apply {
            leftMargin = dp(4); rightMargin = dp(4)
        }
        setOnClickListener { svc?.toggle() }
        pressable(this)
    }

    private fun heartTap(v: TextView) {
        val u = currentUri() ?: return
        val now = !favs.contains(u)
        if (now) favs.add(u) else favs.remove(u)
        saveFavs()
        pop(v)
        updateHearts()
        if (tab == T_FAVS) rebuild(false) else adapter.notifyDataSetChanged()
    }

    // ---------- Now Playing screen ----------

    private fun buildNowPlaying(): LinearLayout {
        val close = TextView(this).apply {
            text = "⌄"
            textSize = 30f
            setTextColor(IVORY)
            gravity = Gravity.CENTER
            setOnClickListener { closeNp() }
            pressable(this)
        }
        val head = TextView(this).apply {
            text = "NOW PLAYING"
            setTextColor(MUTED)
            textSize = 11f
            typeface = MEDIUM
            letterSpacing = 0.2f
            gravity = Gravity.CENTER
        }
        val topRow = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            addView(close, LinearLayout.LayoutParams(dp(48), dp(48)))
            addView(head, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f))
            addView(View(context), LinearLayout.LayoutParams(dp(48), 1))
        }

        val dm = resources.displayMetrics
        val side = minOf(dm.widthPixels - dp(64), (dm.heightPixels * 0.38f).toInt())
        npThumb = makeThumb(14, 64f, LinearLayout.LayoutParams(side, side).apply {
            gravity = Gravity.CENTER_HORIZONTAL
            topMargin = dp(16)
        })
        npThumb.box.scaleX = 0.94f
        npThumb.box.scaleY = 0.94f

        npTitle = TextView(this).apply {
            text = "No song selected"
            setTextColor(IVORY)
            textSize = 22f
            typeface = MEDIUM
            isSingleLine = true
            ellipsize = TextUtils.TruncateAt.END
        }
        npSub = TextView(this).apply {
            setTextColor(MUTED)
            textSize = 13f
            typeface = LIGHT
            isSingleLine = true
        }
        val titleCol = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            addView(npTitle)
            addView(npSub)
        }
        npHeart = TextView(this).apply {
            text = "♥"
            textSize = 26f
            gravity = Gravity.CENTER
            setTextColor(DIM)
            setOnClickListener { heartTap(this) }
        }
        val titleRow = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            addView(titleCol, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f))
            addView(npHeart, LinearLayout.LayoutParams(dp(48), dp(48)))
        }

        vizView = VizView(this).apply {
            mode = settings.getInt("vizMode", 0)
            setOnClickListener {
                mode = (mode + 1) % 3
                settings.edit().putInt("vizMode", mode).apply()
            }
        }

        npNow = TextView(this).apply { text = "0:00"; setTextColor(MUTED); textSize = 11f }
        npTotal = TextView(this).apply { text = "0:00"; setTextColor(MUTED); textSize = 11f }
        npSeek = SeekBar(this).apply {
            max = 1
            progressTintList = ColorStateList.valueOf(ACCENT)
            thumbTintList = ColorStateList.valueOf(IVORY)
            setOnSeekBarChangeListener(object : SeekBar.OnSeekBarChangeListener {
                override fun onProgressChanged(sb: SeekBar?, p: Int, fromUser: Boolean) {
                    if (fromUser) npNow.text = fmt(p)
                }
                override fun onStartTrackingTouch(sb: SeekBar?) { dragging = true }
                override fun onStopTrackingTouch(sb: SeekBar?) {
                    svc?.seekTo(sb?.progress ?: 0)
                    dragging = false
                }
            })
        }
        val seekRow = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            addView(npNow)
            addView(npSeek, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f))
            addView(npTotal)
        }

        npPlay = playButton(64, 16)
        npShuffle = smallLabel("Shuffle") {
            svc?.let { it.shuffle = !it.shuffle }
            refresh()
        }
        npRepeat = smallLabel("Repeat") {
            svc?.let { it.repeat = (it.repeat + 1) % 3 }
            refresh()
        }
        val controls = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            addView(npShuffle)
            addView(iconBtn(android.R.drawable.ic_media_previous, 56) { svc?.prev() })
            addView(npPlay)
            addView(iconBtn(android.R.drawable.ic_media_next, 56) { svc?.next() })
            addView(npRepeat)
        }

        return LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(28), dp(8), dp(28), dp(16))
            visibility = View.GONE
            isClickable = true
            addView(topRow)
            addView(npThumb.box)
            addView(titleRow, LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT
            ).apply { topMargin = dp(28) })
            addView(vizView, LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, dp(48)
            ).apply { topMargin = dp(20) })
            addView(seekRow, LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT
            ).apply { topMargin = dp(8) })
            addView(controls, LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT
            ).apply { topMargin = dp(8) })
        }
    }

    private fun openNp() {
        if (npOpen || currentUri() == null) return
        npOpen = true
        np.visibility = View.VISIBLE
        np.translationY = rootFrame.height.toFloat()
        np.animate().translationY(0f).setDuration(450)
            .setInterpolator(DecelerateInterpolator(1.6f)).start()
        updateBack()
        if (checkSelfPermission(Manifest.permission.RECORD_AUDIO) != PackageManager.PERMISSION_GRANTED) {
            if (!settings.getBoolean("vizAsked", false)) {
                settings.edit().putBoolean("vizAsked", true).apply()
                vizPerm.launch(Manifest.permission.RECORD_AUDIO)
            } else {
                vizView.visibility = View.GONE
            }
        } else {
            startViz()
        }
    }

    private fun closeNp() {
        if (!npOpen) return
        npOpen = false
        stopViz()
        updateBack()
        np.animate().translationY(rootFrame.height.toFloat()).setDuration(340)
            .setInterpolator(DecelerateInterpolator(1.2f))
            .withEndAction { if (!npOpen) np.visibility = View.GONE }.start()
    }

    // ---------- onCreate ----------

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        window.navigationBarColor = BG
        onBackPressedDispatcher.addCallback(this, backCb)
        loadData()

        root = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(20), dp(16), dp(20), dp(12))
        }

        libTitle = TextView(this).apply {
            text = "Library"
            setTextColor(IVORY)
            textSize = 30f
            typeface = LIGHT
            letterSpacing = 0.02f
            isSingleLine = true
            ellipsize = TextUtils.TruncateAt.END
            setOnClickListener {
                if (openList != null) {
                    openList = null
                    rebuild()
                }
            }
        }
        val header = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            setPadding(0, dp(8), 0, dp(14))
        }
        header.addView(libTitle, LinearLayout.LayoutParams(
            0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f))
        header.addView(chip("Folder") { folderPicker.launch(null) },
            LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT
            ).apply { rightMargin = dp(6) })
        header.addView(chip("Sleep") { showSleep() })

        val tabNames = listOf("Home", "Songs", "Playlists", "Favorites")
        val pillRow = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL }
        for (i in tabNames.indices) {
            val p = chip(tabNames[i]) { selectTab(i) }
            pills.add(p)
            pillRow.addView(p, LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT
            ).apply { rightMargin = dp(8) })
        }
        val pillScroll = HorizontalScrollView(this).apply {
            isHorizontalScrollBarEnabled = false
            overScrollMode = View.OVER_SCROLL_NEVER
            addView(pillRow)
        }
        updatePills()

        searchBox = EditText(this).apply {
            hint = "Search songs"
            setHintTextColor(MUTED)
            setTextColor(IVORY)
            textSize = 14f
            inputType = InputType.TYPE_CLASS_TEXT
            isSingleLine = true
            background = rounded(SURFACE, 10)
            setPadding(dp(16), dp(11), dp(16), dp(11))
            addTextChangedListener(object : TextWatcher {
                override fun beforeTextChanged(s: CharSequence?, a: Int, b: Int, c: Int) {}
                override fun onTextChanged(s: CharSequence?, a: Int, b: Int, c: Int) {}
                override fun afterTextChanged(s: Editable?) {
                    query = s?.toString()?.trim() ?: ""
                    rebuild(false)
                }
            })
        }

        val listView = ListView(this).apply {
            adapter = this@MainActivity.adapter
            divider = null
            dividerHeight = 0
            setSelector(android.R.color.transparent)
            overScrollMode = View.OVER_SCROLL_NEVER
            isVerticalScrollBarEnabled = false
            setOnItemClickListener { _, _, pos, _ -> onRowClick(pos) }
        }
        emptyText = TextView(this).apply {
            setTextColor(MUTED)
            textSize = 14f
            typeface = LIGHT
            gravity = Gravity.CENTER
            visibility = View.GONE
        }
        listFrame = FrameLayout(this).apply {
            addView(listView, FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT))
            addView(emptyText, FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT))
        }

        // Mini player bar
        miniThumb = makeThumb(8, 18f, LinearLayout.LayoutParams(dp(44), dp(44)))
        miniTitle = TextView(this).apply {
            text = "No song selected"
            setTextColor(IVORY)
            textSize = 15f
            typeface = MEDIUM
            isSingleLine = true
            ellipsize = TextUtils.TruncateAt.END
        }
        miniSub = TextView(this).apply {
            setTextColor(MUTED)
            textSize = 12f
            typeface = LIGHT
        }
        val miniCol = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            addView(miniTitle)
            addView(miniSub)
        }
        miniPlay = playButton(44, 10)
        val miniRow = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            setPadding(dp(12), dp(10), dp(8), dp(6))
            addView(miniThumb.box)
            addView(miniCol, LinearLayout.LayoutParams(
                0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f
            ).apply { leftMargin = dp(12) })
            addView(iconBtn(android.R.drawable.ic_media_previous, 40) { svc?.prev() })
            addView(miniPlay)
            addView(iconBtn(android.R.drawable.ic_media_next, 40) { svc?.next() })
        }
        miniProgress = ProgressBar(this, null, android.R.attr.progressBarStyleHorizontal).apply {
            max = 1
            progressTintList = ColorStateList.valueOf(ACCENT)
            progressBackgroundTintList = ColorStateList.valueOf(DIM)
        }
        bar = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            background = rounded(SURFACE, 14)
            visibility = View.GONE
            addView(miniRow)
            addView(miniProgress, LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, dp(2)
            ).apply { leftMargin = dp(14); rightMargin = dp(14); bottomMargin = dp(8) })
            setOnClickListener { openNp() }
        }

        root.addView(header)
        root.addView(pillScroll)
        root.addView(searchBox, LinearLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT
        ).apply { topMargin = dp(12) })
        root.addView(listFrame, LinearLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f
        ).apply { topMargin = dp(4); bottomMargin = dp(8) })
        root.addView(bar)

        np = buildNowPlaying()

        rootFrame = FrameLayout(this).apply { fitsSystemWindows = true }
        rootFrame.addView(root, FrameLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT))
        rootFrame.addView(np, FrameLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT))
        setContentView(rootFrame)
        applyAmbient(DEFAULT_TINT)

        rebuild()

        if (Build.VERSION.SDK_INT >= 33 &&
            checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED
        ) {
            notifPerm.launch(Manifest.permission.POST_NOTIFICATIONS)
        }

        val i = Intent(this, PlaybackService::class.java)
        startService(i)
        bindService(i, conn, BIND_AUTO_CREATE)

        val saved = settings.getString("folder", null)
        if (saved != null) loadFolder(Uri.parse(saved))
    }

    override fun onResume() {
        super.onResume()
        handler.post(ticker)
        if (npOpen) startViz()
    }

    override fun onPause() {
        handler.removeCallbacks(ticker)
        stopViz()
        super.onPause()
    }

    // ---------- data ----------

    private fun loadData() {
        playlists.clear()
        val js = store.getString("playlists", null)
        if (js != null) {
            try {
                val o = JSONObject(js)
                val keys = o.keys()
                while (keys.hasNext()) {
                    val k = keys.next()
                    val a = o.getJSONArray(k)
                    val l = ArrayList<String>()
                    for (i in 0 until a.length()) l.add(a.getString(i))
                    playlists[k] = l
                }
            } catch (e: Exception) { }
        } else {
            val old = getSharedPreferences("playlists", MODE_PRIVATE)
            for ((k, v) in old.all) {
                try {
                    val a = JSONArray(v as String)
                    val l = ArrayList<String>()
                    for (i in 0 until a.length()) l.add(a.getString(i))
                    playlists[k] = l
                } catch (e: Exception) { }
            }
            if (playlists.isNotEmpty()) savePlaylists()
        }
        favs.clear()
        favs.addAll(store.getStringSet("favs", emptySet()) ?: emptySet())

        recent.clear()
        counts.clear()
        try {
            val ra = JSONArray(store.getString("recent", "[]"))
            for (i in 0 until ra.length()) recent.add(ra.getString(i))
            val co = JSONObject(store.getString("counts", "{}"))
            val ks = co.keys()
            while (ks.hasNext()) {
                val k = ks.next()
                counts[k] = co.getInt(k)
            }
        } catch (e: Exception) { }
    }

    private fun savePlaylists() {
        val o = JSONObject()
        for ((k, v) in playlists) {
            val a = JSONArray()
            for (u in v) a.put(u)
            o.put(k, a)
        }
        store.edit().putString("playlists", o.toString()).apply()
    }

    private fun saveFavs() {
        store.edit().putStringSet("favs", HashSet(favs)).apply()
    }

    private fun recordPlay(u: String) {
        recent.remove(u)
        recent.add(0, u)
        while (recent.size > 30) recent.removeAt(recent.size - 1)
        counts[u] = (counts[u] ?: 0) + 1
        val a = JSONArray()
        for (x in recent) a.put(x)
        val o = JSONObject()
        for ((k, v) in counts) o.put(k, v)
        store.edit().putString("recent", a.toString()).putString("counts", o.toString()).apply()
        if (tab == T_HOME) rebuild(false)
    }

    private fun getName(u: Uri): String {
        try {
            contentResolver.query(u, null, null, null, null)?.use { c ->
                val col = c.getColumnIndex(OpenableColumns.DISPLAY_NAME)
                if (col >= 0 && c.moveToFirst()) return c.getString(col)
            }
        } catch (e: Exception) { }
        return u.lastPathSegment ?: "Unknown"
    }

    private fun nameOf(uri: String): String = songNames[uri] ?: getName(Uri.parse(uri))

    private fun currentUri(): String? {
        val s = svc ?: return null
        return if (s.index >= 0 && s.index < s.uris.size) s.uris[s.index].toString() else null
    }

    private fun scan(tree: Uri, docId: String, out: ArrayList<Triple<String, Uri, Long>>, depth: Int) {
        val dirs = ArrayList<String>()
        val children = DocumentsContract.buildChildDocumentsUriUsingTree(tree, docId)
        contentResolver.query(
            children,
            arrayOf(
                DocumentsContract.Document.COLUMN_DOCUMENT_ID,
                DocumentsContract.Document.COLUMN_DISPLAY_NAME,
                DocumentsContract.Document.COLUMN_MIME_TYPE,
                DocumentsContract.Document.COLUMN_LAST_MODIFIED
            ),
            null, null, null
        )?.use { c ->
            while (c.moveToNext()) {
                val id = c.getString(0)
                val name = c.getString(1) ?: continue
                val mime = c.getString(2) ?: ""
                val mod = c.getLong(3)
                if (mime == DocumentsContract.Document.MIME_TYPE_DIR) {
                    dirs.add(id)
                } else {
                    val ext = name.substringAfterLast('.', "").lowercase()
                    if (mime.startsWith("audio/") ||
                        ext in listOf("mp3", "m4a", "wav", "ogg", "flac", "aac", "opus")
                    ) {
                        out.add(Triple(name, DocumentsContract.buildDocumentUriUsingTree(tree, id), mod))
                    }
                }
            }
        }
        if (depth < 4) {
            for (d in dirs) scan(tree, d, out, depth + 1)
        }
    }

    private fun loadFolder(tree: Uri) {
        loading = true
        rebuild(false)
        Thread {
            val found = ArrayList<Triple<String, Uri, Long>>()
            var failed = false
            try {
                scan(tree, DocumentsContract.getTreeDocumentId(tree), found, 0)
            } catch (e: Exception) {
                failed = true
            }
            found.sortBy { it.first.lowercase() }
            runOnUiThread {
                loading = false
                songs.clear()
                songNames.clear()
                for (p in found) {
                    val u = p.second.toString()
                    songs.add(Song(p.first, u, p.third))
                    songNames[u] = p.first
                }
                if (failed) {
                    Toast.makeText(this, "Cannot read folder", Toast.LENGTH_SHORT).show()
                } else if (found.isEmpty()) {
                    Toast.makeText(this, "No songs found in folder", Toast.LENGTH_SHORT).show()
                }
                rebuild()
                refresh()
            }
        }.start()
    }

    // ---------- screens ----------

    private fun rebuild(animate: Boolean = true) {
        rows.clear()
        val ol = openList
        if (tab == T_HOME) {
            if (recent.isNotEmpty()) {
                rows.add(Row(K_HEADER, "Continue listening"))
                rows.add(Row(K_SONG, nameOf(recent[0]), "", recent[0]))
                if (recent.size > 1) {
                    rows.add(Row(K_HEADER, "Recently played"))
                    for (u in recent.subList(1, minOf(recent.size, 6))) {
                        rows.add(Row(K_SONG, nameOf(u), "", u))
                    }
                }
            }
            val top = counts.entries.filter { it.value >= 2 }
                .sortedByDescending { it.value }.take(5)
            if (top.isNotEmpty()) {
                rows.add(Row(K_HEADER, "Most played"))
                for (e in top) rows.add(Row(K_SONG, nameOf(e.key), e.value.toString() + " plays", e.key))
            }
            val added = songs.sortedByDescending { it.modified }.take(5)
            if (added.isNotEmpty()) {
                rows.add(Row(K_HEADER, "Recently added"))
                for (s in added) rows.add(Row(K_SONG, s.name, "", s.uri))
            }
        } else if (tab == T_SONGS) {
            for (s in songs) {
                if (query.isEmpty() || s.name.contains(query, ignoreCase = true)) {
                    rows.add(Row(K_SONG, s.name, "", s.uri))
                }
            }
        } else if (tab == T_FAVS) {
            for (u in favs.sortedBy { nameOf(it).lowercase() }) {
                rows.add(Row(K_SONG, nameOf(u), "", u))
            }
        } else if (ol == null) {
            rows.add(Row(K_ACTION, "New playlist", "create"))
            for ((k, v) in playlists) {
                rows.add(Row(K_PLAYLIST, k, v.size.toString() + (if (v.size == 1) " song" else " songs")))
            }
        } else {
            rows.add(Row(K_ACTION, "Add songs", "add"))
            for (u in playlists[ol] ?: ArrayList<String>()) {
                rows.add(Row(K_SONG, nameOf(u), "", u))
            }
        }

        libTitle.text = if (tab == T_LISTS && ol != null) "‹  " + ol else "Library"
        if (animate) {
            libTitle.alpha = 0f
            libTitle.animate().alpha(1f).setDuration(280).start()
            listFrame.alpha = 0f
            listFrame.translationY = dp(10).toFloat()
            listFrame.animate().alpha(1f).translationY(0f).setDuration(300)
                .setInterpolator(DecelerateInterpolator(1.5f)).start()
        }
        searchBox.visibility = if (tab == T_SONGS) View.VISIBLE else View.GONE
        updateBack()

        var msg = ""
        if (tab == T_HOME) {
            msg = if (loading) "Loading songs..."
            else if (songs.isEmpty() && recent.isEmpty()) "Tap Folder to choose your music folder"
            else ""
        } else if (tab == T_SONGS) {
            msg = if (loading) "Loading songs..."
            else if (songs.isEmpty()) "Tap Folder to choose your music folder"
            else "No songs match"
        } else if (tab == T_FAVS) {
            msg = "Tap the heart on a song to save it here"
        }
        emptyText.text = msg
        emptyText.visibility = if (rows.isEmpty()) View.VISIBLE else View.GONE

        maxAnimated = if (animate) -1 else rows.size
        adapter.notifyDataSetChanged()
    }

    private fun updatePills() {
        for (i in pills.indices) {
            pills[i].background = rounded(if (i == tab) IVORY else SURFACE, 20)
            pills[i].setTextColor(if (i == tab) BG else IVORY)
            pills[i].typeface = if (i == tab) MEDIUM else REGULAR
        }
    }

    private fun selectTab(i: Int) {
        if (i == tab && openList == null) return
        tab = i
        openList = null
        updatePills()
        pop(pills[i])
        rebuild()
    }

    private fun onRowClick(pos: Int) {
        if (pos < 0 || pos >= rows.size) return
        val r = rows[pos]
        when (r.kind) {
            K_SONG -> {
                var s = pos
                while (s > 0 && rows[s - 1].kind == K_SONG) s--
                var e = pos
                while (e + 1 < rows.size && rows[e + 1].kind == K_SONG) e++
                playFrom(rows.subList(s, e + 1).map { it.uri }, pos - s)
            }
            K_PLAYLIST -> {
                openList = r.title
                rebuild()
            }
            K_ACTION -> {
                if (r.sub == "create") createPlaylist(null)
                else openList?.let { addSongsDialog(it) }
            }
            else -> { }
        }
    }

    private fun playFrom(list: List<String>, pos: Int) {
        val s = svc ?: return
        if (pos < 0 || pos >= list.size) return
        val uriList = list.map { Uri.parse(it) }
        if (s.index == pos && s.uris == uriList) {
            s.toggle()
            return
        }
        s.setQueue(uriList, list.map { nameOf(it) })
        s.play(pos)
    }

    private fun updateHearts() {
        val u = currentUri()
        npHeart.setTextColor(if (u != null && favs.contains(u)) ACCENT else DIM)
    }

    private fun applyArt(b: Bitmap?) {
        miniThumb.show(b)
        npThumb.show(b)
        if (b != null) {
            npThumb.img.alpha = 0f
            npThumb.img.animate().alpha(1f).setDuration(400).start()
        } else {
            npThumb.img.alpha = 1f
        }
        setAmbient(tintFrom(b))
    }

    private fun onTrackChanged(cu: String?) {
        if (cu == null) {
            miniThumb.show(null)
            npThumb.show(null)
            setAmbient(DEFAULT_TINT)
            return
        }
        val cached = Art.get(cu)
        if (cached != null) {
            applyArt(cached)
        } else {
            miniThumb.show(null)
            npThumb.show(null)
            setAmbient(DEFAULT_TINT)
            Art.load(this, cu) { b -> if (cu == shownUri && b != null) applyArt(b) }
        }
    }

    private fun refresh() {
        val s = svc
        val idx = s?.index ?: -1
        val names: List<String> = s?.names ?: emptyList()
        val total = s?.uris?.size ?: 0
        val newTitle = if (idx >= 0 && idx < names.size) names[idx] else "No song selected"
        val cu = currentUri()

        if (!barShown && idx >= 0) {
            barShown = true
            bar.visibility = View.VISIBLE
            bar.alpha = 0f
            bar.translationY = dp(100).toFloat()
            bar.animate().alpha(1f).translationY(0f).setDuration(450)
                .setInterpolator(DecelerateInterpolator(1.6f)).start()
        }
        if (miniTitle.text.toString() != newTitle) {
            miniTitle.text = newTitle
            miniTitle.alpha = 0f
            miniTitle.animate().alpha(1f).setDuration(300).start()
            npTitle.text = newTitle
            npTitle.alpha = 0f
            npTitle.animate().alpha(1f).setDuration(300).start()
        }
        npSub.text = if (idx >= 0) "Track " + (idx + 1) + " of " + total else ""

        if (cu != shownUri) {
            val firstSync = !synced
            shownUri = cu
            onTrackChanged(cu)
            if (cu != null && !firstSync) recordPlay(cu)
        }
        if (s != null) synced = true

        val playing = s?.isPlaying == true
        miniSub.text = if (idx < 0) "" else if (playing) "Playing" else "Paused"
        val icon = if (playing) android.R.drawable.ic_media_pause else android.R.drawable.ic_media_play
        miniPlay.setImageResource(icon)
        npPlay.setImageResource(icon)
        if (lastPlaying != null && lastPlaying != playing) {
            pop(miniPlay)
            pop(npPlay)
        }
        if (lastPlaying != playing) {
            val target = if (playing) 1f else 0.94f
            npThumb.box.animate().scaleX(target).scaleY(target).setDuration(500)
                .setInterpolator(DecelerateInterpolator(1.5f)).start()
        }
        lastPlaying = playing

        npShuffle.setTextColor(if (s?.shuffle == true) ACCENT else MUTED)
        val r = s?.repeat ?: 0
        npRepeat.text = when (r) { 1 -> "Repeat all"; 2 -> "Repeat 1"; else -> "Repeat" }
        npRepeat.setTextColor(if (r != 0) ACCENT else MUTED)

        updateHearts()
        adapter.notifyDataSetChanged()

        val sid = s?.sessionId ?: 0
        if (npOpen && sid != 0 && sid != vizSession) startViz()
    }

    // ---------- dialogs ----------

    private fun showSongMenu(r: Row) {
        val ol = openList
        if (tab == T_LISTS && ol != null) {
            AlertDialog.Builder(this)
                .setTitle(r.title)
                .setItems(arrayOf("Remove from playlist")) { _, _ ->
                    playlists[ol]?.remove(r.uri)
                    savePlaylists()
                    rebuild(false)
                }
                .show()
        } else {
            AlertDialog.Builder(this)
                .setTitle(r.title)
                .setItems(arrayOf("Add to playlist")) { _, _ -> chooseAdd(r.uri) }
                .show()
        }
    }

    private fun chooseAdd(uri: String) {
        val names = playlists.keys.toList()
        val items = (names + "+ New playlist").toTypedArray()
        AlertDialog.Builder(this)
            .setTitle("Add to playlist")
            .setItems(items) { _, which ->
                if (which == names.size) {
                    createPlaylist(uri)
                } else {
                    val l = playlists[names[which]]
                    if (l != null) {
                        if (!l.contains(uri)) l.add(uri)
                        savePlaylists()
                        Toast.makeText(this, "Added to " + names[which], Toast.LENGTH_SHORT).show()
                    }
                }
            }
            .setNegativeButton("Cancel", null)
            .show()
    }

    private fun createPlaylist(addUri: String?) {
        val input = EditText(this).apply {
            hint = "Playlist name"
            isSingleLine = true
        }
        AlertDialog.Builder(this)
            .setTitle("New playlist")
            .setView(input)
            .setPositiveButton("Create") { _, _ ->
                val name = input.text.toString().trim()
                if (name.isEmpty()) {
                    Toast.makeText(this, "Enter a name", Toast.LENGTH_SHORT).show()
                } else if (playlists.containsKey(name)) {
                    Toast.makeText(this, "Name already used", Toast.LENGTH_SHORT).show()
                } else {
                    val l = ArrayList<String>()
                    if (addUri != null) l.add(addUri)
                    playlists[name] = l
                    savePlaylists()
                    if (tab == T_LISTS && openList == null) rebuild(false)
                    Toast.makeText(this, "Created", Toast.LENGTH_SHORT).show()
                }
            }
            .setNegativeButton("Cancel", null)
            .show()
    }

    private fun addSongsDialog(name: String) {
        val cur = playlists[name] ?: return
        if (songs.isEmpty()) {
            Toast.makeText(this, "Pick your music folder first", Toast.LENGTH_SHORT).show()
            return
        }
        val checked = BooleanArray(songs.size) { cur.contains(songs[it].uri) }
        AlertDialog.Builder(this)
            .setTitle("Add songs")
            .setMultiChoiceItems(
                songs.map { it.name }.toTypedArray(), checked
            ) { _, i, c -> checked[i] = c }
            .setPositiveButton("Done") { _, _ ->
                val keep = ArrayList<String>()
                for (u in cur) {
                    val idx = songs.indexOfFirst { it.uri == u }
                    if (idx < 0 || checked[idx]) keep.add(u)
                }
                for (i in songs.indices) {
                    if (checked[i] && !keep.contains(songs[i].uri)) keep.add(songs[i].uri)
                }
                playlists[name] = keep
                savePlaylists()
                rebuild(false)
            }
            .setNegativeButton("Cancel", null)
            .show()
    }

    private fun showPlaylistMenu(name: String) {
        AlertDialog.Builder(this)
            .setTitle(name)
            .setItems(arrayOf("Play", "Delete")) { _, which ->
                if (which == 0) {
                    val l = playlists[name]
                    if (l == null || l.isEmpty()) {
                        Toast.makeText(this, "Playlist is empty", Toast.LENGTH_SHORT).show()
                    } else {
                        playFrom(l, 0)
                    }
                } else {
                    playlists.remove(name)
                    savePlaylists()
                    rebuild(false)
                    Toast.makeText(this, "Deleted", Toast.LENGTH_SHORT).show()
                }
            }
            .show()
    }

    private fun showSleep() {
        val s = svc ?: return
        val labels = arrayOf("Off", "15 minutes", "30 minutes", "60 minutes")
        val mins = intArrayOf(0, 15, 30, 60)
        AlertDialog.Builder(this)
            .setTitle("Sleep timer")
            .setItems(labels) { _, which ->
                s.setSleep(mins[which])
                Toast.makeText(
                    this,
                    if (mins[which] == 0) "Sleep timer off" else "Music stops in " + labels[which],
                    Toast.LENGTH_SHORT
                ).show()
            }
            .setNegativeButton("Close", null)
            .show()
    }

    override fun onDestroy() {
        stopViz()
        ambAnim?.cancel()
        svc?.onChange = null
        unbindService(conn)
        super.onDestroy()
    }
}
