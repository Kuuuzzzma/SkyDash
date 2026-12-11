package com.mynissan.skyline.screens.dtc

import android.content.Context
import com.mynissan.skyline.ConsultDtc

// Хранит прочитанные коды неисправностей по каждому блоку до ручного сброса.
// Благодаря этому список ошибок не пропадает при переключении вкладок и перезапуске приложения.
internal object DtcStore {
    private const val PREFS = "nismo_dtc_store_v1"
    private const val FIELD = "\u001F"
    private const val ROW = "\u001E"

    private fun key(mod: DiagModuleTab) = "mod_${mod.name}"

    private fun prefs(ctx: Context) =
        ctx.getSharedPreferences(PREFS, Context.MODE_PRIVATE)

    fun load(ctx: Context, mod: DiagModuleTab): List<ConsultDtc> {
        val raw = prefs(ctx).getString(key(mod), null) ?: return emptyList()
        if (raw.isEmpty()) return emptyList()
        return raw.split(ROW).mapNotNull { row ->
            val parts = row.split(FIELD)
            if (parts.size < 4) {
                null
            } else {
                ConsultDtc(
                    code = parts[0],
                    titleRu = parts[1],
                    descEn = parts[2],
                    startsAgo = parts[3].toIntOrNull() ?: 0
                )
            }
        }
    }

    fun save(ctx: Context, mod: DiagModuleTab, list: List<ConsultDtc>) {
        val raw = list.joinToString(ROW) { item ->
            listOf(
                item.code,
                item.titleRu,
                item.descEn,
                item.startsAgo.toString()
            ).joinToString(FIELD)
        }
        prefs(ctx).edit().putString(key(mod), raw).apply()
    }

    fun clear(ctx: Context, mod: DiagModuleTab) {
        prefs(ctx).edit().remove(key(mod)).apply()
    }

    fun loadAll(ctx: Context): Map<DiagModuleTab, List<ConsultDtc>> =
        DiagModuleTab.entries.associateWith { load(ctx, it) }
}
