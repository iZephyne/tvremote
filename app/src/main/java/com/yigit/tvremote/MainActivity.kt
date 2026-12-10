package com.yigit.tvremote

import android.Manifest
import android.app.Activity
import android.app.AlertDialog
import android.bluetooth.*
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.content.res.ColorStateList
import android.graphics.*
import android.graphics.drawable.GradientDrawable
import android.graphics.drawable.RippleDrawable
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.view.*
import android.widget.*
import kotlin.math.atan2
import kotlin.math.hypot
import kotlin.math.min

class DPad(c: Context, private val onKey: (Int) -> Unit) : View(c) {
    private val p = Paint(Paint.ANTI_ALIAS_FLAG)
    private val rect = RectF()
    private var zone = -1

    override fun onMeasure(w: Int, h: Int) {
        val s = MeasureSpec.getSize(w)
        setMeasuredDimension(s, s)
    }

    private fun zoneAt(x: Float, y: Float): Int {
        val r = width / 2f
        val dx = x - r
        val dy = y - r
        val d = hypot(dx, dy)
        if (d > r) return -1
        if (d < r * 0.38f) return 4
        val a = Math.toDegrees(atan2(dy, dx).toDouble())
        return when {
            a > -45 && a <= 45 -> 1
            a > 45 && a <= 135 -> 2
            a > -135 && a <= -45 -> 0
            else -> 3
        }
    }

    override fun onTouchEvent(e: MotionEvent): Boolean {
        when (e.actionMasked) {
            MotionEvent.ACTION_DOWN -> {
                zone = zoneAt(e.x, e.y)
                if (zone >= 0) {
                    performHapticFeedback(HapticFeedbackConstants.VIRTUAL_KEY)
                    onKey(zone)
                }
                invalidate()
            }
            MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL -> {
                zone = -1
                invalidate()
            }
        }
        return true
    }

    override fun onDraw(cv: Canvas) {
        val r = width / 2f
        rect.set(0f, 0f, width.toFloat(), width.toFloat())
        p.style = Paint.Style.FILL
        p.color = 0xFF1B2230.toInt()
        cv.drawCircle(r, r, r, p)
        if (zone in 0..3) {
            p.color = 0xFF33415C.toInt()
            val start = floatArrayOf(225f, 315f, 45f, 135f)[zone]
            cv.drawArc(rect, start, 90f, true, p)
        }
        for (i in 0..3) {
            cv.save()
            cv.rotate(i * 90f, r, r)
            p.color = if (zone == i) Color.WHITE else 0xFF9AA8C7.toInt()
            val s = r * 0.09f
            val cy = r - r * 0.7f
            val path = Path()
            path.moveTo(r, cy - s)
            path.lineTo(r - s * 1.2f, cy + s * 0.8f)
            path.lineTo(r + s * 1.2f, cy + s * 0.8f)
            path.close()
            cv.drawPath(path, p)
            cv.restore()
        }
        p.color = 0xFF0E1117.toInt()
        cv.drawCircle(r, r, r * 0.42f, p)
        p.color = if (zone == 4) 0xFF6FA3FF.toInt() else 0xFF2563EB.toInt()
        cv.drawCircle(r, r, r * 0.37f, p)
        p.color = Color.WHITE
        p.textAlign = Paint.Align.CENTER
        p.typeface = Typeface.DEFAULT_BOLD
        p.textSize = r * 0.2f
        cv.drawText("OK", r, r - (p.descent() + p.ascent()) / 2, p)
    }
}

class MainActivity : Activity() {
    private var hid: BluetoothHidDevice? = null
    private var host: BluetoothDevice? = null
    private var boot = false
    private var adapter: BluetoothAdapter? = null
    private lateinit var status: TextView
    private lateinit var info: TextView
    private val ui = Handler(Looper.getMainLooper())

    private fun b(vararg i: Int) = ByteArray(i.size) { i[it].toByte() }
    private fun dp(v: Int) = (v * resources.displayMetrics.density).toInt()

private val desc = b(
    0x05,0x01,0x09,0x06,0xA1,0x01,0x85,0x01,
    0x05,0x07,0x19,0xE0,0x29,0xE7,0x15,0x00,0x25,0x01,0x75,0x01,0x95,0x08,0x81,0x02,
    0x95,0x01,0x75,0x08,0x81,0x01,
    0x95,0x05,0x75,0x01,0x05,0x08,0x19,0x01,0x29,0x05,0x91,0x02,
    0x95,0x01,0x75,0x03,0x91,0x01,
    0x95,0x06,0x75,0x08,0x15,0x00,0x25,0x65,0x05,0x07,0x19,0x00,0x29,0x65,0x81,0x00,
    0xC0,
    0x05,0x0C,0x09,0x01,0xA1,0x01,0x85,0x02,
    0x15,0x00,0x26,0xFF,0x03,0x19,0x00,0x2A,0xFF,0x03,0x75,0x10,0x95,0x01,0x81,0x00,
    0xC0
)

    private val cb = object : BluetoothHidDevice.Callback() {
        override fun onAppStatusChanged(d: BluetoothDevice?, registered: Boolean) {
            if (!registered) setStatus("Kayıt başarısız", false)
            else if (host == null) setStatus("Hazır, TV'den eşleş", false)
        }

        override fun onConnectionStateChanged(d: BluetoothDevice, s: Int) {
            when (s) {
                BluetoothProfile.STATE_CONNECTED -> {
                    host = d
                    setStatus("Bağlı: " + (d.name ?: d.address), true)
                }
                BluetoothProfile.STATE_CONNECTING -> setStatus("Bağlanıyor...", false)
                BluetoothProfile.STATE_DISCONNECTED -> {
                    host = null
                    setStatus("Bağlı değil", false)
                }
            }
        }

        override fun onGetReport(d: BluetoothDevice, type: Byte, id: Byte, size: Int) {
            hid?.replyReport(d, type, id, ByteArray(if (id.toInt() == 2) 2 else 8))
        }

        override fun onSetReport(d: BluetoothDevice, type: Byte, id: Byte, data: ByteArray) {
            hid?.reportError(d, BluetoothHidDevice.ERROR_RSP_SUCCESS)
        }

        override fun onSetProtocol(d: BluetoothDevice, protocol: Byte) {
            boot = protocol == BluetoothHidDevice.PROTOCOL_BOOT_MODE
        }
    }

    private fun setStatus(t: String, ok: Boolean) {
        status.text = (if (ok) "● " else "○ ") + t
        status.setTextColor(if (ok) 0xFF34D399.toInt() else 0xFFE5E7EB.toInt())
    }

    private fun target() = host ?: hid?.connectedDevices?.firstOrNull()

    private fun send(id: Int, press: ByteArray, release: ByteArray) {
        val h = target()
        if (h == null) {
            info.text = "TV bağlı değil"
            return
        }
        val ok = hid?.sendReport(h, id, press) == true
        info.text = if (ok) "" else "Gönderilemedi, eşleşmeyi silip yeniden bağla"
        ui.postDelayed({ hid?.sendReport(h, id, release) }, 70)
    }

private fun cons(u: Int) = send(2, b(u and 0xFF, u shr 8), b(0, 0))
private fun key(k: Int) =
    send(if (boot) 0 else 1, b(0, 0, k, 0, 0, 0, 0, 0), b(0, 0, 0, 0, 0, 0, 0, 0))

    private fun btn(label: String, color: Int, onClick: () -> Unit): TextView {
        val bg = GradientDrawable()
        bg.cornerRadius = dp(18).toFloat()
        bg.setColor(color)
        val t = TextView(this)
        t.text = label
        t.textSize = 17f
        t.setTextColor(Color.WHITE)
        t.gravity = Gravity.CENTER
        t.typeface = Typeface.DEFAULT_BOLD
        t.background = RippleDrawable(ColorStateList.valueOf(0x44FFFFFF), bg, null)
        t.isClickable = true
        t.setOnClickListener {
            t.performHapticFeedback(HapticFeedbackConstants.VIRTUAL_KEY)
            onClick()
        }
        return t
    }

    private fun row(vararg v: View): LinearLayout {
        val r = LinearLayout(this)
        r.orientation = LinearLayout.HORIZONTAL
        v.forEachIndexed { i, x ->
            val lp = LinearLayout.LayoutParams(0, dp(58), 1f)
            if (i > 0) lp.leftMargin = dp(10)
            r.addView(x, lp)
        }
        val lp = LinearLayout.LayoutParams(-1, -2)
        lp.topMargin = dp(12)
        r.layoutParams = lp
        return r
    }

    override fun onCreate(s: Bundle?) {
        super.onCreate(s)
        val bg = 0xFF0E1117.toInt()
        val gray = 0xFF1F2937.toInt()
        val blue = 0xFF2563EB.toInt()
        window.statusBarColor = bg
        window.navigationBarColor = bg
        window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)

        val root = LinearLayout(this)
        root.orientation = LinearLayout.VERTICAL
        root.setBackgroundColor(bg)
        root.setPadding(dp(18), dp(40), dp(18), dp(24))
        root.setOnApplyWindowInsetsListener { v, i ->
            v.setPadding(
                dp(18), i.systemWindowInsetTop + dp(14),
                dp(18), i.systemWindowInsetBottom + dp(18)
            )
            i
        }

        status = TextView(this)
        status.textSize = 15f
        status.gravity = Gravity.CENTER
        status.setPadding(dp(14), dp(10), dp(14), dp(10))
        val pill = GradientDrawable()
        pill.cornerRadius = dp(20).toFloat()
        pill.setColor(0xFF161B26.toInt())
        status.background = pill
        setStatus("Başlatılıyor...", false)
        root.addView(status, LinearLayout.LayoutParams(-1, -2))

        info = TextView(this)
        info.textSize = 12f
        info.gravity = Gravity.CENTER
        info.setTextColor(0xFFF87171.toInt())
        root.addView(info, LinearLayout.LayoutParams(-1, -2))

        root.addView(row(btn("Görünür yap", gray) { discoverable() }, btn("Bağlan", blue) { pick() }))

        val size = min(resources.displayMetrics.widthPixels - dp(60), dp(300))
        val dlp = LinearLayout.LayoutParams(size, size)
        dlp.gravity = Gravity.CENTER_HORIZONTAL
        dlp.topMargin = dp(22)
        dlp.bottomMargin = dp(10)
        root.addView(DPad(this) { z -> key(intArrayOf(0x52, 0x4F, 0x51, 0x50, 0x28)[z]) }, dlp)

        root.addView(row(
            btn("◀ Geri", gray) { cons(0x224) },
            btn("⌂ Ana", gray) { cons(0x223) },
            btn("☰ Menü", gray) { cons(0x40) }
        ))
        root.addView(row(
            btn("⏮", gray) { cons(0xB6) },
            btn("⏯", gray) { cons(0xCD) },
            btn("⏭", gray) { cons(0xB5) }
        ))
        root.addView(row(
            btn("🔉", gray) { cons(0xEA) },
            btn("🔇", gray) { cons(0xE2) },
            btn("🔊", gray) { cons(0xE9) }
        ))

        val sv = ScrollView(this)
        sv.isFillViewport = true
        sv.addView(root)
        setContentView(sv)

        if (checkSelfPermission(Manifest.permission.BLUETOOTH_CONNECT) == PackageManager.PERMISSION_GRANTED) init()
        else requestPermissions(
            arrayOf(Manifest.permission.BLUETOOTH_CONNECT, Manifest.permission.BLUETOOTH_ADVERTISE), 1
        )
    }

    override fun onRequestPermissionsResult(c: Int, p: Array<out String>, r: IntArray) {
        if (r.isNotEmpty() && r[0] == PackageManager.PERMISSION_GRANTED) init()
        else setStatus("Bluetooth izni verilmedi", false)
    }

    private fun init() {
        adapter = getSystemService(BluetoothManager::class.java).adapter
        adapter?.getProfileProxy(this, object : BluetoothProfile.ServiceListener {
            override fun onServiceConnected(p: Int, proxy: BluetoothProfile) {
                hid = proxy as BluetoothHidDevice
                val sdp = BluetoothHidDeviceAppSdpSettings(
                    "TV Kumanda", "Kumanda", "Yigit",
                    BluetoothHidDevice.SUBCLASS1_KEYBOARD, desc
                )
                hid!!.registerApp(sdp, null, null, mainExecutor, cb)
            }

            override fun onServiceDisconnected(p: Int) {
                hid = null
            }
        }, BluetoothProfile.HID_DEVICE)
    }

    private fun discoverable() {
        startActivity(
            Intent(BluetoothAdapter.ACTION_REQUEST_DISCOVERABLE)
                .putExtra(BluetoothAdapter.EXTRA_DISCOVERABLE_DURATION, 120)
        )
    }

    private fun pick() {
        val list = adapter?.bondedDevices?.toList() ?: emptyList()
        if (list.isEmpty()) {
            info.text = "Eşleşmiş cihaz yok, TV'den eşleş"
            return
        }
        AlertDialog.Builder(this).setTitle("TV'yi seç")
            .setItems(list.map { it.name ?: it.address }.toTypedArray()) { _, i ->
                hid?.connect(list[i])
            }.show()
    }

    override fun onDestroy() {
        hid?.unregisterApp()
        super.onDestroy()
    }
}
