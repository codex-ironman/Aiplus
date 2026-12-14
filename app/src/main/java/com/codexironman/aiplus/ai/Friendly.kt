package com.codexironman.aiplus.ai

import com.codexironman.aiplus.core.ApiException
import java.net.ConnectException
import java.net.SocketTimeoutException
import java.net.UnknownHostException

/** Turns raw API errors into short, clear Hinglish advice (raw text is kept as "details"). */
object Friendly {

    fun explain(e: Throwable): Pair<String, String> {
        val raw = e.message ?: e.toString()
        val friendly = when (e) {
            is UnknownHostException, is ConnectException -> "Internet nahi hai ya server tak nahi pahunch pa rahe."
            is SocketTimeoutException -> "Server ne time par jawab nahi diya. Dobara try karo."
            else -> text(raw, (e as? ApiException)?.code ?: 0)
        }
        return friendly to raw
    }

    fun text(raw: String, code: Int = 0): String {
        val low = raw.lowercase()
        val c = if (code != 0) code else Regex("http (\\d{3})").find(low)?.groupValues?.get(1)?.toIntOrNull() ?: 0
        return when {
            "limit: 0" in low || "free_tier" in low ->
                "Ye model aapki free key par nahi chalta (paid model hai). Upar se 'Flash' jaisa free model chuno, ya Google AI Studio mein billing on karo."
            "<html" in low || "<!doctype" in low ->
                "Base URL galat lag raha hai (API ki jagah website ka page aaya). Settings mein URL check karo."
            "api key not valid" in low || "api_key_invalid" in low || "invalid api key" in low ||
                "incorrect api key" in low || "invalid x-api-key" in low || c == 401 ->
                "API key galat hai ya expire ho gayi. Settings mein key dobara paste karo."
            "location is not supported" in low || "user location" in low || "unsupported_country" in low ->
                "Ye model aapke region/network se allowed nahi hai."
            "service_disabled" in low || ("has not been used" in low && "api" in low) ->
                "Is key ke Google project mein Gemini API enable nahi hai."
            c == 402 || "insufficient" in low || "credit balance" in low || "no credits" in low ->
                "Account mein balance/credit nahi hai."
            c == 429 || "resource_exhausted" in low || "quota" in low || "rate limit" in low ->
                "Limit khatam ho gayi (quota). Thodi der baad try karo ya doosra model chuno."
            "safety" in low || "blocked" in low || "moderation" in low ->
                "Safety filter ne rok diya. Prompt thoda badal ke try karo."
            c == 404 || "not found" in low || "is not supported for" in low || "does not exist" in low ->
                "Ye model ya endpoint nahi mila (shayad band ho gaya). Doosra model chuno."
            c == 403 || "permission" in low ->
                "Is key ko is model ki permission nahi hai."
            c in 500..599 || "overloaded" in low || "unavailable" in low ->
                "Provider ka server busy/down hai. Thodi der baad try karo."
            "empty" in low || "khaali" in low -> "Model ne khaali jawab diya. Dobara try karo ya doosra model chuno."
            else -> "Kuch gadbad hui. Details dekho."
        }
    }

    /** Errors where picking another model is the fix. */
    fun isModelProblem(raw: String): Boolean {
        val low = raw.lowercase()
        return "limit: 0" in low || "free_tier" in low || "not found" in low || "http 404" in low || "quota" in low
    }
}
