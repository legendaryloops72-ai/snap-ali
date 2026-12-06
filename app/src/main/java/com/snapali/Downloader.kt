package com.snapali

import android.content.ContentValues
import android.content.Context
import android.app.DownloadManager
import android.net.Uri
import android.net.ConnectivityManager
import android.net.NetworkCapabilities
import android.os.Environment
import android.provider.MediaStore
import android.webkit.MimeTypeMap
import com.yausername.youtubedl_android.YoutubeDL
import com.yausername.youtubedl_android.YoutubeDLRequest
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.withContext
import java.io.File
import java.util.UUID

enum class DownloadMode { VIDEO, AUDIO }

enum class Quality(val label: String, val height: Int?) {
    P1080("1080p", 1080), P720("720p", 720), P480("480p", 480), AUDIO("MP3", null)
}

object Downloader {
    private val directQueueLock = Any()
    private val singleDownloadLock = Mutex()
    private val extractionSlots = Semaphore(3)

    fun isNetworkAllowed(ctx: Context, allowMobileData: Boolean): Boolean {
        val manager = ctx.getSystemService(Context.CONNECTIVITY_SERVICE) as ConnectivityManager
        val network = manager.activeNetwork ?: return false
        val capabilities = manager.getNetworkCapabilities(network) ?: return false
        if (!capabilities.hasCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET)) return false
        val wifi = capabilities.hasTransport(NetworkCapabilities.TRANSPORT_WIFI) ||
            capabilities.hasTransport(NetworkCapabilities.TRANSPORT_ETHERNET)
        val cellular = capabilities.hasTransport(NetworkCapabilities.TRANSPORT_CELLULAR)
        val vpn = capabilities.hasTransport(NetworkCapabilities.TRANSPORT_VPN)
        if (vpn && !wifi && !allowMobileData) return false
        return wifi || !cellular || allowMobileData
    }

    /** Enqueue a regular public HTTP(S) file download using Android's system download service. */
    fun enqueueDirect(
        ctx: Context,
        url: String,
        filename: String,
        mime: String?,
        allowMobileData: Boolean = false,
        allowMultiple: Boolean = true,
        notifyCompleted: Boolean = true
    ): Long = synchronized(directQueueLock) {
        require(url.startsWith("https://", true) || url.startsWith("http://", true)) {
            "الرابط المباشر يجب أن يكون HTTP أو HTTPS"
        }
        val safeName = filename.replace(Regex("[^A-Za-z0-9._-]"), "_").take(140)
            .ifBlank { "snapali-${System.currentTimeMillis()}.bin" }
        val manager = ctx.getSystemService(Context.DOWNLOAD_SERVICE) as DownloadManager
        val prefs = ctx.getSharedPreferences("snapali_preferences", Context.MODE_PRIVATE)
        val ids = prefs.getStringSet("direct_download_ids", emptySet()).orEmpty().toMutableSet()
        val active = ids.filter { value ->
            val id = value.toLongOrNull() ?: return@filter false
            val cursor = manager.query(DownloadManager.Query().setFilterById(id)) ?: return@filter false
            cursor.use {
                it.moveToFirst() && it.getInt(it.getColumnIndexOrThrow(DownloadManager.COLUMN_STATUS)) in setOf(
                    DownloadManager.STATUS_PENDING, DownloadManager.STATUS_RUNNING, DownloadManager.STATUS_PAUSED
                )
            }
        }.toMutableSet()
        if (!allowMultiple && active.isNotEmpty()) error("يوجد تنزيل مباشر قيد التنفيذ. فعّل التنزيل المتعدد أو انتظر اكتماله.")
        val request = DownloadManager.Request(Uri.parse(url)).apply {
            setTitle(safeName)
            setDescription("Snap Ali • Downloads/SnapAli")
            setNotificationVisibility(if (notifyCompleted) DownloadManager.Request.VISIBILITY_VISIBLE_NOTIFY_COMPLETED
                else DownloadManager.Request.VISIBILITY_HIDDEN)
            if (!mime.isNullOrBlank()) setMimeType(mime)
            setDestinationInExternalPublicDir(Environment.DIRECTORY_DOWNLOADS, "SnapAli/$safeName")
            setAllowedNetworkTypes(if (allowMobileData)
                DownloadManager.Request.NETWORK_WIFI or DownloadManager.Request.NETWORK_MOBILE
            else DownloadManager.Request.NETWORK_WIFI)
        }
        val id = manager.enqueue(request)
        active.add(id.toString())
        prefs.edit().putStringSet("direct_download_ids", (ids + id.toString()).toList().takeLast(100).toSet()).apply()
        id
    }

    /** Downloads a publicly accessible, user-authorized URL and saves the result in Downloads/SnapAli. */
    suspend fun download(
        ctx: Context,
        url: String,
        quality: Quality,
        onProgress: (Float) -> Unit,
        allowMultiple: Boolean = true
    ): String {
        if (!allowMultiple) singleDownloadLock.lock()
        var slotAcquired = false
        try {
            extractionSlots.acquire()
            slotAcquired = true
            return withContext(Dispatchers.IO) {
        require(url.startsWith("https://", true) || url.startsWith("http://", true)) {
            "يجب أن يبدأ الرابط بـ http:// أو https://"
        }
        val tempRoot = File(ctx.cacheDir, "snapali-downloads").apply { mkdirs() }
        val tmp = File(tempRoot, "job-${UUID.randomUUID()}").apply { mkdirs() }
        val outputTemplate = File(tmp, "%(title).80s [%(id)s].%(ext)s").absolutePath
        val instagram = isInstagramUrl(url)
        val request = YoutubeDLRequest(url).apply {
            addOption("-o", outputTemplate)
            // Instagram video posts can be carousels; preserve all media for video downloads.
            if (!instagram || quality.height == null) addOption("--no-playlist")
            addOption("--no-warnings")
            addOption("--restrict-filenames")
            addOption("--no-part")
            if (quality.height == null) {
                addOption("-x")
                addOption("--audio-format", "mp3")
                addOption("--audio-quality", "0")
            } else {
                val h = quality.height
                addOption("-f", "bestvideo[height<=$h]+bestaudio/best[height<=$h]/best")
                addOption("--merge-output-format", "mp4")
            }
        }

        try {
            YoutubeDL.getInstance().execute(request, null) { percent, _, _ ->
                onProgress((percent / 100f).coerceIn(0f, 1f))
            }
            val files = tmp.listFiles()?.filter { it.isFile }.orEmpty()
            if (files.isEmpty()) error("لم يُنشأ ملف. قد لا يكون الرابط مدعومًا أو قد يتطلب تسجيل الدخول.")
            val selectedFiles = if (instagram) files.sortedBy { it.name } else listOf(files.maxBy { it.length() })
            val savedNames = selectedFiles.map { file ->
                val name = saveToDownloads(ctx, file)
                file.delete()
                name
            }
            val summary = savedNames.joinToString(", ")
            AppNotifications.completed(ctx, true, summary)
            summary
        } catch (e: Exception) {
            AppNotifications.completed(ctx, false, e.localizedMessage ?: "تعذر التنزيل")
            throw e
        } finally {
            tmp.deleteRecursively()
        }
            }
        } finally {
            if (slotAcquired) extractionSlots.release()
            if (!allowMultiple) singleDownloadLock.unlock()
        }
    }

    private fun saveToDownloads(ctx: Context, file: File): String {
        val mime = MimeTypeMap.getSingleton()
            .getMimeTypeFromExtension(file.extension.lowercase()) ?: "application/octet-stream"
        val values = ContentValues().apply {
            put(MediaStore.Downloads.DISPLAY_NAME, file.name)
            put(MediaStore.Downloads.MIME_TYPE, mime)
            put(MediaStore.Downloads.RELATIVE_PATH, "${Environment.DIRECTORY_DOWNLOADS}/SnapAli")
            put(MediaStore.Downloads.IS_PENDING, 1)
        }
        val uri = ctx.contentResolver.insert(MediaStore.Downloads.EXTERNAL_CONTENT_URI, values)
            ?: error("تعذر إنشاء ملف في Downloads/SnapAli")
        try {
            ctx.contentResolver.openOutputStream(uri, "w")?.use { out ->
                file.inputStream().use { input -> input.copyTo(out) }
            } ?: error("تعذر فتح ملف الحفظ")
            val done = ContentValues().apply { put(MediaStore.Downloads.IS_PENDING, 0) }
            ctx.contentResolver.update(uri, done, null, null)
            return file.name
        } catch (e: Exception) {
            ctx.contentResolver.delete(uri, null, null)
            throw e
        }
    }

    suspend fun updateEngine(ctx: Context): String = withContext(Dispatchers.IO) {
        val status = YoutubeDL.getInstance().updateYoutubeDL(ctx, YoutubeDL.UpdateChannel.STABLE)
        status?.name ?: "UNKNOWN"
    }
}

internal fun isInstagramUrl(rawUrl: String): Boolean {
    val host = runCatching { Uri.parse(rawUrl).host?.lowercase() }.getOrNull() ?: return false
    return host == "instagram.com" || host.endsWith(".instagram.com") || host == "instagr.am"
}
