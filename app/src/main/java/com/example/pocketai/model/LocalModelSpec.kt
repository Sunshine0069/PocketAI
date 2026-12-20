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

        val DEFAULT: LocalModelSpec = QWEN3_0_6B_INT4_NOTHINK
    }
}
