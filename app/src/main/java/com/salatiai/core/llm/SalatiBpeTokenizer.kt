package com.salatiai.core.llm

import android.content.Context
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import java.io.ByteArrayOutputStream

@Serializable
private data class TokenizerPayload(
    val version: String = "1.0",
    val type: String = "salati_byte_bpe",
    val vocab_size: Int = 0,
    val special_tokens: List<String> = emptyList(),
    val vocab: Map<String, Int> = emptyMap(),
    val merges: List<List<String>> = emptyList()
)

/**
 * Loads and runs the exact Byte-Level Arabic BPE Tokenizer trained from scratch in Python.
 * Zero external dependencies, zero pretrained vocabularies.
 */
class SalatiBpeTokenizer private constructor(
    private val specialTokens: List<String>,
    private val tokenToId: Map<String, Int>,
    private val idToToken: Map<Int, String>,
    private val mergeRanks: Map<Pair<String, String>, Int>
) {
    val vocabSize: Int get() = tokenToId.size
    val padId: Int get() = tokenToId["<|pad|>"] ?: 0
    val bosId: Int get() = tokenToId["<|bos|>"] ?: 1
    val eosId: Int get() = tokenToId["<|endoftext|>"] ?: 3
    private val unkId: Int get() = tokenToId["<|unk|>"] ?: 7
    private val specialSet: Set<String> = specialTokens.toSet()

    fun encode(text: String): IntArray {
        val ids = ArrayList<Int>(text.length)
        for ((isSpecial, seg) in splitWithSpecials(text)) {
            if (isSpecial) {
                ids.add(tokenToId[seg] ?: unkId)
            } else {
                val cur = StringBuilder()
                for (ch in seg) {
                    if ((ch == ' ' || ch == '\n') && cur.isNotEmpty()) {
                        encodeChunk(cur.toString(), ids)
                        cur.clear()
                        cur.append(ch)
                    } else {
                        cur.append(ch)
                    }
                }
                if (cur.isNotEmpty()) {
                    encodeChunk(cur.toString(), ids)
                }
            }
        }
        return ids.toIntArray()
    }

    fun decode(ids: List<Int>, skipSpecialTokens: Boolean = true): String {
        val byteBuf = ByteArrayOutputStream()
        val sb = StringBuilder()
        for (tid in ids) {
            val tok = idToToken[tid] ?: continue
            if (tok in specialSet) {
                if (byteBuf.size() > 0) {
                    sb.append(byteBuf.toString(Charsets.UTF_8.name()))
                    byteBuf.reset()
                }
                if (!skipSpecialTokens) sb.append(tok)
            } else {
                val parts = tok.split("_")
                for (p in parts) {
                    if (p.length == 3 && p[0] == 'b') {
                        val b = p.substring(1).toIntOrNull(16)
                        if (b != null) byteBuf.write(b)
                    }
                }
            }
        }
        if (byteBuf.size() > 0) {
            sb.append(byteBuf.toString(Charsets.UTF_8.name()))
        }
        return sb.toString()
    }

    private fun splitWithSpecials(text: String): List<Pair<Boolean, String>> {
        val result = ArrayList<Pair<Boolean, String>>()
        var i = 0
        val n = text.length
        val buf = StringBuilder()
        while (i < n) {
            var matched: String? = null
            for (sp in specialTokens) {
                if (text.startsWith(sp, i)) {
                    matched = sp
                    break
                }
            }
            if (matched != null) {
                if (buf.isNotEmpty()) {
                    result.add(false to buf.toString())
                    buf.clear()
                }
                result.add(true to matched)
                i += matched.length
            } else {
                buf.append(text[i])
                i++
            }
        }
        if (buf.isNotEmpty()) result.add(false to buf.toString())
        return result
    }

    private fun encodeChunk(chunk: String, out: MutableList<Int>) {
        val bytes = chunk.toByteArray(Charsets.UTF_8)
        var syms = ArrayList<String>(bytes.size)
        for (b in bytes) {
            val v = b.toInt() and 0xFF
            val hex = "0123456789abcdef"
            syms.add("b${hex[v ushr 4]}${hex[v and 0x0F]}")
        }
        while (syms.size >= 2) {
            var bestRank = Int.MAX_VALUE
            var bestPos = -1
            for (i in 0 until syms.size - 1) {
                val r = mergeRanks[syms[i] to syms[i + 1]]
                if (r != null && r < bestRank) {
                    bestRank = r
                    bestPos = i
                }
            }
            if (bestPos == -1) break
            val merged = syms[bestPos] + "_" + syms[bestPos + 1]
            val next = ArrayList<String>(syms.size - 1)
            for (i in 0 until bestPos) next.add(syms[i])
            next.add(merged)
            for (i in bestPos + 2 until syms.size) next.add(syms[i])
            syms = next
        }
        for (s in syms) {
            out.add(tokenToId[s] ?: unkId)
        }
    }

    companion object {
        private val json = Json { ignoreUnknownKeys = true }

        fun loadFromAssets(context: Context, assetPath: String = "model/tokenizer.json"): SalatiBpeTokenizer {
            val raw = context.assets.open(assetPath).bufferedReader(Charsets.UTF_8).use { it.readText() }
            val payload = json.decodeFromString<TokenizerPayload>(raw)
            val idToTok = HashMap<Int, String>(payload.vocab.size)
            for ((k, v) in payload.vocab) idToTok[v] = k
            val ranks = HashMap<Pair<String, String>, Int>(payload.merges.size)
            payload.merges.forEachIndexed { idx, pair ->
                if (pair.size == 2) ranks[pair[0] to pair[1]] = idx
            }
            return SalatiBpeTokenizer(payload.special_tokens, payload.vocab, idToTok, ranks)
        }
    }
}
