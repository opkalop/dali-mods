package com.dali.mods

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File
import java.util.zip.ZipFile

enum class Engine { UNITY_IL2CPP, UNITY_MONO, GODOT, COCOS, RENPY, HTML5, JAVA, UNKNOWN }

enum class OptionKind { MONEY, HEALTH, DAMAGE }

/** A place inside the game APK where a value can be changed. */
data class Candidate(
    val kind: OptionKind,
    val entry: String,
    val oldText: String,
    val newText: String,
)

data class ScanResult(
    val engine: Engine,
    val candidates: List<Candidate>,
) {
    val foundKinds: Set<OptionKind> get() = candidates.map { it.kind }.toSet()
    fun forKind(kind: OptionKind): List<Candidate> = candidates.filter { it.kind == kind }
}

object ModScanner {

    private val TEXT_EXT = setOf(
        "json", "xml", "ini", "cfg", "conf", "lua", "js", "txt", "csv",
        "plist", "properties", "yaml", "yml", "rpy", "tsv", "sav", "dat",
    )

    private val MONEY_RE = Regex(
        """(?i)["']?(coins?|money|gold|cash|gems?|diamonds?|credits?|tokens?|currency|wallet|bank)["']?\s*[:=]\s*(-?\d{1,12})""",
    )
    private val HEALTH_RE = Regex(
        """(?i)["']?(max_?health|health|max_?hp|hitpoints?|lives)["']?\s*[:=]\s*(-?\d{1,9})""",
    )
    private val DAMAGE_RE = Regex(
        """(?i)["']?(damage|attack|power|strength)["']?\s*[:=]\s*(-?\d{1,9})""",
    )

    private const val MAX_TEXT_SIZE = 8L * 1024 * 1024
    private const val MAX_CANDIDATES_PER_KIND = 24

    suspend fun scan(apkPath: String, moneyAmount: Long): ScanResult =
        withContext(Dispatchers.IO) {
            val file = File(apkPath)
            if (!file.exists()) return@withContext ScanResult(Engine.UNKNOWN, emptyList())
            val engine = detectEngine(file)
            val candidates = mutableListOf<Candidate>()

            runCatching {
                ZipFile(file).use { zip ->
                    for (entry in zip.entries()) {
                        if (entry.isDirectory) continue
                        val name = entry.name
                        if (name.startsWith("META-INF/")) continue
                        val ext = name.substringAfterLast('.', "").lowercase()
                        if (ext !in TEXT_EXT && !name.contains("config") && !name.contains("save")) continue
                        if (entry.size <= 0 || entry.size > MAX_TEXT_SIZE) continue

                        val text = runCatching {
                            zip.getInputStream(entry).bufferedReader().readText()
                        }.getOrNull() ?: continue
                        if (text.isEmpty()) continue

                        collect(kind = OptionKind.MONEY, entry = name, text = text,
                            regex = MONEY_RE, newValue = moneyAmount, out = candidates)
                        collect(kind = OptionKind.HEALTH, entry = name, text = text,
                            regex = HEALTH_RE, newValue = 999_999, out = candidates)
                        collect(kind = OptionKind.DAMAGE, entry = name, text = text,
                            regex = DAMAGE_RE, newValue = 9_999, out = candidates)
                    }
                }
            }

            ScanResult(engine, dedupe(candidates))
        }

    private fun collect(
        kind: OptionKind,
        entry: String,
        text: String,
        regex: Regex,
        newValue: Long,
        out: MutableList<Candidate>,
    ) {
        val existing = out.count { it.kind == kind && it.entry == entry }
        if (existing >= MAX_CANDIDATES_PER_KIND) return
        var taken = 0
        for (m in regex.findAll(text)) {
            if (existing + taken >= MAX_CANDIDATES_PER_KIND) break
            val valueGroup = m.groups[2] ?: continue
            val oldValue = valueGroup.value.toLongOrNull() ?: continue
            if (oldValue == newValue) continue
            val snippet = m.value
            val relStart = valueGroup.range.first - m.range.first
            val relEnd = valueGroup.range.last - m.range.first + 1
            val newSnippet = snippet.substring(0, relStart) + newValue + snippet.substring(relEnd)
            out += Candidate(kind, entry, snippet, newSnippet)
            taken++
        }
    }

    private fun dedupe(list: List<Candidate>): List<Candidate> =
        list.distinctBy { "${it.kind}|${it.entry}|${it.oldText}" }

    private fun detectEngine(apk: File): Engine = runCatching {
        ZipFile(apk).use { zip ->
            var unity = false
            var mono = false
            var il2cpp = false
            var godot = false
            var cocos = false
            var renpy = false
            var html5 = false
            for (e in zip.entries()) {
                val n = e.name
                when {
                    n.endsWith("libil2cpp.so") -> il2cpp = true
                    n.endsWith("libmono.so") || n.endsWith("libmonobdwgc-2.0.so") -> mono = true
                    n.endsWith("libunity.so") -> unity = true
                    n.contains("libgodot_android.so") -> godot = true
                    n.contains("libcocos2d") -> cocos = true
                    n.endsWith(".rpyc") -> renpy = true
                    n == "assets/www/index.html" -> html5 = true
                }
            }
            when {
                il2cpp || (unity && !mono) -> Engine.UNITY_IL2CPP
                mono -> Engine.UNITY_MONO
                godot -> Engine.GODOT
                cocos -> Engine.COCOS
                renpy -> Engine.RENPY
                html5 -> Engine.HTML5
                else -> Engine.JAVA
            }
        }
    }.getOrDefault(Engine.UNKNOWN)
}
