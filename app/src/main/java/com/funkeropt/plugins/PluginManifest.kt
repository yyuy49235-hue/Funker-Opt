package com.funkeropt.plugins

import org.json.JSONObject

/** Parses metadata only. A plugin is never executed merely because it was imported. */
data class PluginManifest(
    val id: String,
    val name: String,
    val version: String,
    val minAppVersion: String,
    val entryPoint: String,
    val permissions: Set<String>,
    val description: String,
    val publisher: String,
    val signature: String?
) {
    companion object {
        private val allowedPermissions = setOf("read_mod", "write_output", "modify_mod", "network", "terminal")

        fun parse(json: String): PluginManifest {
            val o = JSONObject(json)
            val permissions = buildSet {
                val array = o.optJSONArray("permissions") ?: org.json.JSONArray()
                for (i in 0 until array.length()) add(array.optString(i))
            }
            require(permissions.all { it in allowedPermissions }) { "الإضافة تطلب صلاحية غير معروفة" }
            val id = o.getString("id")
            require(id.matches(Regex("[a-zA-Z0-9][a-zA-Z0-9._-]{2,79}"))) { "معرّف الإضافة غير صالح" }
            val entry = o.getString("entry_point")
            require(!entry.startsWith('/') && !entry.split('/').contains("..")) { "مسار تشغيل الإضافة غير آمن" }
            return PluginManifest(
                id, o.getString("name"), o.getString("version"), o.optString("min_app_version", "0"),
                entry, permissions, o.optString("description"), o.optString("publisher"), o.optString("signature").takeIf { it.isNotBlank() }
            )
        }
    }
}

class PluginSecurityReview {
    data class Review(val accepted: Boolean, val reasons: List<String>, val requiresManualApproval: Boolean)

    fun review(manifest: PluginManifest, trustedStoreSignature: Boolean, appVersionCompatible: Boolean): Review {
        val reasons = ArrayList<String>()
        if (!trustedStoreSignature) reasons += "الإضافة ليست موقعة بمفتاح متجر موثوق أو مستوردة يدويًا"
        if (!appVersionCompatible) reasons += "الإضافة تعلن عدم توافقها مع إصدار التطبيق"
        if ("modify_mod" in manifest.permissions) reasons += "الإضافة تطلب تعديل ملفات المود الأصلية"
        if ("network" in manifest.permissions) reasons += "الإضافة تطلب اتصالًا بالشبكة"
        if ("terminal" in manifest.permissions) reasons += "الإضافة تطلب الوصول إلى الطرفية"
        return Review(
            accepted = false, // Metadata review is not code execution approval.
            reasons = reasons.ifEmpty { listOf("لم يتم التحقق من توقيع أو سلامة ملف التنفيذ بعد") },
            requiresManualApproval = true
        )
    }
}
