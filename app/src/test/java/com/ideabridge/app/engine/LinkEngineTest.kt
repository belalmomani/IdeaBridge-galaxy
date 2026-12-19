package com.ideabridge.app.engine

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class LinkEngineTest {
    private val engine = LinkEngine()
    private fun doc(id: Long, title: String, body: String? = null) = IdeaDoc(id, title, body)

    private val chickens = listOf(
        doc(1, "تربية الدجاج البلدي"),
        doc(2, "تربية الدجاج للبيض"),
        doc(3, "تربية الدجاج"),
        doc(4, "تعلم البرمجة"),
    )

    @Test fun nearlyIdenticalNotesScoreHigh() {
        val score = engine.similarity(doc(1, "تربية الدجاج البلدي في المنزل"), doc(2, "تربية الدجاج البلدي"))
        assertTrue("score=$score", score >= 60)
    }

    @Test fun unrelatedNotesScoreZero() {
        assertEquals(0, engine.similarity(doc(1, "تربية الدجاج"), doc(2, "تعلم البرمجة")))
    }

    @Test fun diacriticsDoNotChangeTheScore() {
        val score = engine.similarity(doc(1, "تَرْبِيَةُ الدَّجَاجِ"), doc(2, "تربية الدجاج"))
        assertTrue("score=$score", score >= 95)
    }

    @Test fun veryShortNotesAreHandledSafely() {
        assertEquals(0, engine.similarity(doc(1, "و"), doc(2, "في")))
        assertTrue(engine.suggest(listOf(doc(1, "و"), doc(2, "في"))).isEmpty())
        assertTrue(engine.suggest(emptyList()).isEmpty())
        assertTrue(engine.suggest(listOf(doc(1, "تربية الدجاج"))).isEmpty())
    }

    @Test fun aWordCommonToMostNotesDoesNotLinkUnrelatedNotes() {
        val notes = listOf("تربية الدجاج", "تعلم البرمجة", "سفر الصيف", "شراء سيارة", "قراءة كتب", "رياضة المشي")
            .mapIndexed { i, t -> doc(i + 1L, "مشروع $t") }
        assertTrue(engine.suggest(notes).isEmpty())
    }

    @Test fun aNoteIsNeverComparedWithItself() {
        assertEquals(0, engine.similarity(doc(1, "تربية الدجاج"), doc(1, "تربية الدجاج")))
        val same = listOf(doc(1, "تربية الدجاج البلدي"), doc(1, "تربية الدجاج البلدي"))
        assertTrue(engine.suggest(same).isEmpty())
        engine.suggest(chickens).forEach { assertTrue(it.firstId != it.secondId) }
    }

    @Test fun eachPairAppearsOnceRegardlessOfInputOrder() {
        val forward = engine.suggest(chickens)
        val backward = engine.suggest(chickens.reversed())
        assertEquals(forward.size, forward.map { it.key }.distinct().size)
        assertEquals(forward.map { it.key }.toSet(), backward.map { it.key }.toSet())
    }

    @Test fun resultsAreSortedByScore() {
        val scores = engine.suggest(chickens).map { it.score }
        assertTrue(scores.size >= 2)
        assertEquals(scores.sortedDescending(), scores)
    }

    @Test fun existingAndRejectedPairsAreExcludedWithoutTouchingTheInput() {
        val all = engine.suggest(chickens)
        val first = all.first()
        val withoutExisting = engine.suggest(chickens, existingPairs = setOf(first.key))
        assertFalse(withoutExisting.any { it.key == first.key })
        val withoutRejected = engine.suggest(chickens, rejectedKeys = setOf(first.key))
        assertFalse(withoutRejected.any { it.key == first.key })
        assertEquals(all.size - 1, withoutRejected.size)
        assertEquals(4, chickens.size) // لم تتغير قائمة الملاحظات
    }

    @Test fun reasonComesFromTheActualSharedWords() {
        val a = doc(1, "تربية الدجاج")
        val b = doc(2, "تغذية الدجاج")
        val s = engine.suggest(listOf(a, b)).single()
        assertEquals(listOf("الدجاج"), s.sharedTerms)
        assertEquals(engine.similarity(a, b), s.score)
        assertEquals(LinkStrength.MEDIUM, s.strength)

        val other = engine.suggest(listOf(doc(1, "إدارة مصروفات المزرعة"), doc(2, "حساب مصروفات المزرعة"))).single()
        assertEquals(setOf("مصروفات", "المزرعة"), other.sharedTerms.toSet())
    }

    @Test fun strengthFollowsTheScore() {
        val strong = engine.suggest(chickens).first { it.key == pairKey(1, 3) }
        assertEquals(LinkStrength.STRONG, strong.strength)
        val medium = engine.suggest(chickens).first { it.key == pairKey(1, 2) }
        assertEquals(LinkStrength.MEDIUM, medium.strength)
    }

    @Test fun thresholdAndCapAreConfigurable() {
        assertEquals(2, LinkEngine(EngineConfig(maxSuggestions = 2)).suggest(chickens).size)
        assertTrue(LinkEngine(EngineConfig(similarityThreshold = 90)).suggest(chickens).isEmpty())
    }

    @Test fun problemAndSolutionCuesGiveAProblemSolutionSuggestionWithTheProblemFirst() {
        val problem = doc(1, "تقليل هدر الأعلاف في المزرعة")
        val solution = doc(2, "تطبيق لمتابعة الأعلاف في المزرعة")
        for (input in listOf(listOf(problem, solution), listOf(solution, problem))) {
            val s = engine.suggest(input).single()
            assertEquals(SuggestionType.PROBLEM_SOLUTION, s.type)
            assertEquals(1L, s.firstId)
            assertEquals(2L, s.secondId)
            assertTrue(s.cues.containsAll(listOf("هدر", "تطبيق")))
        }
    }

    @Test fun anExplicitCauseCueMakesThatNoteTheCause() {
        val cause = doc(1, "الحرارة العالية تسبب نفوق الدجاج")
        val effect = doc(2, "نفوق الدجاج في الصيف")
        for (input in listOf(listOf(cause, effect), listOf(effect, cause))) {
            val s = engine.suggest(input).single()
            assertEquals(SuggestionType.CAUSE_EFFECT, s.type)
            assertEquals(1L, s.firstId)
            assertEquals(listOf("تسبب"), s.cues)
        }
    }

    @Test fun withoutAnExplicitCueOrWhenBothClaimCausationTheTypeStaysSimilarity() {
        val plain = engine.suggest(listOf(doc(1, "تربية الدجاج"), doc(2, "تغذية الدجاج"))).single()
        assertEquals(SuggestionType.SIMILARITY, plain.type)
        assertTrue(plain.cues.isEmpty())
        val both = engine.suggest(listOf(doc(1, "الحرارة تسبب نفوق الدجاج"), doc(2, "الإهمال يسبب نفوق الدجاج"))).single()
        assertEquals(SuggestionType.SIMILARITY, both.type)
    }

    @Test fun differentActionWordsOnTheSameTopicGiveAComplementSuggestion() {
        val record = doc(1, "تسجيل مصروفات المزرعة الشهرية")
        val measure = doc(2, "قياس إنتاج المزرعة الشهرية")
        for (input in listOf(listOf(record, measure), listOf(measure, record))) {
            val s = engine.suggest(input).single()
            assertEquals(SuggestionType.COMPLEMENT, s.type)
            assertTrue(s.cues.containsAll(listOf("تسجيل", "قياس")))
            assertTrue(s.sharedTerms.isNotEmpty())
        }
    }

    @Test fun theSameActionWordInBothNotesIsNotAComplement() {
        val a = doc(1, "تسجيل مصروفات المزرعة الشهرية")
        val b = doc(2, "تسجيل إنتاج المزرعة الشهرية")
        val s = engine.suggest(listOf(a, b)).single()
        assertEquals(SuggestionType.SIMILARITY, s.type)
    }

    @Test fun anActionNoteAndAPlainTopicNoteGiveAMergeOpportunityWithTheMethodFirst() {
        val method = doc(1, "متابعة إنتاج الدجاج البلدي")
        val topic = doc(2, "تربية الدجاج البلدي")
        for (input in listOf(listOf(method, topic), listOf(topic, method))) {
            val s = engine.suggest(input).single()
            assertEquals(SuggestionType.MERGE_OPPORTUNITY, s.type)
            assertEquals(1L, s.firstId)
            assertEquals(listOf("متابعة"), s.cues)
        }
    }

    @Test fun weakOverlapIsLabelledPossibleAndNeverGetsAnInventedExplanation() {
        val a = doc(1, "تسجيل مصروفات المزرعة الشهرية")
        val b = doc(2, "قياس إنتاج المزرعة الشهرية")
        val weak = LinkEngine(EngineConfig(similarityThreshold = 40, possibleBelow = 40)).suggest(listOf(a, b)).single()
        assertEquals(SuggestionType.POSSIBLE, weak.type)
        assertEquals(LinkStrength.WEAK, weak.strength)
        assertTrue(weak.cues.isEmpty())
        assertTrue(weak.sharedTerms.isNotEmpty())
    }

    @Test fun overlapBelowTheMinimumScoreProducesNoSuggestion() {
        val a = doc(1, "تسجيل مصروفات الأعلاف المزرعة")
        val b = doc(2, "قياس إنتاج البيض المزرعة")
        assertTrue(engine.similarity(a, b) < EngineConfig().minScore)
        assertTrue(engine.suggest(listOf(a, b)).isEmpty())
    }
}
