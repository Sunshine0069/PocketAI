package com.example.pocketai.data.voice

import com.example.pocketai.domain.chat.SungVerse
import kotlin.math.*
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive

/** Some device TTS engines write a WAV but omit onAudioAvailable. */
internal fun readVerseWave(file: java.io.File): GreetingClip? {
    if (file.length() !in 44L..2_000_000L) return null
    val input = java.nio.ByteBuffer.wrap(file.readBytes()).order(java.nio.ByteOrder.LITTLE_ENDIAN)
    fun tag() = String(ByteArray(4).also { input.get(it) }, Charsets.US_ASCII)
    if (tag() != "RIFF") return null
    input.int
    if (tag() != "WAVE") return null
    var rate = 0
    while (input.remaining() >= 8) {
        val id = tag()
        val size = input.int
        if (size !in 0..input.remaining()) return null
        val end = input.position() + size
        if (id == "fmt ") {
            if (size < 16 || input.short.toInt() != 1 || input.short.toInt() != 1) return null
            rate = input.int
            input.int
            if (input.short.toInt() != 2 || input.short.toInt() != 16) return null
        } else if (id == "data" && rate in 8000..48000 && size % 2 == 0 && size in rate..rate * 40) {
            return GreetingClip(rate, ByteArray(size).also { input.get(it) })
        }
        if (end == input.limit()) break
        input.position(end + size % 2)
    }
    return null
}

/** Pitch-synchronous overlap-add. Keep the speaker's waveform and unvoiced consonants.
 * Timing is estimated because not all Android and cloud voices return word offsets. */
internal suspend fun singVerse(clip: GreetingClip, verse: SungVerse): ByteArray {
    val rate = clip.rate
    val pcm = clip.pcm
    val samples = FloatArray(pcm.size / 2) {
        ((pcm[it * 2].toInt() and 255) or (pcm[it * 2 + 1].toInt() shl 8)).toFloat()
    }
    val peak = samples.maxOf { abs(it) }
    require(peak > 32)
    val first = max(0, samples.indexOfFirst { abs(it) > peak * .015 } - rate / 40)
    val end = min(samples.size, samples.indexOfLast { abs(it) > peak * .015 } + rate / 30)
    val length = end - first
    require(length > rate / 5)
    val beats = verse.beats.runningFold(0, Int::plus)
    val stretch = (beats.last() * rate * .365 / length).coerceIn(1.05, 2.4)
    val breaths = mutableSetOf<Int>()
    var letters = 0
    for (ch in verse.lyrics) {
        if (ch.isLetter()) letters++ else if (ch in "，。！？、,!?") breaths.add(letters)
    }
    // Approximate syllable boundaries near local energy minima, preserving consonant attacks.
    val unit = length.toDouble() / verse.midi.size
    val edges = IntArray(verse.midi.size + 1) { i ->
        if (i == 0 || i == verse.midi.size) (i * unit).roundToInt()
        else {
            val middle = (unit * i).roundToInt()
            val span = (unit * .32).toInt()
            val window = min(rate / 125, (unit * .12).toInt())
            (middle - span..middle + span step max(1, rate / 250)).minBy { k ->
                var energy = 0.0
                for (s in k - window..k + window) energy += abs(samples[first + s])
                energy * (1 + abs(k - middle) / unit)
            }
        }
    }
    val out = FloatArray((length * stretch).toInt())
    val weight = FloatArray(out.size)
    val hop = rate / 100
    val stride = max(1, rate / 8000)
    val ctx = currentCoroutineContext()
    // Estimate voiced periods using normalized autocorrelation in 20 ms windows.
    val periods = IntArray(length / hop + 1) { index ->
        ctx.ensureActive()
        val from = first + index * hop - hop
        if (from < 0 || from + 3 * hop >= samples.size) return@IntArray 0
        var best = .58
        var period = 0
        for (lag in rate / 470..rate / 100 step stride) {
            var energy = 1.0
            var product = 0.0
            for (i in from until from + 2 * hop step stride) {
                val a = samples[i]
                val b = samples[i + lag]
                energy += a * a + b * b
                product += a * b
            }
            val score = 2 * product / energy - .08 * lag / hop
            if (score > best) {
                period = lag
                best = score
            }
        }
        period
    }
    var center = 0.0
    var index = 0
    val dynamics = FloatArray(out.size) { 1f }
    while (center < out.size) {
        ctx.ensureActive()
        val beat = center * beats.last() / out.size
        while (index < verse.midi.lastIndex && beat >= beats[index + 1]) index++
        val fraction = (beat - beats[index]) / verse.beats[index]
        val span = edges[index + 1] - edges[index]
        val attack = min(.22, rate * .045 / span)
        val outputSpan = out.size.toDouble() * verse.beats[index] / beats.last()
        val onset = min(.25, attack * span / outputSpan)
        val mapped = if (fraction < onset) fraction * attack / onset else
            attack + (fraction - onset) * (1 - attack) / (1 - onset)
        val pos = (edges[index] + mapped * span).toInt().coerceIn(0, length - 1)
        val period = periods[pos / hop]
        val glide = if (index in breaths) 1.0 else min(1.0, fraction * 7)
        val pitch = verse.midi[index] * glide + verse.midi[max(0, index - 1)] * (1 - glide) +
            .14 * sin(2 * PI * center * 5.0 / rate)
        val step = if (period == 0) hop * .5 else rate / (440 * 2.0.pow((pitch - 69) / 12))
        var source = first + pos
        if (period > 0) {
            val base = source
            for (i in max(0, base - period / 2)..min(samples.lastIndex, base + period / 2)) {
                if (samples[i] > samples[source]) source = i
            }
        }
        // Limit simultaneous grains when transposing upward. Overlapping two full
        // source periods near an octave can cancel the target fundamental.
        val radius = max(period, ceil(step * 1.2).toInt()).coerceAtMost(ceil(step * 1.5).toInt())
        val scale = max(1.0, period / (step * 1.45))
        for (d in -radius..radius) {
            val dest = center.toInt() + d
            val src = source + (d * scale).roundToInt()
            if (dest !in out.indices || src !in samples.indices) continue
            val w = (.5 + .5 * cos(PI * d / radius)).toFloat()
            out[dest] += samples[src] * w
            weight[dest] += w
        }
        center += step
    }
    for (boundary in breaths) {
        if (boundary !in 1 until verse.midi.size) continue
        val at = (out.size.toLong() * beats[boundary] / beats.last()).toInt()
        val fall = rate / 10
        val rise = rate / 40
        for (i in max(0, at - fall) until min(out.size, at + rise)) {
            dynamics[i] = if (i < at) ((at - i) * 1.3f / fall - .3f).coerceAtLeast(0f)
                else (i - at).toFloat() / rise
        }
    }
    val result = ByteArray(out.size * 2)
    for (i in out.indices) {
        val fade = min(1f, min(i * 80f, (out.lastIndex - i) * 6f) / rate) * dynamics[i]
        val v = (out[i] * fade / max(.01f, weight[i])).toInt().coerceIn(-32768, 32767)
        result[i * 2] = v.toByte()
        result[i * 2 + 1] = (v shr 8).toByte()
    }
    return result
}

/** Soft plucked root, fifth and octave under each note. Keep the cached vocal unchanged. */
internal suspend fun addAccompaniment(clip: GreetingClip, verse: SungVerse): ByteArray {
    val result = clip.pcm.copyOf()
    val frames = result.size / 2
    val beats = verse.beats.sum()
    val ctx = currentCoroutineContext()
    var elapsed = 0
    for (i in verse.midi.indices) {
        ctx.ensureActive()
        val start = frames * elapsed / beats
        elapsed += verse.beats[i]
        val end = frames * elapsed / beats
        val base = 220.0 * 2.0.pow((verse.midi[i] - 69) / 12)
        val frequency = 2 * PI * base / clip.rate
        for (j in start until end) {
            val phase = (j - start) * frequency
            val t = (j - start).toDouble() / clip.rate
            val envelope = min(1.0, t * 65) * min(1.0, (end - 1 - j) * 15.0 / clip.rate) * exp(-2.6 * t)
            val music = 1900 * envelope * (sin(phase) + .32 * sin(phase * 1.5) + .16 * sin(phase * 2))
            val k = 2 * j
            val original = (result[k].toInt() and 255) or (result[k + 1].toInt() shl 8)
            val mixed = (original * .91 + music).roundToInt().coerceIn(-32768, 32767)
            result[k] = mixed.toByte()
            result[k + 1] = (mixed shr 8).toByte()
        }
    }
    return result
}
