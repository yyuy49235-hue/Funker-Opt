package com.funkeropt

import android.app.Activity
import android.content.Intent
import android.net.Uri
import android.os.Bundle
import android.view.ViewGroup
import android.widget.Button
import android.widget.EditText
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import androidx.documentfile.provider.DocumentFile
import com.funkeropt.plugins.PluginArchiveInspector
import com.funkeropt.terminal.SafeTerminalSession
import com.funkeropt.updates.UpdateIntegrityVerifier
import java.util.concurrent.Executors

/** Exposes safe utility modules without granting a system shell or executing imported plugins. */
class UtilityToolsActivity : Activity() {
    private val worker = Executors.newSingleThreadExecutor()
    private var workTree: Uri? = null
    private var updateFile: Uri? = null
    private var terminal: SafeTerminalSession? = null
    private lateinit var terminalInput: EditText
    private lateinit var expectedHash: EditText
    private lateinit var output: TextView
    private lateinit var terminalStatus: TextView
    private lateinit var hashStatus: TextView

    companion object {
        private const val PICK_PLUGIN = 6101
        private const val PICK_TREE = 6102
        private const val PICK_UPDATE = 6103
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        window.statusBarColor = 0xFF080A18.toInt()
        window.navigationBarColor = 0xFF080A18.toInt()
        val root = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(16), dp(18), dp(16), dp(26))
            setBackgroundColor(0xFF080A18.toInt())
        }
        root.addView(label("أدوات Funker الإضافية", 22f, 0xFFF2F6FF.toInt(), true), match())
        root.addView(label("فحص آمن • طرفية مقيدة • تحقق SHA-256", 12f, 0xFFA0ACCD.toInt()), match())

        root.addView(card("فحص حزم الإضافات ZIP", "يفحص مسارات ZIP الخطرة، حجم فك الضغط، manifest والملفات التنفيذية. لا يشغّل الإضافة.") {
            addView(button("اختيار ملف ZIP وفحصه") { pick(PICK_PLUGIN, "application/zip") }, match())
        }, match())

        root.addView(card("الطرفية الآمنة", "مجموعة أوامر قراءة فقط داخل مجلد تختاره. ليست Shell ولا تنفّذ أوامر النظام.") {
            addView(button("اختيار مجلد العمل") { pick(PICK_TREE, null) }, match())
            terminalStatus = label("لم يتم اختيار مجلد.", 11f, 0xFFA0ACCD.toInt())
            addView(terminalStatus, match())
            terminalInput = EditText(this@UtilityToolsActivity).apply {
                hint = "help أو ls أو find images .png"
                setTextColor(0xFFFFFFFF.toInt()); setHintTextColor(0xFF8F9BB9.toInt())
                backgroundTintList = android.content.res.ColorStateList.valueOf(0xFF00CDFF.toInt())
            }
            addView(terminalInput, match())
            addView(button("تنفيذ الأمر الآمن") { runTerminal() }, match())
        }, match())

        root.addView(card("التحقق من سلامة التحديث", "احسب SHA-256 لملف محلي وقارنه ببصمة موثوقة أدخلتها بنفسك.") {
            addView(button("اختيار ملف التحديث") { pick(PICK_UPDATE, "*/*") }, match())
            expectedHash = EditText(this@UtilityToolsActivity).apply {
                hint = "Expected SHA-256 (64 hex chars)"
                setTextColor(0xFFFFFFFF.toInt()); setHintTextColor(0xFF8F9BB9.toInt())
                backgroundTintList = android.content.res.ColorStateList.valueOf(0xFF9D53FF.toInt())
            }
            addView(expectedHash, match())
            addView(button("احسب وتحقق") { verifyUpdate() }, match())
            hashStatus = label("لم يتم اختيار ملف.", 11f, 0xFFA0ACCD.toInt())
            addView(hashStatus, match())
        }, match())

        output = label("نتائج الأدوات هتظهر هنا.", 12f, 0xFFEAF0F6.toInt()).apply {
            setPadding(dp(14), dp(14), dp(14), dp(14))
            background = rounded(0xFF14182E.toInt(), 16)
        }
        root.addView(output, match())
        setContentView(ScrollView(this).apply { isFillViewport = true; addView(root) })
    }

    private fun pick(request: Int, mime: String?) {
        if (request == PICK_TREE) {
            val intent = Intent(Intent.ACTION_OPEN_DOCUMENT_TREE).addFlags(
                Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_GRANT_PERSISTABLE_URI_PERMISSION
            )
            startActivityForResult(intent, request)
        } else {
            val intent = Intent(Intent.ACTION_OPEN_DOCUMENT).apply {
                addCategory(Intent.CATEGORY_OPENABLE); type = mime ?: "*/*"
                addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_GRANT_PERSISTABLE_URI_PERMISSION)
            }
            startActivityForResult(intent, request)
        }
    }

    @Deprecated("SAF picker compatibility")
    override fun onActivityResult(requestCode: Int, resultCode: Int, data: Intent?) {
        super.onActivityResult(requestCode, resultCode, data)
        if (resultCode != RESULT_OK) return
        val uri = data?.data ?: return
        when (requestCode) {
            PICK_PLUGIN -> inspectPlugin(uri)
            PICK_TREE -> {
                runCatching { contentResolver.takePersistableUriPermission(uri, Intent.FLAG_GRANT_READ_URI_PERMISSION) }
                    .onFailure { output.text = "تعذر حفظ صلاحية المجلد: ${it.message}"; return }
                workTree = uri
                terminal = runCatching { SafeTerminalSession(this, uri) }.getOrNull()
                terminalStatus.text = "مجلد العمل: ${DocumentFile.fromTreeUri(this, uri)?.name ?: "محدد"}"
                output.text = "الطرفية جاهزة. اكتب help لعرض الأوامر المتاحة."
            }
            PICK_UPDATE -> {
                runCatching { contentResolver.takePersistableUriPermission(uri, Intent.FLAG_GRANT_READ_URI_PERMISSION) }
                updateFile = uri
                hashStatus.text = "الملف: ${DocumentFile.fromSingleUri(this, uri)?.name ?: "تم الاختيار"}"
            }
        }
    }

    private fun inspectPlugin(uri: Uri) {
        output.text = "جاري فحص الحزمة..."
        worker.execute {
            val result = runCatching {
                val stream = contentResolver.openInputStream(uri) ?: error("تعذر فتح الملف")
                PluginArchiveInspector().inspect(stream)
            }
            runOnUiThread {
                output.text = result.fold({ r ->
                    buildString {
                        appendLine(if (r.safeToReview) "الحزمة اجتازت فحص البنية الأولي" else "الحزمة تحتاج رفضًا أو مراجعة")
                        appendLine("Entries: ${r.entryCount} • Expanded: ${r.expandedBytes} bytes")
                        appendLine("Manifest: ${r.manifestFound}")
                        if (r.suspiciousFiles.isNotEmpty()) appendLine("ملفات تنفيذية: ${r.suspiciousFiles.joinToString()}")
                        r.blockedReasons.forEach { appendLine("• $it") }
                        append("ملاحظة: اجتياز الفحص لا يعني أن الإضافة موثوقة أو قابلة للتنفيذ.")
                    }
                }, { "فشل فحص ZIP: ${it.message}" })
            }
        }
    }

    private fun runTerminal() {
        val session = terminal ?: run { output.text = "اختار مجلد العمل الأول."; return }
        val command = terminalInput.text.toString()
        if (command.isBlank()) return
        worker.execute {
            val result = runCatching { session.execute(command) }
            runOnUiThread {
                output.text = result.fold({
                    "${it.command}  •  exit ${it.exitCode}${if (it.requiresConfirmation) "  •  blocked" else ""}\n${it.text}"
                }, { "تعذر تنفيذ الأمر: ${it.message}" })
            }
        }
    }

    private fun verifyUpdate() {
        val uri = updateFile ?: run { hashStatus.text = "اختار الملف الأول."; return }
        val expected = expectedHash.text.toString().trim()
        if (!expected.matches(Regex("(?i)(sha256:)?[0-9a-f]{64}"))) {
            expectedHash.error = "أدخل بصمة SHA-256 صحيحة من 64 خانة"
            return
        }
        hashStatus.text = "جاري حساب SHA-256..."
        worker.execute {
            val result = runCatching {
                val stream = contentResolver.openInputStream(uri) ?: error("تعذر فتح الملف")
                val actual = UpdateIntegrityVerifier.sha256(stream)
                actual to UpdateIntegrityVerifier.verify(actual, expected)
            }
            runOnUiThread {
                hashStatus.text = result.fold({ (actual, valid) ->
                    "${if (valid) "البصمة متطابقة" else "البصمة غير متطابقة"}\nSHA-256: $actual"
                }, { "فشل التحقق: ${it.message}" })
            }
        }
    }

    private fun card(title: String, description: String, build: LinearLayout.() -> Unit) = LinearLayout(this).apply {
        orientation = LinearLayout.VERTICAL
        setPadding(dp(14), dp(13), dp(14), dp(13))
        background = android.graphics.drawable.GradientDrawable().apply {
            setColor(0xFF14182E.toInt()); cornerRadius = dp(18).toFloat(); setStroke(dp(1), 0xFF6944B8.toInt())
        }
        addView(label(title, 15f, 0xFF00CDFF.toInt(), true))
        addView(label(description, 11f, 0xFFA0ACCD.toInt()))
        build()
    }

    private fun button(value: String, action: () -> Unit) = Button(this).apply {
        text = value; isAllCaps = false; setTextColor(0xFFF2F6FF.toInt())
        backgroundTintList = android.content.res.ColorStateList.valueOf(0xFF293456.toInt())
        setOnClickListener { action() }
    }
    private fun label(value: String, size: Float, color: Int, bold: Boolean = false) = TextView(this).apply {
        text = value; textSize = size; setTextColor(color)
        if (bold) setTypeface(typeface, android.graphics.Typeface.BOLD)
        setPadding(0, dp(4), 0, dp(5))
    }
    private fun rounded(color: Int, radius: Int) = android.graphics.drawable.GradientDrawable().apply {
        setColor(color); cornerRadius = dp(radius).toFloat()
    }
    private fun match() = LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT)
        .apply { bottomMargin = dp(10) }
    private fun dp(v: Int) = (v * resources.displayMetrics.density).toInt()

    override fun onDestroy() { worker.shutdown(); super.onDestroy() }
}
