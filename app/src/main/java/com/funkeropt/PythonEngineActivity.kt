package com.funkeropt

import android.app.Activity
import android.app.AlertDialog
import android.content.Intent
import android.net.Uri
import android.os.Bundle
import android.view.ViewGroup
import android.widget.Button
import android.widget.EditText
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import android.widget.Toast
import androidx.documentfile.provider.DocumentFile
import com.chaquo.python.Python
import com.chaquo.python.android.AndroidPlatform
import com.funkeropt.history.OperationHistory
import org.json.JSONObject
import java.io.File
import java.io.FileInputStream
import java.io.FileOutputStream
import java.net.URLConnection
import java.util.concurrent.Executors

/** Runs the original fnf2 Python engine against an app-private staging copy. */
class PythonEngineActivity : Activity() {
    private val theme: FunkerThemes.Palette get() = FunkerThemes.selected(this)
    private val worker = Executors.newSingleThreadExecutor()
    private var sourceTree: Uri? = null
    private var selectedModName: String? = null
    private var outputTree: Uri? = null
    private var stagedMod: File? = null
    private var workspace: File? = null
    private var hasApplied: Boolean = false
    private var hasExported: Boolean = false

    private lateinit var sourceStatus: TextView
    private lateinit var outputStatus: TextView
    private lateinit var logView: TextView
    private lateinit var scanButton: Button
    private lateinit var applyButton: Button
    private lateinit var verifyButton: Button
    private lateinit var reportButton: Button
    private lateinit var restoreButton: Button
    private lateinit var chooseSourceButton: Button
    private lateinit var chooseOutputButton: Button
    private lateinit var charPercent: EditText
    private lateinit var scriptPercent: EditText
    private lateinit var otherPercent: EditText

    companion object {
        private const val PICK_SOURCE = 5101
        private const val PICK_OUTPUT = 5102
        private const val EXTRA_SOURCE_URI = "source_tree_uri"
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        title = "Funker — تصغير المود"
        val prefs = getSharedPreferences("funker_python_engine", MODE_PRIVATE)
        selectedModName = intent.getStringExtra("selected_mod_name")
            ?: prefs.getString("selected_mod_name", null)
        sourceTree = intent.getStringExtra(EXTRA_SOURCE_URI)?.let { Uri.parse(it) }
            ?: prefs.getString("source_uri", null)?.let { Uri.parse(it) }
        outputTree = prefs.getString("output_uri", null)?.let { Uri.parse(it) }
        prefs.getString("staged_mod", null)?.let { path -> File(path).takeIf { it.isDirectory }?.let { stagedMod = it } }
        prefs.getString("workspace", null)?.let { path -> File(path).takeIf { it.isDirectory }?.let { workspace = it } }
        hasApplied = prefs.getBoolean("has_applied", false)
        hasExported = prefs.getBoolean("has_exported", false)
        if (selectedModName != null) {
            prefs.edit().putString("selected_mod_name", selectedModName).apply()
        }
        buildUi()
        sourceTree?.let { showSource(it) }
        outputTree?.let { outputStatus.text = "مكان النسخة الأصلية: ${DocumentFile.fromTreeUri(this, it)?.name ?: "مجلد محفوظ"}" }
        if (stagedMod != null && workspace != null) {
            chooseOutputButton.isEnabled = true
            verifyButton.isEnabled = true
            reportButton.isEnabled = true
            applyButton.isEnabled = outputTree != null && !hasExported
            restoreButton.isEnabled = hasApplied
        }
    }

    private fun buildUi() {
        val bg = theme.bg
        val panel = theme.panel
        val panel2 = theme.panelAlt
        val gold = theme.gold
        val cyan = theme.cyan
        val white = theme.primary
        val muted = theme.muted

        window.statusBarColor = bg
        window.navigationBarColor = bg
        val root = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(18), dp(16), dp(18), dp(28))
            background = android.graphics.drawable.GradientDrawable(
                android.graphics.drawable.GradientDrawable.Orientation.TL_BR,
                intArrayOf(theme.bg, theme.headerB, theme.bg)
            )
        }
        val scroll = ScrollView(this).apply {
            isFillViewport = true
            clipToPadding = false
            addView(root)
        }

        val hero = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(18), dp(18), dp(18), dp(18))
            background = android.graphics.drawable.GradientDrawable(
                android.graphics.drawable.GradientDrawable.Orientation.TL_BR,
                intArrayOf(theme.headerA, theme.headerB, theme.panel)
            ).apply { cornerRadius = dp(25).toFloat(); setStroke(dp(1), 0xFF49616A.toInt()) }
            elevation = dp(5).toFloat()
        }
        val themePickerButton = button("⚙  الثيم: ${theme.name}") { FunkerThemes.showPicker(this@PythonEngineActivity) { recreate() } }.apply {
            setTextColor(theme.ink)
            backgroundTintList = android.content.res.ColorStateList.valueOf(theme.gold)
        }
        hero.addView(themePickerButton, matchWrap())
        hero.addView(label("F U N K E R   /   MOBILE OPTIMIZER", 11f, cyan).apply {
            letterSpacing = 0.10f
            setTypeface(typeface, android.graphics.Typeface.BOLD)
        }, matchWrap())
        hero.addView(label("خلّي مودك أخف.", 28f, white).apply {
            setTypeface(typeface, android.graphics.Typeface.BOLD)
            setPadding(0, dp(7), 0, dp(2))
        }, matchWrap())
        hero.addView(label("تحسين ذكي لملفات Psych Engine مع نسخة أصلية آمنة.", 13f, muted), matchWrap())
        hero.addView(label("المود المحدد  •  ${selectedModName ?: "لم يتم اختيار مود"}", 12f, white).apply {
            setPadding(dp(12), dp(10), dp(12), dp(10))
            background = android.graphics.drawable.GradientDrawable().apply {
                setColor(0x332ED1C6); cornerRadius = dp(13).toFloat()
                setStroke(dp(1), 0x665EDBD2)
            }
        }, matchWrap())
        root.addView(hero, matchWrap().apply { bottomMargin = dp(16) })

        fun section(kicker: String, title: String) {
            root.addView(label(kicker, 10f, cyan).apply {
                letterSpacing = 0.08f
                setTypeface(typeface, android.graphics.Typeface.BOLD)
            }, matchWrap())
            root.addView(label(title, 18f, white).apply {
                setTypeface(typeface, android.graphics.Typeface.BOLD)
            }, matchWrap())
        }

        section("STEP 01", "المود وإعدادات الجودة")
        val sourceCard = card(panel, 0xFF354653.toInt()).apply {
            background = rounded(panel, 21)
            addView(label("المصدر", 12f, cyan).apply { setTypeface(typeface, android.graphics.Typeface.BOLD) })
            chooseSourceButton = button("رجوع إلى مكتبة المودات") {
                startActivity(Intent(this@PythonEngineActivity, ModsLibraryActivity::class.java))
                finish()
            }
            addView(chooseSourceButton, matchWrap())
            sourceStatus = label("المود: ${selectedModName ?: "لم يتم اختيار مود"}", 12f, white)
            addView(sourceStatus, matchWrap())
        }
        root.addView(sourceCard, matchWrap().apply { bottomMargin = dp(12) })

        val settings = card(panel2, 0xFF4B555F.toInt()).apply {
            background = rounded(panel2, 21)
            addView(label("نسب التصغير", 14f, gold).apply { setTypeface(typeface, android.graphics.Typeface.BOLD) })
            addView(label("اختار نسبة مناسبة لكل فئة. تقدر تسيب أي فئة على 0%.", 11f, muted))
            charPercent = numberInput("الشخصيات", "50")
            scriptPercent = numberInput("صور السكريبت والخلفيات", "20")
            otherPercent = numberInput("باقي الصور", "0")
            addView(label("الشخصيات", 12f, white)); addView(charPercent, matchWrap())
            addView(label("السكريبت والخلفيات", 12f, white)); addView(scriptPercent, matchWrap())
            addView(label("باقي الصور", 12f, white)); addView(otherPercent, matchWrap())
            addView(label("النطاق المسموح: 0 – 95% لكل فئة.", 10f, cyan))
        }
        root.addView(settings, matchWrap().apply { bottomMargin = dp(15) })

        section("STEP 02", "تنفيذ التحسين")
        val pipeline = card(panel, 0xFF8D7446.toInt()).apply {
            background = rounded(panel, 21)
            addView(label("ابدأ بالفحص، وبعدها اختار مكان النسخة الاحتياطية.", 11f, muted))
            scanButton = button("①  فحص المود وإنشاء الخطة") { scanMod() }
            scanButton.isEnabled = sourceTree != null
            addView(scanButton, matchWrap())
            chooseOutputButton = button("②  اختيار مجلد النسخ الاحتياطية") { pickTree(PICK_OUTPUT, true) }
            chooseOutputButton.isEnabled = false
            addView(chooseOutputButton, matchWrap())
            outputStatus = label("مكان النسخة الأصلية لم يتم اختياره.", 11f, white)
            addView(outputStatus, matchWrap())
            applyButton = button("③  حفظ الأصل وتطبيق النسخة المحسّنة") { applyAndExport() }
            applyButton.isEnabled = false
            addView(applyButton, matchWrap())
        }
        root.addView(pipeline, matchWrap().apply { bottomMargin = dp(15) })

        section("TOOLS", "الأدوات والحماية")
        val tools = card(panel, 0xFF354653.toInt()).apply {
            background = rounded(panel, 21)
            verifyButton = button("التحقق من الملفات والتعديلات") { runEngineAction("verify") }
            verifyButton.isEnabled = false
            addView(verifyButton, matchWrap())
            reportButton = button("إنشاء تقرير المحرك") { runEngineAction("report") }
            reportButton.isEnabled = false
            addView(reportButton, matchWrap())
            restoreButton = button("استعادة النسخة المؤقتة") { confirmRestore() }
            restoreButton.isEnabled = false
            addView(restoreButton, matchWrap())
        }
        root.addView(tools, matchWrap())
        root.addView(button("فتح النظام المتقدم  ↗") {
            startActivity(Intent(this, MainActivity::class.java))
        }, matchWrap().apply { topMargin = dp(14) })

        logView = label("جاهز للفحص. اختار نسب التصغير وابدأ.", 12f, white).apply {
            setPadding(dp(16), dp(15), dp(16), dp(15))
            background = android.graphics.drawable.GradientDrawable().apply {
                setColor(0xFF151B22.toInt()); cornerRadius = dp(19).toFloat()
                setStroke(dp(1), 0xFF34414D.toInt())
            }
        }
        root.addView(logView, matchWrap().apply { topMargin = dp(12) })
        setContentView(scroll)
        root.post {
            for (i in 0 until root.childCount) {
                val child = root.getChildAt(i)
                child.alpha = 0f
                child.translationY = dp(22).toFloat()
                child.animate().alpha(1f).translationY(0f)
                    .setStartDelay((i * 55L).coerceAtMost(550L))
                    .setDuration(430L).start()
            }
        }
    }

    private fun card(color: Int, edge: Int) = LinearLayout(this).apply {
        orientation = LinearLayout.VERTICAL
        setPadding(dp(14), dp(13), dp(14), dp(13))
        background = android.graphics.drawable.GradientDrawable().apply {
            setColor(color); cornerRadius = dp(18).toFloat(); setStroke(dp(1), edge)
        }
        elevation = dp(3).toFloat()
    }

    private fun rounded(color: Int, radius: Int) = android.graphics.drawable.GradientDrawable().apply {
        setColor(color); cornerRadius = dp(radius).toFloat()
    }

    private fun pickTree(request: Int, write: Boolean) {
        val flags = Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_GRANT_PERSISTABLE_URI_PERMISSION or
            (if (write) Intent.FLAG_GRANT_WRITE_URI_PERMISSION else 0)
        startActivityForResult(Intent(Intent.ACTION_OPEN_DOCUMENT_TREE).addFlags(flags), request)
    }

    @Deprecated("SAF result API retained for minSdk 28 compatibility")
    override fun onActivityResult(requestCode: Int, resultCode: Int, data: Intent?) {
        super.onActivityResult(requestCode, resultCode, data)
        if (resultCode != RESULT_OK) return
        val uri = data?.data ?: return
        when (requestCode) {
            PICK_SOURCE -> {
                runCatching { contentResolver.takePersistableUriPermission(uri, Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_GRANT_WRITE_URI_PERMISSION) }
                    .onFailure { showLog("تعذر حفظ صلاحية قراءة المجلد: ${it.message}"); return }
                sourceTree = uri
                selectedModName = null
                getSharedPreferences("funker_python_engine", MODE_PRIVATE).edit()
                    .putString("source_uri", uri.toString()).remove("selected_mod_name").remove("staged_mod").remove("workspace")
                    .putBoolean("has_applied", false).putBoolean("has_exported", false).apply()
                stagedMod = null
                workspace = null
                hasApplied = false
                hasExported = false
                scanButton.isEnabled = true
                chooseOutputButton.isEnabled = false
                applyButton.isEnabled = false
                verifyButton.isEnabled = false
                reportButton.isEnabled = false
                restoreButton.isEnabled = false
                showSource(uri)
            }
            PICK_OUTPUT -> {
                val source = sourceTree ?: return
                if (overlaps(source, uri)) {
                    showLog("مكان النسخة الاحتياطية لازم يكون خارج مجلد المود.")
                    return
                }
                runCatching {
                    contentResolver.takePersistableUriPermission(
                        uri, Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_GRANT_WRITE_URI_PERMISSION
                    )
                }.onFailure { showLog("تعذر حفظ صلاحية مجلد الإخراج: ${it.message}"); return }
                outputTree = uri
                getSharedPreferences("funker_python_engine", MODE_PRIVATE).edit().putString("output_uri", uri.toString()).apply()
                outputStatus.text = "مكان النسخة الأصلية: ${DocumentFile.fromTreeUri(this, uri)?.name ?: "مجلد محدد"}"
                applyButton.isEnabled = stagedMod != null && !hasExported
            }
        }
    }

    /** Resolve a selected child through the original persisted SAF tree grant.
     * A synthetic tree URI for a child does not carry its own persisted permission.
     */
    private fun resolveSourceFolder(treeUri: Uri): DocumentFile? {
        val treeRoot = DocumentFile.fromTreeUri(this, treeUri) ?: return null
        val childName = selectedModName ?: return treeRoot
        return treeRoot.findFile(childName)
    }

    private fun scanMod() {
        val uri = sourceTree ?: return
        val cp = percent(charPercent) ?: return
        val sp = percent(scriptPercent) ?: return
        val op = percent(otherPercent) ?: return
        hasApplied = false
        hasExported = false
        stagedMod = null
        workspace = null
        getSharedPreferences("funker_python_engine", MODE_PRIVATE).edit()
            .remove("staged_mod").remove("workspace").putBoolean("has_applied", false).putBoolean("has_exported", false).apply()
        setBusy(true, "جاري تجهيز نسخة آمنة من المود...")
        worker.execute {
            val result = runCatching {
                val rootDoc = resolveSourceFolder(uri)
                    ?: error("مجلد المود غير متاح أو صلاحية الوصول غير موجودة")
                check(rootDoc.exists() && rootDoc.isDirectory) { "المصدر ليس مجلدًا" }
                val totalBytes = measureTree(rootDoc)
                val required = (totalBytes * 1.35).toLong() + 128L * 1024 * 1024
                check(cacheDir.usableSpace >= required) {
                    "المساحة المؤقتة غير كافية. المطلوب تقريبًا ${formatBytes(required)}، والمتاح ${formatBytes(cacheDir.usableSpace)}."
                }
                val work = File(cacheDir, "funker-python-work").apply {
                    deleteRecursively()
                    mkdirs()
                }
                val safeName = safeName(rootDoc.name ?: "SelectedMod")
                val mod = File(work, safeName).apply { mkdirs() }
                copySafToLocal(rootDoc, mod) { done, total, path ->
                    updateLog("نسخ ملفات المود: $done / $total\n$path")
                }
                updateLog("تم تجهيز النسخة المؤقتة. بدء محرك Python...")
                val json = callPython("scan", mod.absolutePath, work.absolutePath, cp, sp, op)
                val payload = JSONObject(json)
                check(payload.optBoolean("ok")) { payload.optString("error", "فشل تحليل المود") + "\n" + payload.optString("log") }
                stagedMod = mod
                workspace = work
                getSharedPreferences("funker_python_engine", MODE_PRIVATE).edit()
                    .putString("staged_mod", mod.absolutePath).putString("workspace", work.absolutePath).apply()
                OperationHistory(this).append(OperationHistory(this).newRecord(
                    operation = "python_scan", modName = rootDoc.name ?: safeName,
                    startedAt = System.currentTimeMillis(), outcome = "success",
                    filesTouched = payload.optInt("image_count"), bytesProcessed = totalBytes
                ))
                payload.toString(2)
            }
            runOnUiThread {
                setBusy(false, "")
                if (result.isSuccess) {
                    val out = result.getOrThrow()
                    logView.text = "اكتمل فحص محرك Python.\n$out"
                    chooseOutputButton.isEnabled = true
                    applyButton.isEnabled = outputTree != null && !hasExported
                    verifyButton.isEnabled = true
                    reportButton.isEnabled = true
                    restoreButton.isEnabled = false
                } else {
                    logView.text = "فشل الفحص:\n${result.exceptionOrNull()?.message ?: "خطأ غير معروف"}"
                    applyButton.isEnabled = false
                }
            }
        }
    }

    private fun applyAndExport() {
        val mod = stagedMod ?: return
        val work = workspace ?: return
        if (outputTree == null) {
            pickTree(PICK_OUTPUT, true)
            return
        }
        val sourceUri = sourceTree ?: return
        setBusy(true, "جاري تطبيق الخطة على النسخة المؤقتة...")
        worker.execute {
            val result = runCatching {
                val startedAt = System.currentTimeMillis()
                val payload = JSONObject(callPython("apply", mod.absolutePath, work.absolutePath))
                check(payload.optBoolean("ok")) {
                    payload.optString("error", "فشل تطبيق الخطة") + "\n" + payload.optString("log")
                }
                val original = resolveSourceFolder(sourceUri) ?: error("المود الأصلي غير متاح")
                val backupRoot = DocumentFile.fromTreeUri(this, outputTree!!) ?: error("مكان النسخة الاحتياطية غير متاح")
                check(original.isDirectory && backupRoot.isDirectory) { "تأكد إن المود ومجلد النسخ الاحتياطية مجلدان صالحان." }
                val stamp = java.text.SimpleDateFormat("yyyyMMdd_HHmmss", java.util.Locale.US).format(java.util.Date())
                val backupName = safeName("${original.name ?: mod.name}_$stamp")
                val backup = backupRoot.createDirectory(backupName) ?: error("تعذر إنشاء مجلد النسخة الاحتياطية")
                updateLog("جاري حفظ المود الأصلي في النسخ الاحتياطية...")
                try {
                    copySafToSaf(original, backup) { done, total, path ->
                        updateLog("نسخ الأصل: $done / $total\n$path")
                    }
                    check(countFiles(backup) == countFiles(original) && measureTree(backup) == measureTree(original)) {
                        "فشل التحقق من النسخة الاحتياطية؛ لم يتم تغيير المود الأصلي."
                    }
                } catch (e: Exception) {
                    deleteRecursively(backup)
                    throw e
                }
                updateLog("النسخة الاحتياطية سليمة. جاري استبدال ملفات المود...")
                try {
                    deleteChildren(original)
                    val created = ArrayList<DocumentFile>()
                    copyLocalToSaf(mod, original, created) { done, total, path ->
                        updateLog("استبدال ملفات المود: $done / $total\n$path")
                    }
                    val expectedFiles = mod.walkTopDown().filter { it.isFile }.toList()
                    check(countFiles(original) == expectedFiles.size && measureTree(original) == expectedFiles.sumOf { it.length() }) {
                        "التحقق من ملفات النسخة المستبدلة لم ينجح."
                    }
                } catch (replaceError: Exception) {
                    updateLog("حدثت مشكلة أثناء الاستبدال. جاري استعادة الأصل...")
                    runCatching {
                        deleteChildren(original)
                        copySafToSaf(backup, original) { _, _, _ -> }
                    }.onFailure { restoreError ->
                        throw IllegalStateException("فشل الاستبدال وفشلت الاستعادة التلقائية أيضًا. النسخة الأصلية محفوظة هنا: $backupName. سبب الاستعادة: ${restoreError.message}", replaceError)
                    }
                    throw IllegalStateException("فشل الاستبدال، وتمت استعادة المود الأصلي من النسخة الاحتياطية. السبب: ${replaceError.message}", replaceError)
                }
                hasApplied = true
                hasExported = true
                getSharedPreferences("funker_python_engine", MODE_PRIVATE).edit()
                    .putBoolean("has_applied", true).putBoolean("has_exported", true).apply()
                OperationHistory(this).append(OperationHistory(this).newRecord(
                    operation = "python_apply_replace", modName = original.name ?: mod.name,
                    startedAt = startedAt, outcome = "success", filesTouched = countFiles(original),
                    bytesProcessed = measureTree(original)
                ))
                "${payload.optString("log")}\n\nتم استبدال المود بالنسخة المحسّنة.\nالنسخة الأصلية محفوظة في: ${backupRoot.name}/$backupName"
            }
            runOnUiThread {
                setBusy(false, "")
                logView.text = result.fold(
                    { hasApplied = true; hasExported = true; restoreButton.isEnabled = true; applyButton.isEnabled = false; "اكتمل تحسين المود واستبداله.\n$it" },
                    { "فشل التنفيذ: \n${it.message ?: "خطأ غير معروف"}" }
                )
            }
        }
    }

    private fun copySafToSaf(source: DocumentFile, destination: DocumentFile, progress: (Int, Int, String) -> Unit) {
        val total = countFiles(source)
        var done = 0
        fun walk(from: DocumentFile, to: DocumentFile) {
            for (child in from.listFiles()) {
                val name = safeName(child.name ?: "unnamed")
                if (child.isDirectory) {
                    val dir = to.createDirectory(name) ?: error("تعذر إنشاء المجلد $name")
                    walk(child, dir)
                } else {
                    val mime = URLConnection.guessContentTypeFromName(name) ?: "application/octet-stream"
                    val target = to.createFile(mime, name) ?: error("تعذر إنشاء الملف $name")
                    contentResolver.openInputStream(child.uri)?.use { input ->
                        contentResolver.openOutputStream(target.uri, "wt")?.use { output -> input.copyTo(output, 64 * 1024) }
                            ?: error("تعذرت الكتابة إلى $name")
                    } ?: error("تعذرت قراءة $name")
                    done++
                    if (done % 20 == 0 || done == total) progress(done, total, name)
                }
            }
        }
        walk(source, destination)
    }

    private fun deleteChildren(directory: DocumentFile) {
        directory.listFiles().forEach { deleteRecursively(it) }
    }

    private fun deleteRecursively(document: DocumentFile) {
        if (document.isDirectory) document.listFiles().forEach { deleteRecursively(it) }
        check(document.delete()) { "تعذر حذف ${document.name ?: "عنصر"}" }
    }

    private fun runEngineAction(action: String) {
        val mod = stagedMod ?: return
        val work = workspace ?: return
        setBusy(true, "جاري تنفيذ $action ...")
        worker.execute {
            val startedAt = System.currentTimeMillis()
            val result = runCatching {
                val payload = JSONObject(callPython(action, mod.absolutePath, work.absolutePath))
                check(payload.optBoolean("ok")) { payload.optString("error", "فشل تنفيذ العملية") }
                payload.optString("log", payload.toString(2))
            }
            OperationHistory(this).append(OperationHistory(this).newRecord(
                operation = "python_$action", modName = mod.name, startedAt = startedAt,
                outcome = if (result.isSuccess) "success" else "failed",
                note = result.exceptionOrNull()?.message.orEmpty()
            ))
            if (action == "restore" && result.isSuccess) {
                hasApplied = false
                getSharedPreferences("funker_python_engine", MODE_PRIVATE).edit().putBoolean("has_applied", false).apply()
            }
            runOnUiThread {
                setBusy(false, "")
                logView.text = result.fold(
                    { "نتيجة $action:\n$it" },
                    { "تعذر تنفيذ $action:\n${it.message ?: "خطأ غير معروف"}" }
                )
            }
        }
    }

    private fun confirmRestore() {
        AlertDialog.Builder(this)
            .setTitle("استعادة النسخة المؤقتة")
            .setMessage("هيتم إرجاع الملفات المعدلة داخل مساحة العمل المؤقتة فقط. مجلد المود الأصلي مش هيتغير.")
            .setNegativeButton("إلغاء", null)
            .setPositiveButton("استعادة") { _, _ -> runEngineAction("restore"); restoreButton.isEnabled = false }
            .show()
    }

    private fun callPython(method: String, vararg args: Any): String {
        if (!Python.isStarted()) Python.start(AndroidPlatform(this))
        val module = Python.getInstance().getModule("android_bridge")
        return module.callAttr(method, *args).toString()
    }

    private fun copySafToLocal(
        source: DocumentFile,
        destination: File,
        progress: (Int, Int, String) -> Unit
    ) {
        var done = 0
        val total = countFiles(source)
        fun walk(directory: DocumentFile, local: File) {
            for (child in directory.listFiles()) {
                val name = safeName(child.name ?: "unnamed")
                val target = File(local, name)
                check(target.canonicalPath.startsWith(local.canonicalPath + File.separator)) { "مسار ملف غير آمن" }
                if (child.isDirectory) {
                    check(target.mkdirs() || target.isDirectory) { "تعذر إنشاء مجلد ${child.name}" }
                    walk(child, target)
                } else {
                    contentResolver.openInputStream(child.uri)?.use { input ->
                        FileOutputStream(target).use { output -> input.copyTo(output, 64 * 1024) }
                    } ?: error("تعذر قراءة ${child.name}")
                    done++
                    if (done % 20 == 0 || done == total) progress(done, total, child.name ?: target.name)
                }
            }
        }
        walk(source, destination)
    }

    private fun copyLocalToSaf(
        source: File,
        destination: DocumentFile,
        created: MutableList<DocumentFile>,
        progress: (Int, Int, String) -> Unit
    ) {
        val files = source.walkTopDown().filter { it.isFile }.toList()
        var done = 0
        fun walk(local: File, remote: DocumentFile) {
            local.listFiles()?.sortedBy { it.name }?.forEach { child ->
                if (child.isDirectory) {
                    val dir = remote.createDirectory(child.name) ?: error("تعذر إنشاء ${child.name}")
                    created += dir
                    walk(child, dir)
                } else {
                    val mime = URLConnection.guessContentTypeFromName(child.name) ?: "application/octet-stream"
                    val doc = remote.createFile(mime, child.name) ?: error("تعذر إنشاء ${child.name}")
                    created += doc
                    FileInputStream(child).use { input ->
                        contentResolver.openOutputStream(doc.uri, "wt")?.use { output -> input.copyTo(output, 64 * 1024) }
                            ?: error("تعذر الكتابة إلى ${child.name}")
                    }
                    done++
                    if (done % 20 == 0 || done == files.size) progress(done, files.size, child.name)
                }
            }
        }
        walk(source, destination)
    }

    private fun measureTree(root: DocumentFile): Long {
        var total = 0L
        val stack = ArrayDeque<DocumentFile>()
        stack.add(root)
        while (stack.isNotEmpty()) {
            val current = stack.removeLast()
            for (child in current.listFiles()) {
                if (child.isDirectory) stack.add(child) else total += child.length().coerceAtLeast(0)
            }
        }
        return total
    }

    private fun countFiles(root: DocumentFile): Int {
        var count = 0
        val stack = ArrayDeque<DocumentFile>()
        stack.add(root)
        while (stack.isNotEmpty()) {
            for (child in stack.removeLast().listFiles()) {
                if (child.isDirectory) stack.add(child) else count++
            }
        }
        return count
    }

    private fun overlaps(first: Uri, second: Uri): Boolean = runCatching {
        if (first.authority != second.authority) return@runCatching false
        val a = android.provider.DocumentsContract.getTreeDocumentId(first).trimEnd('/')
        val b = android.provider.DocumentsContract.getTreeDocumentId(second).trimEnd('/')
        a == b || a.startsWith("$b/") || b.startsWith("$a/")
    }.getOrDefault(first == second)

    private fun showSource(uri: Uri) {
        sourceStatus.text = "المود: ${selectedModName ?: DocumentFile.fromTreeUri(this, uri)?.name ?: "مجلد محدد"}"
    }

    private fun percent(field: EditText): Int? {
        val value = field.text.toString().toIntOrNull()
        if (value == null || value !in 0..95) {
            field.error = "اكتب رقمًا من 0 إلى 95"
            return null
        }
        return value
    }

    private fun safeName(name: String): String {
        require(name.isNotBlank() && name != "." && name != ".." &&
            !name.contains('/') && !name.contains('\\') && name.length <= 255) {
            "اسم ملف غير صالح أو أطول من الحد المسموح: $name"
        }
        return name
    }

    private fun setBusy(busy: Boolean, message: String) {
        runOnUiThread {
            chooseSourceButton.isEnabled = !busy
            scanButton.isEnabled = !busy && sourceTree != null
            chooseOutputButton.isEnabled = !busy && stagedMod != null
            applyButton.isEnabled = !busy && stagedMod != null && outputTree != null && !hasExported
            verifyButton.isEnabled = !busy && stagedMod != null
            reportButton.isEnabled = !busy && stagedMod != null
            restoreButton.isEnabled = !busy && hasApplied && stagedMod != null
            if (message.isNotBlank()) logView.text = message
        }
    }

    private fun updateLog(message: String) = runOnUiThread { logView.text = message }
    private fun showLog(message: String) { logView.text = message }

    private fun button(value: String, action: () -> Unit) = Button(this).apply {
        text = value
        isAllCaps = false
        setTextColor(theme.ink)
        backgroundTintList = android.content.res.ColorStateList.valueOf(theme.gold)
        setPadding(dp(14), dp(13), dp(14), dp(13))
        elevation = dp(3).toFloat()
        stateListAnimator = null
        textSize = 13f
        typeface = android.graphics.Typeface.create("sans-serif-medium", android.graphics.Typeface.NORMAL)
        setOnClickListener {
            animate().scaleX(0.985f).scaleY(0.985f).setDuration(75L).withEndAction {
                animate().scaleX(1f).scaleY(1f).setDuration(110L).start()
            }.start()
            action()
        }
    }

    private fun label(value: String, size: Float, color: Int) = TextView(this).apply {
        text = value
        textSize = size
        setTextColor(color)
        setPadding(dp(3), dp(7), dp(3), dp(7))
    }

    private fun numberInput(hintText: String, value: String) = EditText(this).apply {
        hint = hintText
        setText(value)
        inputType = android.text.InputType.TYPE_CLASS_NUMBER
        setTextColor(theme.primary)
        setHintTextColor(theme.muted)
        backgroundTintList = android.content.res.ColorStateList.valueOf(theme.cyan)
        setPadding(dp(12), dp(8), dp(12), dp(8))
        textSize = 15f
    }

    private fun matchWrap() = LinearLayout.LayoutParams(
        ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT
    ).apply { bottomMargin = dp(5) }

    private fun dp(value: Int) = (value * resources.displayMetrics.density).toInt()
    private fun formatBytes(bytes: Long): String = when {
        bytes >= 1024L * 1024 * 1024 -> String.format("%.2f GiB", bytes / 1024.0 / 1024 / 1024)
        bytes >= 1024L * 1024 -> String.format("%.1f MiB", bytes / 1024.0 / 1024)
        else -> "$bytes B"
    }

    override fun onDestroy() {
        worker.shutdown()
        super.onDestroy()
    }
}
