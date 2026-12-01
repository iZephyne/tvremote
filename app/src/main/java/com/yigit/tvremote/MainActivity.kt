package com.yigit.tvremote

import android.Manifest
import android.app.Activity
import android.app.AlertDialog
import android.bluetooth.*
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Bundle
import android.view.Gravity
import android.widget.*

class MainActivity : Activity() {
    private var hid: BluetoothHidDevice? = null
    private var host: BluetoothDevice? = null
    private lateinit var status: TextView
    private lateinit var adapter: BluetoothAdapter

    private fun b(vararg i: Int) = ByteArray(i.size) { i[it].toByte() }

    private val desc = b(
        0x05,0x0C,0x09,0x01,0xA1,0x01,0x85,0x01,0x15,0x00,0x26,0xFF,0x03,
        0x19,0x00,0x2A,0xFF,0x03,0x75,0x10,0x95,0x01,0x81,0x00,0xC0,
        0x05,0x01,0x09,0x06,0xA1,0x01,0x85,0x02,0x05,0x07,0x19,0xE0,0x29,0xE7,
        0x15,0x00,0x25,0x01,0x75,0x01,0x95,0x08,0x81,0x02,0x95,0x01,0x75,0x08,0x81,0x01,
        0x95,0x06,0x75,0x08,0x15,0x00,0x25,0x65,0x05,0x07,0x19,0x00,0x29,0x65,0x81,0x00,0xC0
    )

    private val cb = object : BluetoothHidDevice.Callback() {
        override fun onConnectionStateChanged(d: BluetoothDevice, s: Int) {
            runOnUiThread {
                if (s == BluetoothProfile.STATE_CONNECTED) {
                    host = d; status.text = "Bağlı: " + d.name
                } else if (s == BluetoothProfile.STATE_DISCONNECTED) {
                    host = null; status.text = "Bağlı değil"
                }
            }
        }
    }

    private fun cons(u: Int) {
        val h = host ?: return
        hid?.sendReport(h, 1, b(u and 0xFF, u shr 8))
        hid?.sendReport(h, 1, b(0, 0))
    }

    private fun key(k: Int) {
        val h = host ?: return
        hid?.sendReport(h, 2, b(0, 0, k, 0, 0, 0, 0, 0))
        hid?.sendReport(h, 2, b(0, 0, 0, 0, 0, 0, 0, 0))
    }

    private fun row(vararg v: Pair<String, () -> Unit>): LinearLayout {
        val r = LinearLayout(this)
        v.forEach { (t, a) ->
            r.addView(Button(this).apply {
                text = t; textSize = 18f
                setOnClickListener { a() }
            }, LinearLayout.LayoutParams(0, 190, 1f))
        }
        return r
    }

    override fun onCreate(s: Bundle?) {
        super.onCreate(s)
        val root = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(24, 48, 24, 24)
        }
        status = TextView(this).apply { text = "Bağlı değil"; textSize = 18f; gravity = Gravity.CENTER }
        root.addView(status)
        root.addView(row("Görünür yap" to { discoverable() }, "Bağlan" to { pick() }))
        root.addView(row("" to {}, "▲" to { key(0x52) }, "" to {}))
        root.addView(row("◀" to { key(0x50) }, "OK" to { key(0x28) }, "▶" to { key(0x4F) }))
        root.addView(row("" to {}, "▼" to { key(0x51) }, "" to {}))
        root.addView(row("Geri" to { cons(0x224) }, "Ana" to { cons(0x223) }, "Menü" to { cons(0x40) }))
        root.addView(row("Ses -" to { cons(0xEA) }, "Sessiz" to { cons(0xE2) }, "Ses +" to { cons(0xE9) }))
        setContentView(ScrollView(this).apply { addView(root) })

        if (checkSelfPermission(Manifest.permission.BLUETOOTH_CONNECT) == PackageManager.PERMISSION_GRANTED) init()
        else requestPermissions(arrayOf(Manifest.permission.BLUETOOTH_CONNECT, Manifest.permission.BLUETOOTH_ADVERTISE), 1)
    }

    override fun onRequestPermissionsResult(c: Int, p: Array<out String>, r: IntArray) {
        if (r.isNotEmpty() && r[0] == PackageManager.PERMISSION_GRANTED) init()
        else status.text = "İzin verilmedi"
    }

    private fun init() {
        adapter = getSystemService(BluetoothManager::class.java).adapter
        adapter.getProfileProxy(this, object : BluetoothProfile.ServiceListener {
            override fun onServiceConnected(p: Int, proxy: BluetoothProfile) {
                hid = proxy as BluetoothHidDevice
                val sdp = BluetoothHidDeviceAppSdpSettings(
                    "TV Kumanda", "Kumanda", "Yigit",
                    BluetoothHidDevice.SUBCLASS1_COMBO, desc
                )
                hid!!.registerApp(sdp, null, null, mainExecutor, cb)
            }
            override fun onServiceDisconnected(p: Int) { hid = null }
        }, BluetoothProfile.HID_DEVICE)
    }

    private fun discoverable() {
        startActivity(Intent(BluetoothAdapter.ACTION_REQUEST_DISCOVERABLE)
            .putExtra(BluetoothAdapter.EXTRA_DISCOVERABLE_DURATION, 120))
    }

    private fun pick() {
        val list = adapter.bondedDevices.toList()
        AlertDialog.Builder(this).setTitle("TV'yi seç")
            .setItems(list.map { it.name ?: it.address }.toTypedArray()) { _, i ->
                hid?.connect(list[i])
            }.show()
    }
}
