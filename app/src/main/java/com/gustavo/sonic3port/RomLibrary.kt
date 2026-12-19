package com.gustavo.sonic3port

import android.content.Context
import android.net.Uri
import android.provider.OpenableColumns
import java.io.ByteArrayInputStream
import java.io.File
import java.security.MessageDigest
import java.util.zip.ZipInputStream

data class RomEntry(val id: String, val file: File, val title: String, val subtitle: String, val headerName: String)

class ImportResult(val entry: RomEntry?, val error: String?)

object RomLibrary {
    private val romExts = setOf("md", "bin", "gen", "smd", "mdx", "68k")
    private const val MAX_SIZE = 16 * 1024 * 1024
    private const val TWO_MB = 2 * 1024 * 1024

    fun dir(ctx: Context): File = File(ctx.filesDir, "roms").also { it.mkdirs() }

    fun list(ctx: Context): List<RomEntry> =
        (dir(ctx).listFiles() ?: emptyArray())
            .filter { it.extension.lowercase() in romExts }
            .sortedBy { it.name }
            .map { entry(it) }

    fun find(ctx: Context, id: String): RomEntry? = list(ctx).firstOrNull { it.id == id }

    private fun printable(s: String) = s.count { it.isLetterOrDigit() } >= 4

    private fun entry(f: File): RomEntry {
        val id = f.nameWithoutExtension
        val nameFile = File(f.parentFile, "$id.name")
        val fileName = if (nameFile.exists()) nameFile.readText().trim() else id
        val head = ByteArray(0x200)
        var n = 0
        try { f.inputStream().use { n = it.read(head) } } catch (_: Exception) { }
        var headerName = ""
        var region = ""
        if (n >= 0x200) {
            val over = String(head, 0x150, 48, Charsets.ISO_8859_1).replace(Regex("\\s+"), " ").trim()
            val dom = String(head, 0x120, 48, Charsets.ISO_8859_1).replace(Regex("\\s+"), " ").trim()
            headerName = if (printable(over)) over else if (printable(dom)) dom else ""
            region = String(head, 0x1F0, 3, Charsets.ISO_8859_1).filter { it.isLetter() }
        }
        val regionTxt = when {
            region.isEmpty() -> "região desconhecida"
            region.length >= 3 -> "mundial ($region)"
            else -> region.map {
                when (it) { 'J' -> "Japão"; 'U' -> "EUA"; 'E' -> "Europa"; else -> it.toString() }
            }.joinToString(" / ")
        }
        val sub = (if (headerName.isNotEmpty()) "$headerName • " else "") + "${f.length() / 1024} KB • $regionTxt"
        return RomEntry(id, f, fileName, sub, headerName)
    }

    private fun displayName(ctx: Context, uri: Uri): String? = try {
        ctx.contentResolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)?.use { c ->
            if (c.moveToFirst()) c.getString(0) else null
        }
    } catch (_: Exception) { null }

    /** Le o arquivo escolhido (abre .zip automaticamente). Retorna bytes + nome do arquivo. */
    private fun readRom(ctx: Context, uri: Uri): Pair<ByteArray, String>? {
        val name = displayName(ctx, uri) ?: "rom.md"
        val raw = ctx.contentResolver.openInputStream(uri)?.use { it.readBytes() } ?: return null
        if (name.lowercase().endsWith(".zip")) {
            ZipInputStream(ByteArrayInputStream(raw)).use { zis ->
                var e = zis.nextEntry
                while (e != null) {
                    val ext = e.name.substringAfterLast('.', "").lowercase()
                    if (!e.isDirectory && ext in romExts) return zis.readBytes() to File(e.name).name
                    e = zis.nextEntry
                }
            }
            return null
        }
        return raw to name
    }

    private fun sha1(b: ByteArray): String =
        MessageDigest.getInstance("SHA-1").digest(b).joinToString("") { "%02x".format(it) }

    private fun store(ctx: Context, bytes: ByteArray, fileName: String): RomEntry {
        val ext = fileName.substringAfterLast('.', "md").lowercase().let { if (it in romExts) it else "md" }
        val id = sha1(bytes).substring(0, 10)
        val f = File(dir(ctx), "$id.$ext")
        f.writeBytes(bytes)
        File(dir(ctx), "$id.name").writeText(fileName.substringBeforeLast('.', fileName))
        return entry(f)
    }

    fun import(ctx: Context, uri: Uri): ImportResult {
        return try {
            val r = readRom(ctx, uri) ?: return ImportResult(null, "Não consegui ler o arquivo (se for .zip, ele precisa ter uma ROM .md/.bin/.gen dentro).")
            if (r.first.size < 0x200 || r.first.size > MAX_SIZE) return ImportResult(null, "O arquivo não parece uma ROM de Mega Drive (tamanho estranho).")
            ImportResult(store(ctx, r.first, r.second), null)
        } catch (e: Exception) {
            ImportResult(null, "Erro ao importar: ${e.message}")
        }
    }

    /** Junta Sonic & Knuckles (2 MB) + Sonic 3 (2 MB) na ROM completa "lock-on" de 4 MB. */
    fun mergeLockOn(ctx: Context, skUri: Uri, s3Uri: Uri): ImportResult {
        return try {
            val sk = readRom(ctx, skUri)?.first
            val s3 = readRom(ctx, s3Uri)?.first
            if (sk == null || s3 == null) return ImportResult(null, "Não consegui ler um dos arquivos.")
            if (sk.size != TWO_MB || s3.size != TWO_MB) {
                return ImportResult(null, "Os dois arquivos precisam ter 2 MB cada: primeiro o Sonic & Knuckles, depois o Sonic 3 (separados).")
            }
            ImportResult(store(ctx, sk + s3, "Sonic 3 & Knuckles (lock-on).md"), null)
        } catch (e: Exception) {
            ImportResult(null, "Erro ao juntar: ${e.message}")
        }
    }

    /** Apaga as outras ROMs importadas (os saves ficam, para o caso de voce escolher a mesma de novo). */
    fun keepOnly(ctx: Context, id: String) {
        (dir(ctx).listFiles() ?: emptyArray()).forEach { f ->
            if (!f.name.startsWith(id)) f.delete()
        }
    }

    fun remove(ctx: Context, e: RomEntry) {
        val id = e.id
        e.file.delete()
        File(dir(ctx), "$id.name").delete()
        for (sub in listOf("saves", "states")) {
            File(ctx.filesDir, sub).listFiles()?.filter { it.name.startsWith(id) }?.forEach { it.delete() }
        }
    }
}
