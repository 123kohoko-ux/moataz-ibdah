package com.example.data.api

import com.squareup.moshi.Json
import com.squareup.moshi.JsonClass

@JsonClass(generateAdapter = true)
data class GenerateContentRequest(
    @Json(name = "contents") val contents: List<Content>,
    @Json(name = "generationConfig") val generationConfig: GenerationConfig? = null,
    @Json(name = "systemInstruction") val systemInstruction: Content? = null
)

@JsonClass(generateAdapter = true)
data class Content(
    @Json(name = "parts") val parts: List<Part>
)

@JsonClass(generateAdapter = true)
data class Part(
    @Json(name = "text") val text: String
)

@JsonClass(generateAdapter = true)
data class GenerationConfig(
    @Json(name = "responseMimeType") val responseMimeType: String? = "application/json",
    @Json(name = "temperature") val temperature: Float? = 0.8f
)

@JsonClass(generateAdapter = true)
data class GenerateContentResponse(
    @Json(name = "candidates") val candidates: List<Candidate>?
)

@JsonClass(generateAdapter = true)
data class Candidate(
    @Json(name = "content") val content: Content?
)

// Response structure from Gemini detailing the patient profile
@JsonClass(generateAdapter = true)
data class FictionalPatientResponse(
    @Json(name = "name") val name: String,
    @Json(name = "age") val age: Int,
    @Json(name = "gender") val gender: String,
    @Json(name = "category") val category: String, // "victim" (ضحية) or "manipulator" (متلاعب)
    @Json(name = "archetype") val archetype: String, // Dynamic clinical label
    @Json(name = "clinicalDescription") val clinicalDescription: String,
    @Json(name = "sessionTitle") val sessionTitle: String,
    @Json(name = "dialogue") val dialogue: List<MoshiDialogueTurn>,
    @Json(name = "analysis") val analysis: String,
    @Json(name = "recommendations") val recommendations: String
)

@JsonClass(generateAdapter = true)
data class MoshiDialogueTurn(
    @Json(name = "speaker") val speaker: String, // "المعالج" or "المريض"
    @Json(name = "text") val text: String,
    @Json(name = "tone") val tone: String? = null
)
