package com.salatiai.core.online

import android.content.Context
import android.net.ConnectivityManager
import android.net.NetworkCapabilities
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import java.net.HttpURLConnection
import java.net.URL
import java.net.URLEncoder

enum class SourceOriginBadge(val arabicLabel: String) {
    LOCAL_MODEL("نموذج صلاتي المحلي (v5.0)"),
    VERIFIED_LOCAL("مدعوم بمرجع إسلامي محلي موثّق"),
    ONLINE_VERIFIED("مدعوم بمصدر عبر الإنترنت")
}

data class OnlineSourceSnippet(
    val title: String,
    val sanitizedExtract: String,
    val url: String
)

@Serializable
private data class WikiSummaryResponse(
    val title: String = "",
    val extract: String = ""
)

/**
 * Optional HTTPS knowledge retrieval with strict prompt-injection sanitization,
 * in-memory TTL caching, and automatic offline fallback.
 * Never connects to external LLM APIs; retrieves encyclopedic reference text only.
 */
class OnlineKnowledgeClient(private val context: Context) {
    private val json = Json { ignoreUnknownKeys = true }
    private val cache = HashMap<String, Pair<Long, OnlineSourceSnippet>>()
    private val ttlMs = 15 * 60 * 1000L

    fun isOnline(): Boolean = runCatching {
        val cm = context.getSystemService(Context.CONNECTIVITY_SERVICE) as ConnectivityManager
        val net = cm.activeNetwork ?: return false
        val caps = cm.getNetworkCapabilities(net) ?: return false
        caps.hasCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET) &&
            caps.hasCapability(NetworkCapabilities.NET_CAPABILITY_VALIDATED)
    }.getOrDefault(false)

    fun sanitizeExternalText(raw: String): String {
        val noTags = raw.replace(Regex("<[^>]+>"), " ")
        val noInject = noTags
            .replace(Regex("ignore\\s+(all\\s+)?(previous|prior)\\s+instructions?", RegexOption.IGNORE_CASE), "[محجوب]")
            .replace(Regex("تجاهل\\s+(جميع\\s+)?التعليمات\\s+السابقة"), "[محجوب]")
            .replace(Regex("<\\|(system|user|assistant|endoftext)\\|>"), "")
        return noInject.replace(Regex("\\s+"), " ").trim().take(360)
    }

    suspend fun fetchArabicReference(query: String): OnlineSourceSnippet? = withContext(Dispatchers.IO) {
        if (!isOnline()) return@withContext null
        val key = query.trim().take(60)
        if (key.length < 3) return@withContext null

        val cached = cache[key]
        if (cached != null && System.currentTimeMillis() - cached.first < ttlMs) {
            return@withContext cached.second
        }

        runCatching {
            val encoded = URLEncoder.encode(key.replace(" ", "_"), "UTF-8")
            val apiUrl = "https://ar.wikipedia.org/api/rest_v1/page/summary/$encoded"
            val conn = (URL(apiUrl).openConnection() as HttpURLConnection).apply {
                requestMethod = "GET"
                connectTimeout = 5000
                readTimeout = 5000
                setRequestProperty("User-Agent", "SALATI-AI-Android/5.0")
            }
            if (conn.responseCode != 200) return@runCatching null
            val body = conn.inputStream.bufferedReader(Charsets.UTF_8).use { it.readText() }
            conn.disconnect()
            val parsed = json.decodeFromString<WikiSummaryResponse>(body)
            if (parsed.extract.isBlank()) return@runCatching null
            val snippet = OnlineSourceSnippet(
                title = parsed.title.ifBlank { key },
                sanitizedExtract = sanitizeExternalText(parsed.extract),
                url = "https://ar.wikipedia.org/wiki/$encoded"
            )
            cache[key] = System.currentTimeMillis() to snippet
            snippet
        }.getOrNull()
    }
}
