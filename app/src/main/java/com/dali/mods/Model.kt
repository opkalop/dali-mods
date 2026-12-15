package com.dali.mods

import org.json.JSONArray
import org.json.JSONObject

/** One byte-level replacement inside a zip entry of the game APK. */
data class PatchRec(
    val entry: String,
    val oldHex: String,
    val newHex: String,
) {
    val oldBytes: ByteArray get() = hexToBytes(oldHex)
    val newBytes: ByteArray get() = hexToBytes(newHex)

    companion object {
        fun fromBytes(entry: String, old: ByteArray, new: ByteArray) =
            PatchRec(entry, bytesToHex(old), bytesToHex(new))

        fun bytesToHex(b: ByteArray): String {
            val sb = StringBuilder(b.size * 2)
            for (x in b) sb.append("%02x".format(x.toInt() and 0xff))
            return sb.toString()
        }

        fun hexToBytes(s: String): ByteArray {
            val out = ByteArray(s.length / 2)
            for (i in out.indices) {
                out[i] = ((Character.digit(s[i * 2], 16) shl 4) or
                        Character.digit(s[i * 2 + 1], 16)).toByte()
            }
            return out
        }
    }
}

/** A mod that was built for a concrete game version. Used to rebuild after an update. */
data class ModRecord(
    val pkg: String,
    val versionCode: Long,
    val versionName: String,
    val money: Long?,
    val health: Boolean,
    val damage: Boolean,
    val patches: List<PatchRec>,
    val time: Long,
) {
    fun toJson(): JSONObject = JSONObject().apply {
        put("pkg", pkg)
        put("versionCode", versionCode)
        put("versionName", versionName)
        put("money", money ?: -1L)
        put("health", health)
        put("damage", damage)
        put("time", time)
        val arr = JSONArray()
        patches.forEach {
            arr.put(JSONObject().put("entry", it.entry).put("old", it.oldHex).put("new", it.newHex))
        }
        put("patches", arr)
    }

    companion object {
        fun fromJson(o: JSONObject): ModRecord {
            val arr = o.optJSONArray("patches") ?: JSONArray()
            val patches = (0 until arr.length()).map { i ->
                val p = arr.getJSONObject(i)
                PatchRec(p.getString("entry"), p.getString("old"), p.getString("new"))
            }
            val money = o.optLong("money", -1L).takeIf { it > 0 }
            return ModRecord(
                pkg = o.getString("pkg"),
                versionCode = o.optLong("versionCode"),
                versionName = o.optString("versionName"),
                money = money,
                health = o.optBoolean("health"),
                damage = o.optBoolean("damage"),
                patches = patches,
                time = o.optLong("time"),
            )
        }

        fun listToJson(list: List<ModRecord>): String {
            val arr = JSONArray()
            list.forEach { arr.put(it.toJson()) }
            return arr.toString()
        }

        fun listFromJson(raw: String): List<ModRecord> {
            val arr = JSONArray(raw)
            return (0 until arr.length()).map { fromJson(arr.getJSONObject(it)) }
        }
    }
}
