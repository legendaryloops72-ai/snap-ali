package com.snapali

import android.annotation.SuppressLint
import android.content.Context
import android.webkit.DownloadListener
import android.webkit.WebChromeClient
import android.webkit.WebResourceRequest
import android.webkit.WebView
import android.webkit.WebViewClient
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import kotlinx.coroutines.launch
import org.json.JSONTokener

@SuppressLint("SetJavaScriptEnabled")
@Composable
fun BrowserPage(
    initialUrl: String,
    initialQuality: Quality,
    initialMode: DownloadMode,
    allowMobileData: Boolean,
    allowMultiple: Boolean,
    showNotifications: Boolean,
    showProgress: Boolean
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val isEnglish = LocalSnapAliLanguage.current == "en"
    val startUrl = remember(initialUrl) { initialUrl.takeIf { it.isNotBlank() } ?: "https://www.google.com" }
    var address by remember(initialUrl) { mutableStateOf(startUrl) }
    var webView by remember { mutableStateOf<WebView?>(null) }
    var pageProgress by remember { mutableIntStateOf(0) }
    var candidates by remember { mutableStateOf(emptyList<String>()) }
    var busy by remember { mutableStateOf(false) }
    var downloadProgress by remember { mutableFloatStateOf(0f) }
    var status by remember { mutableStateOf("") }
    var error by remember { mutableStateOf(false) }
    var mediaQuality by remember { mutableStateOf(initialQuality) }
    var mediaMode by remember { mutableStateOf(initialMode) }
    var showDownloadOptions by remember { mutableStateOf(false) }
    var selectedSource by remember { mutableStateOf<String?>(null) }

    fun beginDownload(quality: Quality) {
        val target = selectedSource ?: webView?.url?.takeIf { it.startsWith("https://", true) } ?: normalizeWebUrl(address)
        showDownloadOptions = false
        if (target == null) {
            status = if (isEnglish) "Open a public page first." else "افتح صفحة عامة أولًا."
            error = true
            return
        }
        if (!Downloader.isNetworkAllowed(context, allowMobileData)) {
            status = if (isEnglish) "No network connection allowed; check Wi-Fi or mobile data settings." else "لا يوجد اتصال مسموح؛ تحقق من Wi-Fi أو إعدادات بيانات الهاتف."
            error = true
            return
        }
        busy = true
        downloadProgress = 0f
        status = if (isEnglish) "Analyzing the page…" else "يجري تحليل الصفحة…"
        error = false
        scope.launch {
            status = try {
                val name = Downloader.download(context, target, quality, { downloadProgress = it }, allowMultiple)
                if (isEnglish) "Saved: $name — Downloads/SnapAli" else "اكتمل التنزيل: $name — Downloads/SnapAli"
            } catch (e: Exception) {
                error = true
                if (isInstagramUrl(target)) {
                    if (isEnglish) "Instagram did not provide this media. Try a public Reel or post; private or login-required content may not work."
                    else "لم يتمكن Instagram من توفير الوسيط. جرّب Reel أو منشورًا عامًا؛ قد لا يعمل المحتوى الخاص أو الذي يتطلب تسجيل الدخول."
                } else if (isEnglish) {
                    "Download failed: ${e.message ?: "the source may not support this link"}"
                } else {
                    "تعذر التنزيل: ${e.message ?: "قد لا يدعم المصدر هذا الرابط"}"
                }
            }
            busy = false
            selectedSource = null
        }
    }

    fun navigate() {
        val raw = address.trim()
        val target = if (raw.contains(' ') || !raw.contains('.')) {
            "https://www.google.com/search?q=" + android.net.Uri.encode(raw)
        } else normalizeWebUrl(raw)
        if (target == null) {
            status = if (isEnglish) "Enter a secure HTTPS address." else "أدخل رابطًا آمنًا يبدأ بـ https://"
            error = true
        } else {
            address = target
            candidates = emptyList()
            webView?.loadUrl(target)
            status = if (isEnglish) "Opening page…" else "جارٍ فتح الصفحة…"
            error = false
        }
    }

    DisposableEffect(webView) {
        // Capture the instance belonging to this effect. Reading mutable state inside
        // onDispose could otherwise destroy a newly created WebView during recomposition.
        val browserToDispose = webView
        onDispose {
            browserToDispose?.apply { stopLoading(); destroy() }
        }
    }

    Column(Modifier.fillMaxSize().padding(horizontal = 14.dp, vertical = 6.dp), verticalArrangement = Arrangement.spacedBy(7.dp)) {
        Text(uiText("المتصفح", "Browser"), Modifier.fillMaxWidth(), color = TextMain, fontSize = 21.sp, fontWeight = FontWeight.ExtraBold)
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            OutlinedTextField(
                value = address,
                onValueChange = { address = it },
                modifier = Modifier.weight(1f),
                singleLine = true,
                placeholder = { Text(uiText("أدخل رابطًا أو عبارة بحث", "Enter a link or search"), color = Muted) },
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Uri, imeAction = ImeAction.Go),
                keyboardActions = KeyboardActions(onGo = { navigate() }),
                shape = RoundedCornerShape(14.dp),
                colors = OutlinedTextFieldDefaults.colors(
                    focusedTextColor = TextMain, unfocusedTextColor = TextMain,
                    focusedBorderColor = NeonPink, unfocusedBorderColor = NeonBlue,
                    focusedContainerColor = Panel, unfocusedContainerColor = Panel
                )
            )
            Button(onClick = { navigate() }, colors = ButtonDefaults.buttonColors(containerColor = Color(0xFF5926A9))) {
                Text(uiText("اذهب", "Go"))
            }
        }
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(6.dp), verticalAlignment = Alignment.CenterVertically) {
            OutlinedButton(onClick = { webView?.takeIf { it.canGoBack() }?.goBack() }) { Text(uiText("‹ رجوع", "‹ Back")) }
            OutlinedButton(onClick = { webView?.takeIf { it.canGoForward() }?.goForward() }) { Text(uiText("تقدّم ›", "Forward ›")) }
            OutlinedButton(onClick = { webView?.reload() }) { Text(uiText("⟳ تحديث", "⟳ Reload")) }
        }
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            OutlinedButton(modifier = Modifier.weight(1f), onClick = {
                val view = webView
                if (view == null || view.url.isNullOrBlank()) {
                    status = if (isEnglish) "Open a page first." else "افتح صفحة أولًا."
                    error = true
                } else {
                    status = if (isEnglish) "Searching for direct media links…" else "جارٍ البحث عن روابط وسائط مباشرة…"
                    error = false
                    val js = """(function(){var a=Array.from(document.querySelectorAll('video,audio,source')).map(function(x){return x.currentSrc||x.src}).filter(function(s){return /^https?:\/\//i.test(s)});var m=document.querySelector('meta[property="og:video"],meta[property="og:video:url"]');if(m&&/^https?:\/\//i.test(m.content))a.push(m.content);return JSON.stringify(Array.from(new Set(a)).slice(0,12));})()"""
                    view.evaluateJavascript(js) { raw ->
                        try {
                            val decoded = JSONTokener(raw ?: "null").nextValue() as? String
                            val json = org.json.JSONArray(decoded ?: "[]")
                            candidates = (0 until json.length()).mapNotNull { json.optString(it).takeIf { u -> u.startsWith("https://", true) } }
                            status = if (candidates.isEmpty()) {
                                if (isEnglish) "No direct media links found. Use the floating download button to analyze the page." else "لم يُعثر على رابط وسائط مباشر. استخدم زر التنزيل العائم لتحليل الصفحة."
                            } else {
                                if (isEnglish) "Found ${candidates.size} direct links. Tap one to choose a format." else "عُثر على ${candidates.size} رابط مباشر. اضغط لاختيار الصيغة."
                            }
                            error = false
                        } catch (_: Exception) {
                            candidates = emptyList()
                            status = if (isEnglish) "Could not read media links from this page." else "تعذر قراءة الوسائط في هذه الصفحة."
                            error = true
                        }
                    }
                }
            }) { Text(uiText("اكتشاف الوسائط", "Find media"), fontSize = 12.sp) }
            Button(modifier = Modifier.weight(1f), onClick = {
                selectedSource = null
                showDownloadOptions = true
            }, colors = ButtonDefaults.buttonColors(containerColor = Color(0xFF6C2DB5))) {
                Text(uiText("خيارات التنزيل", "Download options"), fontSize = 12.sp)
            }
        }
        if (busy && showProgress) LinearProgressIndicator(progress = { downloadProgress }, Modifier.fillMaxWidth(), color = NeonBlue, trackColor = Panel2)
        if (status.isNotEmpty()) Text(status, color = if (error) Color(0xFFFF7D83) else Muted, fontSize = 12.sp)
        if (candidates.isNotEmpty()) {
            Column(Modifier.fillMaxWidth().heightIn(max = 105.dp).verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(5.dp)) {
                candidates.forEachIndexed { index, candidate ->
                    Row(Modifier.fillMaxWidth().background(Panel, RoundedCornerShape(12.dp)).clickable {
                        selectedSource = candidate
                        showDownloadOptions = true
                    }.padding(9.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        Text("↓", color = NeonBlue, fontSize = 19.sp, fontWeight = FontWeight.Bold)
                        Text(candidate, color = TextMain, fontSize = 11.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    }
                }
            }
        }
        Box(Modifier.weight(1f).fillMaxWidth().background(Color.White, RoundedCornerShape(13.dp))) {
            AndroidView(modifier = Modifier.fillMaxSize(), factory = { ctx ->
                val browser = createBrowser(
                    context = ctx,
                    onAddress = { address = it },
                    onProgress = { pageProgress = it },
                    onError = { description -> status = description; error = true },
                    onDirectDownload = { url, _, mime, disposition ->
                        try {
                            if (!Downloader.isNetworkAllowed(ctx, allowMobileData)) throw IllegalStateException("لا يوجد اتصال مناسب")
                            Downloader.enqueueDirect(ctx, url, suggestedFilename(url, disposition, mime), mime, allowMobileData, allowMultiple, showNotifications)
                            status = if (isEnglish) "Direct file download started." else "بدأ تنزيل الملف المباشر. تحقق من إشعار Android."
                            error = false
                        } catch (e: Exception) {
                            status = if (isEnglish) "Could not start download: ${e.message ?: "unavailable file"}" else "تعذر بدء التنزيل: ${e.message ?: "الملف غير متاح"}"
                            error = true
                        }
                    }
                )
                webView = browser
                browser.loadUrl(startUrl)
                browser
            })
            if (pageProgress == 100 && webView?.url?.startsWith("https://", true) == true) {
                SmallFloatingActionButton(
                    onClick = { selectedSource = null; showDownloadOptions = true },
                    modifier = Modifier.align(Alignment.BottomEnd).padding(14.dp),
                    containerColor = Color(0xFF6628B8), contentColor = Color.White,
                    shape = RoundedCornerShape(18.dp)
                ) { Text("⇩", fontSize = 22.sp, fontWeight = FontWeight.Bold) }
            }
        }
        if (pageProgress in 1..99) Text(uiText("تحميل الصفحة", "Loading page") + ": $pageProgress%", color = Muted, fontSize = 10.sp)
        Text(uiText("افتح صفحة الفيديو ثم اضغط زر التنزيل العائم لاختيار MP4 والجودة أو MP3.", "Open a video page, then tap the floating button to choose MP4 quality or MP3."), color = Muted, fontSize = 10.sp)
    }

    if (showDownloadOptions) {
        AlertDialog(
            onDismissRequest = { showDownloadOptions = false; selectedSource = null },
            title = { Text(uiText("تنزيل الوسائط", "Download media"), color = TextMain, fontWeight = FontWeight.Bold) },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                    Text(uiText("اختر جودة الفيديو أو استخراج الصوت:", "Choose video quality or extract audio:"), color = Muted)
                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        FilterChip(selected = mediaMode == DownloadMode.VIDEO, onClick = { mediaMode = DownloadMode.VIDEO },
                            label = { Text(uiText("فيديو MP4", "MP4 video")) },
                            colors = FilterChipDefaults.filterChipColors(selectedContainerColor = Color(0xFF5825A3), selectedLabelColor = TextMain))
                        FilterChip(selected = mediaMode == DownloadMode.AUDIO, onClick = { mediaMode = DownloadMode.AUDIO },
                            label = { Text("MP3") },
                            colors = FilterChipDefaults.filterChipColors(selectedContainerColor = Color(0xFF5825A3), selectedLabelColor = TextMain))
                    }
                    if (mediaMode == DownloadMode.VIDEO) {
                        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                            listOf(Quality.P480, Quality.P720, Quality.P1080).forEach { q ->
                                FilterChip(
                                    selected = mediaQuality == q,
                                    onClick = { mediaQuality = q },
                                    label = { Text(q.label, fontSize = 11.sp) },
                                    colors = FilterChipDefaults.filterChipColors(selectedContainerColor = Color(0xFF5825A3), selectedLabelColor = TextMain)
                                )
                            }
                        }
                    }
                    Button(
                        modifier = Modifier.fillMaxWidth(),
                        enabled = !busy,
                        onClick = { beginDownload(if (mediaMode == DownloadMode.AUDIO) Quality.AUDIO else mediaQuality) },
                        colors = ButtonDefaults.buttonColors(containerColor = Color(0xFF6C2DB5))
                    ) { Text(if (mediaMode == DownloadMode.AUDIO) uiText("استخراج صوت MP3", "Extract MP3 audio") else uiText("تنزيل فيديو MP4", "Download MP4 video")) }
                }
            },
            confirmButton = {},
            dismissButton = { TextButton(onClick = { showDownloadOptions = false; selectedSource = null }) { Text(uiText("إغلاق", "Close"), color = NeonBlue) } },
            containerColor = Panel
        )
    }
}

internal fun normalizeWebUrl(raw: String): String? {
    val value = raw.trim()
    if (value.isEmpty()) return null
    val candidate = if (value.startsWith("http://", true) || value.startsWith("https://", true)) value else "https://$value"
    val uri = android.net.Uri.parse(candidate)
    if (uri.scheme?.lowercase() != "https" || uri.host.isNullOrBlank()) return null
    return candidate
}

@SuppressLint("SetJavaScriptEnabled")
internal fun createBrowser(
    context: Context,
    onAddress: (String) -> Unit,
    onProgress: (Int) -> Unit,
    onError: (String) -> Unit,
    onDirectDownload: (String, String?, String?, String?) -> Unit
): WebView = WebView(context).apply {
    settings.javaScriptEnabled = true
    settings.domStorageEnabled = true
    settings.allowFileAccess = false
    settings.allowContentAccess = false
    settings.loadsImagesAutomatically = true
    settings.mediaPlaybackRequiresUserGesture = false
    settings.mixedContentMode = android.webkit.WebSettings.MIXED_CONTENT_NEVER_ALLOW
    settings.javaScriptCanOpenWindowsAutomatically = false
    settings.setSupportMultipleWindows(false)
    android.webkit.CookieManager.getInstance().setAcceptCookie(true)
    android.webkit.CookieManager.getInstance().setAcceptThirdPartyCookies(this, true)
    webViewClient = object : WebViewClient() {
        override fun shouldOverrideUrlLoading(view: WebView, request: WebResourceRequest): Boolean = request.url.scheme?.lowercase() != "https"
        override fun onPageStarted(view: WebView, url: String, favicon: android.graphics.Bitmap?) {
            super.onPageStarted(view, url, favicon)
            onAddress(url)
            onProgress(0)
        }
        override fun onPageFinished(view: WebView, url: String) {
            super.onPageFinished(view, url)
            onAddress(url)
        }
        override fun onReceivedError(view: WebView, request: WebResourceRequest, error: android.webkit.WebResourceError) {
            if (request.isForMainFrame) onError("تعذر تحميل الصفحة: ${error.description ?: "تحقق من الرابط والاتصال"}")
        }
    }
    webChromeClient = object : WebChromeClient() {
        override fun onProgressChanged(view: WebView, newProgress: Int) { onProgress(newProgress) }
    }
    setDownloadListener(DownloadListener { url, _, contentDisposition, mimeType, _ ->
        onDirectDownload(url, mimeType, mimeType, contentDisposition)
    })
}

internal fun suggestedFilename(url: String, disposition: String?, mime: String?): String {
    val fromHeader = disposition?.substringAfter("filename=", "")?.trim('"', '\'', ' ')
    val fromUrl = android.net.Uri.parse(url).lastPathSegment
    val raw = (fromHeader?.takeIf { it.isNotBlank() } ?: fromUrl?.takeIf { it.isNotBlank() })
        ?: "snapali-${System.currentTimeMillis()}"
    var safe = raw.substringAfterLast('/').substringAfterLast('\\').replace(Regex("[^A-Za-z0-9._-]"), "_").take(120)
    if (!safe.contains('.') && !mime.isNullOrBlank()) {
        val ext = android.webkit.MimeTypeMap.getSingleton().getExtensionFromMimeType(mime)
        if (!ext.isNullOrBlank()) safe += ".$ext"
    }
    return safe.ifBlank { "snapali-${System.currentTimeMillis()}.bin" }
}
