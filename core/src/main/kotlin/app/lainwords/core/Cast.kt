package app.lainwords.core

import kotlinx.serialization.Serializable

/** A group of buttons with names on the review screen. */
@Serializable
data class CastGroup(val title: String, val names: List<String>)

/** The starting list of names; it can be changed in the app (Settings → Персонажи). */
object Cast {
    const val LAIN = "Лэйн"
    const val SIGN = "Надпись"
    const val INTRO = "Голос заставки"

    /** Grows when names are added to [default]: an older saved list gets the new ones (see [merge]). */
    const val VERSION = 2

    val default: List<CastGroup> = listOf(
        CastGroup("Лэйн", listOf(LAIN, "Лэйн из Сети", "Злая Лэйн", "Маленькая Лэйн")),
        CastGroup("Семья Ивакура", listOf("Мика", "Отец (Ясуо)", "Мать (Михо)")),
        CastGroup("Школа", listOf("Алиса", "Дзюри", "Рэйка", "Тиса", "Учитель", "Одноклассники")),
        CastGroup("«Сайберия» и дети", listOf("Таро", "Мью-Мью", "Масаюки", "Джей-Джей", "Сё")),
        CastGroup("Сеть и «Татибана»", listOf("Масами Эйри", "Рыцари", "Профессор Хаджсон", "Чеширский Кот", "Человек из «Татибаны»")),
        CastGroup("Люди в чёрном", listOf("Карл", "Линь")),
        CastGroup(
            "Голоса и прочие",
            listOf("Нави", "Голос", INTRO, "Диктор", "Рассказчик", "Полицейский", "Курьер", "Прохожий", "Несколько голосов", SIGN, "Другой"),
        ),
    )

    /** A few words under a name, to remember who it is (can be changed in the app). */
    val hints: Map<String, String> = mapOf(
        LAIN to "главная героиня, тихая школьница",
        "Лэйн из Сети" to "дерзкая Лэйн из Сети и «Сайберии»",
        "Злая Лэйн" to "насмешливая, злая копия",
        "Маленькая Лэйн" to "Лэйн-ребёнок",
        "Мика" to "старшая сестра Лэйн",
        "Отец (Ясуо)" to "папа, увлечён компьютерами",
        "Мать (Михо)" to "мама, холодная и строгая",
        "Алиса" to "подруга Лэйн, самая добрая",
        "Дзюри" to "подруга Алисы",
        "Рэйка" to "подруга Алисы",
        "Тиса" to "одноклассница, письма после смерти",
        "Учитель" to "учитель в школе",
        "Одноклассники" to "голоса класса",
        "Таро" to "мальчик-хакер из «Сайберии»",
        "Мью-Мью" to "девочка из компании Таро",
        "Масаюки" to "мальчик из компании Таро",
        "Джей-Джей" to "диджей в «Сайберии»",
        "Сё" to "мальчик, играет с мамой",
        "Масами Эйри" to "учёный «Татибаны», «Бог» Сети",
        "Рыцари" to "тайные хакеры Сети",
        "Профессор Хаджсон" to "старый учёный, K.I.D.S.",
        "Чеширский Кот" to "хакер с кошачьим видом",
        "Человек из «Татибаны»" to "сотрудник НИИ «Татибана»",
        "Карл" to "человек в чёрном",
        "Линь" to "человек в чёрном",
        "Нави" to "голос компьютера",
        "Голос" to "неизвестный голос",
        INTRO to "фраза в начале каждой серии",
        "Диктор" to "новости по ТВ",
        "Рассказчик" to "голос за кадром",
        SIGN to "текст на экране",
    )

    /**
     * What to search for to see what [name] looks like: the name and the title of the series,
     * taken from the name of the person's folder with the episodes ([show]).
     */
    fun pictureQuery(name: String, show: String): String {
        val title = show.substringAfterLast('/').replace('_', ' ').replace('.', ' ').trim()
        return listOf(title, name).filter { it.isNotBlank() }.joinToString(" ")
    }

    /** Every version of Lain counts as Lain when her lines are gathered. */
    fun isLain(speaker: String?): Boolean =
        speaker != null && speaker.trim().let { it.startsWith(LAIN) || it.endsWith(LAIN) || it.contains("$LAIN ") }

    /** Names in the order of the groups, without repeats. */
    fun names(groups: List<CastGroup>): List<String> = groups.flatMap { it.names }.distinct()

    /**
     * A saved list with the names added to [default] since it was saved: each one joins its group
     * (made at the end when the person removed it), right after the name it follows in [default].
     * Nothing the person changed is taken away.
     */
    fun merge(saved: List<CastGroup>): List<CastGroup> {
        val have = names(saved).toMutableSet()
        var out = saved
        for (g in default) {
            for ((i, name) in g.names.withIndex()) {
                if (name in have) continue
                have += name
                val idx = out.indexOfFirst { it.title == g.title }
                out = if (idx < 0) {
                    out + CastGroup(g.title, listOf(name))
                } else {
                    val names = out[idx].names.toMutableList()
                    val after = g.names.getOrNull(i - 1)?.let { names.indexOf(it) } ?: -1
                    names.add(if (after >= 0) after + 1 else names.size, name)
                    out.mapIndexed { j, grp -> if (j == idx) grp.copy(names = names) else grp }
                }
            }
        }
        return out
    }
}
