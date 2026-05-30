package com.example.viewmodel

import android.app.Application
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.example.data.*
import com.example.data.api.GeminiClient
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

sealed interface UiState {
    object Idle : UiState
    object Loading : UiState
    data class Success(val message: String) : UiState
    data class Error(val errorMessage: String) : UiState
}

data class PlaybackState(
    val isPlaying: Boolean = false,
    val currentTurnIndex: Int = -1,
    val playbackSpeedMs: Long = 3500L,
    val activeCaseId: Long? = null
)

class PsychologyViewModel(application: Application) : AndroidViewModel(application) {

    private val database = PatientDatabase.getDatabase(application)
    private val dao = database.patientDao()

    // UI state for database list and search
    private val _patientCases = MutableStateFlow<List<PatientCase>>(emptyList())
    val patientCases: StateFlow<List<PatientCase>> = _patientCases.asStateFlow()

    private val _selectedTab = MutableStateFlow("all") // "all", "victim", "manipulator"
    val selectedTab: StateFlow<String> = _selectedTab.asStateFlow()

    private val _searchQuery = MutableStateFlow("")
    val searchQuery: StateFlow<String> = _searchQuery.asStateFlow()

    // UI state for generating case
    private val _generationState = MutableStateFlow<UiState>(UiState.Idle)
    val generationState: StateFlow<UiState> = _generationState.asStateFlow()

    // Playback simulator state for transcript
    private val _playbackState = MutableStateFlow(PlaybackState())
    val playbackState: StateFlow<PlaybackState> = _playbackState.asStateFlow()

    private var playbackJob: Job? = null

    // API Key custom override (if user wants to supply their own)
    private val _customApiKey = MutableStateFlow("")
    val customApiKey: StateFlow<String> = _customApiKey.asStateFlow()

    init {
        viewModelScope.launch {
            loadCases()
            // Seed database if empty
            if (_patientCases.value.isEmpty()) {
                seedInitialCases()
            }
        }
    }

    fun setCustomApiKey(key: String) {
        _customApiKey.value = key
    }

    fun updateSearchQuery(query: String) {
        _searchQuery.value = query
        viewModelScope.launch {
            if (query.isBlank()) {
                loadCases()
            } else {
                _patientCases.value = dao.searchCases(query)
            }
        }
    }

    fun selectTab(tab: String) {
        _selectedTab.value = tab
        viewModelScope.launch {
            loadCases()
        }
    }

    private suspend fun loadCases() {
        val currentTab = _selectedTab.value
        val list = when (currentTab) {
            "victim" -> dao.getCasesByCategory("victim")
            "manipulator" -> dao.getCasesByCategory("manipulator")
            else -> dao.getAllCases()
        }
        _patientCases.value = list
    }

    fun deleteCase(patientCase: PatientCase) {
        viewModelScope.launch {
            // Stop playback if active case is deleted
            if (_playbackState.value.activeCaseId == patientCase.id) {
                stopPlayback()
            }
            dao.deleteCase(patientCase)
            loadCases()
        }
    }

    fun updateCase(patientCase: PatientCase) {
        viewModelScope.launch {
            dao.updateCase(patientCase)
            loadCases()
        }
    }

    fun clearAllCases() {
        viewModelScope.launch {
            stopPlayback()
            dao.clearAll()
            _patientCases.value = emptyList()
        }
    }

    // Interactive playback engine representing the session audio transcripts
    fun startPlayback(caseId: Long, totalTurns: Int) {
        playbackJob?.cancel()
        _playbackState.update { 
            it.copy(isPlaying = true, activeCaseId = caseId, currentTurnIndex = if (it.activeCaseId == caseId) it.currentTurnIndex else 0) 
        }
        
        playbackJob = viewModelScope.launch {
            var currentIndex = _playbackState.value.currentTurnIndex
            if (currentIndex < 0 || currentIndex >= totalTurns) {
                currentIndex = 0
            }
            
            while (currentIndex < totalTurns && _playbackState.value.isPlaying) {
                _playbackState.update { it.copy(currentTurnIndex = currentIndex) }
                delay(_playbackState.value.playbackSpeedMs)
                currentIndex++
            }
            
            // Loop or reset when reached the end
            if (currentIndex >= totalTurns) {
                _playbackState.update { it.copy(isPlaying = false, currentTurnIndex = -1) }
            }
        }
    }

    fun pausePlayback() {
        playbackJob?.cancel()
        _playbackState.update { it.copy(isPlaying = false) }
    }

    fun togglePlayback(caseId: Long, totalTurns: Int) {
        val current = _playbackState.value
        if (current.activeCaseId == caseId && current.isPlaying) {
            pausePlayback()
        } else {
            startPlayback(caseId, totalTurns)
        }
    }

    fun stopPlayback() {
        playbackJob?.cancel()
        _playbackState.value = PlaybackState()
    }

    fun setPlaybackSpeed(multiplier: Float) {
        val baseMs = 3500L
        val newMs = (baseMs / multiplier).toLong()
        _playbackState.update { it.copy(playbackSpeedMs = newMs) }
        
        // Restart ticker if it was playing to apply new speed delay
        val current = _playbackState.value
        if (current.isPlaying && current.activeCaseId != null) {
            // Retrieve actual items length to prevent out-of-bounds
            val currentCase = _patientCases.value.find { it.id == current.activeCaseId }
            if (currentCase != null) {
                val db = DatabaseConverters()
                val turns = db.fromString(currentCase.dialogueJson)?.size ?: 0
                startPlayback(current.activeCaseId, turns)
            }
        }
    }

    // Trigger AI compilation / Gemini API model call and database persistence
    fun generateAndSaveCase(
        category: String, // "victim" or "manipulator"
        archetype: String,
        environment: String,
        customDetails: String,
        onComplete: () -> Unit
    ) {
        _generationState.value = UiState.Loading
        viewModelScope.launch {
            try {
                val response = GeminiClient.generatePsychologicalCase(
                    category = category,
                    archetype = archetype,
                    environment = environment,
                    customDetails = customDetails,
                    userApiKeyOverride = _customApiKey.value
                )

                // Convert dialogue structure to JSON using Moshi
                val converter = DatabaseConverters()
                val convertedTurns = response.dialogue.map { 
                    DialogueTurn(speaker = it.speaker, text = it.text, tone = it.tone) 
                }
                val dialogueJsonString = converter.listToString(convertedTurns)

                val newCase = PatientCase(
                    name = response.name,
                    age = response.age,
                    gender = response.gender,
                    category = response.category,
                    archetype = response.archetype,
                    clinicalDescription = response.clinicalDescription,
                    sessionTitle = response.sessionTitle,
                    dialogueJson = dialogueJsonString,
                    analysis = response.analysis,
                    recommendations = response.recommendations
                )

                dao.insertCase(newCase)
                loadCases()
                _generationState.value = UiState.Success("تم توليد دراسة الحالة النفسية بنجاح وحفظها في الأرشيف العيادي")
                onComplete()
            } catch (e: Exception) {
                _generationState.value = UiState.Error(e.message ?: "خطأ غير معروف في معالجة طلب الذكاء الاصطناعي")
            }
        }
    }

    fun resetGenerationState() {
        _generationState.value = UiState.Idle
    }

    private suspend fun seedInitialCases() {
        val converter = DatabaseConverters()

        val seedVictim = PatientCase(
            name = "ياسمين م. م.",
            age = 26,
            gender = "أنثى",
            category = "victim",
            archetype = "متلازمة الاعتمادية المزمنة الناتجة عن تلاعب عاطفي مستمر",
            clinicalDescription = "تظهر على المريضة ملامح تفتت الهوية الذاتية وفقدان تام للقدرة على اتخاذ القرار المستقل. تعيش في علاقة عاطفية مسمومة تستند إلى الغازلايتنج المستمر حيث أصبحت مرتهنة تماماً لرؤية شريكها المتسلط الذي يقنعها بضعفها العقلي والذاكراتي.",
            sessionTitle = "جلسة تفكيك الشعور بالذنب المفروض",
            dialogueJson = converter.listToString(listOf(
                DialogueTurn("المعالج", "ياسمين، دعينا نتحدث عن الحادث الأخير الذي دفعك للبكاء طيلة الليلة الماضية.", "نبرة هادئة وحث مريح"),
                DialogueTurn("المريض", "لقد نسيت شراء كتاب كان يريده لمعرضه.. غضب بشدة وقال إنني لا أهتم به أبداً وأن إهمالي هو سبب وضعه النفسي السيئ.. أعلم أنني غبية ومسؤولة تماماً عن جراحه.", "بصوت منخفض جداً متبوع برعشة خفيفة"),
                DialogueTurn("المعالج", "هل شراء كتاب يمثل فعلاً مسؤولية مطلقة عن استقراره العاطفي؟ أم أن هناك إسقاطاً يتم تحويله إليكِ؟", "نبرة موضوعية متفحصة"),
                DialogueTurn("المريض", "ولكن.. لولا وجودي لكان أفضل حالاً كما يقول. أخذ الهاتف وتفحص رسائلي القديمة ليخبرني أنه لا عجب أن كآبتي تدمر المحيطين.. ربما غضبه ردة فعل طبيعية لإهمالي.", "سرد مهزوز يبحث عن التماس العذر للمعتدي"),
                DialogueTurn("المعالج", "ياسمين.. مراقبة رسائلك وإقناعك بأنك تسببين كدمات نفسية هو أداة عزل ممنهجة. كيف تشعرين بالراحة عندما تخسرين حدود حياتكِ الشخصية؟", "نبرة داعمة لزعزعة التدمير الذاتي"),
                DialogueTurn("المريض", "أنا أحبه.. والخوف من هجرانه يدمرني. أشعر أنني لا شيء بدونه، ولذلك أوافق على شروطه دائماً حتى لو كانت تدمر كبريائي.", "بكاء صامت مع ضم الكفين"),
                DialogueTurn("المعالج", "التعافي يبدأ من هنا؛ الوعي بأن رضوخكِ التام لا يشتري سلاماً حقيقياً، بل يغذي سيطرة المتلاعب فقط.", "نبرة علاجية واثقة وبلسمة واضحة")
            )),
            analysis = "المريضة تقع تحت تأثير الـ 'Fawn Response' (استجابة الاسترضاء الدفاعية). تفضل تبني لوم الذات المطلق لتجنب التهديد الكامن بالنبذ أو الهجران من طرف معتدٍ نرجسي يمارس تفتيت الثقة في ذاكرتها وحقائقها المعيوشة لتثبيت السيطرة العقلية عليها.",
            recommendations = "1. التدرب الفوري على ممارسة 'عدم التبرير الشخصي' للطرف المعتدي (تطبيق مهارة حجر الجير الرمادي).\n2. كتابة المذكرات الصارمة واليوميات لتوثيق الواقع الذاتي المستقل دون الخضوع للتحديث المظلم للنرجسي.\n3. تفعيل جلسات العلاج السلوكي المعرفي لاستعادة وتضخيم الأنا المدمرة."
        )

        val seedManipulator = PatientCase(
            name = "كريم ر. أ.",
            age = 43,
            gender = "ذكر",
            category = "manipulator",
            archetype = "تلاعب سيكوباتي نخبوي وتغطية نرجسية خبيثة",
            clinicalDescription = "يملك المريض كاريزما استثنائية وجاذبية لغوية ساحرة يستخدمها ببراعة للتنصل من شروط المسؤولية في بيئة عمله ومنزله. ينظر إلى البشر كقطع شطرنج يوجههم عبر نسج شبكة من الأكاذيب الملتفة وتصدير إحساس قاتل بالتقصير الشخصي لكل من يحاول تحدي كماله المفتعل.",
            sessionTitle = "جلسة المظلومية العكسية والإسقاط العقلاني",
            dialogueJson = converter.listToString(listOf(
                DialogueTurn("المعالج", "سيد كريم، شريكتك وزملاؤك في العمل يجمعون على أن أسلوب إدارتك للحوار يشبه الاستجواب التدميري للثوابت الشخصية لديهم.", "نبرة تفرس وملاحظة يقظة"),
                DialogueTurn("المريض", "طبيعي جداً يا دكتور! الضعاف والكسالى عندما يواجهون عبقرياً ومنهجياً مثلي يبحثون عن مبررات لكسلهم. أنا أدفعهم للكمال وهم يطلقون على السعي للتميز غسيل دماغ.. لولا حنكتي لإفلاس الجميع!", "ابتسامة ناصعة واثقة ونظرات قوية خارقة"),
                DialogueTurn("المعالج", "ماذا عن واقعة حظر المكالمات لأسبوع والعودة بالتظاهر بالمرض لتأديب شريكتك بعد نقاش بسيط؟", "نبرة مسترسلة للتحقق من أساليب العقاب الصامت"),
                DialogueTurn("المريض", "لقد كانت تصرخ مثل المجنونة! ألا يعاقب الطبيب مريضه بالدواء المر؟ الصمت العقابي أداة حكيمة لتدريب عقلها المندفع حتى تتعلم ضبط النفس.. لقد قمت بهذا بدافع مصلحتها البحتة!", "نبرة تبرير عقلاني بارد ومقنع بنبرة هادئة"),
                DialogueTurn("المعالج", "هل تشعر بالمتعة عندما ترى من حولك حائرين يتوسلون عطفك واستماعك لتصحيح وضع لم يسيئوا فيه من الأساس؟", "نبرة ثاقبة مواجهة ومثبتة"),
                DialogueTurn("المريض", "بصراحة؟ أنا لا أستشعر متعة، بل أشعر بقيمتي الفائقة كقائد وقوة توجج النظام والواقع. من لا يحميه غبائي هو فاشل بالضرورة. أتعرف؟ أشفق على عجزهم العاطفي جداً.", "تعديل وقفته بزهو وكبرياء شديد"),
                DialogueTurn("المعالج", "تجنبك الكامل لملامسة أي شعور حقيقي بالذنب أو الشراكة الإنسانية المتكافئة هو الجدار الدفاعي الحامي لخواء وجداني عميق.", "نبرة عيادية كاشفة ووقورة")
            )),
            analysis = "المريض يستعمل آليات دفاعية هجومية متمثلة في العقلنة الملتوية والابتزاز النفسي العالي والتظاهر بالمظلومية (Reversing Victim and Offender - DARVO). يغيب عنه أي اتساق كلي للتعاطف مع الاحتياجات الإنسانية للشركاء ويعتبر تدمير معنوياتهم عملاً أخلاقياً تربوياً ممتازاً.",
            recommendations = "1. صياغة عقود تواصل كتابية صارمة مع المريض لردع السلوكيات العقابية الصامتة.\n2. التوجيه نحو تطبيق العلاج النفسي المخطط لمناطق الحرمان النفسي الطفولية.\n3. الامتناع التام عن الاندماج العاطفي مع أطروحاته الكاريزمية والاعتماد الكلي على المؤشرات السلوكية المشاهدة."
        )

        dao.insertCase(seedVictim)
        dao.insertCase(seedManipulator)
        loadCases()
    }
}
