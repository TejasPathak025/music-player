package com.example.musicplayer

import android.content.Intent
import android.graphics.Color
import android.media.MediaPlayer
import android.net.Uri
import android.os.Bundle
import android.provider.DocumentsContract
import android.provider.OpenableColumns
import android.view.View
import android.view.ViewGroup
import android.widget.*
import androidx.activity.result.contract.ActivityResultContracts
import androidx.appcompat.app.AlertDialog
import androidx.appcompat.app.AppCompatActivity
import org.json.JSONArray

class MainActivity : AppCompatActivity() {

    private val uris = ArrayList<Uri>()
    private val names = ArrayList<String>()
    private val display = ArrayList<String>()
    private var index = -1
    private var player: MediaPlayer? = null

    private lateinit var adapter: ArrayAdapter<String>
    private lateinit var titleView: TextView
    private lateinit var playBtn: Button

    private val prefs by lazy { getSharedPreferences("playlists", MODE_PRIVATE) }
    private val settings by lazy { getSharedPreferences("settings", MODE_PRIVATE) }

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

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)

        val root = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setBackgroundColor(Color.parseColor("#121212"))
            setPadding(32, 32, 32, 32)
            fitsSystemWindows = true
        }

        titleView = TextView(this).apply {
            text = "No song selected"
            setTextColor(Color.WHITE)
            textSize = 18f
            setPadding(0, 16, 0, 16)
        }

        val folderBtn = Button(this).apply {
            text = "Folder"
            setOnClickListener { folderPicker.launch(null) }
        }
        val saveBtn = Button(this).apply {
            text = "Save list"
            setOnClickListener { savePlaylist() }
        }
        val listsBtn = Button(this).apply {
            text = "Playlists"
            setOnClickListener { showPlaylists() }
        }

        val prevBtn = Button(this).apply {
            text = "Prev"
            setOnClickListener { if (index > 0) play(index - 1) }
        }
        playBtn = Button(this).apply {
            text = "Play"
            setOnClickListener { togglePlay() }
        }
        val nextBtn = Button(this).apply {
            text = "Next"
            setOnClickListener { if (index + 1 < uris.size) play(index + 1) }
        }

        val w = LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f)

        val topRow = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL }
        topRow.addView(folderBtn, w)
        topRow.addView(saveBtn, w)
        topRow.addView(listsBtn, w)

        val controls = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL }
        controls.addView(prevBtn, w)
        controls.addView(playBtn, w)
        controls.addView(nextBtn, w)

        adapter = object : ArrayAdapter<String>(
            this, android.R.layout.simple_list_item_1, display
        ) {
            override fun getView(position: Int, convertView: View?, parent: ViewGroup): View {
                val v = super.getView(position, convertView, parent) as TextView
                v.setTextColor(if (position == index) Color.parseColor("#4FC3F7") else Color.WHITE)
                return v
            }
        }
        val listView = ListView(this).apply {
            adapter = this@MainActivity.adapter
            setOnItemClickListener { _, _, pos, _ -> play(pos) }
        }

        root.addView(topRow)
        root.addView(titleView)
        root.addView(controls)
        root.addView(listView, LinearLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f))
        setContentView(root)

        // Auto-load the saved folder on start
        val saved = settings.getString("folder", null)
        if (saved != null) loadFolder(Uri.parse(saved))
    }

    private fun loadFolder(tree: Uri) {
        player?.release()
        player = null
        uris.clear()
        names.clear()
        index = -1
        playBtn.text = "Play"

        val found = ArrayList<Pair<String, Uri>>()
        try {
            val children = DocumentsContract.buildChildDocumentsUriUsingTree(
                tree, DocumentsContract.getTreeDocumentId(tree)
            )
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
                    val ext = name.substringAfterLast('.', "").lowercase()
                    if (mime.startsWith("audio/") ||
                        ext in listOf("mp3", "m4a", "wav", "ogg", "flac", "aac", "opus")
                    ) {
                        found.add(Pair(name, DocumentsContract.buildDocumentUriUsingTree(tree, id)))
                    }
                }
            }
        } catch (e: Exception) {
            Toast.makeText(this, "Cannot read folder", Toast.LENGTH_SHORT).show()
        }

        found.sortBy { it.first.lowercase() }
        for (p in found) {
            names.add(p.first)
            uris.add(p.second)
        }
        if (found.isEmpty()) {
            Toast.makeText(this, "No songs found in folder", Toast.LENGTH_SHORT).show()
        }
        refresh()
    }

    private fun play(i: Int) {
        if (i < 0 || i >= uris.size) return
        player?.release()
        player = null
        index = i
        try {
            player = MediaPlayer().apply {
                setDataSource(this@MainActivity, uris[i])
                setOnCompletionListener {
                    if (index + 1 < uris.size) play(index + 1) else playBtn.text = "Play"
                }
                prepare()
                start()
            }
            playBtn.text = "Pause"
        } catch (e: Exception) {
            Toast.makeText(this, "Cannot play this file", Toast.LENGTH_SHORT).show()
            playBtn.text = "Play"
        }
        refresh()
    }

    private fun togglePlay() {
        val p = player
        if (p == null) {
            if (uris.isNotEmpty()) play(0)
            return
        }
        if (p.isPlaying) {
            p.pause()
            playBtn.text = "Play"
        } else {
            p.start()
            playBtn.text = "Pause"
        }
    }

    private fun refresh() {
        titleView.text = if (index >= 0) names[index] else "No song selected"
        display.clear()
        for (i in names.indices) {
            display.add(if (i == index) "▶ " + names[i] else names[i])
        }
        adapter.notifyDataSetChanged()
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
        if (uris.isEmpty()) {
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
                    for (u in uris) arr.put(u.toString())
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
        player?.release()
        player = null
        uris.clear()
        names.clear()
        index = -1
        for (i in 0 until arr.length()) {
            val u = Uri.parse(arr.getString(i))
            uris.add(u)
            names.add(getName(u))
        }
        playBtn.text = "Play"
        if (uris.isEmpty()) refresh() else play(0)
    }

    override fun onDestroy() {
        player?.release()
        super.onDestroy()
    }
}
