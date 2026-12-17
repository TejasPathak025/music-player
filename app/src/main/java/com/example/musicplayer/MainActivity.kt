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
import androidx.core.view.WindowCompat
import org.json.JSONArray
import org.json.JSONObject

private class Song(val name: String, val uri: String, val modified: Long)

private class Row(val kind: Int, val title: String, val sub: String = "", val uri: String = "")

// Thin line icons drawn in code (24 x 24 grid)
private class Ico(ctx: Context, t: Int) : View(ctx) {
    companion object {
        const val HEART = 0
        const val PLAY = 1
        const val PAUSE = 2
        const val PREV = 3
        const val NEXT = 4
        const val SHUFFLE = 5
        const val REPEAT = 6
        const val DOWN = 7
        const val PLUS = 8
        const val MORE = 9
        const val NOTE = 10
        const val LIST = 11
        const val BACK = 12
    }

    var type = t
        set(v) {
            field = v
            invalidate()
        }
    var color = Color.BLACK
        set(v) {
            field = v
            invalidate()
        }
    var filled = false
        set(v) {
            field = v
            invalidate()
        }
    var dot = false
        set(v) {
            field = v
            invalidate()
        }
    var one = false
        set(v) {
            field = v
            invalidate()
        }
    var sw = 1.6f

    private val p = Paint(Paint.ANTI_ALIAS_FLAG)
    private val path = Path()

    private fun stroke() {
        p.style = Paint.Style.STROKE
        p.strokeWidth = sw
    }

    private fun solid() {
        p.style = Paint.Style.FILL_AND_STROKE
        p.strokeWidth = 1.4f
    }

    override fun onDraw(c: Canvas) {
        val w = width - paddingLeft - paddingRight
        val h = height - paddingTop - paddingBottom
        val s = minOf(w, h) / 24f
        if (s <= 0f) return
        c.save()
        c.translate(paddingLeft + (w - 24f * s) / 2f, paddingTop + (h - 24f * s) / 2f)
        c.scale(s, s)
        p.color = color
        p.strokeCap = Paint.Cap.ROUND
        p.strokeJoin = Paint.Join.ROUND
        path.reset()
        when (type) {
            HEART -> {
                path.moveTo(12f, 21f)
                path.cubicTo(4f, 15.5f, 2f, 12f, 2f, 8.5f)
                path.cubicTo(2f, 5.5f, 4.3f, 3.5f, 6.8f, 3.5f)
                path.cubicTo(9f, 3.5f, 11f, 4.8f, 12f, 7f)
                path.cubicTo(13f, 4.8f, 15f, 3.5f, 17.2f, 3.5f)
                path.cubicTo(19.7f, 3.5f, 22f, 5.5f, 22f, 8.5f)
                path.cubicTo(22f, 12f, 20f, 15.5f, 12f, 21f)
                path.close()
                if (filled) solid() else stroke()
                c.drawPath(path, p)
            }
            PLAY -> {
                path.moveTo(8f, 5f)
                path.lineTo(19f, 12f)
                path.lineTo(8f, 19f)
                path.close()
                solid()
                c.drawPath(path, p)
            }
            PAUSE -> {
                p.style = Paint.Style.FILL
                c.drawRoundRect(6f, 5f, 10f, 19f, 1.5f, 1.5f, p)
                c.drawRoundRect(14f, 5f, 18f, 19f, 1.5f, 1.5f, p)
            }
            PREV -> {
                p.style = Paint.Style.FILL
                c.drawRoundRect(5f, 5f, 7.4f, 19f, 1f, 1f, p)
                path.moveTo(19f, 5f)
                path.lineTo(9f, 12f)
                path.lineTo(19f, 19f)
                path.close()
                solid()
                c.drawPath(path, p)
            }
            NEXT -> {
                p.style = Paint.Style.FILL
                c.drawRoundRect(16.6f, 5f, 19f, 19f, 1f, 1f, p)
                path.moveTo(5f, 5f)
                path.lineTo(15f, 12f)
                path.lineTo(5f, 19f)
                path.close()
                solid()
                c.drawPath(path, p)
            }
            SHUFFLE -> {
                path.moveTo(3f, 17f)
                path.lineTo(7f, 17f)
                path.cubicTo(11f, 17f, 12f, 7f, 16f, 7f)
                path.lineTo(20f, 7f)
                path.moveTo(3f, 7f)
                path.lineTo(7f, 7f)
                path.cubicTo(11f, 7f, 12f, 17f, 16f, 17f)
                path.lineTo(20f, 17f)
                path.moveTo(17f, 4f)
                path.lineTo(20f, 7f)
                path.lineTo(17f, 10f)
                path.moveTo(17f, 14f)
                path.lineTo(20f, 17f)
                path.lineTo(17f, 20f)
                stroke()
                c.drawPath(path, p)
            }
            REPEAT -> {
                path.moveTo(4f, 12f)
                path.lineTo(4f, 10f)
                path.quadTo(4f, 6f, 8f, 6f)
                path.lineTo(20f, 6f)
                path.moveTo(17f, 3f)
                path.lineTo(20f, 6f)
                path.lineTo(17f, 9f)
                path.moveTo(20f, 12f)
                path.lineTo(20f, 14f)
                path.quadTo(20f, 18f, 16f, 18f)
                path.lineTo(4f, 18f)
                path.moveTo(7f, 15f)
                path.lineTo(4f, 18f)
                path.lineTo(7f, 21f)
                if (one) {
                    path.moveTo(11f, 10.5f)
                    path.lineTo(12.5f, 9.5f)
                    path.lineTo(12.5f, 14.5f)
                }
                stroke()
                c.drawPath(path, p)
            }
            DOWN -> {
                path.moveTo(6f, 9f)
                path.lineTo(12f, 15f)
                path.lineTo(18f, 9f)
                stroke()
                c.drawPath(path, p)
            }
            BACK -> {
                path.moveTo(15f, 5f)
                path.lineTo(8f, 12f)
                path.lineTo(15f, 19f)
                stroke()
                c.drawPath(path, p)
            }
            PLUS -> {
                path.moveTo(12f, 5f)
                path.lineTo(12f, 19f)
                path.moveTo(5f, 12f)
                path.lineTo(19f, 12f)
                stroke()
                c.drawPath(path, p)
            }
            MORE -> {
                p.style = Paint.Style.FILL
                c.drawCircle(12f, 5f, 1.7f, p)
                c.drawCircle(12f, 12f, 1.7f, p)
                c.drawCircle(12f, 19f, 1.7f, p)
            }
            NOTE -> {
                path.moveTo(9f, 18f)
                path.lineTo(9f, 5f)
                path.lineTo(19f, 3f)
                path.lineTo(19f, 16f)
                stroke()
                c.drawPath(path, p)
                c.drawCircle(6.5f, 18f, 2.5f, p)
                c.drawCircle(16.5f, 16f, 2.5f, p)
            }
            LIST -> {
                path.moveTo(4f, 7f)
                path.lineTo(15f, 7f)
                path.moveTo(4f, 12f)
                path.lineTo(15f, 12f)
                path.moveTo(4f, 17f)
                path.lineTo(10f, 17f)
                path.moveTo(19.7f, 17f)
                path.lineTo(19.7f, 8f)
                stroke()
                c.drawPath(path, p)
                c.drawCircle(17.5f, 17f, 2.2f, p)
            }
            else -> { }
        }
        if (dot) {
            p.style = Paint.Style.FILL
            c.drawCircle(12f, 22.7f, 0.95f, p)
        }
        c.restore()
    }
}

private class Thumb(val box: FrameLayout, val icon: Ico, val img: ImageView) {
    fun show(b: Bitmap?) {
        if (b != null) {
            img.setImageBitmap(b)
            img.visibility = View.VISIBLE
            icon.visibility = View.GONE
        } else {
            img.setImageDrawable(null)
            img.visibility = View.GONE
            icon.visibility = View.VISIBLE
        }
    }
}

private class H(
    val thumb: Thumb, val col: LinearLayout, val title: TextView, val sub: TextView,
    val heart: Ico, val more: Ico
) {
    var animPos = -1
    var boundUri: String? = null
}

class MainActivity : AppCompatActivity() {

    private var light = true
    private var BG = Color.parseColor("#F4F1EC")
    private var SURFACE = Color.parseColor("#E9E5DE")
    private var TEXT = Color.parseColor("#111111")
    private var MUTED = Color.parseColor("#8B867E")
    private var LINE = Color.parseColor("#D6D1C8")

    private val LIGHT_FONT: Typeface = Typeface.create("sans-serif-light", Typeface.NORMAL)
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
    private var ambient = BG
    private var ambAnim: ValueAnimator? = null

    private lateinit var rootFrame: FrameLayout
    private lateinit var root: LinearLayout
    private lateinit var np: LinearLayout
    private lateinit var libTitle: TextView
    private lateinit var backIco: Ico
    private lateinit var searchBox: EditText
    private lateinit var emptyText: TextView
    private lateinit var listFrame: FrameLayout

    // mini bar
    private lateinit var bar: LinearLayout
    private lateinit var miniThumb: Thumb
    private lateinit var miniTitle: TextView
    private lateinit var miniSub: TextView
    private lateinit var miniPlayBtn: FrameLayout
    private lateinit var miniPlayIco: Ico
    private lateinit var miniProgress: ProgressBar

    // now playing
    private lateinit var npThumb: Thumb
    private lateinit var npTitle: TextView
    private lateinit var npSub: TextView
    private lateinit var npHeart: Ico
    private lateinit var npSeek: SeekBar
    private lateinit var npNow: TextView
    private lateinit var npTotal: TextView
    private lateinit var npPlayBtn: FrameLayout
    private lateinit var npPlayIco: Ico
    private lateinit var npShuffle: Ico
    private lateinit var npRepeat: Ico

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

    private fun applyTheme() {
        light = settings.getBoolean("light", true)
        if (light) {
            BG = Color.parseColor("#F4F1EC")
            SURFACE = Color.parseColor("#E9E5DE")
            TEXT = Color.parseColor("#111111")
            MUTED = Color.parseColor("#8B867E")
            LINE = Color.parseColor("#D6D1C8")
        } else {
            BG = Color.parseColor("#0C0C0C")
            SURFACE = Color.parseColor("#1A1A1A")
            TEXT = Color.parseColor("#F2F2F2")
            MUTED = Color.parseColor("#8A8A8A")
            LINE = Color.parseColor("#333333")
        }
        ambient = BG
    }

    private fun dlg(): AlertDialog.Builder = AlertDialog.Builder(
        this,
        if (light) androidx.appcompat.R.style.Theme_AppCompat_Light_Dialog_Alert
        else androidx.appcompat.R.style.Theme_AppCompat_Dialog_Alert
    )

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
                MotionEvent.ACTION_DOWN -> scaleTo(view, 0.94f)
                MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL -> scaleTo(view, 1f)
            }
            false
        }
    }

    private fun pop(v: View) {
        v.animate().scaleX(1.15f).scaleY(1.15f).setDuration(110).withEndAction {
            v.animate().scaleX(1f).scaleY(1f).setDuration(200)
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
        if (b == null) return BG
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
        if (light) {
            hsv[1] = (hsv[1] * 0.35f).coerceIn(0f, 0.22f)
            hsv[2] = 0.94f
        } else {
            hsv[1] = (hsv[1] * 0.5f).coerceIn(0f, 0.4f)
            hsv[2] = hsv[2].coerceIn(0.10f, 0.20f)
        }
        return Color.HSVToColor(hsv)
    }

    // ---------- pickers and service ----------

    private val notifPerm = registerForActivityResult(
        ActivityResultContracts.RequestPermission()
    ) { }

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
                    v.setPadding(0, dp(24), 0, dp(6))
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
                    val liked = favs.contains(row.uri)
                    h.boundUri = row.uri
                    h.thumb.box.background = rounded(SURFACE, 10)
                    h.thumb.icon.type = Ico.NOTE
                    h.thumb.icon.color = if (isCur) TEXT else MUTED
                    val cached = Art.get(row.uri)
                    h.thumb.show(cached)
                    if (cached == null && !Art.has(row.uri)) {
                        Art.load(this@MainActivity, row.uri) { b ->
                            if (b != null && h.boundUri == row.uri) h.thumb.show(b)
                        }
                    }
                    h.title.text = row.title
                    h.title.setTextColor(TEXT)
                    h.title.typeface = if (isCur) MEDIUM else REGULAR
                    val showSub = isCur || row.sub.isNotEmpty()
                    h.sub.visibility = if (showSub) View.VISIBLE else View.GONE
                    h.sub.text = if (isCur) {
                        if (svc?.isPlaying == true) "Playing" else "Paused"
                    } else row.sub
                    h.heart.visibility = View.VISIBLE
                    h.heart.filled = liked
                    h.heart.color = if (liked) TEXT else MUTED
                    h.more.visibility = View.VISIBLE
                    h.more.color = MUTED
                    h.heart.setOnClickListener {
                        val now = !favs.contains(row.uri)
                        if (now) favs.add(row.uri) else favs.remove(row.uri)
                        saveFavs()
                        h.heart.filled = now
                        h.heart.color = if (now) TEXT else MUTED
                        pop(h.heart)
                        updateHearts()
                        if (tab == T_FAVS && !now) handler.postDelayed({ rebuild(false) }, 250)
                    }
                    h.more.setOnClickListener { showSongMenu(row) }
                }
                K_PLAYLIST -> {
                    h.boundUri = null
                    h.thumb.show(null)
                    h.thumb.box.background = rounded(SURFACE, 10)
                    h.thumb.icon.type = Ico.LIST
                    h.thumb.icon.color = MUTED
                    h.title.text = row.title
                    h.title.setTextColor(TEXT)
                    h.title.typeface = REGULAR
                    h.sub.visibility = View.VISIBLE
                    h.sub.text = row.sub
                    h.heart.visibility = View.GONE
                    h.more.visibility = View.VISIBLE
                    h.more.color = MUTED
                    h.more.setOnClickListener { showPlaylistMenu(row.title) }
                }
                else -> {
                    h.boundUri = null
                    h.thumb.show(null)
                    h.thumb.box.background = rounded(TEXT, 10)
                    h.thumb.icon.type = Ico.PLUS
                    h.thumb.icon.color = BG
                    h.title.text = row.title
                    h.title.setTextColor(TEXT)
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

    private fun makeThumb(radius: Int, iconDp: Int, lp: ViewGroup.LayoutParams): Thumb {
        val ic = Ico(this, Ico.NOTE)
        ic.color = MUTED
        ic.sw = 1.3f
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
            addView(ic, FrameLayout.LayoutParams(dp(iconDp), dp(iconDp), Gravity.CENTER))
            addView(iv, FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT))
            layoutParams = lp
        }
        return Thumb(box, ic, iv)
    }

    private fun makeRow(): View {
        val th = makeThumb(10, 22, LinearLayout.LayoutParams(dp(52), dp(52)))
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
        val heart = Ico(this, Ico.HEART)
        heart.setPadding(dp(10), dp(10), dp(10), dp(10))
        heart.layoutParams = LinearLayout.LayoutParams(dp(42), dp(42))
        val more = Ico(this, Ico.MORE)
        more.color = MUTED
        more.setPadding(dp(10), dp(10), dp(10), dp(10))
        more.layoutParams = LinearLayout.LayoutParams(dp(38), dp(42))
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
        setTextColor(TEXT)
        textSize = 13f
        typeface = REGULAR
        gravity = Gravity.CENTER
        setPadding(dp(16), dp(8), dp(16), dp(8))
        background = rounded(SURFACE, 20)
        setOnClickListener { onClick() }
        pressable(this)
    }

    private fun icon(type: Int, size: Int, pad: Int, col: Int, onClick: () -> Unit): Ico {
        val ic = Ico(this, type)
        ic.color = col
        ic.setPadding(dp(pad), dp(pad), dp(pad), dp(pad))
        ic.layoutParams = LinearLayout.LayoutParams(dp(size), dp(size))
        ic.setOnClickListener { onClick() }
        pressable(ic)
        return ic
    }

    private fun circleBtn(glyph: Int, onClick: () -> Unit): Pair<FrameLayout, Ico> {
        val ic = Ico(this, Ico.PLAY)
        ic.color = BG
        val f = FrameLayout(this)
        f.background = GradientDrawable().apply {
            shape = GradientDrawable.OVAL
            setColor(TEXT)
        }
        f.addView(ic, FrameLayout.LayoutParams(dp(glyph), dp(glyph), Gravity.CENTER))
        f.setOnClickListener { onClick() }
        pressable(f)
        return Pair(f, ic)
    }

    private fun cell(v: View, w: Int, h: Int): FrameLayout {
        val f = FrameLayout(this)
        f.layoutParams = LinearLayout.LayoutParams(0, dp(76), 1f)
        f.addView(v, FrameLayout.LayoutParams(dp(w), dp(h), Gravity.CENTER))
        return f
    }

    private fun heartTap(v: Ico) {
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
        val close = icon(Ico.DOWN, 48, 12, TEXT) { closeNp() }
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
            addView(close)
            addView(head, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f))
            addView(View(context), LinearLayout.LayoutParams(dp(48), 1))
        }

        val dm = resources.displayMetrics
        val side = minOf(dm.widthPixels - dp(72), (dm.heightPixels * 0.40f).toInt())
        npThumb = makeThumb(16, 56, FrameLayout.LayoutParams(side, side, Gravity.CENTER))
        npThumb.icon.sw = 1f
        npThumb.box.scaleX = 0.94f
        npThumb.box.scaleY = 0.94f
        val artArea = FrameLayout(this)
        artArea.addView(npThumb.box)

        npTitle = TextView(this).apply {
            text = "No song selected"
            setTextColor(TEXT)
            textSize = 22f
            typeface = MEDIUM
            isSingleLine = true
            ellipsize = TextUtils.TruncateAt.END
        }
        npSub = TextView(this).apply {
            setTextColor(MUTED)
            textSize = 13f
            typeface = LIGHT_FONT
            isSingleLine = true
        }
        val titleCol = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            addView(npTitle)
            addView(npSub)
        }
        npHeart = Ico(this, Ico.HEART)
        npHeart.color = MUTED
        npHeart.setPadding(dp(12), dp(12), dp(12), dp(12))
        npHeart.setOnClickListener { heartTap(npHeart) }
        val titleRow = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            addView(titleCol, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f))
            addView(npHeart, LinearLayout.LayoutParams(dp(48), dp(48)))
        }

        npNow = TextView(this).apply { text = "0:00"; setTextColor(MUTED); textSize = 11f }
        npTotal = TextView(this).apply { text = "0:00"; setTextColor(MUTED); textSize = 11f }
        npSeek = SeekBar(this).apply {
            max = 1
            progressTintList = ColorStateList.valueOf(TEXT)
            progressBackgroundTintList = ColorStateList.valueOf(LINE)
            thumbTintList = ColorStateList.valueOf(TEXT)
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

        val pb = circleBtn(26) { svc?.toggle() }
        npPlayBtn = pb.first
        npPlayIco = pb.second
        npShuffle = icon(Ico.SHUFFLE, 44, 10, MUTED) {
            svc?.let { it.shuffle = !it.shuffle }
            refresh()
        }
        npRepeat = icon(Ico.REPEAT, 44, 10, MUTED) {
            svc?.let { it.repeat = (it.repeat + 1) % 3 }
            refresh()
        }
        val controls = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            addView(cell(npShuffle, 44, 44))
            addView(cell(icon(Ico.PREV, 52, 12, TEXT) { svc?.prev() }, 52, 52))
            addView(cell(npPlayBtn, 68, 68))
            addView(cell(icon(Ico.NEXT, 52, 12, TEXT) { svc?.next() }, 52, 52))
            addView(cell(npRepeat, 44, 44))
        }

        return LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(28), dp(8), dp(28), dp(12))
            visibility = View.GONE
            isClickable = true
            addView(topRow)
            addView(artArea, LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f))
            addView(titleRow, LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT
            ).apply { topMargin = dp(8) })
            addView(seekRow, LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT
            ).apply { topMargin = dp(12) })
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
    }

    private fun closeNp() {
        if (!npOpen) return
        npOpen = false
        updateBack()
        np.animate().translationY(rootFrame.height.toFloat()).setDuration(340)
            .setInterpolator(DecelerateInterpolator(1.2f))
            .withEndAction { if (!npOpen) np.visibility = View.GONE }.start()
    }

    // ---------- onCreate ----------

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        applyTheme()
        window.navigationBarColor = BG
        onBackPressedDispatcher.addCallback(this, backCb)
        loadData()

        root = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(20), dp(16), dp(20), dp(12))
        }

        backIco = icon(Ico.BACK, 40, 8, TEXT) {
            openList = null
            rebuild()
        }
        backIco.visibility = View.GONE

        libTitle = TextView(this).apply {
            text = "Library"
            setTextColor(TEXT)
            textSize = 30f
            typeface = LIGHT_FONT
            letterSpacing = 0.02f
            isSingleLine = true
            ellipsize = TextUtils.TruncateAt.END
        }
        val header = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            setPadding(0, dp(8), 0, dp(14))
        }
        header.addView(backIco)
        header.addView(libTitle, LinearLayout.LayoutParams(
            0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f))
        header.addView(chip("Folder") { folderPicker.launch(null) },
            LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT
            ).apply { rightMargin = dp(4) })
        header.addView(icon(Ico.MORE, 40, 10, TEXT) { showMenu() })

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
            setTextColor(TEXT)
            textSize = 14f
            inputType = InputType.TYPE_CLASS_TEXT
            isSingleLine = true
            background = rounded(SURFACE, 12)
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
            typeface = LIGHT_FONT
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
        miniThumb = makeThumb(10, 20, LinearLayout.LayoutParams(dp(44), dp(44)))
        miniTitle = TextView(this).apply {
            text = "No song selected"
            setTextColor(TEXT)
            textSize = 15f
            typeface = MEDIUM
            isSingleLine = true
            ellipsize = TextUtils.TruncateAt.END
        }
        miniSub = TextView(this).apply {
            setTextColor(MUTED)
            textSize = 12f
            typeface = LIGHT_FONT
        }
        val miniCol = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            addView(miniTitle)
            addView(miniSub)
        }
        val mp = circleBtn(16) { svc?.toggle() }
        miniPlayBtn = mp.first
        miniPlayIco = mp.second
        val miniRow = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            setPadding(dp(12), dp(10), dp(8), dp(6))
            addView(miniThumb.box)
            addView(miniCol, LinearLayout.LayoutParams(
                0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f
            ).apply { leftMargin = dp(12) })
            addView(icon(Ico.PREV, 40, 11, TEXT) { svc?.prev() })
            addView(miniPlayBtn, LinearLayout.LayoutParams(dp(40), dp(40)).apply {
                leftMargin = dp(2); rightMargin = dp(2)
            })
            addView(icon(Ico.NEXT, 40, 11, TEXT) { svc?.next() })
        }
        miniProgress = ProgressBar(this, null, android.R.attr.progressBarStyleHorizontal).apply {
            max = 1
            progressTintList = ColorStateList.valueOf(TEXT)
            progressBackgroundTintList = ColorStateList.valueOf(LINE)
        }
        bar = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            background = rounded(SURFACE, 16)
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
        applyAmbient(BG)

        val wc = WindowCompat.getInsetsController(window, window.decorView)
        wc?.isAppearanceLightStatusBars = light
        wc?.isAppearanceLightNavigationBars = light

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
    }

    override fun onPause() {
        handler.removeCallbacks(ticker)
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

        val inList = tab == T_LISTS && ol != null
        libTitle.text = if (inList) ol else "Library"
        backIco.visibility = if (inList) View.VISIBLE else View.GONE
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
            pills[i].background = rounded(if (i == tab) TEXT else SURFACE, 20)
            pills[i].setTextColor(if (i == tab) BG else TEXT)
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
        val liked = u != null && favs.contains(u)
        npHeart.filled = liked
        npHeart.color = if (liked) TEXT else MUTED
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
            setAmbient(BG)
            return
        }
        val cached = Art.get(cu)
        if (cached != null) {
            applyArt(cached)
        } else {
            miniThumb.show(null)
            npThumb.show(null)
            setAmbient(BG)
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
        miniPlayIco.type = if (playing) Ico.PAUSE else Ico.PLAY
        npPlayIco.type = if (playing) Ico.PAUSE else Ico.PLAY
        if (lastPlaying != null && lastPlaying != playing) {
            pop(miniPlayBtn)
            pop(npPlayBtn)
        }
        if (lastPlaying != playing) {
            val target = if (playing) 1f else 0.94f
            npThumb.box.animate().scaleX(target).scaleY(target).setDuration(500)
                .setInterpolator(DecelerateInterpolator(1.5f)).start()
        }
        lastPlaying = playing

        val sh = s?.shuffle == true
        npShuffle.color = if (sh) TEXT else MUTED
        npShuffle.dot = sh
        val r = s?.repeat ?: 0
        npRepeat.color = if (r != 0) TEXT else MUTED
        npRepeat.dot = r != 0
        npRepeat.one = r == 2

        updateHearts()
        adapter.notifyDataSetChanged()
    }

    // ---------- dialogs ----------

    private fun showMenu() {
        val items = arrayOf(
            "Sleep timer",
            if (light) "Switch to dark theme" else "Switch to light theme"
        )
        dlg().setItems(items) { _, which ->
            if (which == 0) {
                showSleep()
            } else {
                settings.edit().putBoolean("light", !light).apply()
                recreate()
            }
        }.show()
    }

    private fun showSongMenu(r: Row) {
        val ol = openList
        if (tab == T_LISTS && ol != null) {
            dlg()
                .setTitle(r.title)
                .setItems(arrayOf("Remove from playlist")) { _, _ ->
                    playlists[ol]?.remove(r.uri)
                    savePlaylists()
                    rebuild(false)
                }
                .show()
        } else {
            dlg()
                .setTitle(r.title)
                .setItems(arrayOf("Add to playlist")) { _, _ -> chooseAdd(r.uri) }
                .show()
        }
    }

    private fun chooseAdd(uri: String) {
        val names = playlists.keys.toList()
        val items = (names + "New playlist").toTypedArray()
        dlg()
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
        dlg()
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
        dlg()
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
        dlg()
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
        dlg()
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
        ambAnim?.cancel()
        svc?.onChange = null
        unbindService(conn)
        super.onDestroy()
    }
}
