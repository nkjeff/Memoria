package com.nkjeff.memoria

import android.Manifest
import android.app.Activity
import android.app.AlertDialog
import android.bluetooth.BluetoothAdapter
import android.bluetooth.BluetoothDevice
import android.bluetooth.BluetoothManager
import android.bluetooth.BluetoothServerSocket
import android.bluetooth.BluetoothSocket
import android.content.Context
import android.content.pm.PackageManager
import android.os.Build
import android.os.Bundle
import android.view.Gravity
import android.view.View
import android.widget.*
import org.json.JSONArray
import org.json.JSONObject
import java.io.BufferedReader
import java.io.InputStreamReader
import java.io.PrintWriter
import java.util.UUID
import kotlin.concurrent.thread

class MainActivity : Activity() {
    private val prefs by lazy { getSharedPreferences("memoria", Context.MODE_PRIVATE) }
    private val notes = linkedMapOf<String, JSONObject>()
    private lateinit var list: LinearLayout
    private lateinit var status: TextView
    private val serviceId = UUID.fromString("8e7f3d20-4a1b-4d2e-9c61-6c6a9d3f1010")
    private val adapter: BluetoothAdapter? by lazy {
        (getSystemService(BLUETOOTH_SERVICE) as BluetoothManager).adapter
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        window.decorView.setBackgroundColor(0xFF000000.toInt())
        loadNotes()
        buildUi()
        ensureBluetoothPermission()
    }

    private fun buildUi() {
        val root = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(24, 28, 24, 16)
            setBackgroundColor(0xFF000000.toInt())
        }
        val title = TextView(this).apply {
            text = "Memoria"
            textSize = 28f
            setTextColor(0xFFFFFFFF.toInt())
        }
        status = TextView(this).apply {
            text = "笔记保存在本机 · 蓝牙同步需先配对"
            textSize = 13f
            setTextColor(0xFFAAAAAA.toInt())
            setPadding(0, 8, 0, 18)
        }
        root.addView(title)
        root.addView(status)
        val actions = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL }
        actions.addView(actionButton("＋ 新建笔记") { editNote(null) }, LinearLayout.LayoutParams(0, -2, 1f))
        actions.addView(actionButton("蓝牙同步") { showDevices() }, LinearLayout.LayoutParams(0, -2, 1f))
        root.addView(actions)
        val scroll = ScrollView(this)
        list = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL; setPadding(0, 18, 0, 0) }
        scroll.addView(list)
        root.addView(scroll, LinearLayout.LayoutParams(-1, 0, 1f))
        setContentView(root)
        renderNotes()
    }

    private fun actionButton(label: String, action: () -> Unit): Button =
        Button(this).apply {
            text = label
            textSize = 13f
            setTextColor(0xFFFFFFFF.toInt())
            setBackgroundColor(0xFF242424.toInt())
            setOnClickListener { action() }
        }

    private fun loadNotes() {
        notes.clear()
        val raw = prefs.getString("notes", "[]") ?: "[]"
        try {
            val array = JSONArray(raw)
            for (i in 0 until array.length()) {
                val item = array.getJSONObject(i)
                notes[item.optString("id")] = item
            }
        } catch (_: Exception) { }
    }

    private fun saveNotes() {
        val array = JSONArray()
        notes.values.forEach { array.put(it) }
        prefs.edit().putString("notes", array.toString()).apply()
        runOnUiThread { renderNotes() }
    }

    private fun renderNotes() {
        if (!::list.isInitialized) return
        list.removeAllViews()
        if (notes.isEmpty()) {
            list.addView(TextView(this).apply {
                text = "还没有笔记，点击「新建笔记」开始"
                setTextColor(0xFF777777.toInt())
                textSize = 14f
                setPadding(4, 30, 4, 30)
            })
        }
        notes.values.sortedByDescending { it.optLong("updated") }.forEach { note ->
            val card = LinearLayout(this).apply {
                orientation = LinearLayout.VERTICAL
                setPadding(16, 14, 16, 14)
                setBackgroundColor(0xFF171717.toInt())
            }
            card.addView(TextView(this).apply {
                text = note.optString("title", "无标题")
                textSize = 17f
                setTextColor(0xFFFFFFFF.toInt())
            })
            card.addView(TextView(this).apply {
                text = note.optString("body")
                textSize = 13f
                maxLines = 3
                setTextColor(0xFFBBBBBB.toInt())
                setPadding(0, 6, 0, 0)
            })
            card.setOnClickListener { editNote(note) }
            val lp = LinearLayout.LayoutParams(-1, -2)
            lp.bottomMargin = 10
            list.addView(card, lp)
        }
    }

    private fun editNote(existing: JSONObject?) {
        val title = EditText(this).apply {
            hint = "标题"
            setText(existing?.optString("title") ?: "")
            setTextColor(0xFFFFFFFF.toInt())
            setHintTextColor(0xFF888888.toInt())
            setSingleLine()
        }
        val body = EditText(this).apply {
            hint = "写点什么..."
            minLines = 6
            gravity = Gravity.TOP
            setText(existing?.optString("body") ?: "")
            setTextColor(0xFFFFFFFF.toInt())
            setHintTextColor(0xFF888888.toInt())
        }
        val panel = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(20, 8, 20, 0)
            addView(title)
            addView(body)
        }
        val dialog = AlertDialog.Builder(this).setTitle("笔记").setView(panel)
            .setPositiveButton("保存", null).setNegativeButton("取消", null)
            .setNeutralButton(if (existing == null) "" else "删除", null).create()
        dialog.setOnShowListener {
            dialog.getButton(-1).setOnClickListener {
                val id = existing?.optString("id") ?: UUID.randomUUID().toString()
                notes[id] = JSONObject().put("id", id)
                    .put("title", title.text.toString().ifBlank { "无标题" })
                    .put("body", body.text.toString()).put("updated", System.currentTimeMillis())
                saveNotes()
                dialog.dismiss()
            }
            if (existing == null) dialog.getButton(-3).visibility = View.GONE
            else dialog.getButton(-3).setOnClickListener {
                notes.remove(existing.optString("id"))
                saveNotes()
                dialog.dismiss()
            }
        }
        dialog.show()
    }

    private fun ensureBluetoothPermission() {
        if (Build.VERSION.SDK_INT >= 31 &&
            checkSelfPermission(Manifest.permission.BLUETOOTH_CONNECT) != PackageManager.PERMISSION_GRANTED) {
            requestPermissions(arrayOf(Manifest.permission.BLUETOOTH_CONNECT, Manifest.permission.BLUETOOTH_SCAN), 81)
        }
    }

    @Suppress("MissingPermission")
    private fun showDevices() {
        if (Build.VERSION.SDK_INT >= 31 &&
            checkSelfPermission(Manifest.permission.BLUETOOTH_CONNECT) != PackageManager.PERMISSION_GRANTED) {
            ensureBluetoothPermission()
            status.text = "请允许蓝牙权限后再次点击"
            return
        }
        val bt = adapter
        if (bt == null || !bt.isEnabled) {
            status.text = "请先在系统设置中打开蓝牙"
            return
        }
        val paired = bt.bondedDevices?.toList().orEmpty()
        val labels = paired.map { "${it.name ?: "未知设备"}\n${it.address}" }.toMutableList()
        labels.add("等待另一台手机连接（开启接收）")
        labels.add("刷新配对设备")
        AlertDialog.Builder(this).setTitle("蓝牙同步")
            .setItems(labels.toTypedArray()) { _, which ->
                when {
                    which < paired.size -> connect(paired[which])
                    which == paired.size -> listenForPeer()
                    else -> showDevices()
                }
            }.setNegativeButton("取消", null).show()
    }

    @Suppress("MissingPermission")
    private fun connect(device: BluetoothDevice) {
        status.text = "正在连接：${device.name}..."
        thread {
            try {
                val socket = device.createRfcommSocketToServiceRecord(serviceId)
                socket.connect()
                syncSocket(socket)
            } catch (e: Exception) { runOnUiThread { status.text = "连接失败：${e.message}" } }
        }
    }

    @Suppress("MissingPermission")
    private fun listenForPeer() {
        status.text = "正在等待另一台已配对手机连接..."
        thread {
            var server: BluetoothServerSocket? = null
            try {
                server = adapter?.listenUsingRfcommWithServiceRecord("Memoria", serviceId)
                val socket = server?.accept()
                if (socket != null) syncSocket(socket)
                else runOnUiThread { status.text = "等待连接失败" }
            } catch (e: Exception) {
                runOnUiThread { status.text = "接收失败：${e.message}" }
            } finally { try { server?.close() } catch (_: Exception) {} }
        }
    }

    private fun syncSocket(socket: BluetoothSocket) {
        try {
            val reader = BufferedReader(InputStreamReader(socket.inputStream, Charsets.UTF_8))
            val writer = PrintWriter(socket.outputStream, true, Charsets.UTF_8)
            val local = JSONArray()
            synchronized(notes) { notes.values.forEach { local.put(it) } }
            writer.println(local.toString())
            val incoming = reader.readLine() ?: throw IllegalStateException("对方未发送笔记")
            val remote = JSONArray(incoming)
            synchronized(notes) {
                for (i in 0 until remote.length()) {
                    val item = remote.getJSONObject(i)
                    val id = item.optString("id")
                    val old = notes[id]
                    if (old == null || item.optLong("updated") > old.optLong("updated")) notes[id] = item
                }
                saveNotes()
            }
            socket.close()
            runOnUiThread { status.text = "同步完成 · 当前 ${notes.size} 条笔记" }
        } catch (e: Exception) {
            try { socket.close() } catch (_: Exception) {}
            runOnUiThread { status.text = "同步失败：${e.message}" }
        }
    }
}
