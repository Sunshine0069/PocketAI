package com.example.pocketai.domain.chat

import kotlin.random.Random

internal enum class HumStyle(val asset: String, val intro: String, val beatMillis: Int) {
    SWEET("sweet", "好呀，给你哼一段甜甜的小调。", 280),
    BRIGHT("bright", "来一段轻快的，一起打个节拍吧！", 215),
    GENTLE("gentle", "我轻轻哼一段，陪你放松一下。", 340),
    SLEEP("sleep", "闭上眼睛，听我轻轻哼。", 420),
    PLAYFUL("playful", "嘿嘿，听听这段俏皮的小曲吧。", 235),
}

internal data class HumSong(val style: HumStyle, val notes: List<Int>?) {
    val caption get() = style.intro + "\n\n♫ " + if (notes == null) "哼唱小曲" else "即兴哼唱"
}

internal object HumIntent {
    private val request = Regex("""^(?:傻妞)?(?:请)?(?:能不能|可以|能|想听|我想听)?(?:给我|为我|帮我|你)?(?:随便|再|来|轻轻|清|即兴|随机)?(?:唱|哼|来)(?:一|个|首|段|支|点|几|两|小|曲|儿|子|歌|句|给我|听|得|些|吧|呀|好吗|吗|啦|啊|的|旋律|音乐|调|摇篮|催眠|欢快|甜美|甜甜|温柔|轻松|轻快|可爱|俏皮|治愈|助眠|开心|活泼|即兴|随机|新|不同|换|不一样)*$""")

    fun parse(input: String, previousSong: Boolean): HumStyle? {
        if (input.length > 80) return null
        val text = input.trim().replace(Regex("[ ，,。！？!?~～]"), "")
        if (text.length !in 2..48) return null
        if (previousSong && text in listOf("再来一首","再来一个","换一首","再来一段","再唱一首")) return HumStyle.SWEET
        if (text in listOf("哄我睡觉", "傻妞哄我睡觉")) return HumStyle.SLEEP
        if (!request.matches(text)) return null
        if (text.none { it in "唱哼歌曲旋律" } && !text.contains("来一首")) return null
        if (text == "再来一首" && !previousSong) return null
        return when {
            Regex("催眠|助眠|摇篮").containsMatchIn(text) -> HumStyle.SLEEP
            Regex("温柔|治愈|轻松").containsMatchIn(text) -> HumStyle.GENTLE
            Regex("可爱|俏皮").containsMatchIn(text) -> HumStyle.PLAYFUL
            Regex("欢快|轻快|开心|活泼").containsMatchIn(text) -> HumStyle.BRIGHT
            else -> HumStyle.SWEET
        }
    }
}

/** A short motif, a breath, then a variation resolving to the tonic. */
internal class HumComposer(private val random: Random = Random.Default) {
    private var last: HumSong? = null

    fun next(request: HumStyle, improvise: Boolean = false, encore: Boolean = false): HumSong {
        val style = if (encore) last?.style ?: request else request
        val dynamic = improvise || (last?.style == style && last?.notes == null)
        var notes: List<Int>? = null
        if (dynamic) {
            val high = if (style == HumStyle.SLEEP || style == HumStyle.GENTLE) 4 else 6
            var pitch = random.nextInt(1, high)
            val motif = List(6) {
                pitch = (pitch + listOf(-2, -1, 1, 2).random(random)).coerceIn(0, high)
                pitch
            }
            notes = motif + listOf(3, 2, -1) + motif.take(4) + listOf(random.nextInt(3, high + 1), 3, 2, 1)
            if (notes == last?.notes) notes = notes.toMutableList().apply { this[0] = (first() + 1) % high }
        }
        return HumSong(style, notes).also { last = it }
    }
}
