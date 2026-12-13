package com.hy320.launcher

import android.Manifest
import android.content.ContentUris
import android.content.Context
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.provider.MediaStore
import org.json.JSONObject
import java.io.File
import java.net.URLEncoder

/**
 * Fotos do protetor de tela, de dois lugares:
 * - pasta "HY320" no pendrive ou no projetor;
 * - pasta "protetor" do repositório no GitHub (baixadas e guardadas no projetor).
 */
object PhotoSource {

    const val FOLDER = "HY320"
    private val IMAGE = Regex("\\.(jpe?g|png|webp)$", RegexOption.IGNORE_CASE)

    val mediaPermission: String =
        if (Build.VERSION.SDK_INT >= 33) Manifest.permission.READ_MEDIA_IMAGES
        else Manifest.permission.READ_EXTERNAL_STORAGE

    fun hasMediaPermission(context: Context) =
        context.checkSelfPermission(mediaPermission) == PackageManager.PERMISSION_GRANTED

    private fun cacheDir(context: Context) = File(context.filesDir, "protetor").apply { mkdirs() }

    /** Fotos da pasta HY320 (pendrive ou memória do projetor). */
    fun localPhotos(context: Context): List<Uri> {
        if (!hasMediaPermission(context)) return emptyList()
        val result = mutableListOf<Uri>()
        for (volume in MediaStore.getExternalVolumeNames(context)) {
            val collection = MediaStore.Images.Media.getContentUri(volume)
            try {
                context.contentResolver.query(
                    collection,
                    arrayOf(MediaStore.Images.Media._ID),
                    "${MediaStore.Images.Media.BUCKET_DISPLAY_NAME} = ?",
                    arrayOf(FOLDER),
                    null,
                )?.use { cursor ->
                    while (cursor.moveToNext()) result += ContentUris.withAppendedId(collection, cursor.getLong(0))
                }
            } catch (e: Exception) {
                // volume removido no meio da leitura
            }
        }
        return result
    }

    /** Fotos que vieram do GitHub. */
    fun onlinePhotos(context: Context): List<Uri> =
        cacheDir(context).listFiles().orEmpty().filter { IMAGE.containsMatchIn(it.name) }.map { Uri.fromFile(it) }

    fun all(context: Context): List<Uri> = localPhotos(context) + onlinePhotos(context)

    /** Baixa as fotos novas do GitHub e apaga as que saíram de lá. Chamar fora da thread principal. */
    fun syncOnline(context: Context) {
        val repo = BuildConfig.GITHUB_REPO
        if (repo.startsWith("OWNER/")) return
        val base = "https://raw.githubusercontent.com/$repo/main/protetor"
        val list = JSONObject(UpdateInstaller.httpGet("$base/lista.json")).optJSONArray("fotos") ?: return
        val names = (0 until list.length()).map { list.getString(it) }.filter { IMAGE.containsMatchIn(it) }
        val dir = cacheDir(context)

        dir.listFiles().orEmpty().filter { it.name !in names }.forEach { it.delete() }
        for (name in names) {
            val target = File(dir, name)
            if (target.exists()) continue
            val encoded = URLEncoder.encode(name, "UTF-8").replace("+", "%20")
            val tmp = File(dir, "$name.part")
            try {
                UpdateInstaller.downloadTo("$base/$encoded", tmp)
                tmp.renameTo(target)
            } catch (e: Exception) {
                tmp.delete()
            }
        }
    }
}
