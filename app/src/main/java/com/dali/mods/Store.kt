package com.dali.mods

import android.content.Context

/** Small key-value store for the mod catalog (what was applied to which game). */
object Store {
    private const val PREFS = "dali_catalog"
    private const val KEY_RECORDS = "records"
    private const val KEY_GAME_CACHE = "game_cache"

    private fun prefs(ctx: Context) = ctx.getSharedPreferences(PREFS, Context.MODE_PRIVATE)

    fun readRecords(ctx: Context): Map<String, ModRecord> {
        val raw = prefs(ctx).getString(KEY_RECORDS, null) ?: return emptyMap()
        return runCatching { ModRecord.listFromJson(raw).associateBy { it.pkg } }.getOrDefault(emptyMap())
    }

    fun saveRecord(ctx: Context, record: ModRecord) {
        val all = readRecords(ctx).toMutableMap()
        all[record.pkg] = record
        prefs(ctx).edit().putString(KEY_RECORDS, ModRecord.listToJson(all.values.toList())).apply()
    }

    fun removeRecord(ctx: Context, pkg: String) {
        val all = readRecords(ctx).toMutableMap()
        all.remove(pkg)
        prefs(ctx).edit().putString(KEY_RECORDS, ModRecord.listToJson(all.values.toList())).apply()
    }

    fun readGameCache(ctx: Context): MutableSet<String> {
        val raw = prefs(ctx).getString(KEY_GAME_CACHE, null) ?: return mutableSetOf()
        return raw.split('\n').filter { it.isNotBlank() }.toMutableSet()
    }

    fun saveGameCache(ctx: Context, cache: Set<String>) {
        prefs(ctx).edit().putString(KEY_GAME_CACHE, cache.joinToString("\n")).apply()
    }
}
