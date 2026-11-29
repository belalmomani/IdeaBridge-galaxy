package com.ideabridge.app.engine

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class IndirectLinksTest {
    private fun edges(vararg p: Pair<Long, Long>) = p.toList()

    @Test fun aChainGivesAPathThroughTheMiddleNote() {
        val result = IndirectLinks.find(edges(1L to 2L, 2L to 3L))
        val link = result.single()
        assertEquals(listOf(1L, 2L, 3L), link.path)
        assertEquals(listOf(2L), link.viaIds)
        assertEquals(2, link.hops)
        assertFalse(link.usesSuggested)
    }

    @Test fun noPathIsInventedWhenThereIsNoChain() {
        assertTrue(IndirectLinks.find(emptyList()).isEmpty())
        assertTrue(IndirectLinks.find(edges(1L to 2L)).isEmpty())
        // ملاحظتان منفصلتان لا يجمعهما أي مسار
        assertTrue(IndirectLinks.find(edges(1L to 2L, 3L to 4L)).isEmpty())
    }

    @Test fun everyStepOfEveryPathIsARealInputEdge() {
        val input = edges(1L to 2L, 2L to 3L, 3L to 4L, 5L to 3L)
        val real = input.map { pairKey(it.first, it.second) }.toSet()
        val result = IndirectLinks.find(input)
        assertTrue(result.isNotEmpty())
        for (link in result) {
            assertTrue(link.path.zipWithNext().all { pairKey(it.first, it.second) in real })
        }
    }

    @Test fun aPairThatAlreadyHasASavedLinkIsNotReportedAsIndirect() {
        // مثلث: كل زوج مرتبط مباشرة، فلا شيء غير مباشر
        assertTrue(IndirectLinks.find(edges(1L to 2L, 2L to 3L, 1L to 3L)).isEmpty())
        // الاتجاه لا يغيّر شيئًا
        assertTrue(IndirectLinks.find(edges(1L to 2L, 3L to 2L, 3L to 1L)).isEmpty())
    }

    @Test fun pathsAreLimitedByLength() {
        val chain = edges(1L to 2L, 2L to 3L, 3L to 4L, 4L to 5L)
        val keys = IndirectLinks.find(chain, maxHops = 3).map { it.key }
        assertTrue(pairKey(1, 4) in keys)
        assertFalse(pairKey(1, 5) in keys) // أربع حلقات: أطول من الحد
        assertTrue(IndirectLinks.find(chain, maxHops = 1).isEmpty())
        val twoOnly = IndirectLinks.find(chain, maxHops = 2)
        assertTrue(twoOnly.all { it.hops == 2 })
    }

    @Test fun resultsAreCappedAndEachPairAppearsOnce() {
        // نجمة: 1 مرتبطة بـ 2..9، فكل زوجين من 2..9 مرتبطان بمسار عبر 1
        val star = (2L..9L).map { 1L to it }
        val all = IndirectLinks.find(star, maxResults = 100)
        assertEquals(28, all.size) // C(8,2)
        assertEquals(all.size, all.map { it.key }.distinct().size)
        assertTrue(all.all { it.viaIds == listOf(1L) })
        assertEquals(5, IndirectLinks.find(star, maxResults = 5).size)
    }

    @Test fun pathsNeverRepeatANote() {
        val cycle = edges(1L to 2L, 2L to 3L, 3L to 4L, 4L to 1L, 2L to 4L)
        for (link in IndirectLinks.find(cycle)) {
            assertEquals(link.path.size, link.path.distinct().size)
        }
    }

    @Test fun selfLoopsAreIgnored() {
        assertTrue(IndirectLinks.find(edges(1L to 1L, 2L to 2L)).isEmpty())
        assertEquals(listOf(1L, 2L, 3L), IndirectLinks.find(edges(1L to 1L, 1L to 2L, 2L to 3L)).single().path)
    }

    @Test fun rejectedPairsAreNotShown() {
        val result = IndirectLinks.find(edges(1L to 2L, 2L to 3L), rejectedKeys = setOf(pairKey(1, 3)))
        assertTrue(result.isEmpty())
    }

    @Test fun suggestedEdgesAreOnlyUsedWhenNeededAndAreMarked() {
        // 1-2 محفوظ و2-3 اقتراح فقط
        val withSuggestion = IndirectLinks.find(savedEdges = edges(1L to 2L), suggestedEdges = edges(2L to 3L)).single()
        assertEquals(listOf(1L, 2L, 3L), withSuggestion.path)
        assertTrue(withSuggestion.usesSuggested)

        // إن وُجد مسار محفوظ بالكامل فهو المعروض ولا يُعلَّم بالاقتراح
        val preferSaved = IndirectLinks.find(
            savedEdges = edges(1L to 2L, 2L to 3L), suggestedEdges = edges(1L to 4L, 4L to 3L),
        ).first { it.key == pairKey(1, 3) }
        assertEquals(listOf(1L, 2L, 3L), preferSaved.path)
        assertFalse(preferSaved.usesSuggested)
    }

    @Test fun aPairWithADirectSuggestionIsNotAlsoListedAsIndirect() {
        val result = IndirectLinks.find(savedEdges = edges(1L to 2L, 2L to 3L), suggestedEdges = edges(1L to 3L))
        assertTrue(result.isEmpty())
    }

    @Test fun savedOnlyPathsComeBeforeThoseUsingSuggestionsAndShortBeforeLong() {
        val result = IndirectLinks.find(
            savedEdges = edges(1L to 2L, 2L to 3L, 3L to 4L, 10L to 11L),
            suggestedEdges = edges(11L to 12L),
        )
        val flags = result.map { it.usesSuggested }
        assertEquals(flags.sortedBy { it }, flags)
        val savedHops = result.filter { !it.usesSuggested }.map { it.hops }
        assertEquals(savedHops.sorted(), savedHops)
    }

    @Test fun outputDoesNotDependOnInputOrder() {
        val a = edges(1L to 2L, 2L to 3L, 3L to 4L)
        val b = a.reversed().map { it.second to it.first }
        assertEquals(IndirectLinks.find(a), IndirectLinks.find(b))
    }
}
