package com.funkeropt

import android.app.Activity
import android.content.Intent
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.net.Uri
import android.os.Bundle
import android.text.Editable
import android.text.TextWatcher
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.widget.Button
import android.widget.EditText
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import androidx.documentfile.provider.DocumentFile

/** Premium folder-first mod library. Keeps the persisted SAF tree grant. */
class ModsLibraryActivity : Activity() {
    private val theme: FunkerThemes.Palette get() = FunkerThemes.selected(this)
    private val bg get() = theme.bg
    private val panel get() = theme.panel
    private val panelAlt get() = theme.panelAlt
    private val gold get() = theme.gold
    private val cyan get() = theme.cyan
    private val ink get() = theme.ink
    private val primary get() = theme.primary
    private val muted get() = theme.muted

    private var modsRoot: Uri? = null
    private lateinit var status: TextView
    private lateinit var list: LinearLayout
    private lateinit var countLabel: TextView
    private lateinit var search: EditText
    private lateinit var sortButton: TextView
    private var entries: List<ModEntry> = emptyList()
    private var alphabetical = true

    private data class ModEntry(val document: DocumentFile, val name: String, val directItems: Int)

    companion object {
        private const val PICK_MODS = 6101
        private const val PREFS = FunkerThemes.PREFS_NAME
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        window.statusBarColor = bg
        window.navigationBarColor = bg
        window.decorView.systemUiVisibility = 0

        modsRoot = getSharedPreferences(PREFS, MODE_PRIVATE)
            .getString("root_uri", null)?.let(Uri::parse)

        val root = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            layoutDirection = View.LAYOUT_DIRECTION_RTL
            setPadding(dp(18), dp(16), dp(18), dp(28))
            background = GradientDrawable(
                GradientDrawable.Orientation.TL_BR,
                intArrayOf(theme.bg, theme.panel, theme.bg)
            )
        }
        val scroll = ScrollView(this).apply {
            isFillViewport = true
            clipToPadding = false
            addView(root)
        }

        // Brand header
        val header = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(19), dp(18), dp(19), dp(18))
            background = GradientDrawable(
                GradientDrawable.Orientation.TL_BR,
                intArrayOf(theme.headerA, theme.headerB, theme.panel)
            ).apply {
                cornerRadius = dp(26).toFloat()
                setStroke(dp(1), theme.cyan)
            }
            elevation = dp(5).toFloat()
        }
        val brandRow = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            layoutDirection = View.LAYOUT_DIRECTION_LTR
        }
        brandRow.addView(TextView(this).apply {
            text = "F"
            textSize = 22f
            typeface = Typeface.create("sans-serif-black", Typeface.BOLD)
            setTextColor(ink)
            gravity = Gravity.CENTER
            background = GradientDrawable().apply {
                setColor(gold); cornerRadius = dp(13).toFloat()
            }
        }, LinearLayout.LayoutParams(dp(43), dp(43)))
        val brandText = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(11), 0, 0, 0)
        }
        brandText.addView(label("FUNKER", 23f, gold, true).apply {
            gravity = Gravity.LEFT
            letterSpacing = 0.04f
        })
        brandText.addView(label("MOBILE MOD LAB", 9f, cyan, true).apply {
            gravity = Gravity.LEFT
            letterSpacing = 0.18f
        })
        brandRow.addView(brandText, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f))
        brandRow.addView(pill("ANDROID OPTIMIZER", 0x334EDBD2, cyan))
        val themeButton = TextView(this).apply {
            text = "⚙"
            contentDescription = "إعدادات المظهر والثيمات"
            textSize = 22f
            gravity = Gravity.CENTER
            setTextColor(cyan)
            background = GradientDrawable().apply {
                setColor(panelAlt)
                cornerRadius = dp(14).toFloat()
                setStroke(dp(1), cyan)
            }
            setOnClickListener { FunkerThemes.showPicker(this@ModsLibraryActivity) { recreate() } }
        }
        brandRow.addView(themeButton, LinearLayout.LayoutParams(dp(43), dp(43)).apply {
            marginStart = dp(8)
        })
        header.addView(brandRow)
        header.addView(label("مكتبتك، بس بشكل أذكى.", 24f, primary, true).apply {
            setPadding(0, dp(17), 0, dp(3))
        })
        header.addView(label("اختار مودك، وسيب الباقي على FUNKER.", 12f, 0xFFB6C4CE.toInt()))
        root.addView(header, match().apply { bottomMargin = dp(17) })

        // Folder selector
        val folderCard = surface(panel, 0xFF40535F.toInt(), 20)
        folderCard.addView(label("مجلد المودات", 12f, cyan, true))
        status = label("لم يتم تحديد مسار المودات", 13f, primary)
        folderCard.addView(status, match())
        folderCard.addView(button("اختيار مجلد المودات", gold, true) { pickModsFolder() }, match())
        root.addView(folderCard, match().apply { bottomMargin = dp(18) })

        // Library heading and count
        val heading = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            layoutDirection = View.LAYOUT_DIRECTION_RTL
        }
        val headingText = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
        headingText.addView(label("مكتبة المودات", 18f, primary, true))
        headingText.addView(label("كل المودات الموجودة في المجلد المحدد", 10f, muted))
        heading.addView(headingText, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f))
        countLabel = pill("0 MODS", 0x33E0B866, gold)
        heading.addView(countLabel)
        root.addView(heading, match().apply { bottomMargin = dp(11) })

        // Search and sort controls
        val controls = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            layoutDirection = View.LAYOUT_DIRECTION_LTR
        }
        search = EditText(this).apply {
            hint = "ابحث عن مود..."
            textSize = 13f
            setSingleLine(true)
            setTextColor(primary)
            setHintTextColor(muted)
            setPadding(dp(14), dp(9), dp(14), dp(9))
            background = GradientDrawable().apply {
                setColor(panelAlt)
                cornerRadius = dp(15).toFloat()
                setStroke(dp(1), 0xFF354957.toInt())
            }
            layoutDirection = View.LAYOUT_DIRECTION_RTL
        }
        controls.addView(search, LinearLayout.LayoutParams(0, dp(49), 1f).apply {
            marginEnd = dp(8)
        })
        sortButton = TextView(this).apply {
            text = "A–Z"
            textSize = 11f
            typeface = Typeface.DEFAULT_BOLD
            setTextColor(gold)
            gravity = Gravity.CENTER
            background = GradientDrawable().apply {
                setColor(0x332DABAA)
                cornerRadius = dp(14).toFloat()
                setStroke(dp(1), 0x6656C9C2)
            }
            setPadding(dp(13), 0, dp(13), 0)
            setOnClickListener {
                alphabetical = !alphabetical
                text = if (alphabetical) "A–Z" else "Z–A"
                renderMods()
                pressAnimation(this)
            }
        }
        controls.addView(sortButton, LinearLayout.LayoutParams(dp(62), dp(49)))
        root.addView(controls, match().apply { bottomMargin = dp(12) })

        list = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
        root.addView(list, match())

        root.addView(button("فتح الأدوات المتقدمة  ↗", 0xFF344653.toInt(), false) {
            startActivity(Intent(this@ModsLibraryActivity, MainActivity::class.java))
        }, match().apply { topMargin = dp(18) })

        search.addTextChangedListener(object : TextWatcher {
            override fun beforeTextChanged(s: CharSequence?, start: Int, count: Int, after: Int) {}
            override fun onTextChanged(s: CharSequence?, start: Int, before: Int, count: Int) {
                renderMods()
            }
            override fun afterTextChanged(s: Editable?) {}
        })

        setContentView(scroll)
        root.post {
            for (i in 0 until root.childCount) {
                val child = root.getChildAt(i)
                child.alpha = 0f
                child.translationY = dp(16).toFloat()
                child.animate().alpha(1f).translationY(0f)
                    .setStartDelay((i * 42L).coerceAtMost(500L))
                    .setDuration(390L).start()
            }
        }
        modsRoot?.let { refreshMods(it) }
    }

    private fun pickModsFolder() {
        val flags = Intent.FLAG_GRANT_READ_URI_PERMISSION or
            Intent.FLAG_GRANT_WRITE_URI_PERMISSION or
            Intent.FLAG_GRANT_PERSISTABLE_URI_PERMISSION
        startActivityForResult(
            Intent(Intent.ACTION_OPEN_DOCUMENT_TREE).addFlags(flags),
            PICK_MODS
        )
    }

    @Deprecated("SAF result API retained for minSdk 28")
    override fun onActivityResult(requestCode: Int, resultCode: Int, data: Intent?) {
        super.onActivityResult(requestCode, resultCode, data)
        if (requestCode != PICK_MODS || resultCode != RESULT_OK) return
        val uri = data?.data ?: return
        runCatching {
            contentResolver.takePersistableUriPermission(
                uri,
                Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_GRANT_WRITE_URI_PERMISSION
            )
        }.onFailure {
            status.text = "تعذر حفظ صلاحية المجلد: ${it.message}"
            return
        }
        modsRoot = uri
        getSharedPreferences(PREFS, MODE_PRIVATE).edit()
            .putString("root_uri", uri.toString()).apply()
        refreshMods(uri)
    }

    private fun refreshMods(uri: Uri) {
        list.removeAllViews()
        val folder = DocumentFile.fromTreeUri(this, uri)
        if (folder == null || !folder.isDirectory) {
            status.text = "المجلد غير متاح. اختاره مرة تانية."
            entries = emptyList()
            renderMods()
            return
        }
        status.text = folder.name ?: "مجلد المودات المحدد"
        entries = folder.listFiles()
            .filter { it.isDirectory }
            .map { doc -> ModEntry(doc, doc.name ?: "مود بدون اسم", runCatching { doc.listFiles().size }.getOrDefault(0)) }
            .sortedBy { it.name.lowercase() }
        renderMods()
    }

    private fun renderMods() {
        if (!::list.isInitialized) return
        list.removeAllViews()
        val query = if (::search.isInitialized) search.text.toString().trim() else ""
        val filtered = entries.filter { it.name.contains(query, ignoreCase = true) }
            .let { if (alphabetical) it.sortedBy { item -> item.name.lowercase() } else it.sortedByDescending { item -> item.name.lowercase() } }

        countLabel.text = "${filtered.size} / ${entries.size} MODS"
        if (filtered.isEmpty()) {
            val empty = surface(panel, 0xFF354957.toInt(), 19)
            empty.gravity = Gravity.CENTER
            empty.addView(label(if (entries.isEmpty()) "اختار مجلد المودات عشان تظهر هنا." else "مفيش مود بالاسم ده.", 13f, muted).apply {
                gravity = Gravity.CENTER
            })
            list.addView(empty, match().apply { topMargin = dp(5) })
            return
        }

        filtered.forEachIndexed { index, entry ->
            val card = LinearLayout(this).apply {
                orientation = LinearLayout.VERTICAL
                layoutDirection = View.LAYOUT_DIRECTION_RTL
                setPadding(dp(15), dp(14), dp(15), dp(14))
                background = GradientDrawable(
                    GradientDrawable.Orientation.TL_BR,
                    intArrayOf(theme.cardA, theme.cardB)
                ).apply {
                    cornerRadius = dp(21).toFloat()
                    setStroke(dp(1), theme.cyan)
                }
                elevation = dp(3).toFloat()
            }
            val titleRow = LinearLayout(this).apply {
                orientation = LinearLayout.HORIZONTAL
                gravity = Gravity.CENTER_VERTICAL
                layoutDirection = View.LAYOUT_DIRECTION_RTL
            }
            val icon = TextView(this).apply {
                text = entry.name.trim().take(1).uppercase()
                textSize = 17f
                typeface = Typeface.DEFAULT_BOLD
                setTextColor(ink)
                gravity = Gravity.CENTER
                background = GradientDrawable(
                    GradientDrawable.Orientation.TL_BR,
                    intArrayOf(gold, cyan)
                ).apply { cornerRadius = dp(14).toFloat() }
            }
            titleRow.addView(icon, LinearLayout.LayoutParams(dp(43), dp(43)))
            titleRow.addView(label(entry.name, 15f, primary, true).apply {
                maxLines = 2
                gravity = Gravity.CENTER_VERTICAL
                setPadding(dp(11), 0, dp(2), 0)
            }, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f))
            titleRow.addView(pill("MOD", 0x334EDBD2, cyan))
            card.addView(titleRow)

            val info = LinearLayout(this).apply {
                orientation = LinearLayout.HORIZONTAL
                gravity = Gravity.CENTER_VERTICAL
                layoutDirection = View.LAYOUT_DIRECTION_RTL
                setPadding(0, dp(10), 0, dp(9))
            }
            info.addView(label("مجلد مود", 10f, muted))
            info.addView(label("•  ${entry.directItems} عناصر مباشرة", 10f, muted).apply {
                setPadding(dp(7), dp(5), dp(7), dp(5))
            })
            card.addView(info)
            card.addView(button("فتح إعدادات التصغير  →", gold, true) {
                val rootUri = modsRoot ?: return@button
                startActivity(
                    Intent(this@ModsLibraryActivity, PythonEngineActivity::class.java)
                        .putExtra("source_tree_uri", rootUri.toString())
                        .putExtra("selected_mod_name", entry.name)
                        .putExtra("mods_root_uri", rootUri.toString())
                )
            }, match())

            list.addView(card, match().apply {
                bottomMargin = dp(11)
                topMargin = if (index == 0) dp(2) else 0
            })
            card.alpha = 0f
            card.translationY = dp(13).toFloat()
            card.animate().alpha(1f).translationY(0f)
                .setStartDelay((index * 35L).coerceAtMost(350L))
                .setDuration(320L).start()
        }
    }

    private fun surface(color: Int, edge: Int, radius: Int) = LinearLayout(this).apply {
        orientation = LinearLayout.VERTICAL
        setPadding(dp(15), dp(14), dp(15), dp(14))
        background = GradientDrawable().apply {
            setColor(color)
            cornerRadius = dp(radius).toFloat()
            setStroke(dp(1), edge)
        }
    }

    private fun label(value: String, size: Float, color: Int, bold: Boolean = false) =
        TextView(this).apply {
            text = value
            textSize = size
            setTextColor(color)
            setPadding(dp(2), dp(5), dp(2), dp(5))
            if (bold) setTypeface(typeface, Typeface.BOLD)
        }

    private fun pill(value: String, fill: Int, color: Int) = TextView(this).apply {
        text = value
        textSize = 9f
        typeface = Typeface.DEFAULT_BOLD
        letterSpacing = 0.06f
        setTextColor(color)
        gravity = Gravity.CENTER
        setPadding(dp(9), dp(6), dp(9), dp(6))
        background = GradientDrawable().apply {
            setColor(fill)
            cornerRadius = dp(30).toFloat()
            setStroke(dp(1), 0x554EDBD2)
        }
    }

    private fun button(value: String, tint: Int, prominent: Boolean, action: () -> Unit) =
        Button(this).apply {
            text = value
            isAllCaps = false
            textSize = 13f
            typeface = Typeface.create("sans-serif-medium", Typeface.NORMAL)
            setTextColor(if (prominent) ink else primary)
            background = GradientDrawable(
                GradientDrawable.Orientation.LEFT_RIGHT,
                if (prominent) intArrayOf(0xFFE7C77E.toInt(), gold, 0xFFC49A54.toInt())
                else intArrayOf(0xFF344653.toInt(), 0xFF263743.toInt())
            ).apply {
                cornerRadius = dp(14).toFloat()
                if (!prominent) setStroke(dp(1), 0xFF4A626F.toInt())
            }
            setPadding(dp(13), dp(12), dp(13), dp(12))
            stateListAnimator = null
            elevation = if (prominent) dp(2).toFloat() else 0f
            setOnClickListener {
                pressAnimation(this)
                action()
            }
        }

    private fun pressAnimation(view: View) {
        view.animate().scaleX(0.975f).scaleY(0.975f).setDuration(75L).withEndAction {
            view.animate().scaleX(1f).scaleY(1f).setDuration(115L).start()
        }.start()
    }

    private fun match() = LinearLayout.LayoutParams(
        ViewGroup.LayoutParams.MATCH_PARENT,
        ViewGroup.LayoutParams.WRAP_CONTENT
    )

    private fun dp(value: Int) = (value * resources.displayMetrics.density).toInt()
}
