package com.example

import android.os.Bundle
import android.widget.Toast
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.animation.*
import androidx.compose.animation.core.*
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import com.example.data.DatabaseConverters
import com.example.data.PatientCase
import com.example.data.DialogueTurn
import com.example.ui.theme.*
import com.example.viewmodel.PsychologyViewModel
import com.example.viewmodel.PlaybackState
import com.example.viewmodel.UiState
import kotlinx.coroutines.launch

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        setContent {
            MyApplicationTheme {
                // Force RTL layout since psychological descriptions are in Arabic
                CompositionLocalProvider(LocalLayoutDirection provides LayoutDirection.Rtl) {
                    Scaffold(modifier = Modifier.fillMaxSize()) { innerPadding ->
                        PsychologyAppScreen(
                            modifier = Modifier.padding(innerPadding)
                        )
                    }
                }
            }
        }
    }
}

@Composable
fun PsychologyAppScreen(
    modifier: Modifier = Modifier,
    viewModel: PsychologyViewModel = viewModel()
) {
    val context = LocalContext.current
    val cases by viewModel.patientCases.collectAsStateWithLifecycle()
    val selectedTab by viewModel.selectedTab.collectAsStateWithLifecycle()
    val searchQuery by viewModel.searchQuery.collectAsStateWithLifecycle()
    val generationState by viewModel.generationState.collectAsStateWithLifecycle()
    val playbackState by viewModel.playbackState.collectAsStateWithLifecycle()
    val customApiKey by viewModel.customApiKey.collectAsStateWithLifecycle()

    var showGeneratorModal by remember { mutableStateOf(false) }
    var selectedCaseForDetails by remember { mutableStateOf<PatientCase?>(null) }
    var showApiKeySettingsDialog by remember { mutableStateOf(false) }

    // Statistics counts
    val totalCount = cases.size
    val victimsCount = cases.count { it.category == "victim" }
    val manipulatorsCount = cases.count { it.category == "manipulator" }

    Box(
        modifier = modifier
            .fillMaxSize()
            .background(ClinicalDarkBg)
    ) {
        Column(modifier = Modifier.fillMaxSize()) {
            // App Header
            AppHeaderSection(
                onConfigApiKeyClick = { showApiKeySettingsDialog = true }
            )

            // Search and Status Metrics row
            MetricsAndSearchSection(
                searchQuery = searchQuery,
                onSearchChange = { viewModel.updateSearchQuery(it) },
                victimsCount = victimsCount,
                manipulatorsCount = manipulatorsCount,
                totalCount = totalCount
            )

            // Category filter Tabs
            CategoryTabs(
                selectedTab = selectedTab,
                onTabSelected = { viewModel.selectTab(it) }
            )

            // Clinical Cases list
            if (cases.isEmpty()) {
                EmptyCasesPlaceholder(
                    searchQuery = searchQuery,
                    onResetSearch = { viewModel.updateSearchQuery("") }
                )
            } else {
                LazyColumn(
                    modifier = Modifier
                        .fillMaxSize()
                        .weight(1f)
                        .testTag("patient_cases_list"),
                    contentPadding = PaddingValues(bottom = 88.dp, start = 16.dp, end = 16.dp, top = 8.dp),
                    verticalArrangement = Arrangement.spacedBy(16.dp)
                ) {
                    items(cases, key = { it.id }) { patientCase ->
                        PatientCaseCard(
                            patientCase = patientCase,
                            onOpenDetails = { selectedCaseForDetails = patientCase },
                            onDelete = { viewModel.deleteCase(patientCase) }
                        )
                    }
                }
            }
        }

        // Floating Action Button to opening Generator Modal
        FloatingActionButton(
            onClick = { showGeneratorModal = true },
            modifier = Modifier
                .align(Alignment.BottomEnd)
                .padding(24.dp)
                .testTag("add_case_fab"),
            containerColor = ClinicalPrimaryTeal,
            contentColor = TextWhite,
            shape = RoundedCornerShape(16.dp)
        ) {
            Row(
                modifier = Modifier.padding(horizontal = 16.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Icon(
                    imageVector = Icons.Default.Add,
                    contentDescription = "توليد حالة"
                )
                Spacer(modifier = Modifier.width(8.dp))
                Text(
                    text = "توليد بالذكاء الاصطناعي",
                    fontSize = 14.sp,
                    fontWeight = FontWeight.Bold
                )
            }
        }

        // Generator sliding sheet modal
        if (showGeneratorModal) {
            GeminiGeneratorModal(
                onDismiss = { showGeneratorModal = false },
                generationState = generationState,
                customApiKey = customApiKey,
                onUpdateApiKey = { viewModel.setCustomApiKey(it) },
                onGenerate = { category, archetype, env, details ->
                    viewModel.generateAndSaveCase(
                        category = category,
                        archetype = archetype,
                        environment = env,
                        customDetails = details,
                        onComplete = {
                            showGeneratorModal = false
                            viewModel.resetGenerationState()
                            Toast.makeText(context, "تم حفظ الحالة بنجاح في الأرشيف العيادي", Toast.LENGTH_LONG).show()
                        }
                    )
                }
            )
        }

        // Patient details viewer sheet/dialog
        if (selectedCaseForDetails != null) {
            val pCase = selectedCaseForDetails!!
            PatientDetailsDialog(
                patientCase = pCase,
                playbackState = playbackState,
                onTogglePlayback = { 
                    val db = DatabaseConverters()
                    val turnsSize = db.fromString(pCase.dialogueJson)?.size ?: 0
                    viewModel.togglePlayback(pCase.id, turnsSize) 
                },
                onStopPlayback = { viewModel.stopPlayback() },
                onSpeedChange = { viewModel.setPlaybackSpeed(it) },
                onDismiss = {
                    viewModel.stopPlayback()
                    selectedCaseForDetails = null
                },
                onUpdateCase = { updatedCase ->
                    viewModel.updateCase(updatedCase)
                    selectedCaseForDetails = updatedCase
                }
            )
        }

        // Custom API Key Settings Popup
        if (showApiKeySettingsDialog) {
            ApiKeySettingsDialog(
                currentKey = customApiKey,
                onSave = { 
                    viewModel.setCustomApiKey(it)
                    showApiKeySettingsDialog = false
                    Toast.makeText(context, "تم حفظ مفتاح الترخيص الفرعي بنجاح", Toast.LENGTH_SHORT).show()
                },
                onDismiss = { showApiKeySettingsDialog = false }
            )
        }
    }
}

@Composable
fun AppHeaderSection(
    onConfigApiKeyClick: () -> Unit
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .background(ClinicalSurface)
            .padding(horizontal = 20.dp, vertical = 20.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween
    ) {
        Column {
            Text(
                text = "سِجلَّات الحالات النفسية",
                fontSize = 20.sp,
                color = TextWhite,
                fontWeight = FontWeight.ExtraBold
            )
            Text(
                text = "أرشيف عيادي ذكي: ضحايا العلاقات ومتلاعبوها",
                fontSize = 12.sp,
                color = TextMuted,
                fontWeight = FontWeight.Medium
            )
        }
        
        IconButton(
            onClick = onConfigApiKeyClick,
            modifier = Modifier
                .background(ClinicalSurfaceSubtle, CircleShape)
                .size(40.dp)
                .testTag("settings_button")
        ) {
            Icon(
                imageVector = Icons.Default.Settings,
                contentDescription = "مفتاح API",
                tint = ClinicalPrimaryTeal
            )
        }
    }
}

@Composable
fun MetricsAndSearchSection(
    searchQuery: String,
    onSearchChange: (String) -> Unit,
    victimsCount: Int,
    manipulatorsCount: Int,
    totalCount: Int
) {
    val focusManager = LocalFocusManager.current
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 16.dp, vertical = 12.dp)
    ) {
        // Search bar
        OutlinedTextField(
            value = searchQuery,
            onValueChange = onSearchChange,
            modifier = Modifier
                .fillMaxWidth()
                .testTag("search_field"),
            placeholder = { Text("بحث باسم الحالة، التصنيف، أو الكلمات المفتاحية...", color = TextMuted, fontSize = 13.sp) },
            leadingIcon = { Icon(Icons.Default.Search, contentDescription = "بحث", tint = TextMuted) },
            trailingIcon = {
                if (searchQuery.isNotEmpty()) {
                    IconButton(onClick = { onSearchChange("") }) {
                        Icon(Icons.Default.Clear, contentDescription = "إلغاء", tint = TextWhite)
                    }
                }
            },
            colors = OutlinedTextFieldDefaults.colors(
                focusedContainerColor = ClinicalSurface,
                unfocusedContainerColor = ClinicalSurface,
                focusedBorderColor = ClinicalPrimaryTeal,
                unfocusedBorderColor = BorderSlate,
                focusedTextColor = TextWhite,
                unfocusedTextColor = TextWhite
            ),
            shape = RoundedCornerShape(12.dp),
            singleLine = true,
            keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
            keyboardActions = KeyboardActions(onSearch = { focusManager.clearFocus() })
        )

        Spacer(modifier = Modifier.height(12.dp))

        // Display clinical statistics cells
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            // Count total
            MetricCell(
                title = "الحالات بأكملها",
                value = totalCount.toString(),
                color = ClinicalPrimaryTeal,
                modifier = Modifier.weight(1f)
            )
            // Count victims
            MetricCell(
                title = "الضحايا والمسترجعون",
                value = victimsCount.toString(),
                color = ClinicalVictimEmerald,
                modifier = Modifier.weight(1.2f)
            )
            // Count manipulators
            MetricCell(
                title = "المتلاعبون والسامون",
                value = manipulatorsCount.toString(),
                color = ClinicalAccentRose,
                modifier = Modifier.weight(1.2f)
            )
        }
    }
}

@Composable
fun MetricCell(
    title: String,
    value: String,
    color: Color,
    modifier: Modifier = Modifier
) {
    Row(
        modifier = modifier
            .background(ClinicalSurface, RoundedCornerShape(12.dp))
            .border(1.dp, color.copy(alpha = 0.25f), RoundedCornerShape(12.dp))
            .padding(horizontal = 10.dp, vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween
    ) {
        Column {
            Text(
                title,
                fontSize = 10.sp,
                color = TextMuted,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
            Spacer(modifier = Modifier.height(2.dp))
            Text(
                value,
                fontSize = 18.sp,
                fontWeight = FontWeight.ExtraBold,
                color = color
            )
        }
        Box(
            modifier = Modifier
                .size(8.dp)
                .background(color, CircleShape)
        )
    }
}

@Composable
fun CategoryTabs(
    selectedTab: String,
    onTabSelected: (String) -> Unit
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 16.dp, vertical = 8.dp)
            .background(ClinicalSurface, RoundedCornerShape(10.dp))
            .padding(4.dp),
        horizontalArrangement = Arrangement.spacedBy(4.dp)
    ) {
        val tabs = listOf(
            Triple("all", "سير الأرشيف", Icons.Default.Info),
            Triple("victim", "ملفات الضحايا", Icons.Default.Star),
            Triple("manipulator", "ملفات المتلاعبين", Icons.Default.Warning)
        )

        tabs.forEach { (route, label, icon) ->
            val isActive = selectedTab == route
            val bgColor = if (isActive) ClinicalPrimaryTeal.copy(alpha = 0.15f) else Color.Transparent
            val borderClr = if (isActive) ClinicalPrimaryTeal else Color.Transparent
            val textClr = if (isActive) ClinicalPrimaryTeal else TextMuted

            Row(
                modifier = Modifier
                    .weight(1f)
                    .clip(RoundedCornerShape(8.dp))
                    .background(bgColor)
                    .border(1.dp, borderClr, RoundedCornerShape(8.dp))
                    .clickable { onTabSelected(route) }
                    .padding(vertical = 10.dp),
                horizontalArrangement = Arrangement.Center,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Icon(
                    imageVector = icon,
                    contentDescription = label,
                    tint = textClr,
                    modifier = Modifier.size(16.dp)
                )
                Spacer(modifier = Modifier.width(6.dp))
                Text(
                    text = label,
                    fontSize = 12.sp,
                    fontWeight = if (isActive) FontWeight.Bold else FontWeight.Normal,
                    color = textClr
                )
            }
        }
    }
}

@Composable
fun PatientCaseCard(
    patientCase: PatientCase,
    onOpenDetails: () -> Unit,
    onDelete: () -> Unit
) {
    val isVictim = patientCase.category == "victim"
    val accentColor = if (isVictim) ClinicalVictimEmerald else ClinicalAccentRose
    val bannerText = if (isVictim) "حالة ضحية / متعاطف اعتمادي" else "حالة شخصية متلاعبة / سامة"

    Card(
        modifier = Modifier
            .fillMaxWidth()
            .border(1.dp, accentColor.copy(alpha = 0.35f), RoundedCornerShape(16.dp))
            .shadow(4.dp, RoundedCornerShape(16.dp)),
        colors = CardDefaults.cardColors(containerColor = ClinicalSurface)
    ) {
        Column(modifier = Modifier.padding(16.dp)) {
            // Card top row with header tags
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Box(
                        modifier = Modifier
                            .background(accentColor.copy(alpha = 0.15f), RoundedCornerShape(6.dp))
                            .border(1.dp, accentColor.copy(alpha = 0.4f), RoundedCornerShape(6.dp))
                            .padding(horizontal = 8.dp, vertical = 4.dp)
                    ) {
                        Text(
                            text = bannerText,
                            fontSize = 11.sp,
                            fontWeight = FontWeight.Bold,
                            color = accentColor
                        )
                    }
                    Spacer(modifier = Modifier.width(8.dp))
                    Text(
                        text = "${patientCase.age} عاماً (${patientCase.gender})",
                        fontSize = 12.sp,
                        color = TextMuted
                    )
                }

                // Delete Case file
                IconButton(
                    onClick = onDelete,
                    modifier = Modifier.size(32.dp)
                ) {
                    Icon(
                        imageVector = Icons.Default.Delete,
                        contentDescription = "حذف سجل الحالة",
                        tint = TextMuted.copy(alpha = 0.6f)
                    )
                }
            }

            Spacer(modifier = Modifier.height(12.dp))

            // Patient details and diagnose Title
            Text(
                text = "رمز الحالة: ${patientCase.name}",
                fontSize = 18.sp,
                fontWeight = FontWeight.Bold,
                color = TextWhite
            )
            
            Text(
                text = patientCase.archetype,
                fontSize = 13.sp,
                fontWeight = FontWeight.SemiBold,
                color = accentColor,
                modifier = Modifier.padding(vertical = 4.dp)
            )

            HorizontalDivider(
                modifier = Modifier.padding(vertical = 8.dp),
                color = BorderSlate
            )

            // Dynamic patient bio excerpt
            Text(
                text = patientCase.clinicalDescription,
                fontSize = 13.sp,
                color = TextWhite.copy(alpha = 0.85f),
                lineHeight = 18.sp,
                maxLines = 3,
                overflow = TextOverflow.Ellipsis
            )

            Spacer(modifier = Modifier.height(16.dp))

            // Action row buttons
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                // Recording status indicator
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Icon(
                        imageVector = Icons.Default.PlayArrow,
                        contentDescription = "تحتوي تسجيلات",
                        tint = ClinicalPrimaryTeal,
                        modifier = Modifier.size(16.dp)
                    )
                    Spacer(modifier = Modifier.width(4.dp))
                    Text(
                        text = "يتضمن شريط جلسة مسجلة",
                        fontSize = 11.sp,
                        color = ClinicalPrimaryTeal,
                        fontWeight = FontWeight.SemiBold
                    )
                }

                // Open diagnostics button
                Button(
                    onClick = onOpenDetails,
                    colors = ButtonDefaults.buttonColors(containerColor = ClinicalPrimaryTeal),
                    shape = RoundedCornerShape(10.dp)
                ) {
                    Text(
                        "فك شفرة الحالة وتحليل التسجيل",
                        fontSize = 12.sp,
                        fontWeight = FontWeight.Bold,
                        color = TextWhite
                    )
                }
            }
        }
    }
}

@Composable
fun EmptyCasesPlaceholder(
    searchQuery: String,
    onResetSearch: () -> Unit
) {
    Column(
        modifier = Modifier
            .fillMaxSize()
            .padding(32.dp),
        verticalArrangement = Arrangement.Center,
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        Icon(
            imageVector = Icons.Default.Info,
            contentDescription = "سجل فارغ",
            modifier = Modifier.size(64.dp),
            tint = TextMuted.copy(alpha = 0.5f)
        )
        Spacer(modifier = Modifier.height(16.dp))
        Text(
            text = if (searchQuery.isNotEmpty()) "لا توجد نتائج مطابقة لبحثك" else "لم يتم العثور على أي ملفات عيادية",
            fontSize = 16.sp,
            color = TextWhite,
            fontWeight = FontWeight.Bold,
            textAlign = TextAlign.Center
        )
        Spacer(modifier = Modifier.height(8.dp))
        Text(
            text = if (searchQuery.isNotEmpty()) 
                "يرجى مراجعة كلمات البحث أو الفلترة وإعادة المحاولة." 
                else "ابدأ بالضغط على 'توليد بالذكاء الاصطناعي' من الأسفل لتوليد تشخيص معقد وتحليل تسجيلات لضحية أو متلاعب.",
            fontSize = 13.sp,
            color = TextMuted,
            textAlign = TextAlign.Center,
            lineHeight = 18.sp
        )
        if (searchQuery.isNotEmpty()) {
            Spacer(modifier = Modifier.height(16.dp))
            Button(
                onClick = onResetSearch,
                colors = ButtonDefaults.buttonColors(containerColor = ClinicalPrimaryTeal)
            ) {
                Text("إلغاء البحث والعودة المفتوحة")
            }
        }
    }
}

// Interactive Audio wave simulation drawing engine (Compose Canvas)
@Composable
fun AudioWaveform(isPlaying: Boolean) {
    val infiniteTransition = rememberInfiniteTransition(label = "audio_wave")
    val phase by infiniteTransition.animateFloat(
        initialValue = 0f,
        targetValue = 2f * Math.PI.toFloat(),
        animationSpec = infiniteRepeatable(
            animation = tween(1400, easing = LinearEasing),
            repeatMode = RepeatMode.Restart
        ),
        label = "wave_phase"
    )

    Canvas(
        modifier = Modifier
            .fillMaxWidth()
            .height(56.dp)
            .background(ClinicalDarkBg, RoundedCornerShape(10.dp))
            .border(1.dp, BorderSlate, RoundedCornerShape(10.dp))
    ) {
        val width = size.width
        val height = size.height
        val centerY = height / 2
        val barWidth = 6f
        val gap = 8f
        val count = (width / (barWidth + gap)).toInt()

        for (i in 0 until count) {
            val x = i * (barWidth + gap)
            // Height formula applying sine calculations combined with simple mod noises
            val speedFactor = if (isPlaying) {
                kotlin.math.sin(phase + (i * 0.22f)) * 0.45f + 0.55f
            } else {
                0.12f
            }
            val uniqueRhythm = (i % 4 + 1) * 0.25f
            val calculatedHeight = centerY * speedFactor * uniqueRhythm * 1.5f

            drawLine(
                color = if (isPlaying) ClinicalPrimaryTeal else TextMuted.copy(alpha = 0.3f),
                start = Offset(x, centerY - calculatedHeight.coerceAtMost(centerY - 4f)),
                end = Offset(x, centerY + calculatedHeight.coerceAtMost(centerY - 4f)),
                strokeWidth = barWidth,
                cap = StrokeCap.Round
            )
        }
    }
}

@Composable
fun PatientDetailsDialog(
    patientCase: PatientCase,
    playbackState: PlaybackState,
    onTogglePlayback: () -> Unit,
    onStopPlayback: () -> Unit,
    onSpeedChange: (Float) -> Unit,
    onDismiss: () -> Unit,
    onUpdateCase: (PatientCase) -> Unit
) {
    val db = DatabaseConverters()
    val dialogueList = remember(patientCase.dialogueJson) {
        db.fromString(patientCase.dialogueJson) ?: emptyList()
    }
    
    val isVictim = patientCase.category == "victim"
    val themeColor = if (isVictim) ClinicalVictimEmerald else ClinicalAccentRose
    val scrollState = rememberLazyListState()
    val coroutineScope = rememberCoroutineScope()

    // Accordion expand state
    var expandedPanelIndex by remember { mutableStateOf<Int?>(-1) }

    // 1) Algorithms states
    var reserializeCount by remember { mutableStateOf(0) }
    var mathMatchingCoef by remember(patientCase) { mutableStateOf(if (isVictim) 0.82f else 0.94f) }

    // 2) Sound Team slider states
    var emotionalTension by remember(patientCase) { mutableStateOf(if (isVictim) 78f else 35f) }
    var reverbInterval by remember(patientCase) { mutableStateOf(45f) }
    var backgroundNoiseFloor by remember(patientCase) { mutableStateOf(-42f) }
    var vocalTremorFreq by remember(patientCase) { mutableStateOf(if (isVictim) 7.2f else 0.8f) }

    // 3) Linguistics states
    var standardArabicEloquence by remember { mutableStateOf(false) }

    // 5) Brain states
    var amgIntensity by remember(patientCase) { mutableStateOf(if (isVictim) 85f else 25f) }
    var cortisolRatio by remember(patientCase) { mutableStateOf(if (isVictim) 92f else 40f) }
    var dopamineRatio by remember(patientCase) { mutableStateOf(if (isVictim) 35f else 88f) }

    // 6) Dynamic Timeline phase state
    var activeTimelinePhase by remember { mutableStateOf(2) }

    // 7) Review & Edit console fields states
    var editedName by remember(patientCase) { mutableStateOf(patientCase.name) }
    var editedAge by remember(patientCase) { mutableStateOf(patientCase.age.toString()) }
    var editedDescription by remember(patientCase) { mutableStateOf(patientCase.clinicalDescription) }
    var editedAnalysis by remember(patientCase) { mutableStateOf(patientCase.analysis) }
    var editedRecommendations by remember(patientCase) { mutableStateOf(patientCase.recommendations) }
    
    // For editing dialogue turns:
    var dialogueTurnsEditList by remember(patientCase) { 
        mutableStateOf(dialogueList.toMutableList())
    }
    var selectedTurnIndexForEdit by remember(patientCase, dialogueTurnsEditList) { 
        mutableStateOf(0) 
    }
    
    var currentTurnText by remember(patientCase, selectedTurnIndexForEdit, dialogueTurnsEditList) {
        val list = dialogueTurnsEditList
        mutableStateOf(if (selectedTurnIndexForEdit >= 0 && selectedTurnIndexForEdit < list.size) list[selectedTurnIndexForEdit].text else "")
    }
    var currentTurnTone by remember(patientCase, selectedTurnIndexForEdit, dialogueTurnsEditList) {
        val list = dialogueTurnsEditList
        mutableStateOf(if (selectedTurnIndexForEdit >= 0 && selectedTurnIndexForEdit < list.size) list[selectedTurnIndexForEdit].tone ?: "" else "")
    }

    // Slide up list when active index updates during simulated playback
    LaunchedEffect(playbackState.currentTurnIndex) {
        if (playbackState.currentTurnIndex >= 0 && playbackState.activeCaseId == patientCase.id) {
            coroutineScope.launch {
                scrollState.animateScrollToItem(playbackState.currentTurnIndex)
            }
        }
    }

    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(usePlatformDefaultWidth = false)
    ) {
        Box(
            modifier = Modifier
                .fillMaxSize()
                .background(ClinicalDarkBg)
        ) {
            Column(modifier = Modifier.fillMaxSize()) {
                // Top Custom action bar
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .background(ClinicalSurface)
                        .padding(horizontal = 16.dp, vertical = 14.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    IconButton(onClick = onDismiss) {
                        Icon(
                            imageVector = Icons.AutoMirrored.Filled.ArrowBack,
                            contentDescription = "العودة",
                            tint = TextWhite
                        )
                    }
                    Spacer(modifier = Modifier.width(8.dp))
                    Column {
                        Text(
                            text = "فك شفرة الحالة: ${patientCase.name}",
                            fontSize = 18.sp,
                            fontWeight = FontWeight.Bold,
                            color = TextWhite,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Box(
                                modifier = Modifier
                                    .size(6.dp)
                                    .background(themeColor, CircleShape)
                            )
                            Spacer(modifier = Modifier.width(6.dp))
                            Text(
                                text = patientCase.archetype,
                                fontSize = 11.sp,
                                color = themeColor,
                                fontWeight = FontWeight.Bold
                            )
                        }
                    }
                }

                // File Detail contents
                LazyColumn(
                    modifier = Modifier
                        .fillMaxWidth()
                        .weight(1f)
                        .testTag("patient_details_scroll"),
                    contentPadding = PaddingValues(16.dp),
                    verticalArrangement = Arrangement.spacedBy(16.dp)
                ) {
                    // Profile details Card
                    item {
                        Card(
                            modifier = Modifier.fillMaxWidth(),
                            colors = CardDefaults.cardColors(containerColor = ClinicalSurface),
                            shape = RoundedCornerShape(12.dp)
                        ) {
                            Column(modifier = Modifier.padding(16.dp)) {
                                Text(
                                    "المعلومات السريرية العامة",
                                    fontSize = 14.sp,
                                    fontWeight = FontWeight.Bold,
                                    color = ClinicalPrimaryTeal
                                )
                                Spacer(modifier = Modifier.height(8.dp))
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.spacedBy(16.dp)
                                ) {
                                    Column(modifier = Modifier.weight(1f)) {
                                        Text("الرمزي: ${patientCase.name}", color = TextWhite, fontSize = 13.sp, fontWeight = FontWeight.SemiBold)
                                        Text("العمر: ${patientCase.age} عاماً", color = TextMuted, fontSize = 12.sp)
                                    }
                                    Column(modifier = Modifier.weight(1f)) {
                                        Text("الجنس: ${patientCase.gender}", color = TextWhite, fontSize = 13.sp, fontWeight = FontWeight.SemiBold)
                                        Text("نمط السلوك: " + if(isVictim) "ضحية/تعافي" else "متلاعب/مراوغة", color = themeColor, fontSize = 12.sp, fontWeight = FontWeight.SemiBold)
                                    }
                                }

                                HorizontalDivider(modifier = Modifier.padding(vertical = 12.dp), color = BorderSlate)

                                Text(
                                    text = "التشخيص ووصف الجرح العاطفي:",
                                    fontSize = 12.sp,
                                    color = TextMuted,
                                    fontWeight = FontWeight.Bold
                                )
                                Spacer(modifier = Modifier.height(4.dp))
                                Text(
                                    text = patientCase.clinicalDescription,
                                    fontSize = 13.sp,
                                    color = TextWhite.copy(alpha = 0.9f),
                                    lineHeight = 20.sp
                                )
                            }
                        }
                    }

                    // Simulated Audio recorder deck and visual wave
                    item {
                        Card(
                            modifier = Modifier
                                .fillMaxWidth()
                                .border(1.dp, ClinicalPrimaryTeal.copy(alpha = 0.3f), RoundedCornerShape(14.dp)),
                            colors = CardDefaults.cardColors(containerColor = ClinicalSurface),
                            shape = RoundedCornerShape(14.dp)
                        ) {
                            Column(modifier = Modifier.padding(16.dp)) {
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.SpaceBetween,
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Column {
                                        Text(
                                            text = "جهاز تسجيل عيادي لتفريغ الجلسات",
                                            fontSize = 13.sp,
                                            fontWeight = FontWeight.Bold,
                                            color = ClinicalPrimaryTeal
                                        )
                                        Text(
                                            text = "التسجيل: " + patientCase.sessionTitle,
                                            fontSize = 11.sp,
                                            color = TextMuted
                                        )
                                    }

                                    // Realtime flashing standard RED rec light if playing
                                    if (playbackState.isPlaying && playbackState.activeCaseId == patientCase.id) {
                                        Row(verticalAlignment = Alignment.CenterVertically) {
                                            val infiniteTransition = rememberInfiniteTransition(label = "pulse")
                                            val pulseAlpha by infiniteTransition.animateFloat(
                                                initialValue = 0.2f,
                                                targetValue = 1f,
                                                animationSpec = infiniteRepeatable(
                                                    animation = tween(800, easing = FastOutSlowInEasing),
                                                    repeatMode = RepeatMode.Reverse
                                                ),
                                                label = "pulse"
                                            )
                                            Box(
                                                modifier = Modifier
                                                    .size(10.dp)
                                                    .background(
                                                        Color.Red.copy(alpha = pulseAlpha),
                                                        CircleShape
                                                    )
                                                    .border(1.dp, Color.White, CircleShape)
                                            )
                                            Spacer(modifier = Modifier.width(4.dp))
                                            Text("PLAYING", color = Color.Red, fontSize = 10.sp, fontWeight = FontWeight.Bold)
                                        }
                                    }
                                }

                                Spacer(modifier = Modifier.height(12.dp))

                                // Sound Oscilloscope Visualizer Canvas
                                val activePlaying = playbackState.isPlaying && playbackState.activeCaseId == patientCase.id
                                AudioWaveform(isPlaying = activePlaying)

                                Spacer(modifier = Modifier.height(12.dp))

                                // Playback controls dashboard bar
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.SpaceBetween,
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    // Speed chip controls
                                    Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                                        val speeds = listOf(1f, 1.5f, 2f)
                                        speeds.forEach { spd ->
                                            val targetInterval = (3500L / spd).toLong()
                                            val isSelected = playbackState.playbackSpeedMs == targetInterval
                                            Box(
                                                modifier = Modifier
                                                    .background(
                                                        if (isSelected) ClinicalPrimaryTeal else BorderSlate,
                                                        RoundedCornerShape(6.dp)
                                                    )
                                                    .border(
                                                        1.dp,
                                                        if (isSelected) Color.White else Color.Transparent,
                                                        RoundedCornerShape(6.dp)
                                                    )
                                                    .clickable { onSpeedChange(spd) }
                                                    .padding(horizontal = 8.dp, vertical = 4.dp)
                                            ) {
                                                Text(
                                                    text = "${spd}x",
                                                    fontSize = 10.sp,
                                                    fontWeight = FontWeight.Bold,
                                                    color = if (isSelected) Color.Black else TextWhite
                                                )
                                            }
                                        }
                                    }

                                    // Main Playback toggler
                                    Row(
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                                    ) {
                                        if (playbackState.currentTurnIndex >= 0 && playbackState.activeCaseId == patientCase.id) {
                                            IconButton(
                                                onClick = onStopPlayback,
                                                modifier = Modifier.background(BorderSlate, CircleShape)
                                            ) {
                                                Icon(
                                                    imageVector = Icons.Default.Refresh,
                                                    contentDescription = "إعادة ضبط",
                                                    tint = TextWhite
                                                )
                                            }
                                        }

                                        Button(
                                            onClick = onTogglePlayback,
                                            colors = ButtonDefaults.buttonColors(
                                                containerColor = if (activePlaying) ClinicalAccentRose else ClinicalPrimaryTeal
                                            ),
                                            shape = RoundedCornerShape(12.dp),
                                            contentPadding = PaddingValues(horizontal = 16.dp, vertical = 8.dp)
                                        ) {
                                            if (activePlaying) {
                                                Row(
                                                    horizontalArrangement = Arrangement.spacedBy(3.dp),
                                                    verticalAlignment = Alignment.CenterVertically,
                                                    modifier = Modifier.padding(end = 4.dp)
                                                ) {
                                                    Box(modifier = Modifier.size(width = 3.dp, height = 12.dp).background(Color.White, RoundedCornerShape(1.dp)))
                                                    Box(modifier = Modifier.size(width = 3.dp, height = 12.dp).background(Color.White, RoundedCornerShape(1.dp)))
                                                }
                                            } else {
                                                Icon(
                                                    imageVector = Icons.Default.PlayArrow,
                                                    contentDescription = "استماع/تشغيل للنسخة المفرغة"
                                                )
                                            }
                                            Spacer(modifier = Modifier.width(6.dp))
                                            Text(
                                                text = if (activePlaying) "إيقاف تفكيك الشريط" else "تشغيل التسجيل المفرغ",
                                                fontSize = 12.sp,
                                                fontWeight = FontWeight.Bold,
                                                color = if (activePlaying) Color.White else Color.Black
                                            )
                                        }
                                    }
                                }
                            }
                        }
                    }

                    // Transcript chat representation
                    item {
                        Column {
                            Text(
                                text = "تسجيل الحوار والمقابلة العيادية المفرغة:",
                                fontSize = 14.sp,
                                fontWeight = FontWeight.Bold,
                                color = TextWhite,
                                modifier = Modifier.padding(bottom = 8.dp)
                            )

                            // Interactive nested list displaying each spoken dialogue turn in bubble format
                            Surface(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .heightIn(max = 400.dp)
                                    .border(1.dp, BorderSlate, RoundedCornerShape(14.dp)),
                                color = ClinicalSurfaceSubtle,
                                shape = RoundedCornerShape(14.dp)
                            ) {
                                LazyColumn(
                                    state = scrollState,
                                    modifier = Modifier
                                        .fillMaxSize()
                                        .padding(8.dp),
                                    verticalArrangement = Arrangement.spacedBy(8.dp)
                                ) {
                                    itemsIndexed(dialogueList) { index, turn ->
                                        val isActive = index == playbackState.currentTurnIndex && playbackState.activeCaseId == patientCase.id
                                        DialogueTurnBubble(
                                            turn = turn,
                                            isActive = isActive,
                                            patientThemeColor = themeColor
                                        )
                                    }
                                }
                            }
                        }
                    }

                    // Clinical psychological analytical notes
                    item {
                        Card(
                            modifier = Modifier.fillMaxWidth(),
                            colors = CardDefaults.cardColors(containerColor = ClinicalSurface),
                            shape = RoundedCornerShape(12.dp)
                        ) {
                            Column(modifier = Modifier.padding(16.dp)) {
                                Text(
                                    text = "التحليل والتشريح السيكولوجي السلوكي:",
                                    fontSize = 14.sp,
                                    fontWeight = FontWeight.Bold,
                                    color = ClinicalSecondaryAmber
                                )
                                Spacer(modifier = Modifier.height(8.dp))
                                Text(
                                    text = patientCase.analysis,
                                    fontSize = 13.sp,
                                    color = TextWhite.copy(alpha = 0.95f),
                                    lineHeight = 22.sp
                                )
                            }
                        }
                    }

                    // Therapeutic Treatment recommendations
                    item {
                        Card(
                            modifier = Modifier.fillMaxWidth(),
                            colors = CardDefaults.cardColors(containerColor = ClinicalSurface),
                            shape = RoundedCornerShape(12.dp)
                        ) {
                            Column(modifier = Modifier.padding(16.dp)) {
                                Text(
                                    text = "التوصيات والتدابير العلاجية الموصى بها:",
                                    fontSize = 14.sp,
                                    fontWeight = FontWeight.Bold,
                                    color = ClinicalVictimEmerald
                                )
                                Spacer(modifier = Modifier.height(8.dp))
                                patientCase.recommendations.split("\n").forEach { rec ->
                                    if (rec.isNotBlank()) {
                                        Row(
                                            modifier = Modifier
                                                .fillMaxWidth()
                                                .padding(vertical = 4.dp),
                                            verticalAlignment = Alignment.Top
                                        ) {
                                            Icon(
                                                imageVector = Icons.Default.CheckCircle,
                                                contentDescription = "تم",
                                                tint = ClinicalVictimEmerald,
                                                modifier = Modifier
                                                    .size(16.dp)
                                                    .padding(top = 2.dp)
                                            )
                                            Spacer(modifier = Modifier.width(8.dp))
                                            Text(
                                                text = rec.replace(Regex("^\\d+\\.\\s*"), ""),
                                                fontSize = 13.sp,
                                                color = TextWhite.copy(alpha = 0.9f),
                                                lineHeight = 18.sp
                                            )
                                        }
                                    }
                                }
                            }
                        }
                    }

                    // Divider & Specialized Teams header
                    item {
                        HorizontalDivider(modifier = Modifier.padding(vertical = 12.dp), color = BorderSlate)
                        Column(modifier = Modifier.padding(bottom = 8.dp)) {
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                Icon(
                                    imageVector = Icons.Default.Settings,
                                    contentDescription = "Consultation Panel",
                                    tint = ClinicalPrimaryTeal,
                                    modifier = Modifier.size(20.dp)
                                )
                                Spacer(modifier = Modifier.width(8.dp))
                                Text(
                                    text = "غرفة العمليات: لوحة الفرق الاستشارية (7 فرق عيادية)",
                                    fontSize = 15.sp,
                                    fontWeight = FontWeight.Bold,
                                    color = ClinicalPrimaryTeal
                                )
                            }
                            Text(
                                text = "اضغط على أي تخصص لاستعراض التحليلات الحية والتكامل أو المراجعة الكاملة للتسجيل والتشخيص:",
                                fontSize = 11.sp,
                                color = TextMuted,
                                modifier = Modifier.padding(top = 4.dp, start = 28.dp)
                            )
                        }
                    }

                    // Panel 1: Algorithms (أولاً: فريق هندسة الخوارزميات وتحليل البيانات الحيوية)
                    item {
                        val isExpanded = expandedPanelIndex == 0
                        Card(
                            modifier = Modifier.fillMaxWidth().clickable { expandedPanelIndex = if (isExpanded) -1 else 0 },
                            colors = CardDefaults.cardColors(containerColor = ClinicalSurface),
                            shape = RoundedCornerShape(12.dp)
                        ) {
                            Column(modifier = Modifier.padding(14.dp)) {
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.SpaceBetween
                                ) {
                                    Row(verticalAlignment = Alignment.CenterVertically) {
                                        Icon(imageVector = Icons.Default.Build, contentDescription = "Tech", tint = ClinicalPrimaryTeal, modifier = Modifier.size(18.dp))
                                        Spacer(modifier = Modifier.width(8.dp))
                                        Text("أولاً: فريق هندسة الخوارزميات وتحليل البيانات الحيوية", color = TextWhite, fontSize = 13.sp, fontWeight = FontWeight.Bold)
                                    }
                                    Icon(
                                        imageVector = if (isExpanded) Icons.Default.KeyboardArrowUp else Icons.Default.KeyboardArrowDown,
                                        contentDescription = "Expand",
                                        tint = TextMuted,
                                        modifier = Modifier.size(18.dp)
                                    )
                                }
                                
                                if (isExpanded) {
                                    Spacer(modifier = Modifier.height(12.dp))
                                    Text(
                                        text = "يقوم هذا الفريق بنمذجة السلوكات الإنسانية كمتجهات رياضية عيادية واستئناف محايد لأرقام وتفاعلات قواعد البيانات.",
                                        fontSize = 11.sp,
                                        color = TextMuted,
                                        lineHeight = 15.sp
                                    )
                                    Spacer(modifier = Modifier.height(10.dp))
                                    
                                    val couplingVal = if (isVictim) (0.86f + (reserializeCount * 0.01f)).coerceIn(0.1f, 1.0f) else 0.21f
                                    val toxicVal = if (isVictim) 0.15f else (0.92f - (reserializeCount * 0.02f)).coerceIn(0.1f, 1.0f)
                                    
                                    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                                        Column {
                                            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                                                Text("معامل الارتباط والاعتمادية السلوكية المتبادلة:", fontSize = 11.sp, color = TextWhite)
                                                Text(String.format("%.2f", couplingVal), fontSize = 11.sp, color = ClinicalVictimEmerald, fontWeight = FontWeight.Bold)
                                            }
                                            LinearProgressIndicator(progress = { couplingVal }, color = ClinicalVictimEmerald, trackColor = BorderSlate, modifier = Modifier.fillMaxWidth().height(4.dp).padding(top = 4.dp))
                                        }
                                        
                                        Column {
                                            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                                                Text("مؤشر الانحراف السيكوباتي والتسلط النرجسي:", fontSize = 11.sp, color = TextWhite)
                                                Text(String.format("%.2f", toxicVal), fontSize = 11.sp, color = ClinicalAccentRose, fontWeight = FontWeight.Bold)
                                            }
                                            LinearProgressIndicator(progress = { toxicVal }, color = ClinicalAccentRose, trackColor = BorderSlate, modifier = Modifier.fillMaxWidth().height(4.dp).padding(top = 4.dp))
                                        }
                                        
                                        Row(
                                            modifier = Modifier.fillMaxWidth().padding(top = 8.dp),
                                            horizontalArrangement = Arrangement.SpaceBetween,
                                            verticalAlignment = Alignment.CenterVertically
                                        ) {
                                            Text("دقة تطابق مصفوفة المدخلات:", fontSize = 11.sp, color = TextMuted)
                                            Text(String.format("%.1f%%", mathMatchingCoef * 100f), fontSize = 11.sp, color = ClinicalPrimaryTeal, fontWeight = FontWeight.Bold)
                                        }
                                        
                                        Button(
                                            onClick = { 
                                                reserializeCount++
                                                mathMatchingCoef = (0.80f + Math.random().toFloat() * 0.18f).coerceIn(0.1f, 1f)
                                            },
                                            modifier = Modifier.fillMaxWidth(),
                                            colors = ButtonDefaults.buttonColors(containerColor = ClinicalSurfaceSubtle),
                                            shape = RoundedCornerShape(8.dp),
                                            contentPadding = PaddingValues(vertical = 4.dp)
                                        ) {
                                            Text("إعادة تسلسل معطيات المصفوفة الخوارزمية", fontSize = 11.sp, color = TextWhite)
                                        }
                                    }
                                }
                            }
                        }
                    }

                    // Panel 2: Sound & Effects Team (ثانياً: فريق هندسة الصوت والمؤثرات الصوتية والترددات)
                    item {
                        val isExpanded = expandedPanelIndex == 1
                        Card(
                            modifier = Modifier.fillMaxWidth().clickable { expandedPanelIndex = if (isExpanded) -1 else 1 },
                            colors = CardDefaults.cardColors(containerColor = ClinicalSurface),
                            shape = RoundedCornerShape(12.dp)
                        ) {
                            Column(modifier = Modifier.padding(14.dp)) {
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.SpaceBetween
                                ) {
                                    Row(verticalAlignment = Alignment.CenterVertically) {
                                        Icon(imageVector = Icons.Default.PlayArrow, contentDescription = "Audio effects", tint = ClinicalSecondaryAmber, modifier = Modifier.size(18.dp))
                                        Spacer(modifier = Modifier.width(8.dp))
                                        Text("ثانياً: فريق هندسة الصوت والمؤثرات الصوتية والترددات", color = TextWhite, fontSize = 13.sp, fontWeight = FontWeight.Bold)
                                    }
                                    Icon(
                                        imageVector = if (isExpanded) Icons.Default.KeyboardArrowUp else Icons.Default.KeyboardArrowDown,
                                        contentDescription = "Expand",
                                        tint = TextMuted,
                                        modifier = Modifier.size(18.dp)
                                    )
                                }
                                
                                if (isExpanded) {
                                    Spacer(modifier = Modifier.height(12.dp))
                                    Text(
                                        text = "يسمح هذا الملحق بضبط الترددات ونموذج النبرات الصوتية بشكل افتتاحي لمحاكاة دقيقة للدمار الانفعالي في التسجيل عالي الوضوح.",
                                        fontSize = 11.sp,
                                        color = TextMuted,
                                        lineHeight = 15.sp
                                    )
                                    Spacer(modifier = Modifier.height(12.dp))
                                    
                                    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                                        Column {
                                            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                                                Text("مؤشر التوتر والتحشر اللفظي والانفعالي (Tension):", fontSize = 10.sp, color = TextWhite)
                                                Text("${emotionalTension.toInt()}%", fontSize = 10.sp, color = ClinicalSecondaryAmber, fontWeight = FontWeight.Bold)
                                            }
                                            Slider(
                                                value = emotionalTension,
                                                onValueChange = { emotionalTension = it },
                                                valueRange = 0f..100f,
                                                colors = SliderDefaults.colors(thumbColor = ClinicalSecondaryAmber, activeTrackColor = ClinicalSecondaryAmber, inactiveTrackColor = BorderSlate)
                                            )
                                        }

                                        Column {
                                            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                                                Text("زمن التردد وصدى البيئة المحيطة (Reverb):", fontSize = 10.sp, color = TextWhite)
                                                Text("${reverbInterval.toInt()}ms", fontSize = 10.sp, color = ClinicalSecondaryAmber, fontWeight = FontWeight.Bold)
                                            }
                                            Slider(
                                                value = reverbInterval,
                                                onValueChange = { reverbInterval = it },
                                                valueRange = 0f..300f,
                                                colors = SliderDefaults.colors(thumbColor = ClinicalSecondaryAmber, activeTrackColor = ClinicalSecondaryAmber, inactiveTrackColor = BorderSlate)
                                            )
                                        }

                                        Column {
                                            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                                                Text("رعشة الصوت والارتجاف التعبيري (Tremor):", fontSize = 10.sp, color = TextWhite)
                                                Text(String.format("%.1f Hz", vocalTremorFreq), fontSize = 10.sp, color = ClinicalSecondaryAmber, fontWeight = FontWeight.Bold)
                                            }
                                            Slider(
                                                value = vocalTremorFreq,
                                                onValueChange = { vocalTremorFreq = it },
                                                valueRange = 0f..15f,
                                                colors = SliderDefaults.colors(thumbColor = ClinicalSecondaryAmber, activeTrackColor = ClinicalSecondaryAmber, inactiveTrackColor = BorderSlate)
                                            )
                                        }
                                        
                                        Card(
                                            modifier = Modifier.fillMaxWidth(),
                                            colors = CardDefaults.cardColors(containerColor = ClinicalDarkBg),
                                        ) {
                                            Column(modifier = Modifier.padding(10.dp)) {
                                                Text("تحليل طيفي صوتي لحظي للجلسة:", fontSize = 10.sp, color = TextMuted, fontWeight = FontWeight.Bold)
                                                val statusDesc = when {
                                                    emotionalTension > 75f -> "نبرة متقطعة مع أنفاس متهدجة تصف خوفاً وتراجعاً شديداً عن الذات (صدمية)."
                                                    emotionalTension > 45f -> "نبرة مستثارة دفاعية تحاول خلق تبريرات منطقية متكلفة."
                                                    else -> "نبرة شديدة البرود والغطرسة، مع استعجال لفظي يوحي بنمذجة غسيل الدماغ الممنهج."
                                                }
                                                Text(text = statusDesc, fontSize = 11.sp, color = TextWhite, modifier = Modifier.padding(top = 4.dp))
                                            }
                                        }
                                    }
                                }
                            }
                        }
                    }

                    // Panel 3: Linguistics Team (ثالثاً: فريق التدقيق والتصحيح اللغوي وعلامات الوقف دلالياً)
                    item {
                        val isExpanded = expandedPanelIndex == 2
                        Card(
                            modifier = Modifier.fillMaxWidth().clickable { expandedPanelIndex = if (isExpanded) -1 else 2 },
                            colors = CardDefaults.cardColors(containerColor = ClinicalSurface),
                            shape = RoundedCornerShape(12.dp)
                        ) {
                            Column(modifier = Modifier.padding(14.dp)) {
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.SpaceBetween
                                ) {
                                    Row(verticalAlignment = Alignment.CenterVertically) {
                                        Icon(imageVector = Icons.Default.Edit, contentDescription = "Linguistics", tint = ClinicalVictimEmerald, modifier = Modifier.size(18.dp))
                                        Spacer(modifier = Modifier.width(8.dp))
                                        Text("ثالثاً: فريق التدقيق والتصحيح اللغوي وعلامات الوقف دلالياً", color = TextWhite, fontSize = 13.sp, fontWeight = FontWeight.Bold)
                                    }
                                    Icon(
                                        imageVector = if (isExpanded) Icons.Default.KeyboardArrowUp else Icons.Default.KeyboardArrowDown,
                                        contentDescription = "Expand",
                                        tint = TextMuted,
                                        modifier = Modifier.size(18.dp)
                                    )
                                }
                                
                                if (isExpanded) {
                                    Spacer(modifier = Modifier.height(12.dp))
                                    Text(
                                        text = "يقوم هذا الفريق اللغوي بتفسير فترات التلعثم والتردد ودرجة دقة صياغة الحوار، وترجمتها لثبات نبر دلالي مدعم للتشريح السلوكي.",
                                        fontSize = 11.sp,
                                        color = TextMuted,
                                        lineHeight = 15.sp
                                    )
                                    Spacer(modifier = Modifier.height(12.dp))
                                    
                                    Row(
                                        modifier = Modifier.fillMaxWidth(),
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.SpaceBetween
                                    ) {
                                        Text("معالجة الحوار بالفصحى الفصيحة لتفكيك التضليل:", fontSize = 11.sp, color = TextWhite)
                                        Switch(
                                            checked = standardArabicEloquence,
                                            onCheckedChange = { standardArabicEloquence = it },
                                            colors = SwitchDefaults.colors(checkedThumbColor = ClinicalVictimEmerald, checkedTrackColor = ClinicalVictimEmerald.copy(alpha = 0.4f))
                                        )
                                    }
                                    
                                    Spacer(modifier = Modifier.height(8.dp))
                                    
                                    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                                        Text("علامات الوقف والنبر التي تم إدارجها بواسطة المدقق اللغوي:", fontSize = 10.sp, color = TextMuted, fontWeight = FontWeight.Bold)
                                        
                                        val markers = if (standardArabicEloquence) {
                                            listOf(
                                                "تحويل الإيحاء الدارج إلى دلالات نفسية معلنة ومتناسقة.",
                                                "ترميز التردد الصامت [لحظة تفتيت الوعي] كعلامة تنقيط دائرية.",
                                                "تنقيح المصطلحات لتطابق المعايير الفصحية الصارمة للتحليل الطبي المعاصر."
                                            )
                                        } else {
                                            listOf(
                                                "تفسير السكتات الانفعالية [صمت دام 3 ثوانٍ] في تفريغ المحادثة العشوائي.",
                                                "إبراز نبرة المريض المتصلة بمقاطع لوم الذات اللاإرادية.",
                                                "فرز المصطلحات الحوارية الشائعة وتقسيم التداخل اللفظي المتسرع."
                                            )
                                        }
                                        
                                        markers.forEach { marker ->
                                            Row(verticalAlignment = Alignment.CenterVertically) {
                                                Box(modifier = Modifier.size(4.dp).background(ClinicalVictimEmerald, CircleShape))
                                                Spacer(modifier = Modifier.width(6.dp))
                                                Text(marker, fontSize = 11.sp, color = TextWhite)
                                            }
                                        }
                                    }
                                }
                            }
                        }
                    }

                    // Panel 4: Creative & Sources Team (رابعاً: فريق التأليف الإبداعي ومصادر توثيق المراجع الطبية)
                    item {
                        val isExpanded = expandedPanelIndex == 3
                        Card(
                            modifier = Modifier.fillMaxWidth().clickable { expandedPanelIndex = if (isExpanded) -1 else 3 },
                            colors = CardDefaults.cardColors(containerColor = ClinicalSurface),
                            shape = RoundedCornerShape(12.dp)
                        ) {
                            Column(modifier = Modifier.padding(14.dp)) {
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.SpaceBetween
                                ) {
                                    Row(verticalAlignment = Alignment.CenterVertically) {
                                        Icon(imageVector = Icons.Default.Star, contentDescription = "Creativity sources", tint = ClinicalAccentRose, modifier = Modifier.size(18.dp))
                                        Spacer(modifier = Modifier.width(8.dp))
                                        Text("رابعاً: فريق التأليف الإبداعي ومصادر توثيق المراجع الطبية", color = TextWhite, fontSize = 13.sp, fontWeight = FontWeight.Bold)
                                    }
                                    Icon(
                                        imageVector = if (isExpanded) Icons.Default.KeyboardArrowUp else Icons.Default.KeyboardArrowDown,
                                        contentDescription = "Expand",
                                        tint = TextMuted,
                                        modifier = Modifier.size(18.dp)
                                    )
                                }
                                
                                if (isExpanded) {
                                    Spacer(modifier = Modifier.height(12.dp))
                                    
                                    Text("المرجعية التشخيصية المرجعية المعتمدة (DSM / ICD):", fontSize = 10.sp, color = TextMuted, fontWeight = FontWeight.Bold)
                                    Spacer(modifier = Modifier.height(4.dp))
                                    
                                    val codesList = if (isVictim) {
                                        listOf(
                                            "DSM-5 301.6 (Dependent Personality Disorder) - اضطراب الشخصية الاعتمادية المكتسبة رضوخاً.",
                                            "ICD-11 F43.1 (Post-Traumatic Stress Disorder) - عواقب التعرض لصدمات إساءة العلاقة المزمنة."
                                        )
                                    } else {
                                        listOf(
                                            "DSM-5 301.81 (Narcissistic Personality Disorder) - اضطراب الشخصية النرجسية التسلطية الخبيثة.",
                                            "ICD-11 6D11.0 (Borderline/Dissocial traits) - سمات الاستحواذ والتأديب والتلاعب العقلي لزعزعة اليقين."
                                        )
                                    }
                                    
                                    codesList.forEach { code ->
                                        Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.padding(vertical = 2.dp)) {
                                            Box(modifier = Modifier.size(5.dp).background(ClinicalAccentRose, CircleShape))
                                            Spacer(modifier = Modifier.width(8.dp))
                                            Text(code, fontSize = 11.sp, color = TextWhite)
                                        }
                                    }
                                    
                                    Spacer(modifier = Modifier.height(12.dp))
                                    
                                    Text("الخلفية العميقة المتأصلة والظروف السردية السابقة للحالة:", fontSize = 10.sp, color = TextMuted, fontWeight = FontWeight.Bold)
                                    Spacer(modifier = Modifier.height(4.dp))
                                    val backstory = if (isVictim) {
                                        "نشأت هذه الحالة تحت تلمس رعاية مندفعة تتوق للقبول من محيط تسلطي، مما أنشأ سلوكاً استرضائياً عالي الذبذبة ينكشف بسهولة أمام المستحوذين."
                                    } else {
                                        "الطرف المتلاعب واجه جرح حرمان عاطفي تظاهري طفولي شديد، فطور جدار دافع متفوق كليا لتفادي الشعور بالخواء العاطفي أو الدونية."
                                    }
                                    Text(backstory, fontSize = 12.sp, color = TextWhite, lineHeight = 17.sp)
                                    
                                    Spacer(modifier = Modifier.height(12.dp))
                                    
                                    Text("كيرف تصاعد التوتر الميلودرامي للجلسة والحالة العاطفية:", fontSize = 10.sp, color = TextMuted, fontWeight = FontWeight.Bold)
                                    Spacer(modifier = Modifier.height(6.dp))
                                    
                                    Canvas(
                                        modifier = Modifier.fillMaxWidth().height(60.dp).background(ClinicalDarkBg, RoundedCornerShape(6.dp))
                                    ) {
                                        val w = size.width
                                        val h = size.height
                                        val path = androidx.compose.ui.graphics.Path()
                                        path.moveTo(0f, h * 0.8f)
                                        path.quadraticTo(w * 0.25f, h * 0.9f, w * 0.5f, h * 0.3f)
                                        path.quadraticTo(w * 0.75f, h * 0.1f, w, h * 0.85f)
                                        
                                        drawPath(
                                            path = path,
                                            color = ClinicalAccentRose,
                                            style = androidx.compose.ui.graphics.drawscope.Stroke(width = 4f, cap = StrokeCap.Round)
                                        )
                                        
                                        drawCircle(color = ClinicalAccentRose, radius = 6f, center = Offset(w * 0.5f, h * 0.3f))
                                        drawCircle(color = ClinicalPrimaryTeal, radius = 6f, center = Offset(w * 0.75f, h * 0.1f))
                                    }
                                    Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                                        Text("البداية (بناء الوعي)", fontSize = 9.sp, color = TextMuted)
                                        Text("عقدة الأزمة الشاملة", fontSize = 9.sp, color = ClinicalPrimaryTeal)
                                        Text("ما بعد الفحص العيادي", fontSize = 9.sp, color = TextMuted)
                                    }
                                }
                            }
                        }
                    }

                    // Panel 5: Neuroscience, Psychology & Logic Team (خامساً: فريق التحليل العصبي وعلم النفس الإدراكي والمنطق)
                    item {
                        val isExpanded = expandedPanelIndex == 4
                        Card(
                            modifier = Modifier.fillMaxWidth().clickable { expandedPanelIndex = if (isExpanded) -1 else 4 },
                            colors = CardDefaults.cardColors(containerColor = ClinicalSurface),
                            shape = RoundedCornerShape(12.dp)
                        ) {
                            Column(modifier = Modifier.padding(14.dp)) {
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.SpaceBetween
                                ) {
                                    Row(verticalAlignment = Alignment.CenterVertically) {
                                        Icon(imageVector = Icons.Default.Info, contentDescription = "Neuropsychology", tint = Color(0xFF9C27B0), modifier = Modifier.size(18.dp))
                                        Spacer(modifier = Modifier.width(8.dp))
                                        Text("خامساً: فريق التحليل العصبي وعلم النفس الإدراكي والمنطق", color = TextWhite, fontSize = 13.sp, fontWeight = FontWeight.Bold)
                                    }
                                    Icon(
                                        imageVector = if (isExpanded) Icons.Default.KeyboardArrowUp else Icons.Default.KeyboardArrowDown,
                                        contentDescription = "Expand",
                                        tint = TextMuted,
                                        modifier = Modifier.size(18.dp)
                                    )
                                }
                                
                                if (isExpanded) {
                                    Spacer(modifier = Modifier.height(12.dp))
                                    Text(
                                        text = "التحليل المركب للمسارات العصبية، والخلل الهرموني الدماغي المحاكى، وكشف المغالطات المنطقية المستخدمة بالحوار عيادياً:",
                                        fontSize = 11.sp,
                                        color = TextMuted,
                                        lineHeight = 15.sp
                                    )
                                    Spacer(modifier = Modifier.height(12.dp))
                                    
                                    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                                        Column {
                                            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                                                Text("مستوى نشاط الأميغدالا (فرز الاستجابة والذعر):", fontSize = 9.sp, color = TextWhite)
                                                Text("${amgIntensity.toInt()}%", fontSize = 10.sp, color = Color(0xFF9C27B0), fontWeight = FontWeight.Bold)
                                            }
                                            LinearProgressIndicator(progress = { amgIntensity / 100f }, color = Color(0xFF9C27B0), trackColor = BorderSlate, modifier = Modifier.fillMaxWidth().height(4.dp))
                                        }

                                        Column {
                                            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                                                Text("مستوى الكورتيزول والأدرينالين (الإجهاد العصبي):", fontSize = 9.sp, color = TextWhite)
                                                Text("${cortisolRatio.toInt()}%", fontSize = 10.sp, color = Color(0xFF9C27B0), fontWeight = FontWeight.Bold)
                                            }
                                            LinearProgressIndicator(progress = { cortisolRatio / 100f }, color = Color(0xFF9C27B0), trackColor = BorderSlate, modifier = Modifier.fillMaxWidth().height(4.dp))
                                        }

                                        Column {
                                            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                                                Text("مؤشر مستقبلات الدوبامين الرابط (ترقب الأمان):", fontSize = 9.sp, color = TextWhite)
                                                Text("${dopamineRatio.toInt()}%", fontSize = 10.sp, color = Color(0xFF9C27B0), fontWeight = FontWeight.Bold)
                                            }
                                            LinearProgressIndicator(progress = { dopamineRatio / 100f }, color = Color(0xFF9C27B0), trackColor = BorderSlate, modifier = Modifier.fillMaxWidth().height(4.dp))
                                        }
                                    }
                                    
                                    Spacer(modifier = Modifier.height(12.dp))
                                    
                                    Text("المغالطات والحيل المنطقية المرصودة في بنية حوار الطرف المغالط:", fontSize = 10.sp, color = TextMuted, fontWeight = FontWeight.Bold)
                                    Spacer(modifier = Modifier.height(4.dp))
                                    val distortions = if (isVictim) {
                                        listOf(
                                            "مغالطة لوم الذات اللاإرادية المتعممة (مواجهة العقبات بتشوه الأنا).",
                                            "الترشيح الذهبي السلبي - تذكر التوبيخ والتقصير ونسيان واقع السلام التام."
                                        )
                                    } else {
                                        listOf(
                                            "مغالطة DARVO الشاملة: (قلب الطاولة وقولبة الضحية في قالب الجاني).",
                                            "مغالطة التبرير التربوي الأخلاقي المعكوس للاضطهاد البارد والإقصاء الصامت."
                                        )
                                    }
                                    
                                    distortions.forEach { dist ->
                                        Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.padding(vertical = 2.dp)) {
                                            Box(modifier = Modifier.size(4.dp).background(Color(0xFF9C27B0), CircleShape))
                                            Spacer(modifier = Modifier.width(6.dp))
                                            Text(dist, fontSize = 11.sp, color = TextWhite)
                                        }
                                    }
                                }
                            }
                        }
                    }

                    // Panel 6: Dynamic Timeline Simulator (سادساً: المحرك الديناميكي لمحاكاة الواقع ومراحل القصة)
                    item {
                        val isExpanded = expandedPanelIndex == 5
                        Card(
                            modifier = Modifier.fillMaxWidth().clickable { expandedPanelIndex = if (isExpanded) -1 else 5 },
                            colors = CardDefaults.cardColors(containerColor = ClinicalSurface),
                            shape = RoundedCornerShape(12.dp)
                        ) {
                            Column(modifier = Modifier.padding(14.dp)) {
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.SpaceBetween
                                ) {
                                    Row(verticalAlignment = Alignment.CenterVertically) {
                                        Icon(imageVector = Icons.Default.Refresh, contentDescription = "Story system", tint = Color(0xFFE91E63), modifier = Modifier.size(18.dp))
                                        Spacer(modifier = Modifier.width(8.dp))
                                        Text("سادساً: المحرك الديناميكي لمحاكاة الواقع ومراحل القصة", color = TextWhite, fontSize = 13.sp, fontWeight = FontWeight.Bold)
                                    }
                                    Icon(
                                        imageVector = if (isExpanded) Icons.Default.KeyboardArrowUp else Icons.Default.KeyboardArrowDown,
                                        contentDescription = "Expand",
                                        tint = TextMuted,
                                        modifier = Modifier.size(18.dp)
                                    )
                                }
                                
                                if (isExpanded) {
                                    Spacer(modifier = Modifier.height(12.dp))
                                    Text(
                                        text = "تستند القصص النفسية الواقعية إلى دورات مكررة متطابقة. من فضلك اختر الطور الزمني لمسار هذه المحاكاة عيادياً ولحظياً:",
                                        fontSize = 11.sp,
                                        color = TextMuted,
                                        lineHeight = 15.sp
                                    )
                                    Spacer(modifier = Modifier.height(10.dp))
                                    
                                    Row(
                                        modifier = Modifier.fillMaxWidth(),
                                        horizontalArrangement = Arrangement.spacedBy(4.dp)
                                    ) {
                                        for (step in 0..4) {
                                            val isSelected = activeTimelinePhase == step
                                            Box(
                                                modifier = Modifier
                                                    .weight(1f)
                                                    .background(
                                                        if (isSelected) Color(0xFFE91E63) else ClinicalDarkBg,
                                                        RoundedCornerShape(6.dp)
                                                    )
                                                    .clickable { activeTimelinePhase = step }
                                                    .padding(vertical = 8.dp),
                                                contentAlignment = Alignment.Center
                                            ) {
                                                Text(
                                                    text = "مرحلة ${step + 1}",
                                                    fontSize = 11.sp,
                                                    fontWeight = FontWeight.Bold,
                                                    color = if (isSelected) Color.White else TextMuted
                                                )
                                            }
                                        }
                                    }
                                    
                                    Spacer(modifier = Modifier.height(10.dp))
                                    
                                    val phaseTitle = when (activeTimelinePhase) {
                                        0 -> "طور الإعراق العاطفي المفرط (Love Bombing)"
                                        1 -> "طور بناء التوقيت وااحتفائه (Grooming)"
                                        2 -> "طور تفتيت الثقة المعرفية وسحق الذاكرة (Gaslighting)"
                                        3 -> "طور التأديب بالنبذ والهجر الغامض (Silent Treatment)"
                                        else -> "طور الإلقاء والنبذ الكلي وصناعة بديل (Discard)"
                                    }
                                    
                                    val phaseDesc = when (activeTimelinePhase) {
                                        0 -> "يقوم المتلاعب في هذا الطور الأولي بنسج طوفان من المبررات الاستقطابية لبناء جاذبية خارقة تخرس دفاعات الضحية وتحقق الارتباط المطلق."
                                        1 -> "تطوير شروط تحكم لامرئية واحتلال تفكير الطرف الآخر والتحكم في المحيطين بحجة الخوف وحرارة الحب العميقة."
                                        2 -> "مرحلة التشكيك الشرس: إطاحة كل الحقائق لتبني المريض تصور المتلاعب بأن عقله معطوب وبأنه يعجز عن فهم الواقع بمفرده."
                                        3 -> "ممارسة هجر مباغت دون نقاش، مما يورث الضحية حالة رعب مستمر من الفقد تدفعها لتقديم تنازلات غير محدودة وتكرار الرضوخ."
                                        else -> "طرد وغلق تام لأرشيف المريض بعد تدمير استقراره الذاتي بالكامل، للانتقال الفوري إلى تأمين وحرق ضحية جديدة."
                                    }
                                    
                                    Card(
                                        modifier = Modifier.fillMaxWidth(),
                                        colors = CardDefaults.cardColors(containerColor = ClinicalDarkBg),
                                        shape = RoundedCornerShape(8.dp)
                                    ) {
                                        Column(modifier = Modifier.padding(10.dp)) {
                                            Text(phaseTitle, fontSize = 12.sp, color = Color(0xFFE91E63), fontWeight = FontWeight.Bold)
                                            Spacer(modifier = Modifier.height(4.dp))
                                            Text(phaseDesc, fontSize = 11.sp, color = TextWhite, lineHeight = 16.sp)
                                        }
                                    }
                                }
                            }
                        }
                    }

                    // Panel 7: Review & Edit Console (سابعاً: فريق المراجعة والتدقيق والتعديل العيادي الكلي)
                    item {
                        val isExpanded = expandedPanelIndex == 6
                        Card(
                            modifier = Modifier.fillMaxWidth().clickable { expandedPanelIndex = if (isExpanded) -1 else 6 },
                            colors = CardDefaults.cardColors(containerColor = ClinicalSurface),
                            shape = RoundedCornerShape(12.dp)
                        ) {
                            Column(modifier = Modifier.padding(14.dp)) {
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.SpaceBetween
                                ) {
                                    Row(verticalAlignment = Alignment.CenterVertically) {
                                        Icon(imageVector = Icons.Default.Settings, contentDescription = "Editor console", tint = Color(0xFFFF5722), modifier = Modifier.size(18.dp))
                                        Spacer(modifier = Modifier.width(8.dp))
                                        Text("سابعاً: فريق المراجعة والتدقيق والتعديل العيادي الكلي", color = TextWhite, fontSize = 13.sp, fontWeight = FontWeight.Bold)
                                    }
                                    Icon(
                                        imageVector = if (isExpanded) Icons.Default.KeyboardArrowUp else Icons.Default.KeyboardArrowDown,
                                        contentDescription = "Expand",
                                        tint = TextMuted,
                                        modifier = Modifier.size(18.dp)
                                    )
                                }
                                
                                if (isExpanded) {
                                    Spacer(modifier = Modifier.height(12.dp))
                                    Text(
                                        text = "لوح التحكم الحصري للتصحيح والمراجعة وتثبيت الأدوات العيادية للحالة بالكامل. قم بتغيير النصوص أو الحوار ليلائم تطور دراستك السريرية:",
                                        fontSize = 11.sp,
                                        color = TextMuted,
                                        lineHeight = 15.sp
                                    )
                                    Spacer(modifier = Modifier.height(12.dp))
                                    
                                    Text("المعلومات العامة والاسم المستعار للحالة:", fontSize = 10.sp, color = TextMuted, fontWeight = FontWeight.Bold)
                                    Spacer(modifier = Modifier.height(4.dp))
                                    
                                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
                                        OutlinedTextField(
                                            value = editedName,
                                            onValueChange = { editedName = it },
                                            label = { Text("الاسم الرمزي", fontSize = 10.sp) },
                                            colors = OutlinedTextFieldDefaults.colors(focusedTextColor = TextWhite, unfocusedTextColor = TextWhite, focusedBorderColor = Color(0xFFFF5722)),
                                            modifier = Modifier.weight(2f),
                                            singleLine = true
                                        )
                                        OutlinedTextField(
                                            value = editedAge,
                                            onValueChange = { editedAge = it },
                                            label = { Text("العمر", fontSize = 10.sp) },
                                            colors = OutlinedTextFieldDefaults.colors(focusedTextColor = TextWhite, unfocusedTextColor = TextWhite, focusedBorderColor = Color(0xFFFF5722)),
                                            modifier = Modifier.weight(1f),
                                            singleLine = true
                                        )
                                    }
                                    
                                    Spacer(modifier = Modifier.height(10.dp))
                                    
                                    Text("التشخيص ووصف الجرح العاطفي عيادياً:", fontSize = 10.sp, color = TextMuted, fontWeight = FontWeight.Bold)
                                    Spacer(modifier = Modifier.height(4.dp))
                                    OutlinedTextField(
                                        value = editedDescription,
                                        onValueChange = { editedDescription = it },
                                        modifier = Modifier.fillMaxWidth().height(100.dp),
                                        colors = OutlinedTextFieldDefaults.colors(focusedTextColor = TextWhite, unfocusedTextColor = TextWhite, focusedBorderColor = Color(0xFFFF5722)),
                                        maxLines = 5
                                    )
                                    
                                    Spacer(modifier = Modifier.height(12.dp))
                                    HorizontalDivider(color = BorderSlate)
                                    Spacer(modifier = Modifier.height(12.dp))
                                    
                                    Text("مراجعة وحوكمة نصوص تفريغ الحوار الصوتي للجلسات:", fontSize = 11.sp, color = ClinicalPrimaryTeal, fontWeight = FontWeight.Bold)
                                    Spacer(modifier = Modifier.height(4.dp))
                                    Text("اختر المقطع الحواري لتصحيحه دلالياً أو تغيير التفرع:", fontSize = 10.sp, color = TextMuted)
                                    Spacer(modifier = Modifier.height(6.dp))
                                    
                                    Row(
                                        modifier = Modifier.fillMaxWidth(),
                                        horizontalArrangement = Arrangement.SpaceBetween,
                                        verticalAlignment = Alignment.CenterVertically
                                    ) {
                                        Text("رقم المقطع الحواري النشط: ${selectedTurnIndexForEdit + 1} / ${dialogueTurnsEditList.size}", fontSize = 11.sp, color = TextWhite)
                                        Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                                            Button(
                                                onClick = { if (selectedTurnIndexForEdit > 0) selectedTurnIndexForEdit-- },
                                                colors = ButtonDefaults.buttonColors(containerColor = ClinicalSurfaceSubtle),
                                                contentPadding = PaddingValues(horizontal = 10.dp, vertical = 2.dp),
                                                shape = RoundedCornerShape(6.dp)
                                            ) {
                                                Text("السابق", fontSize = 10.sp, color = TextWhite)
                                            }
                                            Button(
                                                onClick = { if (selectedTurnIndexForEdit < dialogueTurnsEditList.size - 1) selectedTurnIndexForEdit++ },
                                                colors = ButtonDefaults.buttonColors(containerColor = ClinicalSurfaceSubtle),
                                                contentPadding = PaddingValues(horizontal = 10.dp, vertical = 2.dp),
                                                shape = RoundedCornerShape(6.dp)
                                            ) {
                                                Text("التالي", fontSize = 10.sp, color = TextWhite)
                                            }
                                        }
                                    }
                                    
                                    val activeTurn = dialogueTurnsEditList.getOrNull(selectedTurnIndexForEdit)
                                    if (activeTurn != null) {
                                        Spacer(modifier = Modifier.height(8.dp))
                                        Card(
                                            modifier = Modifier.fillMaxWidth(),
                                            colors = CardDefaults.cardColors(containerColor = ClinicalDarkBg)
                                        ) {
                                            Column(modifier = Modifier.padding(10.dp)) {
                                                Row(verticalAlignment = Alignment.CenterVertically) {
                                                    val turnTheme = if (activeTurn.speaker == "المعالج") ClinicalPrimaryTeal else themeColor
                                                    Box(modifier = Modifier.size(6.dp).background(turnTheme, CircleShape))
                                                    Spacer(modifier = Modifier.width(6.dp))
                                                    Text(activeTurn.speaker, fontSize = 11.sp, color = turnTheme, fontWeight = FontWeight.Bold)
                                                }
                                                Spacer(modifier = Modifier.height(6.dp))
                                                
                                                OutlinedTextField(
                                                    value = currentTurnText,
                                                    onValueChange = { currentTurnText = it },
                                                    label = { Text("المقطع الفعلي المنطوق في الشريط التفاعلي", fontSize = 9.sp) },
                                                    colors = OutlinedTextFieldDefaults.colors(focusedTextColor = TextWhite, unfocusedTextColor = TextWhite, focusedBorderColor = Color(0xFFFF5722)),
                                                    modifier = Modifier.fillMaxWidth().height(65.dp)
                                                )
                                                
                                                Spacer(modifier = Modifier.height(6.dp))
                                                
                                                OutlinedTextField(
                                                    value = currentTurnTone,
                                                    onValueChange = { currentTurnTone = it },
                                                    label = { Text("النبرة الصوتية الدلالية المصاحبة للحوار", fontSize = 9.sp) },
                                                    colors = OutlinedTextFieldDefaults.colors(focusedTextColor = TextWhite, unfocusedTextColor = TextWhite, focusedBorderColor = Color(0xFFFF5722)),
                                                    modifier = Modifier.fillMaxWidth(),
                                                    singleLine = true
                                                )
                                                
                                                Spacer(modifier = Modifier.height(10.dp))
                                                
                                                val context = LocalContext.current
                                                Button(
                                                    onClick = {
                                                        val updatedList = dialogueTurnsEditList.toMutableList()
                                                        updatedList[selectedTurnIndexForEdit] = DialogueTurn(
                                                            speaker = activeTurn.speaker,
                                                            text = currentTurnText,
                                                            tone = currentTurnTone
                                                        )
                                                        dialogueTurnsEditList = updatedList
                                                        Toast.makeText(context, "تم حفظ المقطع الحواري محلياً بالذاكرة الحية المؤقتة", Toast.LENGTH_SHORT).show()
                                                    },
                                                    colors = ButtonDefaults.buttonColors(containerColor = Color(0xFFFF5722)),
                                                    modifier = Modifier.align(Alignment.End),
                                                    shape = RoundedCornerShape(6.dp),
                                                    contentPadding = PaddingValues(horizontal = 14.dp, vertical = 4.dp)
                                                ) {
                                                    Text("حفظ المقطع بالذاكرة المؤقتة", fontSize = 11.sp, color = Color.White)
                                                }
                                            }
                                        }
                                    }
                                    
                                    Spacer(modifier = Modifier.height(12.dp))
                                    HorizontalDivider(color = BorderSlate)
                                    Spacer(modifier = Modifier.height(12.dp))
                                    
                                    Text("التحليل والتشريح السيكولوجي السلوكي العام:", fontSize = 10.sp, color = TextMuted, fontWeight = FontWeight.Bold)
                                    Spacer(modifier = Modifier.height(4.dp))
                                    OutlinedTextField(
                                        value = editedAnalysis,
                                        onValueChange = { editedAnalysis = it },
                                        modifier = Modifier.fillMaxWidth().height(100.dp),
                                        colors = OutlinedTextFieldDefaults.colors(focusedTextColor = TextWhite, unfocusedTextColor = TextWhite, focusedBorderColor = Color(0xFFFF5722)),
                                        maxLines = 5
                                    )
                                    
                                    Spacer(modifier = Modifier.height(10.dp))
                                    
                                    Text("التدابير والتوصيات العلاجية والدوائية المعتمدة:", fontSize = 10.sp, color = TextMuted, fontWeight = FontWeight.Bold)
                                    Spacer(modifier = Modifier.height(4.dp))
                                    OutlinedTextField(
                                        value = editedRecommendations,
                                        onValueChange = { editedRecommendations = it },
                                        placeholder = { Text("قائمة منسقة مفرزة بخطوط سطر منفردة للتوصيات...", color = TextMuted) },
                                        modifier = Modifier.fillMaxWidth().height(100.dp),
                                        colors = OutlinedTextFieldDefaults.colors(focusedTextColor = TextWhite, unfocusedTextColor = TextWhite, focusedBorderColor = Color(0xFFFF5722)),
                                        maxLines = 5
                                    )
                                    
                                    Spacer(modifier = Modifier.height(14.dp))
                                    
                                    val context = LocalContext.current
                                    Button(
                                        onClick = {
                                            val updatedDialogueJson = db.listToString(dialogueTurnsEditList)
                                            val updatedCase = patientCase.copy(
                                                name = editedName,
                                                age = editedAge.toIntOrNull() ?: patientCase.age,
                                                clinicalDescription = editedDescription,
                                                analysis = editedAnalysis,
                                                recommendations = editedRecommendations,
                                                dialogueJson = updatedDialogueJson
                                            )
                                            onUpdateCase(updatedCase)
                                            Toast.makeText(context, "تم اعتماد وتعديل دراسة الحالة النفسية بنجاح وتثبيتها بالأرشيف العيادي!", Toast.LENGTH_LONG).show()
                                        },
                                        modifier = Modifier.fillMaxWidth().height(50.dp),
                                        colors = ButtonDefaults.buttonColors(containerColor = ClinicalVictimEmerald),
                                        shape = RoundedCornerShape(10.dp)
                                    ) {
                                        Text("كتابة مراجعة واعتماد التعديلات الشاملة للفريق ✅", fontSize = 13.sp, fontWeight = FontWeight.Bold, color = Color.Black)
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

// Bubble dialog rendering for interactive script text during session recording playback
@Composable
fun DialogueTurnBubble(
    turn: com.example.data.DialogueTurn,
    isActive: Boolean,
    patientThemeColor: Color
) {
    val isTherapist = turn.speaker == "المعالج"
    val alignment = if (isTherapist) Alignment.Start else Alignment.End
    val bubbleColor = if (isActive) {
        if (isTherapist) ClinicalPrimaryTeal.copy(alpha = 0.25f) else patientThemeColor.copy(alpha = 0.25f)
    } else {
        if (isTherapist) ClinicalSurface.copy(alpha = 0.9f) else BorderSlate.copy(alpha = 0.6f)
    }

    val bubbleBorderClr = if (isActive) {
        if (isTherapist) ClinicalPrimaryTeal else patientThemeColor
    } else {
        Color.Transparent
    }

    val bubbleBorderWidth = if (isActive) 1.5.dp else 0.dp

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 4.dp),
        horizontalAlignment = alignment
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            Box(
                modifier = Modifier
                    .size(6.dp)
                    .background(
                        if (isTherapist) ClinicalPrimaryTeal else patientThemeColor,
                        CircleShape
                    )
            )
            Text(
                text = turn.speaker,
                fontSize = 11.sp,
                color = if (isTherapist) ClinicalPrimaryTeal else patientThemeColor,
                fontWeight = FontWeight.Bold
            )
            // Accent Emotional tone cue if present 
            if (!turn.tone.isNullOrBlank()) {
                Text(
                    text = "(${turn.tone})",
                    fontSize = 10.sp,
                    color = TextMuted,
                    fontWeight = FontWeight.Light
                )
            }
        }

        Spacer(modifier = Modifier.height(4.dp))

        Box(
            modifier = Modifier
                .widthIn(max = 280.dp)
                .background(bubbleColor, RoundedCornerShape(12.dp))
                .border(bubbleBorderWidth, bubbleBorderClr, RoundedCornerShape(12.dp))
                .padding(horizontal = 12.dp, vertical = 8.dp)
        ) {
            Text(
                text = turn.text,
                fontSize = 13.sp,
                color = TextWhite,
                lineHeight = 18.sp
            )
        }
    }
}

@Composable
fun GeminiGeneratorModal(
    onDismiss: () -> Unit,
    generationState: UiState,
    customApiKey: String,
    onUpdateApiKey: (String) -> Unit,
    onGenerate: (String, String, String, String) -> Unit
) {
    var selectedCategory by remember { mutableStateOf("victim") } // "victim" or "manipulator"
    var selectedArchetype by remember { mutableStateOf("") }
    var selectedEnvironment by remember { mutableStateOf("") }
    var customNotes by remember { mutableStateOf("") }

    var isApiKeyCollapsibleOpen by remember { mutableStateOf(false) }

    val archetypesForVictims = listOf(
        "ضحية دمار الثقة بالذات (غاسلايتنج)",
        "المتعاطف الشديد الاعتمادي (Co-dependent Empath)",
        "ضحية متلازمة المنقذ المستنزَف عاطفياً",
        "الرضوخ الدفاعي للصدمة النرجسية (Fawn Response)"
    )

    val archetypesForManipulators = listOf(
        "نرجسي سيكوباتي ساحر ومتسلط مالي عاطفي",
        "المتلاعب الصامت (نرجسي خفي ذو مظلومية عكسية)",
        "السام المندفع المفرط للإسقاط العكسي والاتهام الفاضح",
        "خبير الغاسلايت المحترف وتفتيت وعي الضحايا"
    )

    val environments = listOf(
        "شراكة زوجية عاطفية سامة",
        "بيئة عمل تشاركية مستحوذة",
        "بيئة عائلية صراعية نرجسية",
        "علاقة صداقة استغلالية ضارة"
    )

    // Set initial custom values if empty
    LaunchedEffect(selectedCategory) {
        selectedArchetype = if (selectedCategory == "victim") archetypesForVictims.first() else archetypesForManipulators.first()
    }
    if (selectedEnvironment.isBlank()) {
        selectedEnvironment = environments.first()
    }

    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(usePlatformDefaultWidth = false)
    ) {
        Box(
            modifier = Modifier
                .fillMaxSize()
                .background(ClinicalDarkBg)
        ) {
            Column(modifier = Modifier.fillMaxSize()) {
                // Header bar
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .background(ClinicalSurface)
                        .padding(horizontal = 16.dp, vertical = 18.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Text(
                        text = "منظومة توليد التشخيص النفسي",
                        fontSize = 18.sp,
                        fontWeight = FontWeight.Bold,
                        color = TextWhite
                    )
                    IconButton(onClick = onDismiss) {
                        Icon(imageVector = Icons.Default.Clear, contentDescription = "إغلاق", tint = TextWhite)
                    }
                }

                if (generationState is UiState.Loading) {
                    // Clinical generating simulation loading view
                    Column(
                        modifier = Modifier
                            .fillMaxSize()
                            .weight(1f)
                            .padding(24.dp),
                        verticalArrangement = Arrangement.Center,
                        horizontalAlignment = Alignment.CenterHorizontally
                    ) {
                        CircularProgressIndicator(color = ClinicalPrimaryTeal, modifier = Modifier.size(64.dp))
                        Spacer(modifier = Modifier.height(24.dp))
                        Text(
                            text = "جاري تفعيل ذكاء المحاكاة السيكولوجية العيادية...",
                            fontSize = 16.sp,
                            fontWeight = FontWeight.Bold,
                            color = TextWhite,
                            textAlign = TextAlign.Center
                        )
                        Spacer(modifier = Modifier.height(8.dp))
                        Text(
                            text = "طلب توليد تشخيص مستوفى الشروط وحوار صوتي مفرغ متعمق من خبير العلاقات السامة (Gemini-3.5-Flash).\nيرجى الانتظار، تستغرق العملية بضعة ثوان...",
                            fontSize = 12.sp,
                            color = TextMuted,
                            textAlign = TextAlign.Center,
                            lineHeight = 18.sp
                        )
                    }
                } else {
                    // Input Form
                    LazyColumn(
                        modifier = Modifier
                            .fillMaxWidth()
                            .weight(1f)
                            .testTag("generator_form_scroll"),
                        contentPadding = PaddingValues(20.dp),
                        verticalArrangement = Arrangement.spacedBy(16.dp)
                    ) {
                        // Category switcher (Victim vs Manipulator)
                        item {
                            Column {
                                Text(
                                    text = "1. نمط السلوك الكلي المستهدف:",
                                    fontSize = 13.sp,
                                    fontWeight = FontWeight.Bold,
                                    color = TextWhite
                                )
                                Spacer(modifier = Modifier.height(8.dp))
                                Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                                    Box(
                                        modifier = Modifier
                                            .weight(1f)
                                            .clip(RoundedCornerShape(12.dp))
                                            .background(if (selectedCategory == "victim") ClinicalVictimEmerald.copy(alpha = 0.15f) else ClinicalSurface)
                                            .border(
                                                1.dp,
                                                if (selectedCategory == "victim") ClinicalVictimEmerald else BorderSlate,
                                                RoundedCornerShape(12.dp)
                                            )
                                            .clickable { selectedCategory = "victim" }
                                            .padding(vertical = 14.dp)
                                            .testTag("select_victim_tab"),
                                        contentAlignment = Alignment.Center
                                    ) {
                                        Text(
                                            "ضحية / متعاطف اعتمادي",
                                            fontWeight = FontWeight.Bold,
                                            fontSize = 12.sp,
                                            color = if (selectedCategory == "victim") ClinicalVictimEmerald else TextMuted
                                        )
                                    }

                                    Box(
                                        modifier = Modifier
                                            .weight(1f)
                                            .clip(RoundedCornerShape(12.dp))
                                            .background(if (selectedCategory == "manipulator") ClinicalAccentRose.copy(alpha = 0.15f) else ClinicalSurface)
                                            .border(
                                                1.dp,
                                                if (selectedCategory == "manipulator") ClinicalAccentRose else BorderSlate,
                                                RoundedCornerShape(12.dp)
                                            )
                                            .clickable { selectedCategory = "manipulator" }
                                            .padding(vertical = 14.dp)
                                            .testTag("select_manipulator_tab"),
                                        contentAlignment = Alignment.Center
                                    ) {
                                        Text(
                                            "متلاعب / شخصية سامة",
                                            fontWeight = FontWeight.Bold,
                                            fontSize = 12.sp,
                                            color = if (selectedCategory == "manipulator") ClinicalAccentRose else TextMuted
                                        )
                                    }
                                }
                            }
                        }

                        // Archetype configuration list
                        item {
                            Column {
                                val labelText = if (selectedCategory == "victim") "عقد جراح المريض وسلوكه الدفاعي:" else "السمة والوجه التلاعبي المحدد:"
                                Text(
                                    text = "2. $labelText",
                                    fontSize = 13.sp,
                                    fontWeight = FontWeight.Bold,
                                    color = TextWhite
                                )
                                Spacer(modifier = Modifier.height(8.dp))
                                val options = if (selectedCategory == "victim") archetypesForVictims else archetypesForManipulators
                                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                                    options.forEach { opt ->
                                        val isSelected = selectedArchetype == opt
                                        val activeColor = if (selectedCategory == "victim") ClinicalVictimEmerald else ClinicalAccentRose
                                        Row(
                                            modifier = Modifier
                                                .fillMaxWidth()
                                                .clip(RoundedCornerShape(10.dp))
                                                .background(if (isSelected) activeColor.copy(alpha = 0.1f) else ClinicalSurface)
                                                .border(
                                                    1.dp,
                                                    if (isSelected) activeColor else BorderSlate,
                                                    RoundedCornerShape(10.dp)
                                                )
                                                .clickable { selectedArchetype = opt }
                                                .padding(horizontal = 14.dp, vertical = 12.dp),
                                            verticalAlignment = Alignment.CenterVertically
                                        ) {
                                            RadioButton(
                                                selected = isSelected,
                                                onClick = { selectedArchetype = opt },
                                                colors = RadioButtonDefaults.colors(selectedColor = activeColor)
                                            )
                                            Spacer(modifier = Modifier.width(6.dp))
                                            Text(
                                                text = opt,
                                                fontSize = 12.sp,
                                                color = if (isSelected) TextWhite else TextMuted,
                                                fontWeight = if (isSelected) FontWeight.Bold else FontWeight.Normal
                                            )
                                        }
                                    }
                                }
                            }
                        }

                        // Relationship Dynamic Environment setup
                        item {
                            Column {
                                Text(
                                    text = "3. بؤرة وسياق التفاعل التبادلي:",
                                    fontSize = 13.sp,
                                    fontWeight = FontWeight.Bold,
                                    color = TextWhite
                                )
                                Spacer(modifier = Modifier.height(8.dp))
                                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                                    environments.forEach { env ->
                                        val isSelected = selectedEnvironment == env
                                        Row(
                                            modifier = Modifier
                                                .fillMaxWidth()
                                                .clip(RoundedCornerShape(10.dp))
                                                .background(if (isSelected) ClinicalPrimaryTeal.copy(alpha = 0.1f) else ClinicalSurface)
                                                .border(
                                                    1.dp,
                                                    if (isSelected) ClinicalPrimaryTeal else BorderSlate,
                                                    RoundedCornerShape(10.dp)
                                                )
                                                .clickable { selectedEnvironment = env }
                                                .padding(horizontal = 14.dp, vertical = 12.dp),
                                            verticalAlignment = Alignment.CenterVertically
                                        ) {
                                            RadioButton(
                                                selected = isSelected,
                                                onClick = { selectedEnvironment = env },
                                                colors = RadioButtonDefaults.colors(selectedColor = ClinicalPrimaryTeal)
                                            )
                                            Spacer(modifier = Modifier.width(6.dp))
                                            Text(
                                                text = env,
                                                fontSize = 12.sp,
                                                color = if (isSelected) TextWhite else TextMuted
                                            )
                                        }
                                    }
                                }
                            }
                        }

                        // Custom notes Text Field
                        item {
                            Column {
                                Text(
                                    text = "4. معطيات أو تفاصيل عيادية فرعية لزيادة الدقة (اختياري):",
                                    fontSize = 13.sp,
                                    fontWeight = FontWeight.Bold,
                                    color = TextWhite
                                )
                                Spacer(modifier = Modifier.height(8.dp))
                                OutlinedTextField(
                                    value = customNotes,
                                    onValueChange = { customNotes = it },
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .height(100.dp)
                                        .testTag("custom_details_field"),
                                    placeholder = { Text("مثال: الحالة تعرضت لضغط مالي مفرط، استخدام الصمت العقابي كأسلوب أساسي...", color = TextMuted, fontSize = 12.sp) },
                                    colors = OutlinedTextFieldDefaults.colors(
                                        focusedContainerColor = ClinicalSurface,
                                        unfocusedContainerColor = ClinicalSurface,
                                        focusedBorderColor = ClinicalPrimaryTeal,
                                        unfocusedBorderColor = BorderSlate,
                                        focusedTextColor = TextWhite,
                                        unfocusedTextColor = TextWhite
                                    ),
                                    shape = RoundedCornerShape(10.dp),
                                    maxLines = 4
                                )
                            }
                        }

                        // Advanced configuration section (Collapsible Custom API Key)
                        item {
                            Column(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .background(ClinicalSurface, RoundedCornerShape(10.dp))
                                    .border(1.dp, BorderSlate, RoundedCornerShape(10.dp))
                                    .padding(8.dp)
                            ) {
                                Row(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .clickable { isApiKeyCollapsibleOpen = !isApiKeyCollapsibleOpen }
                                        .padding(8.dp),
                                    horizontalArrangement = Arrangement.SpaceBetween,
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Row(verticalAlignment = Alignment.CenterVertically) {
                                        Icon(imageVector = Icons.Default.Settings, contentDescription = "مفتاح API", tint = TextMuted, modifier = Modifier.size(16.dp))
                                        Spacer(modifier = Modifier.width(8.dp))
                                        Text("إعدادات مفتاح API كخيار متقدم للتوليد", color = TextWhite, fontSize = 11.sp, fontWeight = FontWeight.SemiBold)
                                    }
                                    Icon(
                                        imageVector = if (isApiKeyCollapsibleOpen) Icons.Default.KeyboardArrowUp else Icons.Default.KeyboardArrowDown,
                                        contentDescription = "توسيع",
                                        tint = TextWhite,
                                        modifier = Modifier.size(16.dp)
                                    )
                                }

                                if (isApiKeyCollapsibleOpen) {
                                    Spacer(modifier = Modifier.height(8.dp))
                                    OutlinedTextField(
                                        value = customApiKey,
                                        onValueChange = onUpdateApiKey,
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .padding(horizontal = 8.dp, vertical = 4.dp),
                                        placeholder = { Text("أدخل مفتاح ترخيص Gemini الفريد لتجاوز المفتاح المشترك...", color = TextMuted, fontSize = 11.sp) },
                                        colors = OutlinedTextFieldDefaults.colors(
                                            focusedContainerColor = ClinicalDarkBg,
                                            unfocusedContainerColor = ClinicalDarkBg,
                                            focusedBorderColor = ClinicalPrimaryTeal,
                                            unfocusedBorderColor = BorderSlate,
                                            focusedTextColor = TextWhite,
                                            unfocusedTextColor = TextWhite
                                        ),
                                        shape = RoundedCornerShape(8.dp),
                                        singleLine = true,
                                        visualTransformation = PasswordVisualTransformation()
                                    )
                                    Spacer(modifier = Modifier.height(4.dp))
                                    Text(
                                        text = "ملاحظة: إذا تركت الحقل فارغاً، سيتم استخدام مفتاح العيادة الأساسي. وإذا لم تملك اتصال إنترنت أو كان الرصيد مفقوداً، سيبادر التطبيق بتجربة محاكي الأوفلاين فائق الدقة تلقائياً.",
                                        fontSize = 10.sp,
                                        color = TextMuted,
                                        modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp)
                                    )
                                }
                            }
                        }

                        // Display active error messages if generation fails
                        if (generationState is UiState.Error) {
                            item {
                                Row(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .background(ClinicalAccentRose.copy(alpha = 0.1f), RoundedCornerShape(10.dp))
                                        .border(1.dp, ClinicalAccentRose.copy(alpha = 0.4f), RoundedCornerShape(10.dp))
                                        .padding(12.dp)
                                ) {
                                    Icon(imageVector = Icons.Default.Warning, contentDescription = "فشل", tint = ClinicalAccentRose)
                                    Spacer(modifier = Modifier.width(8.dp))
                                    Text(
                                        text = generationState.errorMessage,
                                        fontSize = 12.sp,
                                        color = ClinicalAccentRose,
                                        lineHeight = 16.sp
                                    )
                                }
                            }
                        }
                    }

                    // Lower Action bar button
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .background(ClinicalSurface)
                            .padding(16.dp)
                    ) {
                        Button(
                            onClick = {
                                onGenerate(selectedCategory, selectedArchetype, selectedEnvironment, customNotes)
                            },
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(50.dp)
                                .testTag("generate_submit_button"),
                            colors = ButtonDefaults.buttonColors(containerColor = ClinicalPrimaryTeal),
                            shape = RoundedCornerShape(12.dp)
                        ) {
                            Icon(imageVector = Icons.Default.Star, contentDescription = "ابدأ التوليد")
                            Spacer(modifier = Modifier.width(8.dp))
                            Text(
                                text = "تدشين نظام المحاكاة الطبية والتحليل",
                                fontSize = 14.sp,
                                fontWeight = FontWeight.Bold,
                                color = Color.Black
                            )
                        }
                    }
                }
            }
        }
    }
}

// Dialog to provide or override current API Key manually
@Composable
fun ApiKeySettingsDialog(
    currentKey: String,
    onSave: (String) -> Unit,
    onDismiss: () -> Unit
) {
    var keyState by remember { mutableStateOf(currentKey) }
    var passwordVisible by remember { mutableStateOf(false) }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = {
            Text(
                "تعديل مفتاح ربط ذكاء Gemini",
                fontWeight = FontWeight.Bold,
                fontSize = 16.sp,
                color = TextWhite,
                textAlign = TextAlign.Right,
                modifier = Modifier.fillMaxWidth()
            )
        },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(
                    "يمكنك وضع مفتاح API Key الخاص بـ Google AI Studio هنا لتفعيل جيل الذكاء الخبيث والمصايد السقيمة ذاتياً:",
                    fontSize = 12.sp,
                    color = TextMuted,
                    lineHeight = 16.sp
                )
                OutlinedTextField(
                    value = keyState,
                    onValueChange = { keyState = it },
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("dialog_api_key_field"),
                    placeholder = { Text("أدخل مفتاحك AI Studio Key... AIzaSy...", color = TextMuted) },
                    visualTransformation = if (passwordVisible) VisualTransformation.None else PasswordVisualTransformation(),
                    trailingIcon = {
                        val image = if (passwordVisible) Icons.Filled.Star else Icons.Filled.Info
                        val description = if (passwordVisible) "إخفاء" else "إظهار"

                        IconButton(onClick = { passwordVisible = !passwordVisible }) {
                            Icon(imageVector = image, contentDescription = description, tint = TextMuted)
                        }
                    },
                    colors = OutlinedTextFieldDefaults.colors(
                        focusedContainerColor = ClinicalDarkBg,
                        unfocusedContainerColor = ClinicalDarkBg,
                        focusedBorderColor = ClinicalPrimaryTeal,
                        unfocusedBorderColor = BorderSlate,
                        focusedTextColor = TextWhite,
                        unfocusedTextColor = TextWhite
                    ),
                    shape = RoundedCornerShape(8.dp),
                    singleLine = true
                )
                Text(
                    "يُحفظ هذا المفتاح محلياً في ذاكرة التطبيق الحية فقط لضمان سلامتك ولا يتم تشاطره مع أي خودام خارجية.",
                    fontSize = 10.sp,
                    color = TextMuted
                )
            }
        },
        confirmButton = {
            Button(
                onClick = { onSave(keyState) },
                colors = ButtonDefaults.buttonColors(containerColor = ClinicalPrimaryTeal)
            ) {
                Text("حفظ وتثبيت", color = Color.Black, fontWeight = FontWeight.Bold)
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) {
                Text("إلغاء", color = TextWhite)
            }
        },
        containerColor = ClinicalSurface,
        shape = RoundedCornerShape(16.dp)
    )
}
