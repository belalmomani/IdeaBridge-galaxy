package com.ideabridge.app.engine

import com.ideabridge.app.IdeaRules

enum class MergeTemplate {
    PROBLEM_SOLUTION, CAUSE_EFFECT, MERGED_CHECKLIST, COMBINED,
    /** ربط التسجيل بالقياس والتحليل. */
    RECORD_MEASURE,
    /** تحويل عملية يدوية إلى أداة رقمية. */
    MANUAL_TO_DIGITAL,
    /** تحويل مجموعة معلومات إلى نظام متابعة. */
    INFO_TO_TRACKING,
    /** استخدام وسيلة (أداة أو نظام) في مجال جديد. */
    METHOD_IN_NEW_FIELD,
    /** دمج مجالين لا يجمعهما نصيًا شيء حتى الآن. */
    TWO_DOMAINS,
}

/** اقتراح ملاحظة جديدة ناتجة عن دمج ملاحظتين. لا يُحفظ شيء إلا بموافقة المستخدم. */
data class MergeProposal(val title: String, val body: String, val template: MergeTemplate, val basis: List<String>)

sealed interface MergeResult {
    data class Ok(val proposals: List<MergeProposal>) : MergeResult
    data class NeedMore(val reason: String) : MergeResult
}

/**
 * يقترح دمج ملاحظتين بقوالب واضحة (لا توليد عشوائي): قائمة موحدة، مشكلة وحل، سبب ونتيجة، تسجيل وقياس،
 * يدوي إلى رقمي، معلومات إلى متابعة، وسيلة في مجال جديد، مجالان مختلفان، أو جمع عام.
 * كل قالب يظهر فقط حين تتوفر له إشارات صريحة في نص الملاحظتين، وتُعرض هذه الإشارات سببًا للاقتراح.
 * القوالب هيكل مساعد للتفكير، وليست نتيجة مؤكدة.
 */
object NoteMerger {
    const val DISCLAIMER = "هذا اقتراح توليدي يحتاج إلى تقييمك، وليس نتيجة مؤكدة."
    private val MARKERS = listOf(ListEditing.UNCHECKED, ListEditing.CHECKED, ListEditing.BULLET)

    /**
     * @param first/second بترتيب الدور إن كان النوع PROBLEM_SOLUTION (المشكلة أولًا) أو CAUSE_EFFECT (السبب أولًا).
     * @param shared الكلمات المشتركة المعروفة من المحرك (لإظهارها في القالب العام).
     */
    fun propose(
        first: IdeaDoc,
        second: IdeaDoc,
        type: SuggestionType = SuggestionType.SIMILARITY,
        shared: List<String> = emptyList(),
        cues: List<String> = emptyList(),
    ): MergeResult {
        if (first.id == second.id) return MergeResult.NeedMore("اختر ملاحظتين مختلفتين.")
        val aBody = first.description.orEmpty().trim()
        val bBody = second.description.orEmpty().trim()
        if (first.title.isBlank() || second.title.isBlank()) return MergeResult.NeedMore("إحدى الملاحظتين بلا محتوى كافٍ.")

        val proposals = ArrayList<MergeProposal>()
        when (type) {
            SuggestionType.PROBLEM_SOLUTION -> proposals.add(problemSolution(first, second, aBody, bBody, cues))
            SuggestionType.CAUSE_EFFECT -> proposals.add(causeEffect(first, second, aBody, bBody, cues))
            else -> Unit // التشابه والأنواع الأخرى: قوالب الإشارات الصريحة أدناه والقالب العام
        }
        mergedChecklist(first, second, aBody, bBody)?.let { proposals.add(it) }
        val firstAction = cuesIn(first, Lexicon.ACTION)
        val secondAction = cuesIn(second, Lexicon.ACTION)
        if (firstAction.isNotEmpty() || secondAction.isNotEmpty()) {
            proposals.add(recordMeasure(first, second, aBody, bBody, (firstAction + secondAction).distinct()))
        }
        val firstManual = cuesIn(first, Lexicon.MANUAL)
        val secondManual = cuesIn(second, Lexicon.MANUAL)
        if (firstManual.isNotEmpty() || secondManual.isNotEmpty()) {
            val manualFirst = firstManual.isNotEmpty()
            proposals.add(
                manualToDigital(
                    manual = if (manualFirst) first else second, other = if (manualFirst) second else first,
                    cues = if (manualFirst) firstManual else secondManual,
                )
            )
        }
        val infoCues = (cuesIn(first, Lexicon.INFO) + cuesIn(second, Lexicon.INFO)).distinct()
        if (infoCues.isNotEmpty()) proposals.add(infoToTracking(first, second, aBody, bBody, infoCues))
        if (type != SuggestionType.PROBLEM_SOLUTION) methodInNewField(first, second)?.let { proposals.add(it) }
        if (shared.isEmpty()) proposals.add(twoDomains(first, second, aBody, bBody))
        proposals.add(combined(first, second, aBody, bBody, shared))
        return MergeResult.Ok(proposals)
    }

    private fun problemSolution(a: IdeaDoc, b: IdeaDoc, aBody: String, bBody: String, cues: List<String>): MergeProposal {
        val body = buildString {
            append("المشكلة: ").append(a.title.trim()).append('\n')
            if (aBody.isNotEmpty()) append(aBody).append('\n')
            append("\nالحل المحتمل: ").append(b.title.trim()).append('\n')
            if (bBody.isNotEmpty()) append(bBody).append('\n')
            append("\nخطوات للتجربة:\n")
            append("☐ تحديد حجم المشكلة وقياسها قبل أي تغيير\n")
            append("☐ تجربة الحل على نطاق صغير\n")
            append("☐ مقارنة النتيجة بالقياس الأول")
        }
        return MergeProposal(
            title = limitTitle("حل «${a.title.trim()}» عبر «${b.title.trim()}»"),
            body = body,
            template = MergeTemplate.PROBLEM_SOLUTION,
            basis = listOf("إشارات صريحة في النص: " + cues.distinct().joinToString("، ") { "«$it»" }),
        )
    }

    private fun causeEffect(a: IdeaDoc, b: IdeaDoc, aBody: String, bBody: String, cues: List<String>): MergeProposal {
        val body = buildString {
            append("السبب المحتمل: ").append(a.title.trim()).append('\n')
            if (aBody.isNotEmpty()) append(aBody).append('\n')
            append("\nالنتيجة: ").append(b.title.trim()).append('\n')
            if (bBody.isNotEmpty()) append(bBody).append('\n')
            append("\nما يلزم التحقق منه:\n")
            append("☐ هل العلاقة سببية فعلًا أم مجرد تزامن؟\n")
            append("☐ ما الدليل الذي يدعمها؟")
        }
        return MergeProposal(
            title = limitTitle("علاقة «${a.title.trim()}» بـ«${b.title.trim()}»"),
            body = body,
            template = MergeTemplate.CAUSE_EFFECT,
            basis = listOf("إشارات صريحة في النص: " + cues.distinct().joinToString("، ") { "«$it»" }),
        )
    }

    /** إشارات القائمة المطابقة في عنوان الملاحظة ونصها (بالكتابة الأصلية). */
    private fun cuesIn(doc: IdeaDoc, lexicon: Set<String>): List<String> =
        ArabicText.tokens(doc.title + "\n" + doc.description.orEmpty())
            .filter { Lexicon.cueKey(it.norm) in lexicon }
            .map { it.original }
            .distinct()

    private fun cueBasis(cues: List<String>): List<String> =
        listOf("إشارات صريحة في النص: " + cues.distinct().joinToString("، ") { "«$it»" })

    private fun recordMeasure(a: IdeaDoc, b: IdeaDoc, aBody: String, bBody: String, cues: List<String>): MergeProposal {
        val body = buildString {
            append("— «").append(a.title.trim()).append("»:\n").append(aBody.ifEmpty { a.title.trim() }).append("\n\n")
            append("— «").append(b.title.trim()).append("»:\n").append(bBody.ifEmpty { b.title.trim() }).append("\n\n")
            append("من التسجيل إلى القرار:\n")
            append("☐ ما الذي يُسجَّل بانتظام؟\n")
            append("☐ ما الذي يُقاس من هذه التسجيلات؟\n")
            append("☐ كيف تُحلَّل النتائج لاتخاذ قرار؟")
        }
        return MergeProposal(
            title = limitTitle("تسجيل وقياس وتحليل: «${a.title.trim()}» و«${b.title.trim()}»"),
            body = body, template = MergeTemplate.RECORD_MEASURE, basis = cueBasis(cues),
        )
    }

    private fun manualToDigital(manual: IdeaDoc, other: IdeaDoc, cues: List<String>): MergeProposal {
        val manualBody = manual.description.orEmpty().trim()
        val otherBody = other.description.orEmpty().trim()
        val body = buildString {
            append("العملية اليدوية: ").append(manual.title.trim()).append('\n')
            if (manualBody.isNotEmpty()) append(manualBody).append('\n')
            append("\nما تريد ربطه بها: ").append(other.title.trim()).append('\n')
            if (otherBody.isNotEmpty()) append(otherBody).append('\n')
            append("\nمن اليدوي إلى الرقمي:\n")
            append("☐ ما الخطوات اليدوية التي تتكرر كل مرة؟\n")
            append("☐ أيها يمكن أن تؤديه أداة بسيطة؟\n")
            append("☐ ما أصغر نسخة يمكن تجربتها؟")
        }
        return MergeProposal(
            title = limitTitle("من اليدوي إلى الرقمي: «${manual.title.trim()}»"),
            body = body, template = MergeTemplate.MANUAL_TO_DIGITAL, basis = cueBasis(cues),
        )
    }

    private fun infoToTracking(a: IdeaDoc, b: IdeaDoc, aBody: String, bBody: String, cues: List<String>): MergeProposal {
        val body = buildString {
            append("المعلومات المتوفرة:\n")
            append("— ").append(a.title.trim()).append(if (aBody.isNotEmpty()) "\n$aBody" else "").append("\n")
            append("— ").append(b.title.trim()).append(if (bBody.isNotEmpty()) "\n$bBody" else "").append("\n")
            append("\nلتحويلها إلى نظام متابعة:\n")
            append("☐ ما الذي يتغير مع الوقت ويحتاج إلى متابعة؟\n")
            append("☐ كم مرة يُحدَّث ومن يحدّثه؟\n")
            append("☐ كيف يُعرض (جدول، تذكير، ملخص)؟")
        }
        return MergeProposal(
            title = limitTitle("نظام متابعة من «${a.title.trim()}» و«${b.title.trim()}»"),
            body = body, template = MergeTemplate.INFO_TO_TRACKING, basis = cueBasis(cues),
        )
    }

    /** وسيلة (أداة/نظام) في مجال آخر: الوسيلة ملاحظة فيها إشارة حل، والمجال ملاحظة بلا إشارة حل ولا مشكلة. */
    private fun methodInNewField(a: IdeaDoc, b: IdeaDoc): MergeProposal? {
        val aTool = cuesIn(a, Lexicon.SOLUTION)
        val bTool = cuesIn(b, Lexicon.SOLUTION)
        val (tool, field, toolCues) = when {
            aTool.isNotEmpty() && bTool.isEmpty() && cuesIn(b, Lexicon.PROBLEM).isEmpty() -> Triple(a, b, aTool)
            bTool.isNotEmpty() && aTool.isEmpty() && cuesIn(a, Lexicon.PROBLEM).isEmpty() -> Triple(b, a, bTool)
            else -> return null
        }
        val body = buildString {
            append("الوسيلة: ").append(tool.title.trim()).append('\n')
            tool.description.orEmpty().trim().takeIf { it.isNotEmpty() }?.let { append(it).append('\n') }
            append("\nالمجال الجديد: ").append(field.title.trim()).append('\n')
            field.description.orEmpty().trim().takeIf { it.isNotEmpty() }?.let { append(it).append('\n') }
            append("\nأسئلة:\n")
            append("☐ ما الذي يميز هذا المجال عن المجال الأصلي للوسيلة؟\n")
            append("☐ ما الذي يلزم تعديله في الوسيلة لتناسبه؟")
        }
        return MergeProposal(
            title = limitTitle("«${tool.title.trim()}» في مجال «${field.title.trim()}»"),
            body = body, template = MergeTemplate.METHOD_IN_NEW_FIELD, basis = cueBasis(toolCues),
        )
    }

    private fun twoDomains(a: IdeaDoc, b: IdeaDoc, aBody: String, bBody: String): MergeProposal {
        val body = buildString {
            append("المجال الأول: ").append(a.title.trim()).append('\n')
            if (aBody.isNotEmpty()) append(aBody).append('\n')
            append("\nالمجال الثاني: ").append(b.title.trim()).append('\n')
            if (bBody.isNotEmpty()) append(bBody).append('\n')
            append("\nما الذي قد يجمعهما؟\n")
            append("☐ ما الذي يملكه كل مجال ويحتاجه الآخر؟\n")
            append("☐ هل هناك مستخدم أو مشكلة مشتركة؟")
        }
        return MergeProposal(
            title = limitTitle("«${a.title.trim()}» + «${b.title.trim()}»: مجالان مختلفان"),
            body = body, template = MergeTemplate.TWO_DOMAINS,
            basis = listOf("لا كلمات مشتركة بين الملاحظتين، فالقالب أسئلة للتفكير وليس نتيجة تحليل"),
        )
    }

    /** يوحّد بنود قائمتين: يحذف المكرر (بعد توحيد الكتابة) ويحتفظ بحالة «منجز» إن وُجدت في أي منهما. */
    private fun mergedChecklist(a: IdeaDoc, b: IdeaDoc, aBody: String, bBody: String): MergeProposal? {
        val itemsA = listItems(aBody)
        val itemsB = listItems(bBody)
        if (itemsA.isEmpty() || itemsB.isEmpty()) return null
        val order = ArrayList<String>()
        val byKey = HashMap<String, Pair<String, String>>() // مفتاح المقارنة → (العلامة، النص)
        var duplicates = 0
        for ((marker, text) in itemsA + itemsB) {
            val key = ArabicText.normalizeChars(text).trim()
            val existing = byKey[key]
            if (existing == null) {
                byKey[key] = marker to text
                order.add(key)
            } else {
                duplicates++
                if (marker == ListEditing.CHECKED && existing.first != ListEditing.BULLET) {
                    byKey[key] = ListEditing.CHECKED to existing.second
                }
            }
        }
        val lines = order.map { key -> byKey.getValue(key).let { it.first + it.second } }
        return MergeProposal(
            title = limitTitle("قائمة موحدة: «${a.title.trim()}» + «${b.title.trim()}»"),
            body = lines.joinToString("\n"),
            template = MergeTemplate.MERGED_CHECKLIST,
            basis = listOf("${lines.size} بندًا، وتم حذف $duplicates بندًا مكررًا"),
        )
    }

    private fun combined(a: IdeaDoc, b: IdeaDoc, aBody: String, bBody: String, shared: List<String>): MergeProposal {
        val body = buildString {
            if (shared.isNotEmpty()) {
                append("ما يجمعهما: ").append(shared.distinct().take(5).joinToString("، ") { "«$it»" }).append("\n\n")
            }
            append("— من «").append(a.title.trim()).append("»:\n").append(aBody.ifEmpty { a.title.trim() }).append("\n\n")
            append("— من «").append(b.title.trim()).append("»:\n").append(bBody.ifEmpty { b.title.trim() }).append("\n\n")
            append("أسئلة للمتابعة:\n")
            append("☐ كيف تخدم «").append(a.title.trim()).append("» الهدف من «").append(b.title.trim()).append("»؟\n")
            append("☐ ما الخطوة الأولى لجمعهما عمليًا؟")
        }
        return MergeProposal(
            title = limitTitle("«${a.title.trim()}» و«${b.title.trim()}» معًا"),
            body = body,
            template = MergeTemplate.COMBINED,
            basis = listOf(
                if (shared.isEmpty()) "لا كلمات مشتركة معروفة" else "كلمات مشتركة: " + shared.distinct().take(5).joinToString("، ") { "«$it»" },
            ),
        )
    }

    private fun listItems(body: String): List<Pair<String, String>> =
        body.lines().mapNotNull { line ->
            val marker = MARKERS.firstOrNull { line.startsWith(it) } ?: return@mapNotNull null
            val text = line.removePrefix(marker).trim()
            if (text.isEmpty()) null else marker to text
        }

    private fun limitTitle(t: String): String =
        if (t.length <= IdeaRules.MAX_LENGTH) t else t.take(IdeaRules.MAX_LENGTH - 1) + "…"
}
