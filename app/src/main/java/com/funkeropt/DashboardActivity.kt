package com.funkeropt

import android.app.Activity
import android.app.AlertDialog
import android.content.Intent
import android.graphics.Color
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.os.Bundle
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import com.funkeropt.diagnostics.DiagnosticsSnapshot
import com.funkeropt.history.OperationHistory
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/** Main visual hub. Every tile routes to a real feature already present in the project. */
class DashboardActivity : Activity() {
    private val bg = Color.rgb(17, 19, 21)
    private val panel = Color.rgb(29, 32, 34)
    private val cyan = Color.rgb(199, 164, 91)
    private val purple = Color.rgb(119, 113, 106)
    private val white = Color.rgb(235, 232, 222)
    private val muted = Color.rgb(160, 157, 147)

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        window.statusBarColor = bg
        window.navigationBarColor = bg
        window.decorView.systemUiVisibility = 0

        val root = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(16), dp(12), dp(16), dp(24))
            setBackgroundColor(bg)
        }
        val scroll = ScrollView(this).apply { isFillViewport = true; addView(root) }

        val hero = FrameLayoutCompat(this).also { frame ->
            frame.layoutParams = LinearLayout.LayoutParams(-1, dp(206)).apply { bottomMargin = dp(18) }
            val art = ImageView(this).apply {
                setImageResource(R.drawable.funker_hero)
                scaleType = ImageView.ScaleType.CENTER_CROP
                background = rounded(panel, 24)
                clipToOutline = true
            }
            frame.addView(art, ViewGroup.LayoutParams(-1, -1))
            val shade = View(this).apply {
                background = GradientDrawable(GradientDrawable.Orientation.LEFT_RIGHT,
                    intArrayOf(0xEE080A18.toInt(), 0x99080A18.toInt(), 0x11080A18))
            }
            frame.addView(shade, ViewGroup.LayoutParams(-1, -1))
            val text = LinearLayout(this).apply {
                orientation = LinearLayout.VERTICAL
                gravity = Gravity.CENTER_VERTICAL
                setPadding(dp(18), dp(12), dp(18), dp(12))
                addView(label("FUNKER", 31f, white, true))
                addView(label("MOD LAB  •  ANDROID", 11f, cyan, true))
                addView(label("حلّل. حسّن. اختبر. بأمان.", 15f, white, true))
                addView(label("محرك Python الأصلي وأدوات تحليل Psych Engine", 11f, muted))
            }
            frame.addView(text, ViewGroup.LayoutParams(-1, -1))
        }
        root.addView(hero)

        root.addView(label("مركز التحكم", 22f, white, true))
        root.addView(label("اختار الأداة اللي محتاجها", 13f, muted).apply {
            setPadding(0, dp(3), 0, dp(14))
        })

        val engine = tile("⚡  محرك Funker Python", "المحرك الأساسي • Scan / Apply / Verify / Restore", cyan) {
            startActivity(Intent(this, PythonEngineActivity::class.java))
        }
        root.addView(engine, tileParams())
        val analyzer = tile("🔬  التحليل المتقدم", "فحص Kotlin • Atlas • المراجع • التكرارات", purple) {
            startActivity(Intent(this, MainActivity::class.java))
        }
        root.addView(analyzer, tileParams())

        val row = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL }
        row.addView(smallTile("📚", "سجل العمليات", "${OperationHistory(this).readAll().size} عملية محفوظة") {
            showHistory()
        }, LinearLayout.LayoutParams(0, dp(112), 1f).apply { marginEnd = dp(7) })
        row.addView(smallTile("🛠", "تشخيص الجهاز", "معلومات محلية فقط") {
            shareDiagnostics()
        }, LinearLayout.LayoutParams(0, dp(112), 1f).apply { marginStart = dp(7) })
        root.addView(row)

        root.addView(label("أدوات المشروع", 16f, white, true).apply {
            setPadding(0, dp(22), 0, dp(8))
        })
        root.addView(tile("🧰  أدوات إضافية", "فحص ZIP • طرفية آمنة • التحقق من SHA-256", purple) {
            startActivity(Intent(this, UtilityToolsActivity::class.java))
        }, tileParams())
        root.addView(infoCard("الحماية", "المود الأصلي للقراءة فقط أثناء المعالجة. التصدير إلى مجلد منفصل.", cyan), tileParams())
        root.addView(infoCard("التقارير", "من التحليل المتقدم تقدر تصدّر JSON وHTML، وتراجع خطة التحسين قبل التنفيذ.", purple), tileParams())
        root.addView(infoCard("الملفات الشخصية", "إعدادات الجودة والذاكرة والتعلّم المحلي مرتبطة بالمحلّل الحالي.", cyan), tileParams())

        root.addView(label("Funker  •  الإصدار 0.4.0", 11f, muted).apply {
            gravity = Gravity.CENTER
            setPadding(0, dp(24), 0, 0)
        })
        setContentView(scroll)
    }

    private fun showHistory() {
        val records = OperationHistory(this).readAll().asReversed()
        if (records.isEmpty()) {
            AlertDialog.Builder(this).setTitle("سجل العمليات")
                .setMessage("لسه مفيش عمليات محفوظة على الجهاز.")
                .setPositiveButton("تمام", null).show()
            return
        }
        val date = SimpleDateFormat("yyyy-MM-dd HH:mm", Locale.getDefault())
        val body = records.take(30).joinToString("\n\n") {
            "${it.modName} • ${it.operation}\n${date.format(Date(it.finishedAt))} • ${it.outcome}\nملفات: ${it.filesTouched}"
        }
        AlertDialog.Builder(this).setTitle("آخر ${minOf(records.size, 30)} عملية")
            .setMessage(body)
            .setNeutralButton("مسح السجل") { _, _ ->
                AlertDialog.Builder(this).setMessage("مسح سجل العمليات المحلي؟")
                    .setNegativeButton("إلغاء", null)
                    .setPositiveButton("مسح") { _, _ ->
                        OperationHistory(this).clear()
                    }.show()
            }.setPositiveButton("إغلاق", null).show()
    }

    private fun shareDiagnostics() {
        val snapshot = DiagnosticsSnapshot(this)
        val runtime = Runtime.getRuntime()
        val event = DiagnosticsSnapshot.Event(
            appVersion = snapshot.appVersion(), stage = "manual_device_snapshot",
            errorType = "none", errorMessage = "User requested local device diagnostics",
            filePath = null, elapsedMs = 0,
            javaHeapUsed = runtime.totalMemory() - runtime.freeMemory(),
            nativeHeapUsed = android.os.Debug.getNativeHeapAllocatedSize()
        )
        val payload = snapshot.create(event).toString(2)
        startActivity(Intent.createChooser(Intent(Intent.ACTION_SEND).apply {
            type = "application/json"
            putExtra(Intent.EXTRA_SUBJECT, "Funker diagnostics")
            putExtra(Intent.EXTRA_TEXT, payload)
        }, "مشاركة تقرير التشخيص"))
    }

    private fun tile(title: String, subtitle: String, color: Int, action: () -> Unit): View =
        LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(16), dp(15), dp(16), dp(15))
            background = rounded(panel, 20, color)
            isClickable = true
            isFocusable = true
            setOnClickListener { action() }
            addView(label(title, 17f, white, true))
            addView(label(subtitle, 12f, muted).apply { setPadding(0, dp(5), 0, 0) })
        }

    private fun smallTile(icon: String, title: String, subtitle: String, action: () -> Unit): View =
        LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            gravity = Gravity.CENTER_VERTICAL
            setPadding(dp(13), dp(12), dp(13), dp(12))
            background = rounded(panel, 18)
            isClickable = true; isFocusable = true; setOnClickListener { action() }
            addView(label(icon, 21f, cyan, true))
            addView(label(title, 14f, white, true))
            addView(label(subtitle, 10f, muted))
        }

    private fun infoCard(title: String, body: String, edge: Int): View =
        LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(14), dp(12), dp(14), dp(12))
            background = rounded(panel, 16, edge)
            addView(label(title, 14f, white, true))
            addView(label(body, 11f, muted).apply { setPadding(0, dp(4), 0, 0) })
        }

    private fun label(value: String, size: Float, color: Int, bold: Boolean = false) = TextView(this).apply {
        text = value; textSize = size; setTextColor(color)
        if (bold) setTypeface(typeface, Typeface.BOLD)
        textDirection = TextView.TEXT_DIRECTION_LOCALE
    }

    private fun rounded(color: Int, radius: Int, stroke: Int? = null) = GradientDrawable().apply {
        setColor(color); cornerRadius = dp(radius).toFloat()
        if (stroke != null) setStroke(dp(1), stroke)
    }
    private fun tileParams() = LinearLayout.LayoutParams(-1, -2).apply { bottomMargin = dp(10) }
    private fun dp(value: Int) = (value * resources.displayMetrics.density).toInt()
}

/** Tiny FrameLayout wrapper keeps dashboard source self-contained. */
private class FrameLayoutCompat(context: android.content.Context) : android.widget.FrameLayout(context)
