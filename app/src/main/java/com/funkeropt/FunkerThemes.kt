package com.funkeropt

import android.app.Activity
import android.app.AlertDialog
import android.content.Context
import android.graphics.Color

/** Single source of truth for every FUNKER screen theme. */
internal object FunkerThemes {
    const val PREFS_NAME = "funker_mod_library"
    const val PREF_THEME_INDEX = "theme_index"

    data class Palette(
        val name: String,
        val bg: Int,
        val panel: Int,
        val panelAlt: Int,
        val gold: Int,
        val cyan: Int,
        val ink: Int,
        val primary: Int,
        val muted: Int,
        val headerA: Int,
        val headerB: Int,
        val cardA: Int,
        val cardB: Int
    )

    private fun p(name: String, vararg hex: String): Palette {
        require(hex.size == 12) { "A theme must define exactly 12 colors." }
        val colors = hex.map { Color.parseColor("#$it") }
        return Palette(
            name, colors[0], colors[1], colors[2], colors[3], colors[4], colors[5],
            colors[6], colors[7], colors[8], colors[9], colors[10], colors[11]
        )
    }

    val all: List<Palette> = listOf(
        p("Neo Boyfriend", "071426", "10233B", "173454", "FFD34E", "28D7FF", "071426", "F5FAFF", "9CB8D0", "164B82", "10243F", "173C63", "10243F"),
        p("Shadow Demon", "100809", "241011", "351719", "FF4B55", "FF8585", "190708", "FFF1F1", "C49A9D", "4B1118", "1C090D", "381216", "1E0B0E"),
        p("Purple Haze", "10091D", "211333", "321D4D", "C58BFF", "EE78FF", "180B25", "FFF5FF", "B9A2CC", "48216C", "211333", "321D4D", "1B102B"),
        p("Golden Funk", "1B1203", "302006", "49300A", "FFC928", "FFE27A", "241700", "FFF8DF", "D1BD8A", "76500A", "332006", "4A310A", "281A05"),
        p("Mono Chrome", "090A0D", "191B21", "272B34", "F2F4F8", "B9C4D4", "101116", "FFFFFF", "AEB4C0", "414650", "191B21", "292D36", "17191F"),
        p("Pixel Arcade", "07142A", "10264B", "17376B", "39A8FF", "FF5F9E", "06152C", "F2F8FF", "9CB8DD", "164D91", "10264B", "183B70", "0D2042"),
        p("Cyber Violet", "090817", "17132D", "251C48", "9A5CFF", "FF4DDB", "110A20", "F9F2FF", "B2A2D0", "38206F", "17132D", "281D4D", "130F29"),
        p("Toxic Green", "06150B", "102719", "193B25", "B5FF38", "55F28C", "091A0D", "F2FFE9", "A6C69C", "235B2B", "102719", "1A3C25", "0D2014"),
        p("Bubblegum", "2A1020", "482039", "63304F", "FF8FC7", "FFC3E0", "351126", "FFF3FA", "E0B2CA", "9A416F", "482039", "63304F", "35172A"),
        p("Crimson Riot", "180708", "2B0D10", "431116", "FF343F", "FF8B83", "21080A", "FFF1F0", "D0A1A0", "74151D", "2B0D10", "431116", "20090C"),
        p("Sky Break", "071B35", "12345A", "1B4775", "69C8FF", "B4E9FF", "08223C", "F3FAFF", "A9C9E2", "24649A", "12345A", "1B4775", "0E2948"),
        p("Midnight Steel", "10141D", "202A39", "2D3B50", "FF647C", "83BFFF", "151C28", "F4F7FC", "ABB8CA", "384A65", "202A39", "2D3B50", "192231"),
        p("Neon Pulse", "080D1C", "111D35", "1A2B4D", "00E5FF", "FF4FD8", "06121E", "F3FDFF", "A0B9D2", "124C65", "111D35", "1A2B4D", "0C172B"),
        p("Sketchbook", "241A12", "3B2B1D", "59412B", "FFB45F", "FFD69B", "2B1D12", "FFF4E5", "D1B99B", "76502E", "3B2B1D", "59412B", "2D2117"),
        p("Slime Mode", "101708", "202C10", "34451A", "B6F23D", "6EE7A0", "172009", "F6FFE9", "B8C99C", "4A6520", "202C10", "34451A", "18220C"),
        p("Royal Gold", "160F08", "2A2012", "41321B", "FFD36B", "FFE7A6", "21170B", "FFF8E9", "CDBB98", "72521F", "2A2012", "41321B", "21190E"),
        p("Forest Beat", "071915", "102D27", "194238", "42D6B0", "A1EACB", "09221D", "F0FFF8", "A4C8BB", "1D6555", "102D27", "194238", "0C241F"),
        p("Checker Funk", "120D24", "241A43", "36265F", "B28AFF", "66E0FF", "1A1030", "F8F4FF", "B9ACD5", "50358A", "241A43", "36265F", "19122F"),
        p("Inferno", "1D0B05", "351407", "4D1E09", "FF8A24", "FFD05B", "2B1005", "FFF4E8", "D4AA8D", "8B2C0A", "351407", "4D1E09", "281006"),
        p("Glitchwave", "080D19", "141D31", "202D49", "35E6FF", "FF66D9", "091321", "F4FAFF", "A8BBD0", "274C72", "141D31", "202D49", "101A2C")
    )

    fun selectedIndex(context: Context): Int = context
        .getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
        .getInt(PREF_THEME_INDEX, 0)
        .coerceIn(0, all.lastIndex)

    fun selected(context: Context): Palette = all[selectedIndex(context)]

    fun select(context: Context, index: Int) {
        context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
            .edit()
            .putInt(PREF_THEME_INDEX, index.coerceIn(0, all.lastIndex))
            .apply()
    }

    fun showPicker(activity: Activity, onSelected: () -> Unit) {
        AlertDialog.Builder(activity)
            .setTitle("اختار شكل FUNKER")
            .setSingleChoiceItems(all.map { it.name }.toTypedArray(), selectedIndex(activity)) { dialog, which ->
                select(activity, which)
                dialog.dismiss()
                onSelected()
            }
            .setNegativeButton("إغلاق", null)
            .show()
    }
}
