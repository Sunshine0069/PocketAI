package com.example.pocketai.data.voice

import java.util.Locale
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class SystemVoiceSelectionTest {
    @Test
    fun acceptsExplicitFemaleLabelsInChineseAndEnglish() {
        assertTrue(isChineseFemaleVoice("普通话女声", Locale.CHINA))
        assertTrue(isChineseFemaleVoice("zh-CN-Female-2", Locale.forLanguageTag("zh-Hans-CN")))
    }

    @Test
    fun doesNotGuessFromOpaqueVoiceNamesOrChooseOtherLocales() {
        assertFalse(isChineseFemaleVoice("zh-cn-x-abc-local", Locale.CHINA))
        assertFalse(isChineseFemaleVoice("zh-cn-male", Locale.CHINA))
        assertFalse(isChineseFemaleVoice("Female", Locale.US))
        assertFalse(isChineseFemaleVoice("粤语女声", Locale.forLanguageTag("zh-HK")))
        assertFalse(isChineseFemaleVoice("女声", Locale.forLanguageTag("zh-Hant")))
    }
}
