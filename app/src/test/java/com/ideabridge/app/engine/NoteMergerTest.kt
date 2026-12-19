package com.ideabridge.app.engine

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class NoteMergerTest {
    private fun doc(id: Long, title: String, body: String? = null) = IdeaDoc(id, title, body)
    private fun ok(r: MergeResult) = (r as MergeResult.Ok).proposals

    @Test fun twoChecklistsAreMergedWithoutDuplicatesAndKeepDoneState() {
        val a = doc(1, "مشتريات الصباح", "☐ حليب\n☐ خبز")
        val b = doc(2, "مشتريات المساء", "☑ خبز\n☐ بيض\n• جبن")
        val merged = ok(NoteMerger.propose(a, b)).first { it.template == MergeTemplate.MERGED_CHECKLIST }
        assertEquals("☐ حليب\n☑ خبز\n☐ بيض\n• جبن", merged.body)
        assertTrue(merged.basis.single().contains("حذف 1"))
    }

    @Test fun problemSolutionTemplateComesFirstAndUsesTheRealTitlesAndCues() {
        val problem = doc(1, "تقليل هدر الأعلاف", "نخسر كثيرًا كل أسبوع")
        val solution = doc(2, "تطبيق لمتابعة الأعلاف")
        val first = ok(NoteMerger.propose(problem, solution, SuggestionType.PROBLEM_SOLUTION, emptyList(), listOf("هدر", "تطبيق"))).first()
        assertEquals(MergeTemplate.PROBLEM_SOLUTION, first.template)
        assertTrue(first.title.contains("تقليل هدر الأعلاف") && first.title.contains("تطبيق لمتابعة الأعلاف"))
        assertTrue(first.body.contains("نخسر كثيرًا كل أسبوع"))
        assertTrue(first.basis.single().contains("هدر"))
    }

    @Test fun causeEffectTemplateAsksForEvidenceInsteadOfClaimingCausation() {
        val first = ok(
            NoteMerger.propose(doc(1, "الحرارة العالية"), doc(2, "نفوق الدجاج"), SuggestionType.CAUSE_EFFECT, emptyList(), listOf("تسبب"))
        ).first()
        assertEquals(MergeTemplate.CAUSE_EFFECT, first.template)
        assertTrue(first.body.contains("هل العلاقة سببية فعلًا"))
    }

    @Test fun theGeneralTemplateIsAlwaysAvailableAndShowsSharedWords() {
        val proposals = ok(NoteMerger.propose(doc(1, "تربية الدجاج"), doc(2, "تغذية الدجاج"), shared = listOf("الدجاج")))
        assertEquals(1, proposals.size)
        val p = proposals.single()
        assertEquals(MergeTemplate.COMBINED, p.template)
        assertTrue(p.body.contains("«الدجاج»") && p.body.contains("تربية الدجاج") && p.body.contains("تغذية الدجاج"))
    }

    @Test fun differentTypesGiveDifferentTextNotOneTemplateWithWordsSwapped() {
        val a = doc(1, "تقليل هدر الأعلاف")
        val b = doc(2, "تطبيق لمتابعة الأعلاف")
        val bodies = ok(NoteMerger.propose(a, b, SuggestionType.PROBLEM_SOLUTION, listOf("الأعلاف"), listOf("هدر"))).map { it.body }
        assertEquals(bodies.size, bodies.distinct().size)
        assertTrue(bodies.size >= 2)
    }

    @Test fun invalidInputGivesAnExplanationNotAFakeResult() {
        assertTrue(NoteMerger.propose(doc(1, "أ"), doc(1, "أ")) is MergeResult.NeedMore)
        assertTrue(NoteMerger.propose(doc(1, "  "), doc(2, "ب")) is MergeResult.NeedMore)
    }

    @Test fun titlesNeverExceedTheLimit() {
        val long = "ا".repeat(120)
        ok(NoteMerger.propose(doc(1, long), doc(2, long))).forEach { assertTrue(it.title.length <= 140) }
    }

    private fun templates(r: MergeResult) = ok(r).map { it.template }

    @Test fun recordingNoteGetsTheRecordMeasureTemplateWithItsExplicitCue() {
        val result = NoteMerger.propose(doc(1, "تربية الدجاج"), doc(2, "تسجيل المصروفات"))
        val p = ok(result).first { it.template == MergeTemplate.RECORD_MEASURE }
        assertTrue(p.basis.single().contains("تسجيل"))
        assertTrue(p.title.contains("تربية الدجاج") && p.title.contains("تسجيل المصروفات"))
    }

    @Test fun manualProcessGetsTheManualToDigitalTemplate() {
        val p = ok(NoteMerger.propose(doc(1, "دفتر الحسابات اليدوي"), doc(2, "تطبيق هاتف")))
            .first { it.template == MergeTemplate.MANUAL_TO_DIGITAL }
        assertTrue(p.body.contains("العملية اليدوية: دفتر الحسابات اليدوي"))
        assertTrue(p.basis.single().contains("يدوي"))
    }

    @Test fun aListOfInformationGetsTheTrackingTemplate() {
        val p = ok(NoteMerger.propose(doc(1, "قائمة العملاء"), doc(2, "مواعيد الزيارات")))
            .first { it.template == MergeTemplate.INFO_TO_TRACKING }
        assertTrue(p.basis.single().contains("قائمة"))
    }

    @Test fun aToolNoteAndAPlainNoteGiveAMethodInANewField() {
        val p = ok(NoteMerger.propose(doc(1, "مطعم صغير"), doc(2, "تطبيق لتسجيل الطلبات")))
            .first { it.template == MergeTemplate.METHOD_IN_NEW_FIELD }
        assertTrue(p.title.contains("تطبيق لتسجيل الطلبات") && p.title.contains("مطعم صغير"))
        assertTrue(p.body.contains("الوسيلة: تطبيق لتسجيل الطلبات"))
        assertTrue(p.body.contains("المجال الجديد: مطعم صغير"))
        // مع نوع «مشكلة وحل» لا يظهر هذا القالب لأن القالب الأول يغطيه
        val ps = templates(NoteMerger.propose(doc(1, "تقليل هدر الأعلاف"), doc(2, "تطبيق لمتابعة الأعلاف"), SuggestionType.PROBLEM_SOLUTION, listOf("الأعلاف"), listOf("هدر")))
        assertTrue(MergeTemplate.METHOD_IN_NEW_FIELD !in ps)
    }

    @Test fun twoDomainsTemplateAppearsOnlyWhenThereAreNoSharedWords() {
        val none = templates(NoteMerger.propose(doc(1, "تربية الدجاج"), doc(2, "تعلم البرمجة")))
        assertTrue(MergeTemplate.TWO_DOMAINS in none)
        val withShared = templates(NoteMerger.propose(doc(1, "تربية الدجاج"), doc(2, "تغذية الدجاج"), shared = listOf("الدجاج")))
        assertTrue(MergeTemplate.TWO_DOMAINS !in withShared)
    }

    @Test fun aRichPairGivesEveryTemplateOnceWithDistinctTextAndNoExtraClaims() {
        val first = doc(1, "تربية الدجاج", "تسجيل يدوي في دفتر")
        val second = doc(2, "تطبيق الهاتف", "قائمة بيانات")
        val proposals = ok(NoteMerger.propose(first, second))
        assertEquals(
            setOf(
                MergeTemplate.RECORD_MEASURE, MergeTemplate.MANUAL_TO_DIGITAL, MergeTemplate.INFO_TO_TRACKING,
                MergeTemplate.METHOD_IN_NEW_FIELD, MergeTemplate.TWO_DOMAINS, MergeTemplate.COMBINED,
            ),
            proposals.map { it.template }.toSet(),
        )
        assertEquals(proposals.size, proposals.map { it.template }.distinct().size)
        assertEquals(proposals.size, proposals.map { it.body }.distinct().size)
        assertTrue(proposals.all { it.title.length <= 140 && it.basis.isNotEmpty() })
        // لا يخترع تفاصيل لم يكتبها المستخدم (مثل أعلاف أو أدوية)
        assertTrue(proposals.none { p -> listOf("أعلاف", "أدوية", "ربحية").any { p.body.contains(it) } })
    }
}
