package com.dali.mods

import android.content.Context
import com.android.apksig.ApkSigner
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.BufferedOutputStream
import java.io.File
import java.io.FileOutputStream
import java.io.OutputStream
import java.security.PrivateKey
import java.security.cert.X509Certificate
import java.util.zip.CRC32
import java.util.zip.ZipEntry
import java.util.zip.ZipFile
import java.util.zip.ZipOutputStream

data class Selection(
    val money: Long?,
    val health: Boolean,
    val damage: Boolean,
) {
    val isEmpty: Boolean get() = money == null && !health && !damage
}

enum class BuildStep { PREPARE, PATCH, PACK, SIGN }

object ModBuilder {

    suspend fun build(
        ctx: Context,
        game: GameInfo,
        selection: Selection,
        candidates: List<Candidate>,
        onStep: (BuildStep) -> Unit,
    ): File = withContext(Dispatchers.IO) {
        onStep(BuildStep.PREPARE)
        val outDir = File(ctx.cacheDir, "mods").apply { mkdirs() }
        outDir.listFiles()?.forEach { it.delete() }

        val patches = buildPatches(selection, candidates)
        if (patches.isEmpty()) error("nothing to patch")

        onStep(BuildStep.PATCH)
        val unsigned = File(outDir, "unsigned.apk")
        repack(File(game.apkPath), unsigned, patches)

        onStep(BuildStep.PACK)
        val signed = File(outDir, "${game.pkg}-${game.versionCode}-mod.apk")
        sign(ctx, unsigned, signed)
        unsigned.delete()

        onStep(BuildStep.SIGN)
        Store.saveRecord(
            ctx,
            ModRecord(
                pkg = game.pkg,
                versionCode = game.versionCode,
                versionName = game.versionName,
                money = selection.money,
                health = selection.health,
                damage = selection.damage,
                patches = patches,
                time = System.currentTimeMillis(),
            ),
        )
        signed
    }

    fun buildPatches(selection: Selection, candidates: List<Candidate>): List<PatchRec> {
        val wanted = buildSet {
            if (selection.money != null) add(OptionKind.MONEY)
            if (selection.health) add(OptionKind.HEALTH)
            if (selection.damage) add(OptionKind.DAMAGE)
        }
        val patches = candidates
            .filter { it.kind in wanted }
            .map { PatchRec.fromBytes(it.entry, it.oldText.toByteArray(), it.newText.toByteArray()) }
            .distinctBy { it.entry + "|" + it.oldHex }
        return patches
    }

    /** Returns true when every stored patch still matches the (possibly updated) game. */
    fun patchesStillApply(apkPath: String, patches: List<PatchRec>): Boolean = runCatching {
        ZipFile(File(apkPath)).use { zip ->
            patches.all { p ->
                val entry = zip.getEntry(p.entry) ?: return@all false
                if (entry.size <= 0 || entry.size > 8L * 1024 * 1024) return@all false
                val bytes = zip.getInputStream(entry).readBytes()
                indexOf(bytes, p.oldBytes) >= 0
            }
        }
    }.getOrDefault(false)

    // ---------------------------------------------------------------- repack

    private class CountingStream(private val out: OutputStream) : OutputStream() {
        var count = 0L
        override fun write(b: Int) {
            out.write(b); count++
        }

        override fun write(b: ByteArray, off: Int, len: Int) {
            out.write(b, off, len); count += len
        }

        override fun flush() = out.flush()
        override fun close() = out.close()
    }

    private fun repack(src: File, dst: File, patches: List<PatchRec>) {
        val byEntry = patches.groupBy { it.entry }
        val counting = CountingStream(BufferedOutputStream(FileOutputStream(dst), 1 shl 16))
        val zos = ZipOutputStream(counting)

        ZipFile(src).use { zip ->
            for (srcEntry in zip.entries()) {
                val name = srcEntry.name
                if (isSignatureFile(name)) continue

                if (srcEntry.isDirectory) {
                    val dir = ZipEntry(name).apply { method = ZipEntry.STORED; size = 0; crc = 0 }
                    zos.putNextEntry(dir)
                    zos.closeEntry()
                    continue
                }

                val entryPatches = byEntry[name]
                if (entryPatches != null) {
                    val original = zip.getInputStream(srcEntry).readBytes()
                    var patched = original
                    for (p in entryPatches) patched = replaceAll(patched, p.oldBytes, p.newBytes)
                    val entry = ZipEntry(name).apply { method = ZipEntry.DEFLATED }
                    zos.putNextEntry(entry)
                    zos.write(patched)
                    zos.closeEntry()
                    continue
                }

                val stored = srcEntry.method == ZipEntry.STORED
                val align = if (stored) (if (name.endsWith(".so")) 16384 else 4) else 0
                val entry = ZipEntry(name).apply {
                    method = srcEntry.method
                    time = srcEntry.time
                    if (stored) {
                        if (srcEntry.crc >= 0 && srcEntry.size >= 0) {
                            crc = srcEntry.crc
                            size = srcEntry.size
                        } else {
                            val crc32 = CRC32()
                            var total = 0L
                            zip.getInputStream(srcEntry).use { input ->
                                val buf = ByteArray(1 shl 16)
                                while (true) {
                                    val n = input.read(buf)
                                    if (n <= 0) break
                                    crc32.update(buf, 0, n)
                                    total += n
                                }
                            }
                            crc = crc32.value
                            size = total
                        }
                    }
                }
                if (align > 0) entry.setExtra(alignmentExtra(counting.count, name, align))
                zos.putNextEntry(entry)
                zip.getInputStream(srcEntry).use { it.copyTo(zos, 1 shl 16) }
                zos.closeEntry()
            }
        }
        zos.close()
    }

    private fun alignmentExtra(position: Long, name: String, align: Int): ByteArray? {
        val nameLen = name.toByteArray(Charsets.UTF_8).size
        var extra = 0
        while ((position + 30 + nameLen + extra) % align != 0L) extra++
        if (extra == 0) return null
        if (extra < 4) extra += align
        val bytes = ByteArray(extra)
        bytes[0] = 0x35
        bytes[1] = 0xD9.toByte()
        val payload = extra - 4
        bytes[2] = (payload and 0xff).toByte()
        bytes[3] = ((payload shr 8) and 0xff).toByte()
        return bytes
    }

    private fun isSignatureFile(name: String): Boolean {
        if (!name.startsWith("META-INF/")) return false
        val rest = name.removePrefix("META-INF/")
        if (rest.contains('/')) return false
        val upper = rest.uppercase()
        return upper == "MANIFEST.MF" || upper.endsWith(".SF") ||
            upper.endsWith(".RSA") || upper.endsWith(".DSA") || upper.endsWith(".EC")
    }

    // ---------------------------------------------------------------- signing

    private fun loadKey(ctx: Context): Pair<PrivateKey, X509Certificate> {
        val keyPem = ctx.assets.open("modsigning.key").bufferedReader().readText()
        val body = Regex("-----BEGIN [^-]+-----([\\s\\S]*?)-----END [^-]+-----")
            .find(keyPem)?.groupValues?.get(1)
            ?: error("bad key file")
        val keyDer = android.util.Base64.decode(body.replace(Regex("\\s"), ""), android.util.Base64.DEFAULT)
        val key = java.security.KeyFactory.getInstance("RSA")
            .generatePrivate(java.security.spec.PKCS8EncodedKeySpec(keyDer))
        val cert = java.security.cert.CertificateFactory.getInstance("X.509")
            .generateCertificate(ctx.assets.open("modsigning.crt")) as X509Certificate
        return key to cert
    }

    fun certBytes(ctx: Context): ByteArray =
        runCatching { loadKey(ctx).second.encoded }.getOrDefault(ByteArray(0))

    private fun sign(ctx: Context, input: File, output: File) {
        val (key, cert) = loadKey(ctx)
        val signerConfig = ApkSigner.SignerConfig.Builder("DALI", key, listOf(cert)).build()
        ApkSigner.Builder(listOf(signerConfig))
            .setInputApk(input)
            .setOutputApk(output)
            .setMinSdkVersion(26)
            .setV1SigningEnabled(true)
            .setV2SigningEnabled(true)
            .setV3SigningEnabled(false)
            .build()
            .sign()
    }

    // ---------------------------------------------------------------- bytes

    private fun indexOf(data: ByteArray, pattern: ByteArray): Int {
        if (pattern.isEmpty() || pattern.size > data.size) return -1
        outer@ for (i in 0..(data.size - pattern.size)) {
            for (j in pattern.indices) {
                if (data[i + j] != pattern[j]) continue@outer
            }
            return i
        }
        return -1
    }

    private fun replaceAll(data: ByteArray, pattern: ByteArray, replacement: ByteArray): ByteArray {
        var from = indexOf(data, pattern)
        if (from < 0) return data
        val out = java.io.ByteArrayOutputStream(data.size + 64)
        var cursor = 0
        while (from >= 0) {
            out.write(data, cursor, from - cursor)
            out.write(replacement)
            cursor = from + pattern.size
            from = indexOf(data.copyOfRange(cursor, data.size), pattern).let {
                if (it < 0) -1 else it + cursor
            }
        }
        out.write(data, cursor, data.size - cursor)
        return out.toByteArray()
    }
}
