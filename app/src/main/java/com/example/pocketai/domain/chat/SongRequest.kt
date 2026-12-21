package com.example.pocketai.domain.chat

internal data class SungVerse(
    val lyrics: String,
    val midi: List<Int>,
    val beats: List<Int> = List(midi.size) { 1 },
) {
    init {
        require(lyrics.count(Char::isLetter) == midi.size && midi.isNotEmpty())
        require(beats.size == midi.size && beats.all { it in 1..4 })
        require(midi.all { it in 48..84 })
    }
}

internal data class SongRequest(val title: String, val verse: SungVerse?) {
    val caption get() = if (verse == null) "曲库还没有这首歌。可以说“唱小星星”，或到设置里的唱歌曲库导入歌词和旋律。"
        else "♫ 《$title》· 片段试唱（近似旋律）"

    companion object {
        val LITTLE_LUCK = SongRequest("小幸运", SungVerse(
            "原来你是我最想留住的幸运，原来我们和爱情曾经靠得那么近。",
            listOf(60,62,64,67,67,69,67,64,62,64,65,64,
                60,62,64,67,69,71,69,67,64,65,64,62,62,60),
            List(26) { if (it == 11 || it == 25) 2 else 1 },
        ))
        val UNAVAILABLE = SongRequest("", null)
        val builtIns = listOf(
            LITTLE_LUCK,
            SongRequest("小星星", SungVerse("一闪一闪亮晶晶，满天都是小星星。",
                listOf(60,60,67,67,69,69,67,65,65,64,64,62,62,60),
                List(14) { if (it % 7 == 6) 2 else 1 })),
            SongRequest("两只老虎", SungVerse("两只老虎，两只老虎，跑得快，跑得快。",
                listOf(60,62,64,60,60,62,64,60,64,65,67,64,65,67),
                List(14) { if (it == 10 || it == 13) 2 else 1 })),
            SongRequest("晚风", SungVerse("晚风轻轻吹过窗，送你一片小星光。",
                listOf(64,67,69,67,64,62,60,62,64,67,69,67,64,60),
                listOf(1,1,1,1,2,1,3,1,1,2,1,1,1,3))),
            SongRequest("晴天散步", SungVerse("阳光跳上小路，陪我出门散步。",
                listOf(60,64,67,69,67,64,62,65,69,67,62,60),
                listOf(1,1,1,1,1,2,1,1,1,1,1,2))),
        )

        private val command = Regex("""^(?:傻妞)?(?:请)?(?:能不能|可以|我想听|能)?(?:给我|帮我|为我|你)?(?:再|清|试)?(?:唱|哼|来)(?:一首|首|一段|一小段|几句|两句|一句|一下|一曲)?(?:歌名叫|歌曲|歌)?(.{1,40}?)$""")

        fun parse(input: String, imported: List<SongRequest> = emptyList()): SongRequest? {
            if (input.length > 90 || input.any { it.isISOControl() }) return null
            val text = input.replace(Regex("[ ,，。！？!?~～]"), "")
            val instruction = text.replace("带伴奏", "").replace("加伴奏", "")
            val title = command.matchEntire(instruction)?.groupValues?.get(1) ?: return null
            val name = title.removeSuffix("好吗").removeSuffix("吧").removeSuffix("给我听")
                .removeSuffix("的副歌").removeSurrounding("《", "》")
            val choices = builtIns + imported
            choices.firstOrNull { it.title == name }?.let { return it }
            // "唱歌曲名" can mean a title that itself starts with 歌.
            choices.firstOrNull { instruction == "唱" + it.title }?.let { return it }
            if (name == "田馥甄的小幸运" || name == "田馥甄的《小幸运》") return LITTLE_LUCK
            if (HumIntent.parse(input, true) != null) return null
            if ("《" in title || Regex("""(?:唱|哼)(?:一首|首|一段|几句|两句|一句|一下|一曲)""").containsMatchIn(text) ||
                text.startsWith("来一首") || text.startsWith("唱") && !text.startsWith("唱歌")) return UNAVAILABLE
            return null
        }
    }
}
