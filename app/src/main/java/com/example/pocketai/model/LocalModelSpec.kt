package com.example.pocketai.model

data class LocalModelSpec(
    val id: String,
    val displayName: String,
    val fileName: String,
    val expectedSizeBytes: Long,
    val sha256: String,
    val contextTokens: Int,
    val downloadUrl: String,
) {
    companion object {
        val QWEN3_0_6B_INT4_NOTHINK = LocalModelSpec(
            id = "qwen3-0.6b-int4-nothink",
            displayName = "Qwen3-0.6B INT4",
            fileName = "qwen3_0.6b_nothink_q4_block32_ekv1280.litertlm",
            expectedSizeBytes = 347_251_840L,
            sha256 = "2df6821ec12702dafd33915e7a1a1adc7c4b053f3672fd9555dfaf3a114c4139",
            contextTokens = 1280,
            downloadUrl = "https://huggingface.co/litert-community/Qwen3-0.6B-int4/resolve/main/qwen3_0.6b_nothink_q4_block32_ekv1280.litertlm",
        )

        val QWEN25_1_5B = LocalModelSpec(
            id = "qwen2.5-1.5b-q8",
            displayName = "Qwen2.5-1.5B Q8",
            fileName = "Qwen2.5-1.5B-Instruct_multi-prefill-seq_q8_ekv4096.litertlm",
            expectedSizeBytes = 1_597_922_856L,
            sha256 = "c4a9b7289365ab80fe599b844b77ad253eb3c53fb0e5d963d699146a6f01255e",
            contextTokens = 4096,
            downloadUrl = "https://huggingface.co/litert-community/Qwen2.5-1.5B-Instruct/resolve/main/" +
                "Qwen2.5-1.5B-Instruct_multi-prefill-seq_q8_ekv4096.litertlm",
        )

        val choices = listOf(QWEN3_0_6B_INT4_NOTHINK, QWEN25_1_5B)

        fun recommended(totalBytes: Long, lowRam: Boolean): LocalModelSpec =
            if (!lowRam && totalBytes >= 10L * 1024 * 1024 * 1024) QWEN25_1_5B else DEFAULT

        val DEFAULT: LocalModelSpec = QWEN3_0_6B_INT4_NOTHINK
    }
}
