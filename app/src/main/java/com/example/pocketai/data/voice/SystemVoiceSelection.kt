package com.example.pocketai.data.voice

import java.util.Locale

private val femaleLabel = Regex("""(^|[^a-z])(female|woman)([^a-z]|$)|女声|女音|女生|女性""", RegexOption.IGNORE_CASE)

internal fun isChineseFemaleVoice(name: String, locale: Locale): Boolean =
    locale.language == "zh" &&
        (locale.country.isEmpty() || locale.country == "CN") &&
        locale.script != "Hant" &&
        femaleLabel.containsMatchIn(name)
