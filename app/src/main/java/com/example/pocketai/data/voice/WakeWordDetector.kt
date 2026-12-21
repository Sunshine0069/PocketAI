package com.example.pocketai.data.voice

import android.content.res.AssetManager
import com.k2fsa.sherpa.onnx.FeatureConfig
import com.k2fsa.sherpa.onnx.KeywordSpotter
import com.k2fsa.sherpa.onnx.KeywordSpotterConfig
import com.k2fsa.sherpa.onnx.OnlineModelConfig
import com.k2fsa.sherpa.onnx.OnlineTransducerModelConfig
import java.io.Closeable

/** Own one native stream per listening session. All calls run serially on a worker. */
internal class WakeWordDetector(assets: AssetManager) : Closeable {
    private val spotter = KeywordSpotter(
        assetManager = assets,
        config = KeywordSpotterConfig(
            featConfig = FeatureConfig(sampleRate = RATE, featureDim = 80),
            modelConfig = OnlineModelConfig(
                transducer = OnlineTransducerModelConfig(
                    encoder = "kws/encoder.onnx",
                    decoder = "kws/decoder.onnx",
                    joiner = "kws/joiner.onnx",
                ),
                tokens = "kws/tokens.txt",
                numThreads = 2,
                provider = "cpu",
                modelType = "zipformer2",
            ),
            keywordsFile = "kws/keywords.txt",
            // Tuned together for the short Mandarin phrase at different frame offsets.
            keywordsScore = 1.1f,
            keywordsThreshold = 0.25f,
            numTrailingBlanks = 2,
        ),
    )
    private val stream = try {
        spotter.createStream()
    } catch (failure: Throwable) {
        spotter.release()
        throw failure
    }

    fun accept(samples: FloatArray): Boolean {
        stream.acceptWaveform(samples, RATE)
        while (spotter.isReady(stream)) {
            spotter.decode(stream)
            if (spotter.getResult(stream).keyword.trim() == KEYWORD) return true
        }
        return false
    }

    override fun close() {
        try {
            stream.release()
        } finally {
            spotter.release()
        }
    }

    companion object {
        const val RATE = 16_000
        const val KEYWORD = "傻妞"
    }
}
