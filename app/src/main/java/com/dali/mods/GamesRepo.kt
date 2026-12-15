package com.dali.mods

import android.content.Context
import android.content.Intent
import android.content.pm.ApplicationInfo
import android.content.pm.PackageManager
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.core.graphics.drawable.toBitmap
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File
import java.util.zip.ZipFile

data class GameInfo(
    val pkg: String,
    val label: String,
    val versionName: String,
    val versionCode: Long,
    val apkPath: String,
    val isSplit: Boolean,
    val icon: ImageBitmap?,
)

object GamesRepo {

    private val GAME_LIBS = listOf(
        "libil2cpp.so", "libunity.so", "libmono.so", "libmonobdwgc-2.0.so",
        "libgodot_android.so", "libcocos2dcpp.so", "libcocos2djs.so", "libcocos2d.so",
        "libmain.so", "libgame.so", "libUE4.so", "libUE4Game.so",
        "libgdx.so", "libGDX.so", "libdefold.so", "libloves.so", "liblove.so",
        "libflame.so", "libpygame.so", "libcorona.so", "libbox2d.so",
    )

    private data class Entry(val info: GameInfo, val isGame: Boolean)

    suspend fun loadGames(ctx: Context): List<GameInfo> = withContext(Dispatchers.IO) {
        val pm = ctx.packageManager
        val intent = Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LAUNCHER)
        val resolved = runCatching { pm.queryIntentActivities(intent, 0) }.getOrElse { emptyList() }
        val cache = Store.readGameCache(ctx)
        var cacheDirty = false
        val entries = mutableListOf<Entry>()

        for (ri in resolved) {
            val ai = ri.activityInfo?.applicationInfo ?: continue
            val pkg = ai.packageName
            if (pkg == ctx.packageName) continue
            if (ai.flags and (ApplicationInfo.FLAG_SYSTEM or ApplicationInfo.FLAG_UPDATED_SYSTEM_APP) != 0) continue

            val apkPath = ai.sourceDir ?: continue
            val cached = cache.contains(pkg)
            val isGame = ai.category == ApplicationInfo.CATEGORY_GAME ||
                cached || looksLikeGame(File(apkPath))
            if (isGame && !cached) {
                cache.add(pkg)
                cacheDirty = true
            }

            val pkgInfo = runCatching {
                pm.getPackageInfo(pkg, PackageManager.GET_META_DATA)
            }.getOrNull() ?: continue

            val icon = runCatching {
                ri.loadIcon(pm)?.toBitmap(144, 144)?.asImageBitmap()
            }.getOrNull()

            entries += Entry(
                GameInfo(
                    pkg = pkg,
                    label = ri.loadLabel(pm)?.toString() ?: pkg,
                    versionName = pkgInfo.versionName ?: "?",
                    versionCode = if (android.os.Build.VERSION.SDK_INT >= 28)
                        pkgInfo.longVersionCode else pkgInfo.versionCode.toLong(),
                    apkPath = apkPath,
                    isSplit = (ai.splitSourceDirs?.size ?: 0) > 1,
                    icon = icon,
                ),
                isGame = isGame,
            )
        }

        if (cacheDirty) Store.saveGameCache(ctx, cache)
        val games = entries.filter { it.isGame }
        // If nothing looks like a game, show every installed app so the list is never empty.
        val chosen = if (games.isNotEmpty()) games else entries
        chosen.map { it.info }.sortedBy { it.label.lowercase() }
    }

    private fun looksLikeGame(apk: File): Boolean = runCatching {
        ZipFile(apk).use { z ->
            val names = z.entries().toList().map { it.name }
            names.any { n ->
                GAME_LIBS.any { n.endsWith(it) } ||
                    n.startsWith("assets/www/") ||
                    n.endsWith(".rpyc") ||
                    n.endsWith(".unity3d") ||
                    n.endsWith("game.unity3d")
            }
        }
    }.getOrDefault(false)

    fun launchIntent(ctx: Context, pkg: String): Intent? =
        ctx.packageManager.getLaunchIntentForPackage(pkg)?.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)

    fun isInstalled(ctx: Context, pkg: String): Boolean =
        runCatching { ctx.packageManager.getPackageInfo(pkg, 0) }.isSuccess

    fun installedVersionCode(ctx: Context, pkg: String): Long? = runCatching {
        val info = ctx.packageManager.getPackageInfo(pkg, 0)
        if (android.os.Build.VERSION.SDK_INT >= 28) info.longVersionCode else info.versionCode.toLong()
    }.getOrNull()
}
