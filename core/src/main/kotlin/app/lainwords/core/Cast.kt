package app.lainwords.core

import kotlinx.serialization.Serializable

/** A group of buttons with names on the review screen. */
@Serializable
data class CastGroup(val title: String, val names: List<String>)

/** The starting list of names; it can be changed in the app (Settings → Персонажи). */
object Cast {
    const val LAIN = "Лэйн"
    const val SIGN = "Надпись"

    val default: List<CastGroup> = listOf(
        CastGroup("Лэйн", listOf(LAIN, "Лэйн из Сети", "Злая Лэйн", "Маленькая Лэйн")),
        CastGroup("Семья Ивакура", listOf("Мика", "Отец (Ясуо)", "Мать (Михо)")),
        CastGroup("Школа", listOf("Алиса", "Дзюри", "Рэйка", "Тиса", "Учитель", "Одноклассники")),
        CastGroup("«Сайберия» и дети", listOf("Таро", "Мью-Мью", "Масаюки", "Джей-Джей", "Сё")),
        CastGroup("Сеть и «Татибана»", listOf("Масами Эйри", "Рыцари", "Профессор Хаджсон", "Чеширский Кот", "Человек из «Татибаны»")),
        CastGroup("Люди в чёрном", listOf("Карл", "Линь")),
        CastGroup(
            "Голоса и прочие",
            listOf("Нави", "Голос", "Диктор", "Рассказчик", "Полицейский", "Курьер", "Прохожий", "Несколько голосов", SIGN, "Другой"),
        ),
    )

    /** Every version of Lain counts as Lain when her lines are gathered. */
    fun isLain(speaker: String?): Boolean =
        speaker != null && speaker.trim().let { it.startsWith(LAIN) || it.endsWith(LAIN) || it.contains("$LAIN ") }

    /** Names in the order of the groups, without repeats. */
    fun names(groups: List<CastGroup>): List<String> = groups.flatMap { it.names }.distinct()
}
