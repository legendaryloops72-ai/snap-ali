package com.snapali

import android.app.RecoverableSecurityException
import android.app.DownloadManager
import android.content.ContentUris
import android.content.Intent
import android.content.pm.PackageManager
import android.database.Cursor
import android.net.Uri
import android.os.Build
import android.provider.MediaStore
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.IntentSenderRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.text.DecimalFormat

private data class LibraryEntry(
    val uri: Uri,
    val name: String,
    val mimeType: String,
    val size: Long,
    val downloadId: Long? = null
)

@Composable
fun MediaLibraryPage(page: String) {
    val context = LocalContext.current
    val isEnglish = LocalSnapAliLanguage.current == "en"
    val resolver = context.contentResolver
    val downloadManager = context.getSystemService(android.content.Context.DOWNLOAD_SERVICE) as DownloadManager
    val scope = rememberCoroutineScope()
    var entries by remember { mutableStateOf<List<LibraryEntry>>(emptyList()) }
    var loading by remember { mutableStateOf(false) }
    var error by remember { mutableStateOf<String?>(null) }
    var notice by remember { mutableStateOf<String?>(null) }
    var pendingDelete by remember { mutableStateOf<Uri?>(null) }

    suspend fun refresh() {
        loading = true
        error = null
        try {
            entries = withContext(Dispatchers.IO) {
                val found = mutableListOf<LibraryEntry>()
                val collection = MediaStore.Downloads.EXTERNAL_CONTENT_URI
                val projection = arrayOf(
                    MediaStore.Downloads._ID,
                    MediaStore.Downloads.DISPLAY_NAME,
                    MediaStore.Downloads.MIME_TYPE,
                    MediaStore.Downloads.SIZE
                )
                val selection = "${MediaStore.Downloads.RELATIVE_PATH} = ?"
                resolver.query(collection, projection, selection, arrayOf("Download/SnapAli/"),
                    "${MediaStore.Downloads.DATE_ADDED} DESC")?.use { cursor ->
                    val idIndex = cursor.getColumnIndexOrThrow(MediaStore.Downloads._ID)
                    val nameIndex = cursor.getColumnIndexOrThrow(MediaStore.Downloads.DISPLAY_NAME)
                    val mimeIndex = cursor.getColumnIndexOrThrow(MediaStore.Downloads.MIME_TYPE)
                    val sizeIndex = cursor.getColumnIndexOrThrow(MediaStore.Downloads.SIZE)
                    while (cursor.moveToNext()) {
                        val id = cursor.getLong(idIndex)
                        found += LibraryEntry(
                            ContentUris.withAppendedId(collection, id),
                            cursor.getString(nameIndex) ?: "ملف بدون اسم",
                            cursor.getString(mimeIndex) ?: "application/octet-stream",
                            if (cursor.isNull(sizeIndex)) 0L else cursor.getLong(sizeIndex)
                        )
                    }
                } ?: throw IllegalStateException("تعذر الوصول إلى ملفات التنزيلات")
                val directIds = context.getSharedPreferences("snapali_preferences", android.content.Context.MODE_PRIVATE)
                    .getStringSet("direct_download_ids", emptySet()).orEmpty()
                directIds.forEach { rawId ->
                    val id = rawId.toLongOrNull() ?: return@forEach
                    val result = downloadManager.query(DownloadManager.Query().setFilterById(id)) ?: return@forEach
                    result.use { row ->
                        if (row.moveToFirst() && row.getInt(row.getColumnIndexOrThrow(DownloadManager.COLUMN_STATUS)) == DownloadManager.STATUS_SUCCESSFUL) {
                            val uri = downloadManager.getUriForDownloadedFile(id) ?: return@use
                            if (found.none { it.uri == uri }) {
                                val title = row.getString(row.getColumnIndexOrThrow(DownloadManager.COLUMN_TITLE)) ?: "ملف بدون اسم"
                                val size = row.getLong(row.getColumnIndexOrThrow(DownloadManager.COLUMN_TOTAL_SIZE_BYTES)).coerceAtLeast(0L)
                                found += LibraryEntry(uri, title, resolver.getType(uri) ?: "application/octet-stream", size, id)
                            }
                        }
                    }
                }
                found
            }
        } catch (e: Exception) {
            error = e.localizedMessage ?: "تعذر تحميل الملفات"
            entries = emptyList()
        } finally {
            loading = false
        }
    }

    val deleteConfirmation = rememberLauncherForActivityResult(
        ActivityResultContracts.StartIntentSenderForResult()
    ) { result ->
        val uri = pendingDelete
        pendingDelete = null
        if (result.resultCode == android.app.Activity.RESULT_OK && uri != null) {
            scope.launch {
                try {
                    withContext(Dispatchers.IO) { resolver.delete(uri, null, null) }
                    notice = "تم حذف الملف"
                    refresh()
                } catch (e: Exception) {
                    error = e.localizedMessage ?: "تعذر حذف الملف"
                }
            }
        }
    }

    LaunchedEffect(page) {
        if (page == "downloads" || page == "files") refresh()
    }

    Column(
        Modifier.fillMaxSize().padding(horizontal = 18.dp, vertical = 8.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween) {
            Column {
                Text(if (page == "downloads") uiText("التنزيلات", "Downloads") else uiText("ملفاتي", "My files"), color = TextMain,
                    fontSize = 22.sp, fontWeight = FontWeight.ExtraBold)
                Text(uiText("ملفات Snap Ali المحفوظة على الجهاز", "Snap Ali files saved on this device"), color = Muted, fontSize = 13.sp)
            }
            OutlinedButton(onClick = { scope.launch { refresh() } }, enabled = !loading,
                border = BorderStroke(1.dp, NeonBlue), shape = RoundedCornerShape(18.dp)) {
                Text(uiText("↻ تحديث", "↻ Refresh"), color = NeonBlue)
            }
        }

        notice?.let {
            Text(it, color = Color(0xFF71E6B3), fontSize = 13.sp,
                modifier = Modifier.fillMaxWidth(), textAlign = TextAlign.Center)
        }
        error?.let {
            Card(colors = CardDefaults.cardColors(containerColor = Panel),
                border = BorderStroke(1.dp, Color(0xFFFF737C)), shape = RoundedCornerShape(18.dp)) {
                Column(Modifier.fillMaxWidth().padding(16.dp), horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text(uiText("تعذر عرض الملفات", "Could not load files"), color = Color(0xFFFF8990), fontWeight = FontWeight.Bold)
                    Text(it, color = Muted, fontSize = 13.sp, textAlign = TextAlign.Center)
                    Button(onClick = { scope.launch { refresh() } }, colors = ButtonDefaults.buttonColors(containerColor = Panel2)) {
                        Text(uiText("إعادة المحاولة", "Try again"), color = TextMain)
                    }
                }
            }
        }
        if (loading) {
            CircularProgressIndicator(color = NeonBlue, modifier = Modifier.align(Alignment.CenterHorizontally))
        } else if (error == null && entries.isEmpty()) {
            Card(colors = CardDefaults.cardColors(containerColor = Panel),
                border = BorderStroke(1.dp, NeonBlue.copy(alpha = .45f)), shape = RoundedCornerShape(20.dp)) {
                Column(Modifier.fillMaxWidth().padding(22.dp), horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text(uiText("لا توجد تنزيلات بعد", "No downloads yet"), color = TextMain, fontSize = 17.sp, fontWeight = FontWeight.Bold)
                    Text(uiText("ستظهر هنا الملفات الموجودة في Downloads/SnapAli", "Files saved under Downloads/SnapAli will appear here"), color = Muted,
                        fontSize = 13.sp, textAlign = TextAlign.Center)
                }
            }
        } else {
            LazyColumn(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                items(entries, key = { it.uri.toString() }) { entry ->
                    Card(colors = CardDefaults.cardColors(containerColor = Panel),
                        border = BorderStroke(1.dp, NeonBlue.copy(alpha = .38f)),
                        shape = RoundedCornerShape(18.dp)) {
                        Column(Modifier.fillMaxWidth().padding(14.dp), verticalArrangement = Arrangement.spacedBy(9.dp)) {
                            Text(entry.name, color = TextMain, fontSize = 15.sp, fontWeight = FontWeight.Bold,
                                maxLines = 2, overflow = TextOverflow.Ellipsis)
                            Text("${entry.mimeType}  •  ${formatSize(entry.size)}", color = Muted, fontSize = 12.sp)
                            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(7.dp)) {
                                LibraryAction(uiText("فتح", "Open"), Modifier.weight(1f)) {
                                    try {
                                        val intent = Intent(Intent.ACTION_VIEW).apply {
                                            setDataAndType(entry.uri, entry.mimeType)
                                            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
                                        }
                                        context.startActivity(Intent.createChooser(intent, if (isEnglish) "Open with" else "فتح باستخدام"))
                                    } catch (_: Exception) { error = if (isEnglish) "No compatible app can open this file" else "لا يوجد تطبيق مناسب لفتح هذا الملف" }
                                }
                                LibraryAction(uiText("مشاركة", "Share"), Modifier.weight(1f)) {
                                    val intent = Intent(Intent.ACTION_SEND).apply {
                                        type = entry.mimeType
                                        putExtra(Intent.EXTRA_STREAM, entry.uri)
                                        clipData = android.content.ClipData.newUri(resolver, entry.name, entry.uri)
                                        addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
                                    }
                                    context.startActivity(Intent.createChooser(intent, if (isEnglish) "Share file" else "مشاركة الملف"))
                                }
                                LibraryAction(uiText("حذف", "Delete"), Modifier.weight(1f), danger = true) {
                                    scope.launch {
                                        try {
                                            val deleted = withContext(Dispatchers.IO) {
                                                if (entry.downloadId != null) downloadManager.remove(entry.downloadId)
                                                else resolver.delete(entry.uri, null, null)
                                            }
                                            if (entry.downloadId != null && deleted == 0) error("تعذر حذف التنزيل من خدمة Android")
                                            notice = "تم حذف الملف"
                                            refresh()
                                        } catch (e: SecurityException) {
                                            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q &&
                                                e is RecoverableSecurityException) {
                                                pendingDelete = entry.uri
                                                deleteConfirmation.launch(IntentSenderRequest.Builder(
                                                    e.userAction.actionIntent.intentSender).build())
                                            } else error = "ليست لديك صلاحية لحذف هذا الملف"
                                        } catch (e: Exception) {
                                            error = e.localizedMessage ?: "تعذر حذف الملف"
                                        }
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun LibraryAction(label: String, modifier: Modifier = Modifier, danger: Boolean = false, onClick: () -> Unit) {
    OutlinedButton(onClick = onClick, modifier = modifier,
        border = BorderStroke(1.dp, if (danger) Color(0xFFFF737C) else NeonPink.copy(alpha = .8f)),
        shape = RoundedCornerShape(14.dp), contentPadding = androidx.compose.foundation.layout.PaddingValues(horizontal = 6.dp, vertical = 4.dp)) {
        Text(label, color = if (danger) Color(0xFFFF8990) else TextMain, fontSize = 12.sp)
    }
}

private fun formatSize(bytes: Long): String {
    if (bytes < 1024) return "$bytes B"
    val units = listOf("KB", "MB", "GB", "TB")
    var value = bytes.toDouble()
    var unit = -1
    do { value /= 1024.0; unit++ } while (value >= 1024 && unit < units.lastIndex)
    return "${DecimalFormat("#0.##").format(value)} ${units[unit]}"
}
