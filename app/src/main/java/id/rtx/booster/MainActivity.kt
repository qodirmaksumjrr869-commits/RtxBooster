package id.rtx.booster

import android.app.Activity
import android.content.pm.PackageManager
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.widget.*
import android.content.Context
import android.content.res.ColorStateList
import android.graphics.*
import android.view.Gravity
import android.view.View
import rikka.shizuku.Shizuku

object Core {
    init { System.loadLibrary("rtxcore") }
    external fun size(w: Int, h: Int, percent: Int): Long
    external fun density(d: Int, percent: Int): Int
}

const val GREEN = 0xFF76B900.toInt()
const val CARD = 0xFF121712.toInt()
const val GRAY = 0xFF8A948A.toInt()

// Latar statis: gradasi, cahaya di belakang gauge, grid, dan garis sudut
class Backdrop(private val d: Float) : android.graphics.drawable.Drawable() {
    private val p = Paint(Paint.ANTI_ALIAS_FLAG)
    override fun draw(c: Canvas) {
        val w = bounds.width().toFloat(); val h = bounds.height().toFloat()
        p.style = Paint.Style.FILL; p.color = Color.BLACK
        p.shader = LinearGradient(0f, 0f, 0f, h, intArrayOf(0xFF0C1606.toInt(), 0xFF040702.toInt(), Color.BLACK),
            floatArrayOf(0f, 0.55f, 1f), Shader.TileMode.CLAMP)
        c.drawRect(0f, 0f, w, h, p)
        p.shader = RadialGradient(w / 2, 195 * d, 230 * d, 0x4076B900, 0x0076B900, Shader.TileMode.CLAMP)
        c.drawRect(0f, 0f, w, h, p)
        p.shader = null; p.style = Paint.Style.STROKE
        p.color = 0x1276B900; p.strokeWidth = d
        var x = (w / 2) % (28 * d)
        while (x < w) { c.drawLine(x, 0f, x, h, p); x += 28 * d }
        var y = 0f
        while (y < h) { c.drawLine(0f, y, w, y, p); y += 28 * d }
        p.color = 0x3076B900; p.strokeWidth = 5 * d
        for (i in 0..3) {
            val o = i * 16 * d
            c.drawLine(w - 90 * d + o, 0f, w - 40 * d + o, 50 * d, p)
            c.drawLine(40 * d - o, h, 90 * d - o, h - 50 * d, p)
        }
    }
    override fun setAlpha(a: Int) {}
    override fun setColorFilter(f: ColorFilter?) { p.colorFilter = f }
    @Deprecated("Deprecated in Java")
    override fun getOpacity() = PixelFormat.OPAQUE
}

class Gauge(c: Context) : View(c) {
    var percent = 100
        set(v) { field = v; invalidate() }
    private val p = Paint(Paint.ANTI_ALIAS_FLAG)
    private fun heat(k: Int) = Color.HSVToColor(floatArrayOf(120f - 3f * k, 1f, 0.95f))
    override fun onDraw(c: Canvas) {
        val d = resources.displayMetrics.density
        val cx = width / 2f; val cy = height / 2f; val r = 100 * d
        val on = (percent - 30) * 40 / 120
        p.style = Paint.Style.STROKE; p.strokeWidth = 4 * d; p.strokeCap = Paint.Cap.ROUND
        for (k in 0..40) {
            val a = Math.toRadians(135.0 + 270.0 * k / 40)
            val x = Math.cos(a).toFloat(); val y = Math.sin(a).toFloat()
            val inner = r - (8 + 14 * k / 40f) * d
            p.color = if (k <= on) heat(k) else 0xFF222822.toInt()
            c.drawLine(cx + x * inner, cy + y * inner, cx + x * r, cy + y * r, p)
        }
        p.style = Paint.Style.FILL; p.textAlign = Paint.Align.CENTER
        p.isFakeBoldText = true; p.color = heat(on); p.textSize = 46 * d; p.typeface = Typeface.createFromAsset(context.assets, "font.ttf")
        c.drawText("$percent%", cx, cy + 12 * d, p)
        p.color = GRAY; p.textSize = 13 * d
        c.drawText("SKALA RESOLUSI", cx, cy + 40 * d, p)
    }
}

class MainActivity : Activity() {
    private val handler = Handler(Looper.getMainLooper())
    private lateinit var status: TextView
    private val revert = Runnable { reset(); status.text = "Tidak dikonfirmasi, resolusi dikembalikan." }
    private val prefs by lazy { getSharedPreferences("rtx", MODE_PRIVATE) }

    private fun sh(cmd: String): String {
        val m = Shizuku::class.java.getDeclaredMethod("newProcess",
            Array<String>::class.java, Array<String>::class.java, String::class.java)
        m.isAccessible = true
        val p = m.invoke(null, arrayOf("sh", "-c", cmd), null, null) as Process
        val out = p.inputStream.bufferedReader().readText()
        check(p.waitFor() == 0) { "Perintah gagal: $cmd" }
        return out
    }

    private fun ready(): Boolean {
        if (!Shizuku.pingBinder()) { status.text = "Jalankan aplikasi Shizuku dulu."; return false }
        if (Shizuku.checkSelfPermission() != PackageManager.PERMISSION_GRANTED) {
            Shizuku.requestPermission(1); status.text = "Izinkan, lalu tekan lagi."; return false
        }
        return true
    }

    private fun apply(percent: Int) {
        if (!ready()) return
        try {
            val s = Regex("Physical size: (\\d+)x(\\d+)").find(sh("wm size"))!!.groupValues
            val d = sh("wm density")
            val physical = Regex("Physical density: (\\d+)").find(d)!!.groupValues[1].toInt()
            val custom = Regex("Override density: (\\d+)").find(d)?.groupValues?.get(1)?.toInt()
            if (!prefs.contains("base")) prefs.edit()
                .putInt("base", custom ?: physical).putBoolean("custom", custom != null).commit()
            val size = Core.size(s[1].toInt(), s[2].toInt(), percent)
            val w = size shr 32
            val h = size and 0xffffffffL
            handler.removeCallbacks(revert)
            handler.postDelayed(revert, 15000)
            sh("wm size ${w}x$h && wm density ${Core.density(prefs.getInt("base", physical), percent)}")
            status.text = "${w}x$h aktif. Tekan SIMPAN dalam 15 detik."
        } catch (e: Exception) { status.text = "Error: ${e.message}" }
    }

    private fun reset() {
        handler.removeCallbacks(revert)
        if (!ready()) return
        try {
            val density = if (prefs.getBoolean("custom", false)) "wm density ${prefs.getInt("base", 0)}" else "wm density reset"
            sh("wm size reset && $density")
            prefs.edit().clear().apply()
            status.text = "Resolusi normal."
        } catch (e: Exception) { status.text = "Error: ${e.message}" }
    }

    private fun dp(v: Int) = (v * resources.displayMetrics.density).toInt()
    private fun bg(color: Int, line: Int = 0) = object : android.graphics.drawable.Drawable() {
        private val p = Paint(Paint.ANTI_ALIAS_FLAG)
        override fun draw(c: Canvas) {
            val r = RectF(bounds).apply { inset(dp(1).toFloat(), dp(1).toFloat()) }
            val cut = dp(14).toFloat()
            val path = Path().apply {
                moveTo(r.left + cut, r.top); lineTo(r.right, r.top); lineTo(r.right, r.bottom - cut)
                lineTo(r.right - cut, r.bottom); lineTo(r.left, r.bottom); lineTo(r.left, r.top + cut); close()
            }
            p.style = Paint.Style.FILL; p.color = color; c.drawPath(path, p)
            if (line != 0) { p.style = Paint.Style.STROKE; p.strokeWidth = dp(1).toFloat(); p.color = line; c.drawPath(path, p) }
        }
        override fun setAlpha(a: Int) { p.alpha = a }
        override fun setColorFilter(f: ColorFilter?) { p.colorFilter = f }
        @Deprecated("Deprecated in Java")
        override fun getOpacity() = PixelFormat.TRANSLUCENT
    }
    private val face by lazy { Typeface.createFromAsset(assets, "font.ttf") }
    private fun text(t: String, size: Float, color: Int) = TextView(this).apply {
        text = t; textSize = size; typeface = face; paint.isFakeBoldText = true; letterSpacing = 0.05f; setTextColor(color); gravity = Gravity.CENTER
    }
    private fun button(t: String, fill: Int, fg: Int, f: () -> Unit) = text(t, 14f, fg).apply {
        background = bg(fill, GREEN); setOnClickListener { f() }
    }
    private fun LinearLayout.row(h: Int, vararg v: View) = addView(LinearLayout(context).apply {
        v.forEach { addView(it, LinearLayout.LayoutParams(0, -1, 1f).apply { setMargins(dp(4), 0, dp(4), 0) }) }
    }, LinearLayout.LayoutParams(-1, dp(h)).apply { topMargin = dp(16) })

    override fun onCreate(state: Bundle?) {
        super.onCreate(state)
        window.statusBarColor = 0xFF0C1606.toInt()
        window.navigationBarColor = Color.BLACK
        val box = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL; setPadding(dp(16), dp(32), dp(16), dp(24)) }
        box.addView(text("RTX BOOSTER", 26f, GREEN).apply { letterSpacing = 0.15f })
        box.addView(text("Atur performa dan ketajaman game", 13f, GRAY))
        val gauge = Gauge(this)
        val modes = mutableMapOf<Int, TextView>()
        box.addView(gauge, LinearLayout.LayoutParams(-1, dp(230)))
        val bar = SeekBar(this).apply {
            max = 120; progress = 70
            progressTintList = ColorStateList.valueOf(GREEN); thumbTintList = ColorStateList.valueOf(GREEN)
        }
        bar.setOnSeekBarChangeListener(object : SeekBar.OnSeekBarChangeListener {
            override fun onProgressChanged(s: SeekBar, v: Int, user: Boolean) {
                gauge.percent = v + 30
                modes.forEach { (k, b) -> b.background = bg(if (k == v + 30) 0xFF26400A.toInt() else CARD, GREEN) }
            }
            override fun onStartTrackingTouch(s: SeekBar) {}
            override fun onStopTrackingTouch(s: SeekBar) {}
        })
        box.addView(bar)
        fun mode(name: String, v: Int) = button("$name\n$v%", CARD, Color.WHITE) { bar.progress = v - 30 }.also { modes[v] = it }
        box.row(64, mode("LANCAR", 50), mode("NORMAL", 100), mode("HD", 130))
        modes[100]?.background = bg(0xFF26400A.toInt(), GREEN)
        val mem = android.app.ActivityManager.MemoryInfo()
        (getSystemService(ACTIVITY_SERVICE) as android.app.ActivityManager).getMemoryInfo(mem)
        val bat = registerReceiver(null, android.content.IntentFilter(android.content.Intent.ACTION_BATTERY_CHANGED))
        val temp = (bat?.getIntExtra("temperature", 0) ?: 0) / 10
        val level = bat?.getIntExtra("level", 0) ?: 0
        fun info(t: String) = text(t, 12f, Color.WHITE).apply { background = bg(CARD); letterSpacing = 0f }
        box.row(58, info("RAM KOSONG\n%.1f GB".format(mem.availMem / 1073741824.0)), info("SUHU\n$temp°C"), info("BATERAI\n$level%"))
        box.row(56, button("TERAPKAN", GREEN, Color.BLACK) { apply(bar.progress + 30) })
        box.row(48, button("SIMPAN", CARD, GREEN) { handler.removeCallbacks(revert); status.text = "Disimpan. Silakan buka game." },
            button("RESET", CARD, GREEN) { reset() })
        status = text("Pilih mode, lalu tekan TERAPKAN.", 13f, GRAY).apply { background = bg(CARD); setPadding(dp(12), dp(14), dp(12), dp(14)) }
        box.addView(status, LinearLayout.LayoutParams(-1, -2).apply { topMargin = dp(16) })
        setContentView(ScrollView(this).apply { background = Backdrop(resources.displayMetrics.density); addView(box) })
    }
}
