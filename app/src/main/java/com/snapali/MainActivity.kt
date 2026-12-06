package com.snapali

import android.Manifest
import android.app.Activity
import android.content.Intent
import android.content.Context
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.platform.LocalLayoutDirection
import com.google.android.ump.ConsentInformation
import com.google.android.ump.ConsentRequestParameters
import com.google.android.ump.UserMessagingPlatform
import kotlinx.coroutines.launch
import kotlinx.coroutines.delay

private val LocalSnapAliDark = staticCompositionLocalOf { true }
internal val LocalSnapAliLanguage = staticCompositionLocalOf { "ar" }
@Composable internal fun uiText(arabic: String, english: String): String =
    if (LocalSnapAliLanguage.current == "en") english else arabic
internal val Night: Color @Composable get() = if (LocalSnapAliDark.current) Color(0xFF080D2D) else Color(0xFFF1F3FC)
internal val Panel: Color @Composable get() = if (LocalSnapAliDark.current) Color(0xFF121A3E) else Color.White
internal val Panel2: Color @Composable get() = if (LocalSnapAliDark.current) Color(0xFF1B174C) else Color(0xFFE4E7F2)
internal val NeonBlue = Color(0xFF19C7FF)
internal val NeonPink = Color(0xFFD62BFF)
internal val TextMain: Color @Composable get() = if (LocalSnapAliDark.current) Color(0xFFF4F5FF) else Color(0xFF17233B)
internal val Muted: Color @Composable get() = if (LocalSnapAliDark.current) Color(0xFFAFB6D6) else Color(0xFF69738A)
internal val NeonBrush = Brush.horizontalGradient(listOf(NeonBlue, Color(0xFF7042FF), NeonPink))

class MainActivity : ComponentActivity() {
    private var adsAllowed by mutableStateOf(false)
    private var privacyOptionsRequired by mutableStateOf(false)

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        requestConsentAndInitializeAds()
        val shared = if (intent?.action == Intent.ACTION_SEND)
            intent.getStringExtra(Intent.EXTRA_TEXT).orEmpty() else ""
        setContent {
            val preferences = getSharedPreferences("snapali_preferences", Context.MODE_PRIVATE)
            var language by remember { mutableStateOf(preferences.getString("language", "ar") ?: "ar") }
            CompositionLocalProvider(
                LocalLayoutDirection provides if (language == "ar") LayoutDirection.Rtl else LayoutDirection.Ltr,
                LocalSnapAliLanguage provides language
            ) {
                MaterialTheme(colorScheme = darkColorScheme(
                    primary = NeonPink, secondary = NeonBlue, background = Night,
                    surface = Panel, onSurface = TextMain, onBackground = TextMain
                )) { SnapAliScreen(shared, adsAllowed, privacyOptionsRequired, ::showPrivacyOptions, language) { selected ->
                    language = selected
                    preferences.edit().putString("language", selected).apply()
                } }
            }
        }
    }

    private fun requestConsentAndInitializeAds() {
        val consentInformation = UserMessagingPlatform.getConsentInformation(this)
        val parameters = ConsentRequestParameters.Builder().build()
        consentInformation.requestConsentInfoUpdate(
            this,
            parameters,
            {
                privacyOptionsRequired = consentInformation.privacyOptionsRequirementStatus ==
                    ConsentInformation.PrivacyOptionsRequirementStatus.REQUIRED
                UserMessagingPlatform.loadAndShowConsentFormIfRequired(this) {
                    initializeAdsIfAllowed(consentInformation)
                }
            },
            {
                initializeAdsIfAllowed(consentInformation)
            }
        )
        // A previous session's consent may already allow ads while the update is in flight.
        initializeAdsIfAllowed(consentInformation)
    }

    private fun initializeAdsIfAllowed(consentInformation: ConsentInformation) {
        if (consentInformation.canRequestAds()) {
            adsAllowed = true
            (application as? SnapApp)?.initializeAdsAfterConsent()
        }
    }

    private fun showPrivacyOptions() {
        UserMessagingPlatform.showPrivacyOptionsForm(this) { }
    }
}

private fun openSnapAliPage(context: Context, url: String) {
    runCatching { context.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(url))) }
}

@Composable
private fun SnapAliScreen(initialUrl: String, adsAllowed: Boolean, privacyOptionsRequired: Boolean, onPrivacyOptions: () -> Unit,
                          language: String, onLanguage: (String) -> Unit) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val preferences = remember(context) { context.getSharedPreferences("snapali_preferences", Context.MODE_PRIVATE) }
    var url by remember { mutableStateOf(initialUrl) }
    var mode by remember { mutableStateOf(runCatching { DownloadMode.valueOf(preferences.getString("mode", "VIDEO") ?: "VIDEO") }.getOrDefault(DownloadMode.VIDEO)) }
    var quality by remember { mutableStateOf(runCatching { Quality.valueOf(preferences.getString("quality", "P1080") ?: "P1080") }.getOrDefault(Quality.P1080)) }
    var progress by remember { mutableFloatStateOf(0f) }
    var busy by remember { mutableStateOf(false) }
    var status by remember { mutableStateOf("") }
    var isError by remember { mutableStateOf(false) }
    var page by remember { mutableStateOf("home") }
    var browserStartUrl by remember { mutableStateOf("") }
    var multiDownload by remember { mutableStateOf(preferences.getBoolean("multi_download", true)) }
    var mobileData by remember { mutableStateOf(preferences.getBoolean("mobile_data", false)) }
    var darkMode by remember { mutableStateOf(preferences.getBoolean("dark_mode", true)) }
    var notifyDone by remember { mutableStateOf(preferences.getBoolean("notify_done", false)) }
    var showProgress by remember { mutableStateOf(preferences.getBoolean("show_progress", true)) }
    var showSplash by remember { mutableStateOf(true) }
    val notificationPermission = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { granted ->
        notifyDone = granted
        preferences.edit().putBoolean("notify_done", granted).apply()
    }

    LaunchedEffect(Unit) {
        delay(1_100)
        showSplash = false
    }

    Surface(Modifier.fillMaxSize(), color = if (darkMode) Color(0xFF080D2D) else Color(0xFFF1F3FC)) {
        CompositionLocalProvider(LocalSnapAliDark provides darkMode) {
        if (showSplash) {
            SplashContent()
        } else {
        Column(Modifier.fillMaxSize().statusBarsPadding().navigationBarsPadding()) {
            Row(
                Modifier.fillMaxWidth().padding(horizontal = 20.dp, vertical = 12.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    Box(Modifier.size(42.dp).background(NeonBrush, RoundedCornerShape(14.dp)), contentAlignment = Alignment.Center) {
                        Text("▶", color = Color.White, fontSize = 22.sp, fontWeight = FontWeight.Bold)
                    }
                    Text("Snap Ali", fontSize = 24.sp, fontWeight = FontWeight.ExtraBold,
                        color = TextMain)
                }
                TextButton(onClick = { page = if (page == "settings") "home" else "settings" }) {
                    Text(if (page == "settings") uiText("‹ رجوع", "‹ Back") else "⚙", color = NeonBlue, fontSize = 20.sp)
                }
            }

            if (page == "settings") {
                Box(Modifier.weight(1f)) {
                SettingsPage(
                    language = language, onLanguage = onLanguage,
                    mode = mode, onMode = { mode = it; preferences.edit().putString("mode", it.name).apply() },
                    quality = quality, onQuality = { quality = it; preferences.edit().putString("quality", it.name).apply() }, multiDownload = multiDownload,
                    onMulti = { multiDownload = it; preferences.edit().putBoolean("multi_download", it).apply() }, mobileData = mobileData, onMobile = { mobileData = it; preferences.edit().putBoolean("mobile_data", it).apply() },
                    darkMode = darkMode, onDark = { darkMode = it; preferences.edit().putBoolean("dark_mode", it).apply() }, notifyDone = notifyDone,
                    onNotify = { enabled ->
                        if (enabled && Build.VERSION.SDK_INT >= 33 && context.checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED) {
                            notificationPermission.launch(Manifest.permission.POST_NOTIFICATIONS)
                        } else {
                            notifyDone = enabled
                            preferences.edit().putBoolean("notify_done", enabled).apply()
                        }
                    }, showProgress = showProgress, onProgress = { showProgress = it; preferences.edit().putBoolean("show_progress", it).apply() },
                    onUpdate = {
                        if (!busy) {
                            busy = true; isError = false; status = "جارٍ تحديث محرك التنزيل…"
                            scope.launch {
                                status = try { "تم تحديث المحرك: ${Downloader.updateEngine(context)}" }
                                catch (e: Exception) { "تعذر التحديث: ${e.message ?: "تحقق من الإنترنت"}" }
                                isError = status.startsWith("تعذر")
                                busy = false
                            }
                        }
                    }, status = status, isError = isError, privacyOptionsRequired = privacyOptionsRequired,
                    onPrivacyOptions = onPrivacyOptions,
                    onSupport = { openSnapAliPage(context, "https://snapali-aqegehk5.manus.space/support/") },
                    onPrivacy = { openSnapAliPage(context, "https://snapali-aqegehk5.manus.space/privacy/") }
                )
                }
            } else if (page == "browser") {
                Box(Modifier.weight(1f)) {
                    BrowserPage(initialUrl = browserStartUrl, initialQuality = quality, initialMode = mode,
                        allowMobileData = mobileData, allowMultiple = multiDownload, showNotifications = notifyDone, showProgress = showProgress)
                }
            } else {
                Box(Modifier.weight(1f)) {
                if (page == "home") {
                HomePage(
                    url = url, onUrl = { url = it }, mode = mode, onMode = { mode = it; preferences.edit().putString("mode", it.name).apply() },
                    quality = quality, onQuality = { quality = it; preferences.edit().putString("quality", it.name).apply() }, busy = busy, progress = progress,
                    status = status, isError = isError, showProgress = showProgress,
                    onDownload = {
                        val cleanUrl = url.trim()
                        val browserUrl = normalizeWebUrl(cleanUrl)
                        if (browserUrl == null) {
                            status = if (language == "en") "Enter a valid HTTPS page link." else "أدخل رابط صفحة صالحًا يبدأ بـ https://"
                            isError = true
                        } else {
                            browserStartUrl = browserUrl
                            status = if (language == "en") "Opening the link in Snap Ali browser. Use the floating download button to choose MP4 quality or MP3." else "جارٍ فتح الرابط في متصفح Snap Ali. استخدم زر التنزيل العائم لاختيار جودة MP4 أو MP3."
                            isError = false
                            page = "browser"
                        }
                    }
                )
                } else {
                    MediaLibraryPage(page)
                }
                }
            }

            if (adsAllowed) SnapAliBannerAd()
            BottomNav(page = page, onPage = { target ->
                if (target != page) {
                    (context as? Activity)?.let { activity ->
                        (activity.application as? SnapApp)?.showInterstitialIfAvailable(activity)
                    }
                    page = target
                }
            })
        }
        }
        }
    }
}

@Composable
private fun SplashContent() {
    Box(
        Modifier.fillMaxSize().background(Brush.verticalGradient(listOf(Color(0xFF07102F), Color(0xFF24105D), Color(0xFF080D2D)))),
        contentAlignment = Alignment.Center
    ) {
        Column(horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(18.dp)) {
            Image(
                painter = painterResource(R.drawable.snapali_brand),
                contentDescription = "شعار Snap Ali",
                modifier = Modifier.size(230.dp),
                contentScale = ContentScale.Fit
            )
            CircularProgressIndicator(color = NeonBlue, trackColor = NeonPink.copy(alpha = .25f))
            Text(uiText("جاري التحضير…", "Getting ready…"), color = TextMain, fontSize = 18.sp, fontWeight = FontWeight.Bold)
        }
    }
}

@Composable
private fun HomePage(
    url: String, onUrl: (String) -> Unit, mode: DownloadMode, onMode: (DownloadMode) -> Unit,
    quality: Quality, onQuality: (Quality) -> Unit, busy: Boolean, progress: Float,
    status: String, isError: Boolean, showProgress: Boolean, onDownload: () -> Unit
) {
    Column(
        Modifier.fillMaxWidth().fillMaxHeight().verticalScroll(rememberScrollState()).padding(horizontal = 18.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp)
    ) {
        Column(Modifier.fillMaxWidth().padding(top = 4.dp, bottom = 3.dp), horizontalAlignment = Alignment.CenterHorizontally) {
            Text(uiText("نزّل الفيديو والصوت", "Download video and audio"), fontSize = 24.sp, fontWeight = FontWeight.ExtraBold, color = TextMain)
            Text(uiText("من الروابط العامة المدعومة", "From supported public links"), fontSize = 14.sp, color = Muted)
            Text(uiText("يدعم روابط Instagram العامة مثل Reels، وروابط YouTube، حسب إتاحة المصدر.", "Public Instagram Reels and YouTube links may work when accessible."),
                fontSize = 11.sp, color = Muted, textAlign = TextAlign.Center)
        }
        NeonCard {
            Column(Modifier.fillMaxWidth().padding(15.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                OutlinedTextField(
                    value = url, onValueChange = onUrl, modifier = Modifier.fillMaxWidth(),
                    placeholder = { Text(uiText("ألصق رابط الفيديو هنا…", "Paste a video link…"), color = Muted) },
                    leadingIcon = { Text("🔗", fontSize = 20.sp) },
                    trailingIcon = { if (url.isNotEmpty()) Text("×", Modifier.clickable { onUrl("") }.padding(10.dp), color = Muted, fontSize = 22.sp) },
                    singleLine = true, enabled = !busy, keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Uri),
                    shape = RoundedCornerShape(28.dp), colors = OutlinedTextFieldDefaults.colors(
                        focusedTextColor = TextMain, unfocusedTextColor = TextMain,
                        focusedBorderColor = NeonPink, unfocusedBorderColor = NeonBlue.copy(alpha = .65f),
                        cursorColor = NeonBlue, focusedContainerColor = Panel, unfocusedContainerColor = Panel
                    )
                )
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(9.dp)) {
                    ModePill(uiText("فيديو MP4", "MP4 video"), mode == DownloadMode.VIDEO, Modifier.weight(1f)) { if (!busy) onMode(DownloadMode.VIDEO) }
                    ModePill(uiText("صوت MP3", "MP3 audio"), mode == DownloadMode.AUDIO, Modifier.weight(1f)) { if (!busy) onMode(DownloadMode.AUDIO) }
                }
                if (mode == DownloadMode.VIDEO) {
                    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween) {
                        Text(uiText("جودة الفيديو", "Video quality"), color = Muted, fontSize = 13.sp)
                        Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                            listOf(Quality.P480, Quality.P720, Quality.P1080).forEach { q ->
                                FilterChip(selected = quality == q, onClick = { onQuality(q) },
                                    label = { Text(q.label, fontSize = 11.sp) }, enabled = !busy,
                                    colors = FilterChipDefaults.filterChipColors(selectedContainerColor = Color(0xFF5825A3), selectedLabelColor = TextMain))
                            }
                        }
                    }
                }
                Box(
                    Modifier.fillMaxWidth().height(54.dp).background(NeonBrush, RoundedCornerShape(28.dp))
                        .clickable(enabled = !busy, onClick = onDownload), contentAlignment = Alignment.Center
                ) {
                    Text(if (busy) "${uiText("جارٍ التنزيل…", "Downloading…")}  ${(progress * 100).toInt()}%" else uiText("↓  تنزيل الآن", "↓  Download now"),
                        fontSize = 20.sp, fontWeight = FontWeight.ExtraBold, color = Color.White)
                }
                if (busy && showProgress) LinearProgressIndicator(progress = { progress }, Modifier.fillMaxWidth(), color = NeonBlue, trackColor = Panel2)
                if (status.isNotEmpty()) Text(status, color = if (isError) Color(0xFFFF737C) else Color(0xFF71E6B3), fontSize = 13.sp)
            }
        }

        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            PlatformTile("▶", "YouTube", Color(0xFFFF3434), Modifier.weight(1f))
            PlatformTile("◎", "Instagram", Color(0xFFFF55C7), Modifier.weight(1f))
            PlatformTile("♪", "TikTok", Color(0xFF32D9E9), Modifier.weight(1f))
            PlatformTile("f", "Facebook", Color(0xFF438BFF), Modifier.weight(1f))
        }

        NeonCard {
            Row(Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 15.dp),
                verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.SpaceBetween) {
                Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    Text(uiText("⚡ تنزيل سريع", "⚡ Quick downloads"), color = TextMain, fontWeight = FontWeight.Bold, fontSize = 16.sp)
                    Text(uiText("▣ جودة عالية حتى 1080p", "▣ Quality up to 1080p"), color = Muted, fontSize = 13.sp)
                    Text(uiText("✓ احفظ الملفات المسموح بها", "✓ Save media you are allowed to keep"), color = Muted, fontSize = 13.sp)
                    Text(uiText("✓ مجاني للاستخدام", "✓ Free to use"), color = Muted, fontSize = 13.sp)
                }
                Box(Modifier.size(74.dp).background(Brush.linearGradient(listOf(Color(0xFF10275E), Color(0xFF5629A2))), CircleShape), contentAlignment = Alignment.Center) {
                    Text("⇩", fontSize = 44.sp, color = NeonBlue, fontWeight = FontWeight.Bold)
                }
            }
        }
        Text(uiText("تنبيه: توفر التنزيل يعتمد على دعم المنصة وحقوق الوصول للمحتوى.", "Downloads depend on source support and your access rights."),
            Modifier.fillMaxWidth().padding(bottom = 8.dp), textAlign = TextAlign.Center, color = Muted, fontSize = 11.sp)
    }
}

@Composable
private fun ShelfPage(page: String) {
    Column(Modifier.fillMaxWidth().fillMaxHeight().verticalScroll(rememberScrollState()).padding(22.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp)) {
        Text(if (page == "downloads") "التنزيلات" else "ملفاتي", Modifier.fillMaxWidth(),
            textAlign = TextAlign.Center, fontSize = 24.sp, fontWeight = FontWeight.ExtraBold)
        NeonCard {
            Column(Modifier.fillMaxWidth().padding(20.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Text("مجلد الحفظ", color = NeonBlue, fontWeight = FontWeight.Bold, fontSize = 17.sp)
                Text("تجد الملفات التي نزّلتها داخل مجلد Downloads/SnapAli في تطبيق «الملفات» على هاتفك.",
                    color = TextMain, fontSize = 14.sp)
                Text("يُعرض المحتوى هنا بعد استخدام التطبيق؛ يمكنك فتح مجلد التنزيلات من مدير الملفات.",
                    color = Muted, fontSize = 12.sp)
            }
        }
    }
}

@Composable
private fun SettingsPage(
    language: String, onLanguage: (String) -> Unit,
    mode: DownloadMode, onMode: (DownloadMode) -> Unit,
    quality: Quality, onQuality: (Quality) -> Unit, multiDownload: Boolean, onMulti: (Boolean) -> Unit,
    mobileData: Boolean, onMobile: (Boolean) -> Unit, darkMode: Boolean, onDark: (Boolean) -> Unit,
    notifyDone: Boolean, onNotify: (Boolean) -> Unit, showProgress: Boolean, onProgress: (Boolean) -> Unit,
    onUpdate: () -> Unit, status: String, isError: Boolean,
    privacyOptionsRequired: Boolean, onPrivacyOptions: () -> Unit,
    onSupport: () -> Unit, onPrivacy: () -> Unit
) {
    Column(Modifier.fillMaxWidth().fillMaxHeight().verticalScroll(rememberScrollState()).padding(horizontal = 18.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)) {
        Text(uiText("الإعدادات", "Settings"), Modifier.fillMaxWidth(), textAlign = TextAlign.Center, fontSize = 25.sp, fontWeight = FontWeight.ExtraBold)
        NeonCard {
            Column(Modifier.fillMaxWidth().padding(14.dp)) {
                SectionTitle(uiText("إعدادات التنزيل", "Downloads"), "↓")
                Row(Modifier.fillMaxWidth().padding(vertical = 12.dp), verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween) {
                    Text(uiText("جودة الفيديو الافتراضية", "Default video quality"), color = TextMain)
                    Row(horizontalArrangement = Arrangement.spacedBy(3.dp)) {
                        listOf(Quality.P480, Quality.P720, Quality.P1080).forEach { q ->
                            FilterChip(selected = quality == q, onClick = { onQuality(q) }, label = { Text(q.label, fontSize = 10.sp) },
                                colors = FilterChipDefaults.filterChipColors(selectedContainerColor = Color(0xFF5825A3), selectedLabelColor = TextMain))
                        }
                    }
                }
                Text(uiText("صيغة الملف الافتراضية", "Default format"), Modifier.padding(top = 8.dp), color = Muted, fontSize = 13.sp)
                Row(horizontalArrangement = Arrangement.spacedBy(7.dp)) {
                    FilterChip(selected = mode == DownloadMode.VIDEO, onClick = { onMode(DownloadMode.VIDEO) },
                        label = { Text(uiText("فيديو MP4", "MP4 video")) }, colors = FilterChipDefaults.filterChipColors(selectedContainerColor = Color(0xFF5825A3), selectedLabelColor = TextMain))
                    FilterChip(selected = mode == DownloadMode.AUDIO, onClick = { onMode(DownloadMode.AUDIO) },
                        label = { Text(uiText("صوت MP3", "MP3 audio")) }, colors = FilterChipDefaults.filterChipColors(selectedContainerColor = Color(0xFF5825A3), selectedLabelColor = TextMain))
                }
                SettingSwitch(uiText("التنزيل المتعدد", "Multiple downloads"), uiText("السماح بتنزيل أكثر من فيديو في الوقت نفسه", "Allow multiple simultaneous downloads"), multiDownload, onMulti, "▣")
                SettingSwitch(uiText("التحميل عبر بيانات الهاتف", "Mobile data downloads"), uiText("السماح باستخدام بيانات المحمول", "Allow downloads over mobile data"), mobileData, onMobile, "◉")
                Text(uiText("مكان الحفظ: Downloads/SnapAli", "Save location: Downloads/SnapAli"), Modifier.padding(vertical = 12.dp), color = Muted, fontSize = 13.sp)
                TextButton(onClick = onUpdate) { Text(uiText("تحديث محرك التنزيل", "Update download engine"), color = NeonBlue) }
                if (status.isNotEmpty()) Text(status, color = if (isError) Color(0xFFFF737C) else Color(0xFF71E6B3), fontSize = 12.sp)
            }
        }
        NeonCard {
            Column(Modifier.fillMaxWidth().padding(14.dp)) {
                SectionTitle(uiText("واجهة التطبيق", "Appearance"), "◉")
                SettingSwitch(uiText("الوضع الداكن", "Dark mode"), uiText("مظهر ليلي مريح للعين", "A comfortable night theme"), darkMode, onDark, "☾")
                Text(uiText("اللغة", "Language"), Modifier.padding(top = 10.dp), color = Muted, fontSize = 14.sp)
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.padding(bottom = 8.dp)) {
                    FilterChip(selected = language == "ar", onClick = { onLanguage("ar") }, label = { Text("العربية") },
                        colors = FilterChipDefaults.filterChipColors(selectedContainerColor = Color(0xFF5825A3), selectedLabelColor = TextMain))
                    FilterChip(selected = language == "en", onClick = { onLanguage("en") }, label = { Text("English") },
                        colors = FilterChipDefaults.filterChipColors(selectedContainerColor = Color(0xFF5825A3), selectedLabelColor = TextMain))
                }
            }
        }
        NeonCard {
            Column(Modifier.fillMaxWidth().padding(14.dp)) {
                SectionTitle(uiText("الإشعارات", "Notifications"), "♧")
                SettingSwitch(uiText("إشعار اكتمال التنزيل", "Download complete notification"), uiText("إشعار عند انتهاء التنزيل", "Notify when a download finishes"), notifyDone, onNotify, "◖")
                SettingSwitch(uiText("إظهار تقدم التنزيل", "Show download progress"), uiText("عرض شريط التقدم أثناء التحميل", "Show progress while downloading"), showProgress, onProgress, "◴")
            }
        }
        NeonCard {
            Column(Modifier.fillMaxWidth().padding(14.dp)) {
                SectionTitle(uiText("حول التطبيق", "About"), "ⓘ")
                Text("Snap Ali • ${uiText("الإصدار", "Version")} 1.1.0", Modifier.padding(vertical = 10.dp), color = Muted, fontSize = 14.sp)
                Text(uiText("نزّل فقط الوسائط التي تملك حق حفظها. لا يتجاوز التطبيق DRM أو قيود الوصول.", "Download only media you have the right to save. The app does not bypass DRM or access restrictions."), color = Muted, fontSize = 12.sp)
                TextButton(onClick = onSupport) { Text(uiText("المساعدة والدعم", "Help & Support"), color = NeonBlue) }
                TextButton(onClick = onPrivacy) { Text(uiText("سياسة الخصوصية", "Privacy Policy"), color = NeonBlue) }
                if (privacyOptionsRequired) {
                    TextButton(onClick = onPrivacyOptions) { Text(uiText("خيارات الخصوصية والإعلانات", "Privacy & ad choices"), color = NeonBlue) }
                }
            }
        }
    }
}

@Composable
private fun SettingSwitch(title: String, subtitle: String, checked: Boolean, onChecked: (Boolean) -> Unit, icon: String) {
    Row(Modifier.fillMaxWidth().padding(vertical = 5.dp), verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(10.dp)) {
        Text(icon, color = NeonBlue, fontSize = 21.sp, modifier = Modifier.width(26.dp))
        Column(Modifier.weight(1f)) {
            Text(title, color = TextMain, fontWeight = FontWeight.SemiBold, fontSize = 14.sp)
            Text(subtitle, color = Muted, fontSize = 11.sp)
        }
        Switch(checked = checked, onCheckedChange = onChecked, colors = SwitchDefaults.colors(checkedThumbColor = Color.White, checkedTrackColor = NeonPink))
    }
}

@Composable
private fun SectionTitle(title: String, symbol: String) {
    Row(Modifier.fillMaxWidth().padding(bottom = 8.dp), verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(9.dp)) {
        Text(symbol, color = NeonPink, fontSize = 22.sp)
        Text(title, color = TextMain, fontSize = 17.sp, fontWeight = FontWeight.Bold)
    }
    HorizontalDivider(color = NeonBlue.copy(alpha = .35f))
}

@Composable
private fun ModePill(label: String, selected: Boolean, modifier: Modifier, onClick: () -> Unit) {
    Box(modifier.height(42.dp).background(if (selected) Brush.horizontalGradient(listOf(Color(0xFF3C1B73), Color(0xFF17285B))) else Brush.horizontalGradient(listOf(Panel, Panel)), RoundedCornerShape(22.dp))
        .then(if (selected) Modifier else Modifier)
        .clickable(onClick = onClick), contentAlignment = Alignment.Center) {
        Text(label, color = if (selected) TextMain else Muted, fontWeight = FontWeight.Bold, fontSize = 14.sp)
    }
}

@Composable
private fun PlatformTile(symbol: String, label: String, color: Color, modifier: Modifier) {
    NeonCard(modifier = modifier) {
        Column(Modifier.fillMaxWidth().padding(vertical = 10.dp), horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(4.dp)) {
            Text(symbol, color = color, fontWeight = FontWeight.ExtraBold, fontSize = 24.sp)
            Text(label, color = TextMain, fontSize = 10.sp, fontWeight = FontWeight.Bold, maxLines = 1)
        }
    }
}

@Composable
private fun NeonCard(modifier: Modifier = Modifier, content: @Composable ColumnScope.() -> Unit) {
    Card(modifier = modifier.fillMaxWidth(), shape = RoundedCornerShape(21.dp),
        colors = CardDefaults.cardColors(containerColor = Panel),
        border = BorderStroke(1.dp, NeonBrush), content = content)
}

@Composable
private fun BottomNav(page: String, onPage: (String) -> Unit) {
    Row(Modifier.fillMaxWidth().background(Color(0xFF0D1332)).padding(horizontal = 12.dp, vertical = 8.dp),
        horizontalArrangement = Arrangement.SpaceEvenly, verticalAlignment = Alignment.CenterVertically) {
        NavItem("▤", uiText("الملفات", "Files"), page == "files") { onPage("files") }
        NavItem("↓", uiText("التنزيلات", "Downloads"), page == "downloads") { onPage("downloads") }
        NavItem("◎", uiText("المتصفح", "Browser"), page == "browser") { onPage("browser") }
        NavItem("⌂", uiText("الرئيسية", "Home"), page == "home" || page == "settings") { onPage("home") }
    }
}

@Composable
private fun NavItem(symbol: String, title: String, selected: Boolean, onClick: () -> Unit) {
    Column(Modifier.clickable(onClick = onClick).padding(horizontal = 18.dp, vertical = 3.dp),
        horizontalAlignment = Alignment.CenterHorizontally) {
        Text(symbol, color = if (selected) NeonBlue else Muted, fontSize = 22.sp, fontWeight = FontWeight.Bold)
        Text(title, color = if (selected) TextMain else Muted, fontSize = 11.sp)
    }
}
