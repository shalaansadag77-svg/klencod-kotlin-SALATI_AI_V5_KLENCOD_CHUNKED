package com.salatiai.core.safety

import android.content.Context
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json

@Serializable
private data class KbEntry(
    val id: String = "",
    val keywords: List<String> = emptyList(),
    val title: String = "",
    val answer: String = "",
    val sourceNote: String = ""
)

@Serializable
private data class SurahEntry(
    val number: Int = 0,
    val arabicName: String = "",
    val revelationType: String = "",
    val ayahCount: Int = 0,
    val juzStart: Int = 0
)

@Serializable
private data class AsmaEntry(
    val number: Int = 0,
    val arabicName: String = "",
    val meaningArabic: String = ""
)

data class VerifiedReference(
    val title: String,
    val excerpt: String,
    val source: String
)

data class VerificationReport(
    val references: List<VerifiedReference>,
    val isFatwaSensitive: Boolean,
    val advisory: String
)

/**
 * Strictly separates verified local Islamic sources from neural Transformer outputs.
 * Never falsely certifies neural text as authenticated scripture or fatwa.
 */
class IslamicVerificationLayer(context: Context) {
    private val json = Json { ignoreUnknownKeys = true }
    private val kb: List<KbEntry> = loadAsset(context, "verified_kb/salati_ai_kb.json")
    private val surahs: List<SurahEntry> = loadAsset(context, "verified_kb/quran_surahs.json")
    private val asma: List<AsmaEntry> = loadAsset(context, "verified_kb/asma_ul_husna.json")

    private inline fun <reified T> loadAsset(context: Context, path: String): List<T> = runCatching {
        val raw = context.assets.open(path).bufferedReader(Charsets.UTF_8).use { it.readText() }
        json.decodeFromString<List<T>>(raw)
    }.getOrDefault(emptyList())

    private fun normalizeArabic(text: String): String = text
        .replace(Regex("[\u064B-\u065F\u0670]"), "")
        .replace('أ', 'ا').replace('إ', 'ا').replace('آ', 'ا')
        .replace('ة', 'ه').replace('ى', 'ي')
        .trim()

    fun verify(query: String): VerificationReport {
        val q = normalizeArabic(query)
        val refs = ArrayList<VerifiedReference>()

        for (item in kb) {
            if (item.keywords.any { kw -> kw.isNotBlank() && q.contains(normalizeArabic(kw)) }) {
                refs.add(VerifiedReference(item.title, item.answer.take(260), item.sourceNote.ifBlank { "مرجع محلي موثّق" }))
            }
        }
        if (q.contains("سوره")) {
            surahs.firstOrNull { it.arabicName.isNotBlank() && q.contains(normalizeArabic(it.arabicName)) }?.let { s ->
                refs.add(
                    VerifiedReference(
                        "سورة ${s.arabicName}",
                        "السورة رقم ${s.number} (${s.revelationType})، عدد آياتها ${s.ayahCount} آية، وتبدأ في الجزء ${s.juzStart}.",
                        "فهرس سور القرآن الكريم الموثّق"
                    )
                )
            }
        }
        if (q.contains("اسم الله") || q.contains("أسماء الله")) {
            asma.firstOrNull { it.arabicName.length >= 3 && q.contains(normalizeArabic(it.arabicName)) }?.let { a ->
                refs.add(VerifiedReference("اسم الله الحسنى: ${a.arabicName}", a.meaningArabic, "دليل أسماء الله الحسنى الموثّق"))
            }
        }

        val sensitive = listOf("حكم", "فتوى", "حلال", "حرام", "طلاق", "ميراث", "خلافية").any { q.contains(it) }
        val advisory = if (sensitive) {
            "تنبيه شرعي: النص المولّد أعلاه ناتج عن النموذج العصبي البحثي وليس فتوى معتمدة؛ يرجى مراجعة أهل العلم."
        } else {
            "ملاحظة: يفصل التطبيق بين الاستدلال العصبي البحثي وبين المراجع الإسلامية المحلية الموثّقة."
        }
        return VerificationReport(refs, sensitive, advisory)
    }
}
