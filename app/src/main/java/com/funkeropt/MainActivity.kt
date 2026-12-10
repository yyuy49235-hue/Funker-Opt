package com.funkeropt

import android.app.Activity
import android.content.Intent
import android.graphics.Color
import android.graphics.Typeface
import android.net.Uri
import android.provider.DocumentsContract
import android.os.Bundle
import android.view.Gravity
import android.view.ViewGroup
import android.widget.Button
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import androidx.documentfile.provider.DocumentFile
import com.funkeropt.analysis.ModAnalysisEngine
import com.funkeropt.core.ModAnalysisReport
import com.funkeropt.reports.ReportExporter
import com.funkeropt.optimization.OptimizationPlanner
import com.funkeropt.optimization.OptimizationExecutor
import com.funkeropt.optimization.OptimizationPreview
import com.funkeropt.optimization.OptimizationPlanValidator
import com.funkeropt.learning.LocalLearningStore
import com.funkeropt.resources.ResourcePolicy
import com.funkeropt.resources.ModProfileStore
import com.funkeropt.history.OperationHistory
import java.util.concurrent.Executors

class MainActivity : Activity() {
    private val bg = Color.rgb(16, 21, 29)
    private val panel = Color.rgb(27, 35, 46)
    private val accent = Color.rgb(115, 224, 178)
    private val muted = Color.rgb(166, 179, 194)
    private val worker = Executors.newSingleThreadExecutor()

    private lateinit var folderStatus: TextView
    private lateinit var scanStatus: TextView
    private lateinit var chooseButton: Button
    private lateinit var scanButton: Button
    private lateinit var exportJsonButton: Button
    private lateinit var exportHtmlButton: Button
    private lateinit var planButton: Button
    private lateinit var executeButton: Button
    private var selectedTreeUri: Uri? = null
    @Volatile private var latestReport: ModAnalysisReport? = null
    @Volatile private var latestPlan: OptimizationPlanner.Plan? = null

    companion object {
        private const val REQUEST_PICK_FOLDER = 4101
        private const val REQUEST_EXPORT_JSON = 4102
        private const val REQUEST_EXPORT_HTML = 4103
        private const val REQUEST_PICK_OUTPUT = 4104
        private const val PREFS = "funker_opt_settings"
        private const val KEY_TREE_URI = "selected_mod_tree_uri"
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        window.statusBarColor = bg
        window.navigationBarColor = bg

        val content = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(20), dp(28), dp(20), dp(24))
            setBackgroundColor(bg)
        }
        content.addView(text("FUNKER-OPT", 29f, accent, true).apply {
            gravity = Gravity.CENTER
            letterSpacing = 0.08f
        }, matchWrap())
        content.addView(text("مركز تحسين مودات Psych Engine", 15f, Color.WHITE).apply {
            gravity = Gravity.CENTER
            setPadding(0, dp(4), 0, dp(5))
        }, matchWrap())
        content.addView(text("الإصدار 0.5.0 • التحليل والتحسين الآمن", 12f, muted).apply {
            gravity = Gravity.CENTER
            setPadding(0, 0, 0, dp(22))
        }, matchWrap())

        content.addView(sectionTitle("1. مجلد المود"), matchWrap())
        folderStatus = text("مفيش مجلد متحدد لسه.", 13f, Color.WHITE).apply {
            setPadding(dp(14), dp(12), dp(14), dp(12))
            setBackgroundColor(panel)
        }
        content.addView(folderStatus, matchWrap())

        chooseButton = Button(this).apply {
            text = "اختيار مجلد المود"
            isAllCaps = false
            setOnClickListener { openFolderPicker() }
        }
        content.addView(chooseButton, matchWrap())

        content.addView(sectionTitle("2. التحليل الشامل"), matchWrap())
        scanButton = Button(this).apply {
            text = "حلّل المود"
            isAllCaps = false
            isEnabled = false
            setOnClickListener { analyzeSelectedFolder() }
        }
        content.addView(scanButton, matchWrap())

        scanStatus = text(
            "التحليل يقرأ أسماء الملفات وأبعاد الصور وملفات Atlas ويبحث عن التكرارات والمراجع المحتملة. لن يتم تعديل أي ملف.",
            13f, Color.WHITE
        ).apply {
            setPadding(dp(14), dp(12), dp(14), dp(12))
            setBackgroundColor(panel)
        }
        content.addView(scanStatus, matchWrap())

        exportJsonButton = Button(this).apply {
            text = "تصدير تقرير JSON"
            isAllCaps = false
            isEnabled = false
            setOnClickListener { createReportDocument("application/json", "funker-analysis.json", REQUEST_EXPORT_JSON) }
        }
        content.addView(exportJsonButton, matchWrap())

        exportHtmlButton = Button(this).apply {
            text = "تصدير تقرير HTML"
            isAllCaps = false
            isEnabled = false
            setOnClickListener { createReportDocument("text/html", "funker-analysis.html", REQUEST_EXPORT_HTML) }
        }
        content.addView(exportHtmlButton, matchWrap())

        content.addView(sectionTitle("3. خطة التحسين"), matchWrap())
        planButton = Button(this).apply {
            text = "أنشئ خطة تحسين آمنة"
            isAllCaps = false
            isEnabled = false
            setOnClickListener { createOptimizationPlan() }
        }
        content.addView(planButton, matchWrap())
        executeButton = Button(this).apply {
            text = "أنشئ نسخة محسّنة في مجلد آخر"
            isAllCaps = false
            isEnabled = false
            setOnClickListener { pickOutputFolder() }
        }
        content.addView(executeButton, matchWrap())

        content.addView(text(
            "صلاحية المجلد محفوظة على الجهاز. التحليل للقراءة فقط؛ لن يتم تعديل ملفات المود. نتائج المراجع مجرد مؤشرات وليست إذنًا بحذف أي ملف.",
            12f, muted
        ).apply { setPadding(dp(4), dp(20), dp(4), 0) }, matchWrap())

        val scroll = ScrollView(this).apply {
            isFillViewport = true
            addView(content)
        }
        setContentView(scroll)
        restoreSelectedFolder()
    }

    private fun openFolderPicker() {
        val intent = Intent(Intent.ACTION_OPEN_DOCUMENT_TREE).apply {
            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_GRANT_PERSISTABLE_URI_PERMISSION)
        }
        startActivityForResult(intent, REQUEST_PICK_FOLDER)
    }

    @Deprecated("Using platform document picker for Android compatibility")
    override fun onActivityResult(requestCode: Int, resultCode: Int, data: Intent?) {
        super.onActivityResult(requestCode, resultCode, data)
        if (resultCode != RESULT_OK) return
        if (requestCode == REQUEST_PICK_OUTPUT) {
            val outputUri = data?.data ?: return
            val inputUri = selectedTreeUri ?: return
            if (overlappingTrees(inputUri, outputUri)) {
                scanStatus.text = "اختار مجلد إخراج منفصلًا؛ مينفعش يكون نفس مجلد المود أو أحد المجلدات الأب/الفرعية له."
                return
            }
            val permissionResult = runCatching {
                contentResolver.takePersistableUriPermission(
                    outputUri,
                    Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_GRANT_WRITE_URI_PERMISSION
                )
            }
            if (permissionResult.isFailure) {
                scanStatus.text = "تعذر حفظ صلاحية مجلد الإخراج: ${permissionResult.exceptionOrNull()?.message}"
                return
            }
            executeOptimization(outputUri)
            return
        }
        if (requestCode == REQUEST_EXPORT_JSON || requestCode == REQUEST_EXPORT_HTML) {
            val destination = data?.data ?: return
            val report = latestReport ?: return
            scanButton.isEnabled = false
            worker.execute {
                val outcome = runCatching {
                    val exporter = ReportExporter(contentResolver)
                    if (requestCode == REQUEST_EXPORT_JSON) exporter.writeJson(report, destination)
                    else exporter.writeHtml(report, destination)
                }
                runOnUiThread {
                    scanButton.isEnabled = selectedTreeUri != null
                    scanStatus.text = outcome.fold(
                        { "تم حفظ التقرير بنجاح." },
                        { "تعذر تصدير التقرير: ${it.message ?: it.javaClass.simpleName}" }
                    )
                }
            }
            return
        }
        if (requestCode != REQUEST_PICK_FOLDER) return
        val uri = data?.data ?: return
        try {
            contentResolver.takePersistableUriPermission(uri, Intent.FLAG_GRANT_READ_URI_PERMISSION)
            selectedTreeUri = uri
            getSharedPreferences(PREFS, MODE_PRIVATE).edit().putString(KEY_TREE_URI, uri.toString()).apply()
            showSelectedFolder(uri)
            latestReport = null
            latestPlan = null
            exportJsonButton.isEnabled = false
            exportHtmlButton.isEnabled = false
            planButton.isEnabled = false
            executeButton.isEnabled = false
            scanStatus.text = "المجلد اتحدد بنجاح. اضغط «حلّل المود» لبدء التحليل."
        } catch (error: Exception) {
            selectedTreeUri = null
            scanButton.isEnabled = false
            folderStatus.text = "تعذّر حفظ صلاحية المجلد: ${error.message ?: "خطأ غير معروف"}"
        }
    }

    private fun restoreSelectedFolder() {
        val saved = getSharedPreferences(PREFS, MODE_PRIVATE).getString(KEY_TREE_URI, null) ?: return
        val uri = Uri.parse(saved)
        try {
            val doc = DocumentFile.fromTreeUri(this, uri)
            if (doc != null && doc.exists() && doc.isDirectory) {
                selectedTreeUri = uri
                showSelectedFolder(uri)
            } else clearSavedFolder()
        } catch (_: Exception) {
            clearSavedFolder()
        }
    }

    private fun showSelectedFolder(uri: Uri) {
        val folder = DocumentFile.fromTreeUri(this, uri)
        folderStatus.text = "المجلد المحدد: ${folder?.name ?: "مجلد محدد"}\nتم حفظ صلاحية القراءة."
        scanButton.isEnabled = true
    }

    private fun clearSavedFolder() {
        selectedTreeUri = null
        getSharedPreferences(PREFS, MODE_PRIVATE).edit().remove(KEY_TREE_URI).apply()
        folderStatus.text = "صلاحية المجلد السابق مش متاحة. اختار المجلد من جديد."
        scanButton.isEnabled = false
    }

    private fun analyzeSelectedFolder() {
        val uri = selectedTreeUri ?: return
        scanButton.isEnabled = false
        chooseButton.isEnabled = false
        exportJsonButton.isEnabled = false
        exportHtmlButton.isEnabled = false
        planButton.isEnabled = false
        executeButton.isEnabled = false
        latestReport = null
        latestPlan = null
        scanStatus.text = "جاري التحليل الشامل...\nالفحص للقراءة فقط ولن يغيّر ملفات المود."

        worker.execute {
            val result = runCatching {
                ModAnalysisEngine(this).analyze(uri) { stage, count ->
                    runOnUiThread { scanStatus.text = "$stage... $count" }
                }
            }
            runOnUiThread {
                chooseButton.isEnabled = true
                scanButton.isEnabled = selectedTreeUri != null
                result.fold(
                    onSuccess = { report ->
                        latestReport = report
                        exportJsonButton.isEnabled = true
                        exportHtmlButton.isEnabled = true
                        planButton.isEnabled = true
                        scanStatus.text = buildString {
                            appendLine("اكتمل التحليل: ${report.identity.displayName}")
                            appendLine("الملفات: ${report.files.size} | المجلدات: ${report.directories.size}")
                            appendLine("الصور: ${report.images.size} | Atlas XML: ${report.atlases.size}")
                            appendLine("ملفات متطابقة: ${report.duplicates.size} | تحذيرات: ${report.warnings.size}")
                            appendLine("المدة: ${report.durationMs} ms")
                            if (report.truncated) appendLine("تنبيه: الفحص جزئي بسبب حد الأمان.")
                            append("لم يتم تعديل أي ملف. يمكنك تصدير تقرير JSON أو HTML.")
                        }
                    },
                    onFailure = { error ->
                        scanStatus.text = "التحليل فشل: ${error.message ?: error.javaClass.simpleName}"
                        if (error is SecurityException) scanButton.isEnabled = false
                    }
                )
            }
        }
    }


    private fun createOptimizationPlan() {
        val report = latestReport ?: return
        planButton.isEnabled = false
        scanStatus.text = "جاري بناء خطة التحسين..."
        worker.execute {
            val result = runCatching {
                val savedProfile = ModProfileStore(this).get(report.identity.displayName)
                val resourceSettings = ResourcePolicy.Settings(
                    mode = if (savedProfile.autoTune) ResourcePolicy.Mode.AUTO else ResourcePolicy.Mode.MANUAL,
                    maxHeapPercent = savedProfile.maxHeapPercent,
                    maxConcurrentTasks = savedProfile.maxConcurrentTasks
                )
                val planner = OptimizationPlanner(LocalLearningStore(this), ResourcePolicy(this))
                val plan = planner.build(report.identity.displayName, report.images, OptimizationPlanner.Settings(
                    maxDimension = savedProfile.maxImageDimension,
                    quality = savedProfile.imageQuality,
                    preserveAlpha = savedProfile.preserveAlpha,
                    useLearning = savedProfile.autoTune,
                    resourceSettings = resourceSettings
                ))
                Triple(plan, OptimizationPreview().build(report, plan), OptimizationPlanValidator().validate(report, plan))
            }
            runOnUiThread {
                planButton.isEnabled = true
                result.fold(
                    onSuccess = { (plan, preview, validation) ->
                        latestPlan = plan
                        executeButton.isEnabled = validation.allowed && plan.items.any {
                            it.action == OptimizationPlanner.Action.RESIZE
                        }
                        scanStatus.text = buildString {
                            appendLine("خطة التحسين جاهزة — لم يتم تنفيذ أي تغيير.")
                            appendLine("صور للتصغير: ${preview.resizedImages}")
                            appendLine("ملفات Atlas المرتبطة: ${preview.atlasFilesAdjusted}")
                            appendLine("صور ستبقى كما هي: ${preview.unchangedFiles}")
                            appendLine("صور تحتاج مراجعة: ${preview.manualReviewFiles}")
                            appendLine("صور ممنوع تنفيذها: ${preview.blockedFiles}")
                            appendLine("تقليل البكسلات المتوقع: ${preview.estimatedPixelReductionPercent?.let { String.format("%.1f%%", it) } ?: "غير متاح"}")
                            if (validation.blockers.isNotEmpty()) {
                                appendLine("أسباب منع التنفيذ:")
                                validation.blockers.take(8).forEach { appendLine("• $it") }
                            }
                            append("المود الأصلي سيظل دون تعديل. التنفيذ ينشئ نسخة منفصلة فقط.")
                        }
                    },
                    onFailure = { scanStatus.text = "تعذر بناء الخطة: ${it.message ?: it.javaClass.simpleName}" }
                )
            }
        }
    }

    private fun pickOutputFolder() {
        val intent = Intent(Intent.ACTION_OPEN_DOCUMENT_TREE).apply {
            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_GRANT_WRITE_URI_PERMISSION or Intent.FLAG_GRANT_PERSISTABLE_URI_PERMISSION)
        }
        startActivityForResult(intent, REQUEST_PICK_OUTPUT)
    }

    private fun executeOptimization(outputUri: Uri) {
        val report = latestReport ?: return
        val plan = latestPlan ?: return
        executeButton.isEnabled = false
        chooseButton.isEnabled = false
        scanStatus.text = "جاري إنشاء النسخة المحسّنة في مجلد الإخراج..."
        worker.execute {
            val started = System.currentTimeMillis()
            val result = runCatching {
                OptimizationExecutor(this).execute(report, plan, outputUri) { current, total, path ->
                    runOnUiThread { scanStatus.text = "معالجة $current من $total: $path" }
                }
            }
            val history = OperationHistory(this)
            history.append(history.newRecord(
                operation = "optimization_copy",
                modName = report.identity.displayName,
                startedAt = started,
                outcome = if (result.isSuccess && result.getOrThrow().failures == 0) "success" else "partial_or_failed",
                filesTouched = result.getOrNull()?.files?.size ?: 0,
                bytesProcessed = result.getOrNull()?.outputBytes ?: 0,
                note = result.exceptionOrNull()?.message.orEmpty()
            ))
            runOnUiThread {
                chooseButton.isEnabled = true
                executeButton.isEnabled = latestPlan?.items?.any { it.action == OptimizationPlanner.Action.RESIZE } == true
                result.fold(
                    onSuccess = { summary ->
                        scanStatus.text = buildString {
                            appendLine("انتهى إنشاء النسخة المحسّنة.")
                            appendLine("الملفات: ${summary.files.size}")
                            appendLine("الملفات الفاشلة: ${summary.failures}")
                            appendLine("حجم الملفات المنسوخة/المعالجة: ${summary.outputBytes} bytes")
                            append("المود الأصلي لم يتم تعديله.")
                        }
                    },
                    onFailure = { scanStatus.text = "فشل التنفيذ: ${it.message ?: it.javaClass.simpleName}" }
                )
            }
        }
    }

    private fun overlappingTrees(first: Uri, second: Uri): Boolean = runCatching {
        if (first.authority != second.authority) return@runCatching false
        val firstId = DocumentsContract.getTreeDocumentId(first).trimEnd('/')
        val secondId = DocumentsContract.getTreeDocumentId(second).trimEnd('/')
        firstId == secondId || firstId.startsWith("$secondId/") || secondId.startsWith("$firstId/")
    }.getOrDefault(first == second)

    private fun createReportDocument(mime: String, fileName: String, requestCode: Int) {
        val intent = Intent(Intent.ACTION_CREATE_DOCUMENT).apply {
            addCategory(Intent.CATEGORY_OPENABLE)
            type = mime
            putExtra(Intent.EXTRA_TITLE, fileName)
        }
        startActivityForResult(intent, requestCode)
    }

    private fun sectionTitle(value: String) = text(value, 16f, accent, true).apply {
        setPadding(dp(2), dp(16), dp(2), dp(8))
    }

    private fun text(value: String, size: Float, color: Int, bold: Boolean = false) = TextView(this).apply {
        text = value
        textSize = size
        setTextColor(color)
        if (bold) setTypeface(typeface, Typeface.BOLD)
        textDirection = TextView.TEXT_DIRECTION_LOCALE
    }

    private fun matchWrap() = LinearLayout.LayoutParams(
        ViewGroup.LayoutParams.MATCH_PARENT,
        ViewGroup.LayoutParams.WRAP_CONTENT
    )

    private fun dp(value: Int) = (value * resources.displayMetrics.density).toInt()

    override fun onDestroy() {
        super.onDestroy()
        worker.shutdown()
    }
}
