package com.example.data.api

import com.example.BuildConfig
import com.squareup.moshi.Moshi
import com.squareup.moshi.kotlin.reflect.KotlinJsonAdapterFactory
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.logging.HttpLoggingInterceptor
import retrofit2.Retrofit
import retrofit2.converter.moshi.MoshiConverterFactory
import retrofit2.http.Body
import retrofit2.http.POST
import retrofit2.http.Query
import java.util.concurrent.TimeUnit

interface GeminiApiService {
    @POST("v1beta/models/gemini-3.5-flash:generateContent")
    suspend fun generateContent(
        @Query("key") apiKey: String,
        @Body request: GenerateContentRequest
    ): GenerateContentResponse
}

object GeminiClient {
    private const val BASE_URL = "https://generativelanguage.googleapis.com/"

    private val moshi = Moshi.Builder()
        .addLast(KotlinJsonAdapterFactory())
        .build()

    private val okHttpClient = OkHttpClient.Builder()
        .connectTimeout(60, TimeUnit.SECONDS)
        .readTimeout(60, TimeUnit.SECONDS)
        .writeTimeout(60, TimeUnit.SECONDS)
        .addInterceptor(HttpLoggingInterceptor().apply {
            level = HttpLoggingInterceptor.Level.BODY
        })
        .build()

    private val retrofit = Retrofit.Builder()
        .baseUrl(BASE_URL)
        .client(okHttpClient)
        .addConverterFactory(MoshiConverterFactory.create(moshi))
        .build()

    val service: GeminiApiService = retrofit.create(GeminiApiService::class.java)

    // Helper to extract clean content from FictionalPatientResponse
    fun getMoshi(): Moshi = moshi

    suspend fun generatePsychologicalCase(
        category: String, // "victim" or "manipulator"
        archetype: String, // Specific personality pattern
        environment: String, // workplace, family, etc.
        customDetails: String = "",
        userApiKeyOverride: String? = null
    ): FictionalPatientResponse {
        val apiKey = if (!userApiKeyOverride.isNullOrBlank()) {
            userApiKeyOverride
        } else {
            BuildConfig.GEMINI_API_KEY
        }

        // Check if API key is blank or placeholder
        if (apiKey.isBlank() || apiKey == "MY_GEMINI_API_KEY" || apiKey == "GEMINI_API_KEY") {
            // Emulate delay and return a high-quality local mock
            kotlinx.coroutines.delay(2000)
            return getLocalMockCase(category, archetype, environment)
        }

        val categoryArabic = if (category == "victim") "ضحية كبش فداء أو متعاطف" else "شخصية متلاعبة وسامة"

        val prompt = """
            أنت طبيب نفسي وأخصائي تحليل سلوك جنائي ونفسي سريري.
            أريد منك توليد دراسة حالة مفصلة وجذابة للغاية لمريض نفسي أو حالة نفسية تقع تحت تصنيف: "$categoryArabic".
            السمة الشخصية المحددة هي: "$archetype".
            بيئة أو سياق التفاعل السام: "$environment".
            تفاصيل إضافية: "$customDetails".

            يجب أن ترجع النتيجة كصيغة JSON مطابقة تماماً للمواصفات التالية:
            {
              "name": "اسم مستعار عربي ثلاثي أو مدمج (مثل: ي. م. أو رانيا ك.) لسرية المريض",
              "age": العمر بين 18 و 65 سنة,
              "gender": "الجنس (ذكر أو أنثى)",
              "category": "$category",
              "archetype": "عنوان دقيق للاعتلال السلوكي أو حالة التعافي باللغة العربية بأسلوب علمي جذاب",
              "clinicalDescription": "تقرير تشخيصي طبي نفسي نثري عميق يصف الاضطراب والصراع المستمر مع هذه الحالة (بين 3 و 5 أسطر)",
              "sessionTitle": "عنوان الجلسة العلاجية التي تم تسجيلها (مثل: مواجهة الغازلايتنج، صراع كسر القيود، استعراض المظلومية)",
              "dialogue": [
                 {
                   "speaker": "المعالج",
                   "text": "الافتتاحية أو التساؤل السلوكي الممتاز من المعالج بلهجة مهنية محايدة وثاقبة",
                   "tone": "نبرة هادئة وملاحظة متيقظة"
                 },
                 {
                   "speaker": "المريض",
                   "text": "إجابة المريض التي تعكس حالته تماماً (سواء الضحية المتأثرة بفقدان الثقة، أو المتلاعب الذي يحور المحادثة ويمارس الإسقاط والابتزاز العاطفي)",
                   "tone": "متردد بألم أو واثق بمراوغة"
                 },
                 ... (توليد حوار طويل ومميز لا يقل عن 8 إلى 10 تبادلات حوارية عميقة تكشف آليات الدفاع السيكولوجية والتلميحات اللفظية الدقيقة)
              ],
              "analysis": "تحليل سريري مفصل بأسلوب علمي يكشف الآليات النفسية المستخدمة في الجلسة (إقناع، غسيل دماغ، إسقاط، تشويه معرفي، لعب دور الضحية، إلخ) - لا يقل عن 4 أسطر",
              "recommendations": "خطة علاج عيادي وتوصيات حاسمة للتصدي للوضع أو التعافي من الأثر السام متوافقة مع هذه الحالة"
            }

            ملاحظة هامة جداً: تأكد من أن الحوار مكتوب باللغة العربية الفصحى أو بلهجة مفهومة سريرية تكشف بشكل دراماتيكي تفاصيل التلاعب أو الألم.
            اجعل الحوار يكشف النمط اللفظي الدقيق؛ إذا كان متلاعباً اجعل الحوار يعرض كيف يتجنب المسؤولية ويلقي باللوم، وتفوقه اللفظي المميز. وإذا كان ضحية اجعل الحوار يعرض الشك الذاتي، الخوف، ومحاولة إرضاء الطرف الآخر.
        """.trimIndent()

        val request = GenerateContentRequest(
            contents = listOf(Content(parts = listOf(Part(text = prompt)))),
            generationConfig = GenerationConfig(
                responseMimeType = "application/json",
                temperature = 0.85f
            ),
            systemInstruction = Content(
                parts = listOf(Part(text = "أنت بروفيسور خبير في علم النفس السريري وتحليل الأنماط التفاعلية السامة في العلاقات الكوديبندنت والسيوشيوباثية."))
            )
        )

        val response = service.generateContent(apiKey, request)
        val textResponse = response.candidates?.firstOrNull()?.content?.parts?.firstOrNull()?.text
            ?: throw Exception("Empty response from AI")

        // Clean JSON string if wrapped in markdown codeblocks
        val cleanJson = cleanMarkdownJson(textResponse)

        val adapter = moshi.adapter(FictionalPatientResponse::class.java)
        return adapter.fromJson(cleanJson) ?: throw Exception("Failed to parse AI psychological model output")
    }

    private fun cleanMarkdownJson(responseString: String): String {
        var clean = responseString.trim()
        if (clean.startsWith("```json")) {
            clean = clean.removePrefix("```json")
        } else if (clean.startsWith("```")) {
            clean = clean.removePrefix("```")
        }
        if (clean.endsWith("```")) {
            clean = clean.removeSuffix("```")
        }
        return clean.trim()
    }

    // High quality offline fallback seeds in case API key is missing
    private fun getLocalMockCase(category: String, archetype: String, environment: String): FictionalPatientResponse {
        val name = if (category == "victim") "سامية ع." else "خالد ر."
        val age = if (category == "victim") 29 else 38
        val gender = if (category == "victim") "أنثى" else "ذكر"
        
        if (category == "victim") {
            return FictionalPatientResponse(
                name = name,
                age = age,
                gender = gender,
                category = "victim",
                archetype = archetype.ifBlank { "ضحية غازلايتنج مفرطة في لوم الذات" },
                clinicalDescription = "تظهر على المريضة أعراض متلازمة الاعتلال بعد العلاقة السامة في بيئة $environment. تعاني من تفتت كامل للثقة بالذات، وتكرر جمل اللاتصديق الشخصي والتشكيك في ذاكرتها الخاصة نتيجة التعرض لإسقاطات طويلة المدى.",
                sessionTitle = "جلسة ترميم الثقة واستعادة الواقع الشخصي",
                dialogue = listOf(
                    MoshiDialogueTurn("المعالج", "كيف كانت ردة فعلكِ عندما ألقى باللوم عليكِ بخصوص فشل المشروع المشترك؟", "نبرة مستمعة وهادئة"),
                    MoshiDialogueTurn("المريض", "في البداية، قلت لنفسي ربما أنا من غفل عن التفاصيل.. لم أنم ليلتها وأنا أعيد ترتيب رسائل البريد للتأكد من خطئي.", "صوت خافت ومهزوز"),
                    MoshiDialogueTurn("المعالج", "وهل وجدتِ خطأً بالفعل بعد فحصكِ المجهد للرسائل؟", "نبرة استقصائية آمنة"),
                    MoshiDialogueTurn("المريض", "لا.. كل شيء كان مسجلاً بالدليل. لكن المشكلة أن غضبه الشديد ومظهره الواثق يشعرني دائماً أنني المذنبة، حتى لو كانت الأرقام في صالحي.. أشعر أنني أفقد صوابي تماماً.", "تنهيدة طويلة مع بكاء صامت"),
                    MoshiDialogueTurn("المعالج", "هذا هو التكتيك الكلاسيكي لخلخلة الواقع (الغازلايتنج). المذنب الحقيقي يستخدم الغضب كدرع لشل قدرتكِ التحليلية.", "نبرة تضامنية حازمة للتمكين والتوعية"),
                    MoshiDialogueTurn("المريض", "هل تظن ذلك حقاً؟ أم أنني مريضة بالحساسية المفرطة كما ينعتني دائماً؟ أحتاج فقط أن أصلح الأمور كي نعود بسلام.", "توسل ورغبة بالإرضاء لتجنب النبذ"),
                    MoshiDialogueTurn("المعالج", "الحساسية المفرطة ليست مصدراً لتشويه الحقائق الموثقة ياسمين. الرغبة في إصلاح المشكلة على حساب ذاتكِ هو الدفاع الاعتمادي الذي يسعى لاستغلاله.", "نبرة توجيهية داعمة")
                ),
                analysis = "توضح هذه الجلسة نمط الاعتمادية المرضية والرضوخ الدفاعي (Fawn Response) لإنهاء حالة الاضطراب والتهديد بالنبذ. المريضة مستعدة لتبني لوم الذات وتصديق رواية كاذبة ومؤلمة فقط لتأمين استقرار عاطفي مؤقت.",
                recommendations = "1. التدريب على الحدود الصارمة وتقليل التواصل مع الطرف المتلاعب.\n2. استخدام مذكرة وقائع ورقية لتسجيل الحقائق اليومية فور حدوثها لتثبيت الذاكرة ضد الغازلايتنج.\n3. بدء جلسات استرجاع الهوية المستقلة والإنكار التام للاتصال بالذنب المزيف."
            )
        } else {
            return FictionalPatientResponse(
                name = name,
                age = age,
                gender = gender,
                category = "manipulator",
                archetype = archetype.ifBlank { "نرجسي خبيث نخبوي ذو واجهة ساحرة" },
                clinicalDescription = "يُظهر المريض سلوكيات متعالية مغلفة بذكاء اجتماعي فائق في بيئة $environment. يرفض الاعتراف بأي نقص ويصم شركاءه بالفشل الذهني والعاطفي. يمارس التلاعب بالإسقاط والابتزاز النفسي الملتوي كدرع نرجسي أساسي.",
                sessionTitle = "جلسة تفكيك الدفاع النرجسي ومقاومة العلاج",
                dialogue = listOf(
                    MoshiDialogueTurn("المعالج", "سيد خالد، حدثني عن سبب امتعاضك من فكرة مراجعة أسلوب تواصلك مع موظفيك؟", "نبرة محايدة مراقبة"),
                    MoshiDialogueTurn("المريض", "امتعاض؟ أنا لست ممتعضاً، أنا فقط أشعر بالملل من السخافة. موظفيّ هم بلهاء عديمو الهمة يحتاجون لأمر حازم، أنا فقط أرتب فوضاهم وهم يصفون هذا بـ 'القسوة'!", "ابتسامة واثقة هازئة ونظرة نخرطة"),
                    MoshiDialogueTurn("المعالج", "لكن الشكاوى تتحدث عن تقليل ممنهج لتقديرهم الشخصي وتكليفهم بمهام مستحيلة بهدف إظهار تقصيرهم.", "نبرة هادئة غير مواجهة لئلا يهرب دفاعياً"),
                    MoshiDialogueTurn("المريض", "الضعفاء يخترعون دائماً مسميات لإخفاقاتهم.. أنا الملهم هنا، أنا من أسس هذا المكان من الصفر، لولاي لما وجدوا قوت يومهم! هم يستغلون طيبة قلبي ويحاولون تحجيمي.", "نبرة استعراضية عالية مليئة بالاستحقاق"),
                    MoshiDialogueTurn("المعالج", "هل تشعر بحاجة مستمرة لأن تثبت تفوقك عليهم حتى لو تسبب ذلك في كسر روحهم المعنوية؟", "نبرة ثاقبة نقدية بلطف"),
                    MoshiDialogueTurn("المريض", "أنا لست بحاجة لإثبات شيء، هذه حقيقة معطاة كالشمس. غباء الآخرين ليس مسؤوليتي ووجودي بالقرب من أشخاص ذوي وتيرة بطيئة يعطل طاقتي الكبيرة.", "تعديل المظهر بلامبالاة واستعلاء دافع"),
                    MoshiDialogueTurn("المعالج", "تجنب الحديث عن مشاعر الضعف الداخلي والتركيز على غباء الآخرين هو واجهتك الحمائية خالد. ما الذي نخشاه لو قبلنا بفكرة مساواة الآخرين لك بالحق الإنساني؟", "نبرة هادئة تكشف الفراغ الداخلي")
                ),
                analysis = "المريض يستعمل آلية الإسقاط العكسي والتقليل الممنهج من الآخرين للحفاظ على التضخم الذاتي الهش (NARCISSISTIC GRANDIOSITY). تظهر الجلسة استحالة شبه تامة لتحمل المسؤولية الشخصية والتهرب المستمر عبر هجاء المحيطين.",
                recommendations = "1. محاولة تحجيم الابتزاز السلوكي بوضع ضوابط تنظيمية من قِبل إدارة الموارد البشرية.\n2. تجنب الاندماج في النقاشات الفلسفية وتوجيه المريض لتقييم سلوكه بالأرقام المحايدة والنتائج فقط.\n3. التركيز على جلسات التعاطف السلوكي وتفكيك جدار النخبوية الدفاعي."
            )
        }
    }
}
