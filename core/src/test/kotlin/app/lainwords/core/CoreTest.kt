package app.lainwords.core

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

// The sample lines are made up for the tests; the real episode texts stay on the phone.
class SubtitleFileTest {
    private val sample = """
        [00:01] надпись: Утро
        [00:16] OP-RU-L: Песня первая строка
        [00:16] OP-EN-L: Song first line
        [02:09] lain_r: Привет. Ты слышишь меня?
        [02:26] надпись: Уровень:05
        [02:26] надпись: ТЕСТ
        [03:05] lain_r: Время: семь часов
        продолжение строки
        [03:40] ED-RU: Стилизованная надпись посреди серии
        [22:31] ED-RU: Последняя песня
    """.trimIndent()

    @Test
    fun parsesTimesTagsAndText() {
        val p = SubtitleFile.parse(sample)
        assertEquals(9, p.size)
        assertEquals(1000L, p[0].startMs)
        assertEquals("надпись", p[0].tag)
        assertEquals(129_000L, p[3].startMs)
        assertEquals("lain_r", p[3].tag)
        assertEquals("Уровень:05", p[4].text)
        // only the first colon separates the speaker
        assertEquals("Время: семь часов продолжение строки", p[6].text)
    }

    @Test
    fun kindsOfLines() {
        val lines = SubtitleFile.toLines(SubtitleFile.parse(sample))
        val kinds = lines.map { Kinds.of(it) }
        assertEquals(LineKind.SIGN, kinds[0])
        assertEquals(LineKind.SONG, kinds[1])
        assertEquals(LineKind.SPEECH, kinds[3])
        // an "ED" line in the middle of an episode is a styled sign, at the end it is the song
        assertEquals(LineKind.SIGN, kinds[7])
        assertEquals(LineKind.SONG, kinds[8])
        assertEquals(Cast.SIGN, lines[0].speaker)
        assertNull(lines[3].speaker)
    }

    @Test
    fun fractionsAndHours() {
        val p = SubtitleFile.parse("[12:05.4] a: b\n[1:02:03] c: d\n[00:02,250] e: f")
        assertEquals(725_400L, p[0].startMs)
        assertEquals(3_723_000L, p[1].startMs)
        assertEquals(2_250L, p[2].startMs)
        assertEquals("12:05.40", SubtitleFile.stamp(725_400))
        assertEquals("1:02:03", SubtitleFile.stamp(3_723_000))
        assertEquals("00:16", SubtitleFile.stamp(16_000))
    }

    @Test
    fun typedTimes() {
        assertEquals(725_000L, SubtitleFile.parseTyped("12:05"))
        assertEquals(725_500L, SubtitleFile.parseTyped("12:05,5"))
        assertEquals(125_000L, SubtitleFile.parseTyped("125"))
        assertEquals(3_723_000L, SubtitleFile.parseTyped("1:02:03"))
        assertNull(SubtitleFile.parseTyped("ab"))
        assertNull(SubtitleFile.parseTyped("12:"))
    }

    @Test
    fun writesChosenSpeakers() {
        val s = Session.fromText(5, "SEL_05.txt", "", sample).assign(4, "Лэйн")
        val out = SubtitleFile.write(s.lines).lines()
        assertEquals("[00:01] Надпись: Утро", out[0])
        assertEquals("[00:16] OP-RU-L: Песня первая строка", out[1])
        assertEquals("[02:09] Лэйн: Привет. Ты слышишь меня?", out[3])
        assertEquals("[03:05] ?: Время: семь часов продолжение строки", out[6])
        // what was written reads back the same
        val again = SubtitleFile.parse(SubtitleFile.write(s.lines))
        assertEquals(s.lines.map { it.startMs }, again.map { it.startMs })
        assertEquals(s.lines.map { it.text }, again.map { it.text })
    }

    @Test
    fun decodesEncodings() {
        val text = "[00:01] lain_r: Привет"
        assertEquals(text, SubtitleFile.decode(text.toByteArray(Charsets.UTF_8)))
        assertEquals(text, SubtitleFile.decode(byteArrayOf(0xEF.toByte(), 0xBB.toByte(), 0xBF.toByte()) + text.toByteArray(Charsets.UTF_8)))
        assertEquals(text, SubtitleFile.decode(text.toByteArray(charset("windows-1251"))))
    }

    @Test
    fun episodeTitle() {
        assertEquals("ТЕСТ", Episodes.titleFrom(SubtitleFile.parse(sample)))
    }
}

class EpisodesTest {
    @Test
    fun numbersFromNames() {
        assertEquals(13, Episodes.numberOf("Show_Name_13_hi10p_1080p.mkv"))
        assertEquals(7, Episodes.numberOf("/storage/ABCD-1234/Videos/Show_Name_07_hi10p_1080p.mkv"))
        assertEquals(2, Episodes.numberOf("SEL_02.txt"))
        assertEquals(11, Episodes.numberOf("[Group] Show - 11 [1080p].mkv"))
        assertEquals(4, Episodes.numberOf("lain.S01E04.mkv"))
        assertEquals(9, Episodes.numberOf("09.txt"))
        assertNull(Episodes.numberOf("notes.txt"))
    }

    @Test
    fun firstFilePerNumber() {
        val m = Episodes.byNumber(listOf("SEL_02.txt", "SEL_01.txt", "readme.txt", "SEL_01 (copy).txt"))
        assertEquals(listOf(1, 2), m.keys.toList())
        assertEquals("SEL_01 (copy).txt", m[1]) // sorted by name: " (copy)" comes before ".txt"
    }
}

class TimingTest {
    private fun line(id: Int, s: Int, text: String = "Короткая фраза") = Line(id, s * 1000L, "lain_r", text)
    private val rules = PlayRules(skipGaps = true, minGapMs = 4000, leadMs = 1000, tailMs = 700)

    @Test
    fun skipsOnlyLongSilence() {
        val lines = listOf(line(1, 10), line(2, 13), line(3, 60))
        // right after line 1: it is still being said
        assertNull(Timing.skipTarget(lines, 11_000, rules))
        // between 1 and 2 the gap is short: no jump
        assertNull(Timing.skipTarget(lines, 12_500, rules))
        // after line 2 has been said: a long silence until 60 s, jump to one second before it
        assertEquals(59_000L, Timing.skipTarget(lines, 17_000, rules))
        // already in the last second before it
        assertNull(Timing.skipTarget(lines, 58_800, rules))
        // nothing after the last line
        assertNull(Timing.skipTarget(lines, 70_000, rules))
        // switched off
        assertNull(Timing.skipTarget(lines, 17_000, rules.copy(skipGaps = false)))
    }

    @Test
    fun skipsTheStart() {
        assertEquals(29_000L, Timing.skipTarget(listOf(line(1, 30)), 0, rules))
    }

    @Test
    fun approachingTheNextLine() {
        // long silence ahead: jump
        assertEquals(59_000L, Timing.approach(60_000, 15_000, rules))
        // short gap: keep playing
        assertNull(Timing.approach(14_000, 12_000, rules))
        // past it: back to it
        assertEquals(9_000L, Timing.approach(10_000, 20_000, rules))
        // skipping off: keep playing even through a long gap
        assertNull(Timing.approach(60_000, 15_000, rules.copy(skipGaps = false)))
    }

    @Test
    fun endOfLine() {
        val lines = listOf(line(1, 10, "Очень длинная реплика, которую говорят долго и не торопясь"), line(2, 12))
        // the next line starts soon: stop just before it
        assertEquals(11_880L, Timing.endOf(lines, 0, rules))
        // the last line: its estimated length
        assertTrue(Timing.endOf(lines, 1, rules) > 12_000L + 1200L)
    }
}

class SessionTest {
    private val text = """
        [00:05] надпись: Табличка
        [00:10] lain_r: Первая
        [00:20] lain_r: — Вопрос? — Ответ.
        [00:30] lain_r: Третья
    """.trimIndent()

    private fun session() = Session.fromText(1, "SEL_01.txt", "/x/SEL_01.txt", text)

    @Test
    fun assignAndReview() {
        val s = session().assign(2, "Лэйн")
        assertEquals("Лэйн", s.line(2)!!.speaker)
        assertTrue(s.line(2)!!.reviewed)
        val r = Review(s, skipSongs = true, skipSigns = false)
        assertEquals(4, r.total)
        assertEquals(1, r.done)
        assertEquals(1, r.lainLines)
        assertEquals(1, r.nextUnreviewed()!!.id)
        assertEquals(3, r.nextUnreviewed(3)!!.id)
    }

    @Test
    fun startTimeKeepsOrder() {
        val s = session().setStart(4, 15_000)
        assertEquals(listOf(1, 2, 4, 3), s.lines.map { it.id })
        assertTrue(s.line(4)!!.timeChanged)
    }

    @Test
    fun splitTwoSpeakers() {
        val s0 = session()
        val at = Session.splitPoint(s0.line(3)!!.text)
        assertNotNull(at)
        val s = s0.split(3, at)
        assertEquals(5, s.lines.size)
        assertEquals("Вопрос?", s.line(3)!!.text)
        val second = s.lines[3]
        assertEquals("Ответ.", second.text)
        assertTrue(second.startMs in 20_010L..29_990L)
    }

    @Test
    fun insertAndDelete() {
        val s = session().insert(2, 12_000, "Пропущенная фраза", "Мика")
        assertEquals(5, s.lines.size)
        assertEquals("Пропущенная фраза", s.lines[2].text)
        assertEquals(s.lines[2].id, s.cursorId)
        val d = s.delete(s.cursorId)
        assertEquals(4, d.lines.size)
        assertEquals(3, d.cursorId)
    }

    @Test
    fun jsonRoundTrip() {
        val s = session().assign(2, "Алиса").setText(4, "Исправлено")
        val back = Session.fromJson(Session.toJson(s))
        assertEquals(s, back)
    }

    @Test
    fun dataset() {
        val s = session().assign(2, "Алиса").assign(4, "Лэйн")
        assertEquals("01 [00:30] Лэйн: Третья\n", Dataset.lainText(listOf(s)))
        val replies = Dataset.lainReplies(listOf(s))
        assertEquals(1, replies.size)
        assertEquals(listOf("Табличка", "Первая", "— Вопрос? — Ответ."), replies[0].context.map { it.text })
        assertTrue(Dataset.allLinesJsonl(listOf(s)).lines().first().contains("\"speaker\":\"Надпись\""))
    }

    @Test
    fun castMergeAddsNewNamesOnly() {
        val old = listOf(
            CastGroup("Лэйн", listOf("Лэйн")),
            CastGroup("Голоса и прочие", listOf("Нави", "Голос", "Диктор", "Мой персонаж")),
        )
        val merged = Cast.merge(old)
        val voices = merged.first { it.title == "Голоса и прочие" }.names
        // the new name comes right after the one it follows in the default list
        assertEquals(listOf("Нави", "Голос", Cast.INTRO, "Диктор"), voices.take(4))
        assertTrue("Мой персонаж" in voices)
        // nothing is repeated, every default name is there
        assertEquals(Cast.names(merged).size, merged.sumOf { it.names.size })
        assertTrue(Cast.names(Cast.default).all { it in Cast.names(merged) })
        // a list that has everything stays as it is
        assertEquals(Cast.default, Cast.merge(Cast.default))
    }

    @Test
    fun pictureQueries() {
        assertEquals("My Show Мика", Cast.pictureQuery("Мика", "/storage/ABCD-1234/My_Show"))
        assertEquals("Мика", Cast.pictureQuery("Мика", ""))
    }

    @Test
    fun lainVariants() {
        assertTrue(Cast.isLain("Лэйн"))
        assertTrue(Cast.isLain("Злая Лэйн"))
        assertTrue(Cast.isLain("Лэйн из Сети"))
        assertTrue(!Cast.isLain("Алиса"))
        assertTrue(!Cast.isLain(null))
    }
}
