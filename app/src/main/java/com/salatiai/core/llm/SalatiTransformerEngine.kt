package com.salatiai.core.llm

import android.content.Context
import android.net.Uri
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import java.io.DataInputStream
import java.io.InputStream
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.util.Random
import java.util.concurrent.atomic.AtomicBoolean
import kotlin.math.cos
import kotlin.math.exp
import kotlin.math.pow
import kotlin.math.sin
import kotlin.math.sqrt

@Serializable
data class SaimConfig(
    val model_name: String = "SALATI-AI-1.9M-GQA-v2.1",
    val version: String = "2.1.0",
    val vocab_size: Int = 1536,
    val d_model: Int = 192,
    val n_layers: Int = 4,
    val n_heads: Int = 6,
    val n_kv_heads: Int = 2,
    val d_ff: Int = 512,
    val max_seq_len: Int = 160,
    val sliding_window: Int = 0,
    val rms_norm_eps: Float = 1e-6f,
    val rope_theta: Float = 10000f,
    val tie_embeddings: Boolean = true
)

@Serializable
private data class SaimTensorEntry(
    val name: String,
    val shape: List<Int>,
    val dtype: String,
    val scale: Float,
    val offset: Int,
    val length: Int
)

@Serializable
private data class SaimHeader(
    val format: String,
    val version: Int,
    val config: SaimConfig,
    val parameter_count: Int,
    val tensors: List<SaimTensorEntry>
)

@Serializable
data class SalatiModelMetadata(
    val modelName: String = "SALATI-AI-1.9M-GQA-v2.1",
    val version: String = "2.1.0",
    val parameterCount: Int = 0,
    val vocabSize: Int = 0,
    val layers: Int = 0,
    val heads: Int = 0,
    val kvHeads: Int = 0,
    val dModel: Int = 0,
    val dFf: Int = 0,
    val maxSeqLen: Int = 0,
    val tieEmbeddings: Boolean = true,
    val quantization: String = "",
    val saimSizeKb: Float = 0f,
    val totalTrainingSteps: Int = 0,
    val initialValLoss: Float = 0f,
    val bestValLoss: Float = 0f,
    val testLossSft: Float = 0f,
    val kvCacheSpeedupX: Float = 1f,
    val hardware: String = "",
    val datasetPretrainDocs: Int = 0,
    val datasetSftPairs: Int = 0,
    val datasetTotalChars: Int = 0,
    val datasetNote: String = "",
    val limitations: List<String> = emptyList()
)

data class SamplingConfig(
    val maxNewTokens: Int = 56,
    val temperature: Float = 0.40f,
    val topK: Int = 20,
    val topP: Float = 0.9f,
    val repetitionPenalty: Float = 1.25f
)

data class InferenceTelemetry(
    val tokensGenerated: Int = 0,
    val ttftMs: Long = 0L,
    val elapsedMs: Long = 0L,
    val tokensPerSec: Float = 0f,
    val usedHeapMb: Int = 0
)

/**
 * SALATI AI v2.1 Pure-Kotlin On-Device Transformer Inference Engine.
 * Features:
 * - Grouped Query Attention (GQA)
 * - Weight Tying (tok_emb shared with lm_head)
 * - Real Incremental KV-Cache decoding (O(1) KV compute per step)
 * - External .saim model file import with header & compatibility verification
 * - Live memory & tokens/sec performance telemetry
 * - Zero external AI APIs, 100% offline.
 */
class SalatiTransformerEngine(private val context: Context) {
    private val json = Json { ignoreUnknownKeys = true }
    private var tokenizer: SalatiBpeTokenizer? = null
    private var config: SaimConfig? = null
    private var weights: Map<String, FloatArray> = emptyMap()
    private var ropeCos: FloatArray = FloatArray(0)
    private var ropeSin: FloatArray = FloatArray(0)
    private val cancelFlag = AtomicBoolean(false)

    @Volatile var isLoaded: Boolean = false; private set
    @Volatile var parameterCount: Int = 0; private set
    @Volatile var activeModelSource: String = "assets/model/salati_ai_v5_int8.saim"; private set

    fun loadMetadata(): SalatiModelMetadata = runCatching {
        val raw = context.assets.open("model/model_metadata.json").bufferedReader(Charsets.UTF_8).use { it.readText() }
        json.decodeFromString<SalatiModelMetadata>(raw)
    }.getOrDefault(SalatiModelMetadata())

    fun currentHeapMb(): Int {
        val rt = Runtime.getRuntime()
        return ((rt.totalMemory() - rt.freeMemory()) / (1024L * 1024L)).toInt()
    }

    suspend fun loadBundledModel(): Result<SaimConfig> = withContext(Dispatchers.IO) {
        runCatching {
            val tok = SalatiBpeTokenizer.loadFromAssets(context, "model/tokenizer_v2.json")
            val baos = java.io.ByteArrayOutputStream()
            for (i in 0 until 6) {
                context.assets.open("model/salati_v5_part$i.bin").use { it.copyTo(baos) }
            }
            val cfg = loadFromStream(java.io.ByteArrayInputStream(baos.toByteArray()), tok)
            activeModelSource = "assets/model/salati_v5_int4 (6 chunks)"
            cfg
        }
    }

    suspend fun importExternalSaimModel(uri: Uri): Result<SaimConfig> = withContext(Dispatchers.IO) {
        runCatching {
            val tok = tokenizer ?: SalatiBpeTokenizer.loadFromAssets(context, "model/tokenizer_v2.json")
            val stream = context.contentResolver.openInputStream(uri) ?: error("تعذر فتح ملف النموذج المحدد.")
            val cfg = loadFromStream(stream, tok)
            require(cfg.vocab_size == tok.vocabSize) {
                "عدم توافق حجم المفردات: النموذج (${cfg.vocab_size}) لا يطابق المُجزّئ الحالي (${tok.vocabSize})."
            }
            activeModelSource = uri.lastPathSegment ?: "نموذج خارجي (.saim)"
            cfg
        }
    }

    private fun loadFromStream(input: InputStream, tok: SalatiBpeTokenizer): SaimConfig {
        val dis = DataInputStream(input.buffered())
        val magic = ByteArray(4)
        dis.readFully(magic)
        require(String(magic, Charsets.US_ASCII) == "SAIM") { "ملف النموذج .saim غير صالح (ترويسة SAIM مفقودة)." }
        val ver = dis.readInt()
        require(ver == 1) { "إصدار ملف .saim غير مدعوم: $ver" }
        val hdrLen = dis.readInt()
        val hdrBytes = ByteArray(hdrLen)
        dis.readFully(hdrBytes)
        val header = json.decodeFromString<SaimHeader>(String(hdrBytes, Charsets.UTF_8))
        val payload = dis.readBytes()
        dis.close()

        val loaded = HashMap<String, FloatArray>(header.tensors.size)
        for (t in header.tensors) {
            when (t.dtype) {
                "int8" -> {
                    val arr = FloatArray(t.length)
                    val scale = t.scale
                    val base = t.offset
                    for (i in 0 until t.length) arr[i] = payload[base + i].toFloat() * scale
                    loaded[t.name] = arr
                }
                "int4" -> {
                    val total = t.shape.fold(1) { acc, dim -> acc * dim }
                    val arr = FloatArray(total)
                    val scale = t.scale
                    val base = t.offset
                    var outIdx = 0
                    for (i in 0 until t.length) {
                        val b = payload[base + i].toInt() and 0xFF
                        val hi = ((b ushr 4) - 8).toFloat() * scale
                        val lo = ((b and 0x0F) - 8).toFloat() * scale
                        if (outIdx < total) arr[outIdx++] = hi
                        if (outIdx < total) arr[outIdx++] = lo
                    }
                    loaded[t.name] = arr
                }
                "f32be" -> {
                    val count = t.length / 4
                    val arr = FloatArray(count)
                    val bb = ByteBuffer.wrap(payload, t.offset, t.length).order(ByteOrder.BIG_ENDIAN)
                    for (i in 0 until count) arr[i] = bb.float
                    loaded[t.name] = arr
                }
            }
        }

        val cfg = header.config
        val headDim = cfg.d_model / cfg.n_heads
        val half = headDim / 2
        val cosArr = FloatArray(cfg.max_seq_len * half)
        val sinArr = FloatArray(cfg.max_seq_len * half)
        for (pos in 0 until cfg.max_seq_len) {
            for (j in 0 until half) {
                val freq = 1.0 / cfg.rope_theta.toDouble().pow(j * 2.0 / headDim.toDouble())
                val ang = pos * freq
                cosArr[pos * half + j] = cos(ang).toFloat()
                sinArr[pos * half + j] = sin(ang).toFloat()
            }
        }

        tokenizer = tok
        config = cfg
        weights = loaded
        ropeCos = cosArr
        ropeSin = sinArr
        parameterCount = header.parameter_count
        isLoaded = true
        return cfg
    }

    fun unloadModel() {
        cancelGeneration()
        isLoaded = false
        weights = emptyMap()
        config = null
    }

    fun cancelGeneration() {
        cancelFlag.set(true)
    }

    suspend fun generateStreaming(
        prompt: String,
        sampling: SamplingConfig,
        onPartialText: (String) -> Unit
    ): Result<Pair<String, InferenceTelemetry>> = withContext(Dispatchers.Default) {
        runCatching {
            val tok = tokenizer ?: error("النموذج غير محمّل في الذاكرة.")
            val cfg = config ?: error("إعدادات النموذج غير متوفرة.")
            cancelFlag.set(false)
            val startMs = System.currentTimeMillis()

            val encoded = tok.encode(prompt)
            val maxPrefill = (cfg.max_seq_len - 1).coerceAtLeast(1)
            val ctx = if (encoded.size > maxPrefill) encoded.copyOfRange(encoded.size - maxPrefill, encoded.size) else encoded

            // Allocate GQA KV-Cache: [n_layers][max_seq_len * kv_dim]
            val headDim = cfg.d_model / cfg.n_heads
            val kvDim = cfg.n_kv_heads * headDim
            val kCache = Array(cfg.n_layers) { FloatArray(cfg.max_seq_len * kvDim) }
            val vCache = Array(cfg.n_layers) { FloatArray(cfg.max_seq_len * kvDim) }

            var pos = 0
            var logits = FloatArray(cfg.vocab_size)
            for (tid in ctx) {
                if (cancelFlag.get()) break
                logits = forwardStepKv(tid, pos, cfg, kCache, vCache)
                pos++
            }

            val generated = ArrayList<Int>()
            val rng = Random()
            var ttft = 0L
            for (step in 0 until sampling.maxNewTokens) {
                if (cancelFlag.get() || pos >= cfg.max_seq_len) break
                val allowEos = generated.size >= 8
                val nextId = sampleNextToken(logits, generated, sampling, rng, tok.eosId, allowEos)
                if (allowEos && (nextId == tok.eosId || nextId == tok.padId)) break
                if (generated.isEmpty()) ttft = (System.currentTimeMillis() - startMs).coerceAtLeast(1L)
                generated.add(nextId)
                onPartialText(tok.decode(generated, skipSpecialTokens = true))
                logits = forwardStepKv(nextId, pos, cfg, kCache, vCache)
                pos++
            }

            val elapsed = (System.currentTimeMillis() - startMs).coerceAtLeast(1L)
            val tps = generated.size * 1000f / elapsed.toFloat()
            val finalText = tok.decode(generated, skipSpecialTokens = true)
            finalText to InferenceTelemetry(generated.size, ttft, elapsed, tps, currentHeapMb())
        }
    }

    private fun forwardStepKv(
        tokenId: Int,
        pos: Int,
        cfg: SaimConfig,
        kCache: Array<FloatArray>,
        vCache: Array<FloatArray>
    ): FloatArray {
        val D = cfg.d_model
        val H = cfg.n_heads
        val KvH = cfg.n_kv_heads
        val Hd = D / H
        val half = Hd / 2
        val kvDim = KvH * Hd
        val groups = H / KvH
        val F = cfg.d_ff
        val V = cfg.vocab_size
        val eps = cfg.rms_norm_eps
        val scale = (1.0 / sqrt(Hd.toDouble())).toFloat()

        val tokEmb = weights["tok_emb"]!!
        var x = FloatArray(D)
        System.arraycopy(tokEmb, tokenId * D, x, 0, D)

        val rOff = pos * half
        val scores = FloatArray(pos + 1)

        for (layer in 0 until cfg.n_layers) {
            val p = "layers.$layer"
            val h1 = rmsNorm1d(x, weights["$p.norm1"]!!, eps)
            val q = matvec(h1, weights["$p.wq"]!!, D, D)
            val k = matvec(h1, weights["$p.wk"]!!, D, kvDim)
            val v = matvec(h1, weights["$p.wv"]!!, D, kvDim)

            // RoPE on single step Q and K
            applyRope1d(q, H, Hd, half, rOff)
            applyRope1d(k, KvH, Hd, half, rOff)

            // Store K and V into KV-Cache at `pos`
            val kc = kCache[layer]
            val vc = vCache[layer]
            System.arraycopy(k, 0, kc, pos * kvDim, kvDim)
            System.arraycopy(v, 0, vc, pos * kvDim, kvDim)

            // GQA causal attention against cached 0..pos
            val attnCat = FloatArray(D)
            for (h in 0 until H) {
                val qOff = h * Hd
                val kvH = h / groups
                val kvHeadOff = kvH * Hd
                var maxS = Float.NEGATIVE_INFINITY
                val winStart = if (cfg.sliding_window > 0) (pos + 1 - cfg.sliding_window).coerceAtLeast(0) else 0
                for (s in winStart..pos) {
                    val kOff = s * kvDim + kvHeadOff
                    var dot = 0f
                    for (d in 0 until Hd) dot += q[qOff + d] * kc[kOff + d]
                    val sc = dot * scale
                    scores[s] = sc
                    if (sc > maxS) maxS = sc
                }
                var sumExp = 0f
                for (s in winStart..pos) {
                    val e = exp((scores[s] - maxS).toDouble()).toFloat()
                    scores[s] = e
                    sumExp += e
                }
                val invSum = 1f / sumExp
                for (s in winStart..pos) {
                    val wAttn = scores[s] * invSum
                    val vOff = s * kvDim + kvHeadOff
                    for (d in 0 until Hd) attnCat[qOff + d] += wAttn * vc[vOff + d]
                }
            }

            val proj = matvec(attnCat, weights["$p.wo"]!!, D, D)
            val xMid = FloatArray(D) { x[it] + proj[it] }

            val h2 = rmsNorm1d(xMid, weights["$p.norm2"]!!, eps)
            val gate = matvec(h2, weights["$p.w_gate"]!!, D, F)
            val up = matvec(h2, weights["$p.w_up"]!!, D, F)
            val swiglu = FloatArray(F) { i ->
                val g = gate[i].coerceIn(-30f, 30f)
                val sig = (1.0 / (1.0 + exp(-g.toDouble()))).toFloat()
                (g * sig) * up[i]
            }
            val ffnOut = matvec(swiglu, weights["$p.w_down"]!!, F, D)
            x = FloatArray(D) { xMid[it] + ffnOut[it] }
        }

        val hFinal = rmsNorm1d(x, weights["norm_final"]!!, eps)
        val logits = FloatArray(V)
        val lmHead = weights["lm_head"]
        if (lmHead != null && !cfg.tie_embeddings) {
            for (d in 0 until D) {
                val hv = hFinal[d]
                val row = d * V
                for (v in 0 until V) logits[v] += hv * lmHead[row + v]
            }
        } else {
            // Weight-tied LM head: dot(hFinal, tok_emb[v])
            for (v in 0 until V) {
                var dot = 0f
                val row = v * D
                for (d in 0 until D) dot += hFinal[d] * tokEmb[row + d]
                logits[v] = dot
            }
        }
        return logits
    }

    private fun rmsNorm1d(x: FloatArray, w: FloatArray, eps: Float): FloatArray {
        var ms = 0f
        for (v in x) ms += v * v
        val inv = (1.0 / sqrt((ms / x.size + eps).toDouble())).toFloat()
        return FloatArray(x.size) { x[it] * inv * w[it] }
    }

    private fun applyRope1d(buf: FloatArray, heads: Int, hd: Int, half: Int, rOff: Int) {
        for (h in 0 until heads) {
            val off = h * hd
            for (j in 0 until half) {
                val x1 = buf[off + j]
                val x2 = buf[off + half + j]
                val c = ropeCos[rOff + j]
                val s = ropeSin[rOff + j]
                buf[off + j] = x1 * c - x2 * s
                buf[off + half + j] = x1 * s + x2 * c
            }
        }
    }

    private fun matvec(x: FloatArray, w: FloatArray, K: Int, N: Int): FloatArray {
        val out = FloatArray(N)
        for (k in 0 until K) {
            val xv = x[k]
            val row = k * N
            for (n in 0 until N) out[n] += xv * w[row + n]
        }
        return out
    }

    private fun sampleNextToken(
        logits: FloatArray,
        generated: List<Int>,
        cfg: SamplingConfig,
        rng: Random,
        eosId: Int = 3,
        allowEos: Boolean = true
    ): Int {
        val scores = DoubleArray(logits.size) { i ->
            val v = logits[i].toDouble()
            if (v.isFinite()) v else -1e9
        }
        // Mask out special control tokens (0..7), allowing eosId only after min tokens
        for (sp in 0..7) {
            if (sp < scores.size && !(allowEos && sp == eosId)) {
                scores[sp] = -1e9
            }
        }
        if (cfg.repetitionPenalty != 1.0f && generated.isNotEmpty()) {
            for (tid in generated.takeLast(32).toSet()) {
                if (tid in scores.indices) {
                    scores[tid] = if (scores[tid] > 0) scores[tid] / cfg.repetitionPenalty else scores[tid] * cfg.repetitionPenalty
                }
            }
        }
        if (cfg.temperature <= 0.01f) {
            var best = 0
            for (i in 1 until scores.size) if (scores[i] > scores[best]) best = i
            return best
        }
        for (i in scores.indices) scores[i] /= cfg.temperature.toDouble()
        val topIdx = scores.indices.sortedByDescending { scores[it] }.take(cfg.topK.coerceIn(1, scores.size))
        val maxS = scores[topIdx.first()]
        val probs = DoubleArray(topIdx.size)
        var sum = 0.0
        for (i in topIdx.indices) {
            val e = exp(scores[topIdx[i]] - maxS)
            probs[i] = e; sum += e
        }
        for (i in probs.indices) probs[i] /= sum
        var cum = 0.0
        var keep = probs.size
        for (i in probs.indices) {
            cum += probs[i]
            if (cum >= cfg.topP) { keep = i + 1; break }
        }
        var normSum = 0.0
        for (i in 0 until keep) normSum += probs[i]
        var r = rng.nextDouble() * normSum
        for (i in 0 until keep) {
            r -= probs[i]
            if (r <= 0.0) return topIdx[i]
        }
        return topIdx[0]
    }
}
