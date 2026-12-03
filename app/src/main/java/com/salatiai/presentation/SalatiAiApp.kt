package com.salatiai.presentation

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.sin

val NavyDeep = Color(0xFF0B2340)
val EmeraldPrimary = Color(0xFF087F70)
val EmeraldBright = Color(0xFF12A58B)
val SoftGrayBg = Color(0xFFF3F6FA)
val AlertRed = Color(0xFFD83B45)

private val SalatiDarkScheme = darkColorScheme(
    primary = EmeraldBright,
    onPrimary = Color.White,
    secondary = EmeraldPrimary,
    onSecondary = Color.White,
    background = Color(0xFF071629),
    surface = NavyDeep,
    onSurface = Color.White,
    error = AlertRed
)

private val SalatiColorScheme = lightColorScheme(
    primary = EmeraldPrimary,
    onPrimary = Color.White,
    secondary = NavyDeep,
    onSecondary = Color.White,
    background = SoftGrayBg,
    surface = Color.White,
    onSurface = NavyDeep,
    error = AlertRed
)

@Composable
fun IslamicGeometricHeaderBanner(title: String, subtitle: String, badgeText: String) {
    Surface(
        shape = RoundedCornerShape(20.dp),
        color = NavyDeep,
        modifier = Modifier.fillMaxWidth()
    ) {
        Box(modifier = Modifier.fillMaxWidth()) {
            Canvas(modifier = Modifier.matchParentSize()) {
                val cx = size.width * 0.14f
                val cy = size.height * 0.5f
                val rOuter = size.minDimension * 0.42f
                val rInner = rOuter * 0.55f
                val path = Path()
                for (i in 0 until 16) {
                    val ang = (i * PI / 8.0)
                    val r = if (i % 2 == 0) rOuter else rInner
                    val x = cx + (r * cos(ang)).toFloat()
                    val y = cy + (r * sin(ang)).toFloat()
                    if (i == 0) path.moveTo(x, y) else path.lineTo(x, y)
                }
                path.close()
                drawPath(path, color = EmeraldBright.copy(alpha = 0.18f), style = Stroke(width = 2.dp.toPx()))
                drawCircle(color = EmeraldBright.copy(alpha = 0.12f), radius = rOuter * 1.15f, center = Offset(cx, cy), style = Stroke(1.dp.toPx()))
            }
            Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                Surface(shape = RoundedCornerShape(50), color = EmeraldBright.copy(alpha = 0.22f)) {
                    Text(badgeText, color = Color.White, style = MaterialTheme.typography.labelSmall, modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp))
                }
                Text(title, color = Color.White, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
                Text(subtitle, color = Color.White.copy(alpha = 0.85f), style = MaterialTheme.typography.bodySmall)
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun SalatiAiApp(viewModel: SalatiAiViewModel) {
    val isDark by viewModel.isDarkTheme.collectAsState()
    val onlineEnabled by viewModel.onlineLookupEnabled.collectAsState()
    CompositionLocalProvider(LocalLayoutDirection provides LayoutDirection.Rtl) {
        MaterialTheme(colorScheme = if (isDark) SalatiDarkScheme else SalatiColorScheme) {
            var selectedTab by remember { mutableIntStateOf(0) }
            var showHistoryDialog by remember { mutableStateOf(false) }
            var showMemoryDialog by remember { mutableStateOf(false) }
            var memLabel by remember { mutableStateOf("") }
            var memValue by remember { mutableStateOf("") }

            val sessions by viewModel.sessions.collectAsState()
            val currentSession by viewModel.currentSessionId.collectAsState()
            val memories by viewModel.memories.collectAsState()

            Scaffold(
                topBar = {
                    TopAppBar(
                        colors = TopAppBarDefaults.topAppBarColors(
                            containerColor = NavyDeep,
                            titleContentColor = Color.White,
                            actionIconContentColor = Color.White
                        ),
                        title = {
                            Column {
                                Text("صلاتي — SALATI AI V5", fontWeight = FontWeight.Bold)
                                Text("GQA + KV-Cache • استدلال محلي من الصفر", style = MaterialTheme.typography.labelSmall, color = EmeraldBright)
                            }
                        },
                        actions = {
                            if (selectedTab == 0) {
                                IconButton(onClick = { showMemoryDialog = true }) {
                                    Icon(Icons.Rounded.Psychology, contentDescription = "الذاكرة المحلية")
                                }
                                IconButton(onClick = { showHistoryDialog = true }) {
                                    Icon(Icons.Rounded.History, contentDescription = "سجل المحادثات")
                                }
                                IconButton(onClick = { viewModel.startNewChat() }) {
                                    Icon(Icons.Rounded.AddComment, contentDescription = "محادثة جديدة")
                                }
                            }
                        }
                    )
                },
                bottomBar = {
                    NavigationBar(containerColor = Color.White) {
                        NavigationBarItem(selected = selectedTab == 0, onClick = { selectedTab = 0 }, icon = { Icon(Icons.Rounded.Forum, null) }, label = { Text("المحادثة") })
                        NavigationBarItem(selected = selectedTab == 1, onClick = { selectedTab = 1 }, icon = { Icon(Icons.Rounded.Memory, null) }, label = { Text("النموذج والأداء") })
                        NavigationBarItem(selected = selectedTab == 2, onClick = { selectedTab = 2 }, icon = { Icon(Icons.Rounded.Settings, null) }, label = { Text("الإعدادات") })
                    }
                }
            ) { padding ->
                Box(modifier = Modifier.fillMaxSize().padding(padding).background(SoftGrayBg)) {
                    when (selectedTab) {
                        0 -> ChatTab(viewModel)
                        1 -> ModelCenterTab(viewModel)
                        2 -> SettingsTab(viewModel)
                    }
                }
            }

            if (showHistoryDialog) {
                AlertDialog(
                    onDismissRequest = { showHistoryDialog = false },
                    title = { Text("سجل المحادثات المحلية", fontWeight = FontWeight.Bold) },
                    text = {
                        Column(modifier = Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                            if (sessions.isEmpty()) Text("لا توجد محادثات سابقة.", style = MaterialTheme.typography.bodySmall)
                            else sessions.forEach { sid ->
                                Surface(
                                    shape = RoundedCornerShape(12.dp),
                                    color = if (sid == currentSession) EmeraldPrimary.copy(alpha = 0.14f) else SoftGrayBg,
                                    modifier = Modifier.fillMaxWidth()
                                ) {
                                    Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp)) {
                                        Text(sid, modifier = Modifier.weight(1f).clickable { viewModel.selectSession(sid); showHistoryDialog = false }, color = NavyDeep)
                                        IconButton(onClick = { viewModel.renameSession(sid, "$sid ★") }) {
                                            Icon(Icons.Rounded.DriveFileRenameOutline, "تسمية", tint = EmeraldPrimary, modifier = Modifier.size(18.dp))
                                        }
                                        IconButton(onClick = { viewModel.deleteSession(sid) }) {
                                            Icon(Icons.Rounded.DeleteOutline, "حذف", tint = AlertRed, modifier = Modifier.size(18.dp))
                                        }
                                    }
                                }
                            }
                        }
                    },
                    confirmButton = { TextButton(onClick = { showHistoryDialog = false }) { Text("إغلاق") } }
                )
            }

            if (showMemoryDialog) {
                AlertDialog(
                    onDismissRequest = { showMemoryDialog = false },
                    title = { Text("الذاكرة المحلية (منفصلة عن أوزان النموذج)", fontWeight = FontWeight.Bold) },
                    text = {
                        Column(modifier = Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                            Text("تُحقن التفضيلات التالية في سياق المحادثة فقط ولا تغيّر أوزان النموذج المدرّبة.", style = MaterialTheme.typography.labelSmall, color = Color(0xFF475569))
                            OutlinedTextField(value = memLabel, onValueChange = { memLabel = it }, label = { Text("العنوان") }, singleLine = true, modifier = Modifier.fillMaxWidth())
                            OutlinedTextField(value = memValue, onValueChange = { memValue = it }, label = { Text("القيمة") }, singleLine = true, modifier = Modifier.fillMaxWidth())
                            Button(
                                onClick = { viewModel.saveMemory(memLabel, memValue); memLabel = ""; memValue = "" },
                                enabled = memLabel.isNotBlank() && memValue.isNotBlank(),
                                colors = ButtonDefaults.buttonColors(containerColor = EmeraldPrimary)
                            ) { Text("حفظ في الذاكرة المحلية") }
                            HorizontalDivider()
                            memories.forEach { m ->
                                Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.fillMaxWidth()) {
                                    Column(modifier = Modifier.weight(1f)) {
                                        Text(m.label, fontWeight = FontWeight.Bold, style = MaterialTheme.typography.labelMedium)
                                        Text(m.value, style = MaterialTheme.typography.bodySmall)
                                    }
                                    IconButton(onClick = { viewModel.deleteMemory(m) }) {
                                        Icon(Icons.Rounded.DeleteOutline, contentDescription = "حذف", tint = AlertRed)
                                    }
                                }
                            }
                            if (memories.isNotEmpty()) {
                                TextButton(onClick = { viewModel.clearMemories() }) { Text("مسح الذاكرة بالكامل", color = AlertRed) }
                            }
                        }
                    },
                    confirmButton = { TextButton(onClick = { showMemoryDialog = false }) { Text("إغلاق") } }
                )
            }
        }
    }
}

@Composable
private fun ChatTab(viewModel: SalatiAiViewModel) {
    val context = LocalContext.current
    val messages by viewModel.messages.collectAsState()
    val streaming by viewModel.streamingText.collectAsState()
    val isGenerating by viewModel.isGenerating.collectAsState()
    val status by viewModel.modelStatus.collectAsState()
    val lastVer by viewModel.lastVerification.collectAsState()
    val lastOnline by viewModel.lastOnlineSnippet.collectAsState()
    val isOnlineNet = remember(messages.size) { viewModel.isNetworkOnline() }
    val meta = viewModel.metadata
    val listState = rememberLazyListState()
    var input by remember { mutableStateOf("") }

    LaunchedEffect(messages.size, streaming) {
        if (messages.isNotEmpty()) listState.animateScrollToItem(messages.size - 1)
    }

    Column(modifier = Modifier.fillMaxSize().padding(14.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
        IslamicGeometricHeaderBanner(
            title = meta.modelName,
            subtitle = "${meta.parameterCount} معلمة • GQA (${meta.heads}Q/${meta.kvHeads}KV) • KV-Cache محلي دون إنترنت",
            badgeText = "${status.arabicLabel} • ${if (isOnlineNet) "متصل" else "دون إنترنت"}"
        )

        LazyColumn(state = listState, modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            if (messages.isEmpty() && streaming == null) {
                item {
                    Surface(shape = RoundedCornerShape(16.dp), color = Color.White, modifier = Modifier.fillMaxWidth()) {
                        Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                            Text("نموذج SALATI AI v2.1 البحثي المطوّر من الصفر", fontWeight = FontWeight.Bold, color = NavyDeep)
                            Text(
                                "يعمل محلياً بأوزان حقيقية مدرّبة من الصفر (1.87M معلمة، GQA + KV-Cache) بدون أي API خارجي. المراجع الإسلامية الموثّقة تُعرض بشكل منفصل ولا يُنسب للنموذج البحثي صفة الفتوى.",
                                style = MaterialTheme.typography.bodySmall,
                                color = Color(0xFF475569)
                            )
                        }
                    }
                }
            }

            items(messages, key = { it.id }) { msg ->
                Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = if (msg.isUser) Arrangement.End else Arrangement.Start) {
                    Surface(shape = RoundedCornerShape(16.dp), color = if (msg.isUser) NavyDeep else Color.White, modifier = Modifier.widthIn(max = 320.dp)) {
                        Column(modifier = Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                            Text(msg.text, color = if (msg.isUser) Color.White else NavyDeep, style = MaterialTheme.typography.bodyMedium)
                            if (!msg.isUser) {
                                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.SpaceBetween, modifier = Modifier.fillMaxWidth()) {
                                    Text(msg.metaNote, style = MaterialTheme.typography.labelSmall, color = EmeraldPrimary)
                                    IconButton(
                                        onClick = {
                                            val cm = context.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
                                            cm.setPrimaryClip(ClipData.newPlainText("SALATI AI", msg.text))
                                        },
                                        modifier = Modifier.size(28.dp)
                                    ) { Icon(Icons.Rounded.ContentCopy, "نسخ", tint = EmeraldPrimary, modifier = Modifier.size(16.dp)) }
                                    IconButton(
                                        onClick = { viewModel.regenerateLast() },
                                        modifier = Modifier.size(28.dp)
                                    ) { Icon(Icons.Rounded.Refresh, "إعادة التوليد", tint = EmeraldPrimary, modifier = Modifier.size(16.dp)) }
                                }
                            }
                        }
                    }
                }
            }

            if (streaming != null) {
                item(key = "streaming") {
                    Surface(shape = RoundedCornerShape(16.dp), color = Color.White, modifier = Modifier.fillMaxWidth()) {
                        Column(modifier = Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                CircularProgressIndicator(modifier = Modifier.size(16.dp), strokeWidth = 2.dp, color = EmeraldPrimary)
                                Text("استدلال محلي بـ GQA + KV-Cache...", style = MaterialTheme.typography.labelSmall, color = EmeraldPrimary)
                            }
                            Text(streaming.orEmpty().ifBlank { "..." }, color = NavyDeep, style = MaterialTheme.typography.bodyMedium)
                        }
                    }
                }
            }

            val onlineCard = lastOnline
            if (onlineCard != null && !isGenerating && messages.isNotEmpty()) {
                item(key = "online_source_card") {
                    Surface(shape = RoundedCornerShape(16.dp), color = NavyDeep.copy(alpha = 0.08f), modifier = Modifier.fillMaxWidth()) {
                        Column(modifier = Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                            Text("مصدر مسترجع عبر الإنترنت (معقّم ضد حقن التعليمات)", style = MaterialTheme.typography.labelMedium, fontWeight = FontWeight.Bold, color = NavyDeep)
                            Text(onlineCard.title, style = MaterialTheme.typography.labelMedium, color = EmeraldPrimary)
                            Text(onlineCard.sanitizedExtract, style = MaterialTheme.typography.bodySmall, color = NavyDeep)
                            Text(onlineCard.url, style = MaterialTheme.typography.labelSmall, color = Color(0xFF64748B))
                        }
                    }
                }
            }

            // Separate Verified Islamic Knowledge Layer Card
            val ver = lastVer
            if (ver != null && !isGenerating && messages.isNotEmpty()) {
                item(key = "verified_layer") {
                    Surface(
                        shape = RoundedCornerShape(16.dp),
                        color = if (ver.isFatwaSensitive) AlertRed.copy(alpha = 0.08f) else EmeraldPrimary.copy(alpha = 0.08f),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Column(modifier = Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                                Icon(Icons.Rounded.VerifiedUser, null, tint = if (ver.isFatwaSensitive) AlertRed else EmeraldPrimary, modifier = Modifier.size(18.dp))
                                Text("طبقة التحقق والمراجع الموثّقة (منفصلة عن النموذج العصبي)", style = MaterialTheme.typography.labelMedium, fontWeight = FontWeight.Bold, color = NavyDeep)
                            }
                            Text(ver.advisory, style = MaterialTheme.typography.labelSmall, color = Color(0xFF475569))
                            ver.references.forEach { ref ->
                                Surface(shape = RoundedCornerShape(12.dp), color = Color.White, modifier = Modifier.fillMaxWidth()) {
                                    Column(modifier = Modifier.padding(10.dp), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                                        Text(ref.title, style = MaterialTheme.typography.labelMedium, fontWeight = FontWeight.Bold, color = EmeraldPrimary)
                                        Text(ref.excerpt, style = MaterialTheme.typography.bodySmall, color = NavyDeep)
                                        Text("المصدر: ${ref.source}", style = MaterialTheme.typography.labelSmall, color = Color(0xFF64748B))
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }

        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            OutlinedTextField(
                value = input,
                onValueChange = { input = it },
                modifier = Modifier.weight(1f),
                placeholder = { Text("اكتب سؤالك باللغة العربية...") },
                shape = RoundedCornerShape(16.dp),
                maxLines = 3
            )
            if (isGenerating) {
                FilledTonalIconButton(onClick = { viewModel.stopGeneration() }, colors = IconButtonDefaults.filledTonalIconButtonColors(containerColor = AlertRed.copy(alpha = 0.14f))) {
                    Icon(Icons.Rounded.Stop, "إيقاف", tint = AlertRed)
                }
            } else {
                FilledIconButton(
                    onClick = { if (input.isNotBlank()) { val q = input; input = ""; viewModel.sendQuestion(q) } },
                    colors = IconButtonDefaults.filledIconButtonColors(containerColor = EmeraldPrimary)
                ) { Icon(Icons.Rounded.Send, "إرسال", tint = Color.White) }
            }
        }
    }
}

@Composable
private fun ModelCenterTab(viewModel: SalatiAiViewModel) {
    val status by viewModel.modelStatus.collectAsState()
    val statusMsg by viewModel.statusMessage.collectAsState()
    val tel by viewModel.telemetry.collectAsState()
    val m = viewModel.metadata

    val saimPicker = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null) viewModel.importExternalModel(uri)
    }

    Column(modifier = Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(14.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
        IslamicGeometricHeaderBanner(
            title = "إدارة النموذج ومراقبة الأداء",
            subtitle = "الإصدار ${m.version} • حجم الأوزان: ${m.saimSizeKb} KB • تسريع KV-Cache: ${m.kvCacheSpeedupX}x",
            badgeText = status.arabicLabel
        )

        Surface(shape = RoundedCornerShape(16.dp), color = Color.White, modifier = Modifier.fillMaxWidth()) {
            Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text("التحميل والاستيراد (.saim)", fontWeight = FontWeight.Bold, color = NavyDeep)
                Text(statusMsg, style = MaterialTheme.typography.bodySmall, color = Color(0xFF475569))
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Button(onClick = { viewModel.loadModel() }, colors = ButtonDefaults.buttonColors(containerColor = EmeraldPrimary)) { Text("تحميل v5.0") }
                    OutlinedButton(onClick = { viewModel.unloadModel() }) { Text("تفريغ") }
                }
                OutlinedButton(onClick = { saimPicker.launch(arrayOf("*/*")) }, modifier = Modifier.fillMaxWidth()) {
                    Icon(Icons.Rounded.FileOpen, null)
                    Spacer(Modifier.width(6.dp))
                    Text("استيراد ملف نموذج .saim خارجي (مع فحص التوافق)")
                }
            }
        }

        Surface(shape = RoundedCornerShape(16.dp), color = Color.White, modifier = Modifier.fillMaxWidth()) {
            Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                Text("مراقبة الأداء والذاكرة الحية", fontWeight = FontWeight.Bold, color = NavyDeep)
                InfoRow("الذاكرة المستخدمة (JVM Heap)", "${tel.usedHeapMb} MB")
                InfoRow("سرعة آخر توليد", "${"%.1f".format(tel.tokensPerSec)} رمز/ثانية")
                InfoRow("زمن أول رمز (TTFT)", "${tel.ttftMs} ms")
                InfoRow("زمن آخر استجابة", "${tel.elapsedMs} ms (${tel.tokensGenerated} رمز)")
            }
        }

        Surface(shape = RoundedCornerShape(16.dp), color = Color.White, modifier = Modifier.fillMaxWidth()) {
            Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                Text("معمارية v5.0 ونتائج التدريب الحقيقية", fontWeight = FontWeight.Bold, color = NavyDeep)
                InfoRow("المعمارية", "GQA (${m.heads}Q/${m.kvHeads}KV) + RoPE + SwiGLU + Weight Tying")
                InfoRow("عدد المعلمات", "${m.parameterCount}")
                InfoRow("حجم المفردات (BPE v2)", "${m.vocabSize} رمز")
                InfoRow("خسارة التحقق (Initial → Best)", "${m.initialValLoss} → ${m.bestValLoss}")
                InfoRow("خسارة الاختبار (Masked SFT)", "${m.testLossSft}")
                InfoRow("البيانات", "${m.datasetPretrainDocs} وثيقة • ${m.datasetSftPairs} سؤال/جواب • ${m.datasetTotalChars} حرف")
            }
        }
    }
}

@Composable
private fun SettingsTab(viewModel: SalatiAiViewModel) {
    val sampling by viewModel.sampling.collectAsState()
    val isDark by viewModel.isDarkTheme.collectAsState()
    val onlineEnabled by viewModel.onlineLookupEnabled.collectAsState()
    val meta = viewModel.metadata

    Column(modifier = Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(14.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
        Surface(shape = RoundedCornerShape(16.dp), color = Color.White, modifier = Modifier.fillMaxWidth()) {
            Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text("إعدادات التوليد (Sampling)", fontWeight = FontWeight.Bold, color = NavyDeep)
                Text("الحرارة (Temperature): ${"%.2f".format(sampling.temperature)}", style = MaterialTheme.typography.bodySmall)
                Slider(value = sampling.temperature, onValueChange = { v -> viewModel.updateSampling { it.copy(temperature = v) } }, valueRange = 0.05f..1.2f)
                Text("الحد الأقصى للرموز: ${sampling.maxNewTokens}", style = MaterialTheme.typography.bodySmall)
                Slider(value = sampling.maxNewTokens.toFloat(), onValueChange = { v -> viewModel.updateSampling { it.copy(maxNewTokens = v.toInt()) } }, valueRange = 16f..112f)
                Text("معامل منع التكرار: ${"%.2f".format(sampling.repetitionPenalty)}", style = MaterialTheme.typography.bodySmall)
                Slider(value = sampling.repetitionPenalty, onValueChange = { v -> viewModel.updateSampling { it.copy(repetitionPenalty = v) } }, valueRange = 1.0f..1.6f)
            }
        }

        Surface(shape = RoundedCornerShape(16.dp), color = Color.White, modifier = Modifier.fillMaxWidth()) {
            Row(modifier = Modifier.padding(14.dp).fillMaxWidth(), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.SpaceBetween) {
                Text("الوضع الليلي (Dark Theme)", fontWeight = FontWeight.Bold, color = NavyDeep)
                Switch(checked = isDark, onCheckedChange = { viewModel.toggleDarkTheme(it) })
            }
        }

        Surface(shape = RoundedCornerShape(16.dp), color = Color.White, modifier = Modifier.fillMaxWidth()) {
            Row(modifier = Modifier.padding(14.dp).fillMaxWidth(), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.SpaceBetween) {
                Column(modifier = Modifier.weight(1f)) {
                    Text("الاسترجاع المعرفي عبر الإنترنت (اختياري)", fontWeight = FontWeight.Bold, color = NavyDeep)
                    Text("يسترجع ملخصات مرجعية عبر HTTPS مع تعقيم أمني ويعمل تلقائياً دون إنترنت عند التعطيل.", style = MaterialTheme.typography.labelSmall, color = Color(0xFF64748B))
                }
                Switch(checked = onlineEnabled, onCheckedChange = { viewModel.toggleOnlineLookup(it) })
            }
        }

        Surface(shape = RoundedCornerShape(16.dp), color = Color.White, modifier = Modifier.fillMaxWidth()) {
            Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text("الخصوصية والبيانات المحلية", fontWeight = FontWeight.Bold, color = NavyDeep)
                Text("لا يستخدم التطبيق أي إذن إنترنت ولا يتصل بأي خادم أو API خارجي. سجل المحادثات والذاكرة المحلية مخزنان محلياً داخل Room فقط.", style = MaterialTheme.typography.bodySmall, color = Color(0xFF475569))
                OutlinedButton(onClick = { viewModel.clearAllHistory() }, colors = ButtonDefaults.outlinedButtonColors(contentColor = AlertRed)) {
                    Icon(Icons.Rounded.DeleteOutline, null); Spacer(Modifier.width(6.dp)); Text("مسح جميع المحادثات")
                }
            }
        }

        Surface(shape = RoundedCornerShape(16.dp), color = Color.White, modifier = Modifier.fillMaxWidth()) {
            Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                Text("حول صلاتي — SALATI AI", fontWeight = FontWeight.Bold, color = NavyDeep)
                Text("الإصدار ${meta.version} (تطور من v1.0.0)", style = MaterialTheme.typography.bodySmall, color = EmeraldPrimary)
                meta.limitations.forEach { Text("• $it", style = MaterialTheme.typography.labelSmall, color = Color(0xFF64748B)) }
            }
        }
    }
}

@Composable
private fun InfoRow(label: String, value: String) {
    Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
        Text(label, style = MaterialTheme.typography.bodySmall, color = Color(0xFF64748B))
        Text(value, style = MaterialTheme.typography.bodySmall, fontWeight = FontWeight.SemiBold, color = NavyDeep)
    }
}
