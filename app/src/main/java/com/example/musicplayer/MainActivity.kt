package com.example.musicplayer

import android.Manifest
import android.content.ComponentName
import android.content.Intent
import android.content.ServiceConnection
import android.content.pm.PackageManager
import android.content.res.ColorStateList
import android.graphics.Color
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
import android.view.View
import android.view.ViewGroup
import android.widget.*
import androidx.activity.result.contract.ActivityResultContracts
import androidx.appcompat.app.AlertDialog
import androidx.appcompat.app.AppCompatActivity
import org.json.JSONArray

class MainActivity : AppCompatActivity() {

    private val GREEN = Color.parseColor("#1DB954")
    private val BG = Color.parseColor("#121212")
    private val CARD = Color.parseColor("#282828")
    private val GRAY = Color.parseColor("#B3B3B3")

    private var svc: PlaybackService? = null
    private val display = ArrayList<String>()
    private val visible = ArrayList<Int>()
    private var query = ""
    private var dragging = false
    private val handler = Handler(Looper.getMainLooper())

    private lateinit var adapter: ArrayAdapter<String>
    private lateinit var titleView: TextView
    private lateinit var playBtn: ImageButton
    private lateinit var seek: SeekBar
    private lateinit var timeNow: TextView
    private lateinit var timeTotal: TextView
    private lateinit var shuffleBtn: TextView
    private lateinit var repeatBtn: TextView

    private val prefs by lazy { getSharedPreferences("playlists", MODE_PRIVATE) }
    private val settings by lazy { getSharedPreferences("settings", MODE_PRIVATE) }

    private fun dp(x: Int) = (x * resources.displayMetrics.density).toInt()

    private fun rounded(color: Int, radius: Int) = GradientDrawable().apply {
        setColor(color)
        cornerRadius = dp(radius).toFloat()
    }

    private fun fmt(ms: Int): String {
        val s = ms / 1000
        return (s / 60).toString() + ":" + (s % 60).toString().padStart(2, '0')
    }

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
            if (s.uris.isEmpty()) {
                val saved = settings.getString("folder", null)
                if (saved != null) loadFolder(Uri.parse(saved))
            }
            refresh()
        }

        override fun onServiceDisconnected(n: ComponentName) {
            svc = null
        }
    }

    private val ticker = object : Runnable {
        override fun run() {
            val s = svc
            if (s != null && !dragging) {
                val d = s.duration
                val p = s.position
                seek.max = if (d > 0) d else 1
                seek.progress = p
                timeNow.text = fmt(p)
                timeTotal.text = fmt(d)
            }
            handler.postDelayed(this, 500)
        }
    }

    private fun chip(label: String, onClick: () -> Unit) = TextView(this).apply {
        text = label
        setTextColor(Color.WHITE)
        textSize = 14f
        gravity = Gravity.CENTER
        setPadding(dp(16), dp(8), dp(16), dp(8))
        background = rounded(CARD, 20)
        setOnClickListener { onClick() }
    }

    private fun iconBtn(res: Int, size: Int, onClick: () -> Unit) = ImageButton(this).apply {
        setImageResource(res)
        setColorFilter(Color.WHITE)
        setBackgroundColor(Color.TRANSPARENT)
        scaleType = ImageView.ScaleType.CENTER_INSIDE
        setPadding(dp(8), dp(8), dp(8), dp(8))
        layoutParams = LinearLayout.LayoutParams(dp(size), dp(size))
        setOnClickListener { onClick() }
    }

    private fun smallLabel(label: String, onClick: () -> Unit) = TextView(this).apply {
        text = label
        textSize = 12f
        gravity = Gravity.CENTER
        setTextColor(GRAY)
        setPadding(0, dp(8), 0, dp(8))
        layoutParams = LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f)
        setOnClickListener { onClick() }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        window.statusBarColor = BG
        window.navigationBarColor = BG

        val root = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setBackgroundColor(BG)
            setPadding(dp(16), dp(16), dp(16), dp(12))
            fitsSystemWindows = true
        }

        val header = TextView(this).apply {
            text = "Your Library"
            setTextColor(Color.WHITE)
            textSize = 28f
            typeface = Typeface.DEFAULT_BOLD
            setPadding(0, dp(8), 0, dp(12))
        }

        val chips = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL }
        val cp = LinearLayout.LayoutParams(
            ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT
        ).apply { rightMargin = dp(8) }
        chips.addView(chip("Folder") { folderPicker.launch(null) }, cp)
        chips.addView(chip("Save list") { savePlaylist() }, cp)
        chips.addView(chip("Playlists") { showPlaylists() }, cp)
        chips.addView(chip("Sleep") { showSleep() }, cp)
        val chipScroll = HorizontalScrollView(this).apply {
            isHorizontalScrollBarEnabled = false
            addView(chips)
        }

        val searchBox = EditText(this).apply {
            hint = "Search songs"
            setHintTextColor(GRAY)
            setTextColor(Color.WHITE)
            textSize = 14f
            inputType = InputType.TYPE_CLASS_TEXT
            isSingleLine = true
            background = rounded(CARD, 8)
            setPadding(dp(14), dp(10), dp(14), dp(10))
            addTextChangedListener(object : TextWatcher {
                override fun beforeTextChanged(s: CharSequence?, a: Int, b: Int, c: Int) {}
                override fun onTextChanged(s: CharSequence?, a: Int, b: Int, c: Int) {}
                override fun afterTextChanged(s: Editable?) {
                    query = s?.toString()?.trim() ?: ""
                    refresh()
                }
            })
        }

        adapter = object : ArrayAdapter<String>(
            this, android.R.layout.simple_list_item_1, display
        ) {
            override fun getView(position: Int, convertView: View?, parent: ViewGroup): View {
                val row = (convertView as? LinearLayout) ?: LinearLayout(context).apply {
                    orientation = LinearLayout.HORIZONTAL
                    gravity = Gravity.CENTER_VERTICAL
                    setPadding(0, dp(8), 0, dp(8))
                    addView(TextView(context).apply {
                        text = "♪"
                        textSize = 20f
                        gravity = Gravity.CENTER
                        setTextColor(GRAY)
                        background = rounded(CARD, 6)
                        layoutParams = LinearLayout.LayoutParams(dp(52), dp(52))
                    })
                    addView(TextView(context).apply {
                        textSize = 16f
                        isSingleLine = true
                        ellipsize = TextUtils.TruncateAt.END
                        layoutParams = LinearLayout.LayoutParams(
                            0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f
                        ).apply { leftMargin = dp(12) }
                    })
                }
                val tv = row.getChildAt(1) as TextView
                val current = visible.getOrNull(position) == (svc?.index ?: -1)
                tv.text = getItem(position)
                tv.setTextColor(if (current) GREEN else Color.WHITE)
                tv.typeface = if (current) Typeface.DEFAULT_BOLD else Typeface.DEFAULT
                return row
            }
        }
        val listView = ListView(this).apply {
            adapter = this@MainActivity.adapter
            divider = null
            dividerHeight = 0
            setSelector(android.R.color.transparent)
            setOnItemClickListener { _, _, pos, _ ->
                val q = visible.getOrNull(pos)
                if (q != null) svc?.play(q)
            }
        }

        // Player bar
        val label = TextView(this).apply {
            text = "Now playing"
            setTextColor(GRAY)
            textSize = 12f
        }
        titleView = TextView(this).apply {
            text = "No song selected"
            setTextColor(Color.WHITE)
            textSize = 15f
            typeface = Typeface.DEFAULT_BOLD
            isSingleLine = true
            ellipsize = TextUtils.TruncateAt.END
        }

        timeNow = TextView(this).apply {
            text = "0:00"; setTextColor(GRAY); textSize = 11f
        }
        timeTotal = TextView(this).apply {
            text = "0:00"; setTextColor(GRAY); textSize = 11f
        }
        seek = SeekBar(this).apply {
            max = 1
            progressTintList = ColorStateList.valueOf(GREEN)
            thumbTintList = ColorStateList.valueOf(Color.WHITE)
            setOnSeekBarChangeListener(object : SeekBar.OnSeekBarChangeListener {
                override fun onProgressChanged(sb: SeekBar?, p: Int, fromUser: Boolean) {
                    if (fromUser) timeNow.text = fmt(p)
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
            addView(timeNow)
            addView(seek, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f))
            addView(timeTotal)
        }

        playBtn = ImageButton(this).apply {
            setImageResource(android.R.drawable.ic_media_play)
            setColorFilter(Color.BLACK)
            background = GradientDrawable().apply {
                shape = GradientDrawable.OVAL
                setColor(Color.WHITE)
            }
            scaleType = ImageView.ScaleType.CENTER_INSIDE
            setPadding(dp(10), dp(10), dp(10), dp(10))
            layoutParams = LinearLayout.LayoutParams(dp(48), dp(48)).apply {
                leftMargin = dp(4); rightMargin = dp(4)
            }
            setOnClickListener { svc?.toggle() }
        }
        shuffleBtn = smallLabel("Shuffle") {
            svc?.let { it.shuffle = !it.shuffle }
            refresh()
        }
        repeatBtn = smallLabel("Repeat") {
            svc?.let { it.repeat = (it.repeat + 1) % 3 }
            refresh()
        }
        val controls = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            addView(shuffleBtn)
            addView(iconBtn(android.R.drawable.ic_media_previous, 44) { svc?.prev() })
            addView(playBtn)
            addView(iconBtn(android.R.drawable.ic_media_next, 44) { svc?.next() })
            addView(repeatBtn)
        }

        val bar = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            background = rounded(CARD, 12)
            setPadding(dp(16), dp(10), dp(16), dp(6))
            addView(label)
            addView(titleView)
            addView(seekRow)
            addView(controls)
        }

        root.addView(header)
        root.addView(chipScroll)
        root.addView(searchBox, LinearLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT
        ).apply { topMargin = dp(12) })
        root.addView(listView, LinearLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f
        ).apply { topMargin = dp(8); bottomMargin = dp(8) })
        root.addView(bar)
        setContentView(root)

        if (Build.VERSION.SDK_INT >= 33 &&
            checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED
        ) {
            notifPerm.launch(Manifest.permission.POST_NOTIFICATIONS)
        }

        val i = Intent(this, PlaybackService::class.java)
        startService(i)
        bindService(i, conn, BIND_AUTO_CREATE)
    }

    override fun onResume() {
        super.onResume()
        handler.post(ticker)
    }

    override fun onPause() {
        handler.removeCallbacks(ticker)
        super.onPause()
    }

    private fun scan(tree: Uri, docId: String, out: ArrayList<Pair<String, Uri>>, depth: Int) {
        val dirs = ArrayList<String>()
        val children = DocumentsContract.buildChildDocumentsUriUsingTree(tree, docId)
        contentResolver.query(
            children,
            arrayOf(
                DocumentsContract.Document.COLUMN_DOCUMENT_ID,
                DocumentsContract.Document.COLUMN_DISPLAY_NAME,
                DocumentsContract.Document.COLUMN_MIME_TYPE
            ),
            null, null, null
        )?.use { c ->
            while (c.moveToNext()) {
                val id = c.getString(0)
                val name = c.getString(1) ?: continue
                val mime = c.getString(2) ?: ""
                if (mime == DocumentsContract.Document.MIME_TYPE_DIR) {
                    dirs.add(id)
                } else {
                    val ext = name.substringAfterLast('.', "").lowercase()
                    if (mime.startsWith("audio/") ||
                        ext in listOf("mp3", "m4a", "wav", "ogg", "flac", "aac", "opus")
                    ) {
                        out.add(Pair(name, DocumentsContract.buildDocumentUriUsingTree(tree, id)))
                    }
                }
            }
        }
        if (depth < 4) {
            for (d in dirs) scan(tree, d, out, depth + 1)
        }
    }

    private fun loadFolder(tree: Uri) {
        val found = ArrayList<Pair<String, Uri>>()
        try {
            scan(tree, DocumentsContract.getTreeDocumentId(tree), found, 0)
        } catch (e: Exception) {
            Toast.makeText(this, "Cannot read folder", Toast.LENGTH_SHORT).show()
        }
        found.sortBy { it.first.lowercase() }
        if (found.isEmpty()) {
            Toast.makeText(this, "No songs found in folder", Toast.LENGTH_SHORT).show()
        }
        svc?.setQueue(found.map { it.second }, found.map { it.first })
        refresh()
    }

    private fun refresh() {
        val s = svc
        val idx = s?.index ?: -1
        val names: List<String> = s?.names ?: emptyList()
        titleView.text = if (idx >= 0 && idx < names.size) names[idx] else "No song selected"
        playBtn.setImageResource(
            if (s?.isPlaying == true) android.R.drawable.ic_media_pause
            else android.R.drawable.ic_media_play
        )
        shuffleBtn.setTextColor(if (s?.shuffle == true) GREEN else GRAY)
        val r = s?.repeat ?: 0
        repeatBtn.text = when (r) { 1 -> "Repeat all"; 2 -> "Repeat 1"; else -> "Repeat" }
        repeatBtn.setTextColor(if (r != 0) GREEN else GRAY)

        visible.clear()
        display.clear()
        for (i in names.indices) {
            if (query.isEmpty() || names[i].contains(query, ignoreCase = true)) {
                visible.add(i)
                display.add(names[i])
            }
        }
        adapter.notifyDataSetChanged()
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

    private fun getName(u: Uri): String {
        try {
            contentResolver.query(u, null, null, null, null)?.use { c ->
                val col = c.getColumnIndex(OpenableColumns.DISPLAY_NAME)
                if (col >= 0 && c.moveToFirst()) return c.getString(col)
            }
        } catch (e: Exception) { }
        return u.lastPathSegment ?: "Unknown"
    }

    private fun savePlaylist() {
        val s = svc ?: return
        if (s.uris.isEmpty()) {
            Toast.makeText(this, "Queue is empty", Toast.LENGTH_SHORT).show()
            return
        }
        val input = EditText(this).apply { hint = "Playlist name" }
        AlertDialog.Builder(this)
            .setTitle("Save queue as playlist")
            .setView(input)
            .setPositiveButton("Save") { _, _ ->
                val name = input.text.toString().trim()
                if (name.isEmpty()) {
                    Toast.makeText(this, "Enter a name", Toast.LENGTH_SHORT).show()
                } else {
                    val arr = JSONArray()
                    for (u in s.uris) arr.put(u.toString())
                    prefs.edit().putString(name, arr.toString()).apply()
                    Toast.makeText(this, "Saved", Toast.LENGTH_SHORT).show()
                }
            }
            .setNegativeButton("Cancel", null)
            .show()
    }

    private fun showPlaylists() {
        val keys = prefs.all.keys.sorted()
        if (keys.isEmpty()) {
            Toast.makeText(this, "No playlists saved", Toast.LENGTH_SHORT).show()
            return
        }
        val dialog = AlertDialog.Builder(this)
            .setTitle("Tap to load, long-press to delete")
            .setItems(keys.toTypedArray()) { _, which -> loadPlaylist(keys[which]) }
            .setNegativeButton("Close", null)
            .create()
        dialog.show()
        dialog.listView.setOnItemLongClickListener { _, _, pos, _ ->
            prefs.edit().remove(keys[pos]).apply()
            dialog.dismiss()
            Toast.makeText(this, "Deleted", Toast.LENGTH_SHORT).show()
            true
        }
    }

    private fun loadPlaylist(name: String) {
        val json = prefs.getString(name, null) ?: return
        val arr = JSONArray(json)
        val u = ArrayList<Uri>()
        val n = ArrayList<String>()
        for (i in 0 until arr.length()) {
            val uri = Uri.parse(arr.getString(i))
            u.add(uri)
            n.add(getName(uri))
        }
        svc?.setQueue(u, n)
        if (u.isNotEmpty()) svc?.play(0)
    }

    override fun onDestroy() {
        svc?.onChange = null
        unbindService(conn)
        super.onDestroy()
    }
}
