package com.ideabridge.app.engine

enum class LinkStrength { STRONG, MEDIUM, WEAK }

/**
 * نوع الاقتراح. كل نوع غير «تشابه» له قاعدة صريحة وإشارات من Lexicon، ولا يُقترح بالتخمين:
 * - PROBLEM_SOLUTION / CAUSE_EFFECT: إشارات المشكلة والحل أو السبب والنتيجة.
 * - COMPLEMENT (تكامل): كلتا الملاحظتين تحتوي فعل عمل مختلفًا (مثل «تسجيل» و«قياس») مع كلمة مشتركة.
 * - MERGE_OPPORTUNITY (فرصة دمج): إحداهما تحتوي فعل عمل أو أداة والأخرى موضوع بلا إشارات، مع كلمة مشتركة.
 * - POSSIBLE (ارتباط محتمل): كلمات مشتركة بدرجة ضعيفة فقط؛ لا يُدّعى له تفسير.
 * - SIMILARITY: كلمات مشتركة بدرجة كافية دون إشارة أقوى.
 */
enum class SuggestionType { SIMILARITY, PROBLEM_SOLUTION, CAUSE_EFFECT, COMPLEMENT, MERGE_OPPORTUNITY, POSSIBLE }

/** اقتراح رابط بين ملاحظتين، مبني فقط على الكلمات المشتركة؛ ليس فهمًا للمعنى ولا نتيجة مؤكدة. */
data class LinkSuggestion(
    val firstId: Long,
    val secondId: Long,
    /** درجة التشابه النصي من 0 إلى 100 (ليست احتمال صحة العلاقة). */
    val score: Int,
    val strength: LinkStrength,
    /** الكلمات المشتركة كما كُتبت في الملاحظة الأولى. */
    val sharedTerms: List<String>,
    /** عند CAUSE_EFFECT: firstId هو السبب. وعند PROBLEM_SOLUTION: firstId هو المشكلة. */
    val type: SuggestionType = SuggestionType.SIMILARITY,
    /** الإشارات الصريحة التي استند إليها النوع (فارغة للتشابه). */
    val cues: List<String> = emptyList(),
) {
    val key: String get() = pairKey(firstId, secondId)
}

/** مفتاح الزوج بلا اتجاه: نفس المفتاح للزوج (أ، ب) و(ب، أ). */
fun pairKey(a: Long, b: Long): String = "${minOf(a, b)}-${maxOf(a, b)}"

/**
 * محرك محلي وقابل للتفسير: TF-IDF مبسط + تشابه جيب التمام على الكلمات المميزة.
 * لا يتصل بالإنترنت ولا يعتمد على Android أو قاعدة البيانات.
 */
class LinkEngine(private val config: EngineConfig = EngineConfig()) {

    /** درجة التشابه (0..100) بين ملاحظتين ضمن مجموعة ملاحظات تُحسب منها أوزان الكلمات. */
    fun similarity(a: IdeaDoc, b: IdeaDoc, corpus: List<IdeaDoc> = emptyList()): Int {
        if (a.id == b.id) return 0
        val docs = (corpus + a + b).distinctBy { it.id }
        val entries = KeywordIndex(docs, config).entries.associateBy { it.doc.id }
        val ea = entries[a.id] ?: return 0
        val eb = entries[b.id] ?: return 0
        return scoreOf(ea, eb)
    }

    /**
     * يقترح روابط بين الملاحظات المعطاة.
     * @param existingPairs أزواج مرتبطة فعلًا (بمفتاح pairKey) تُستبعد.
     * @param rejectedKeys أزواج رفضها المستخدم وتُستبعد.
     */
    fun suggest(
        notes: List<IdeaDoc>,
        existingPairs: Set<String> = emptySet(),
        rejectedKeys: Set<String> = emptySet(),
    ): List<LinkSuggestion> {
        val docs = notes.distinctBy { it.id }.take(config.maxAnalyzedIdeas)
        if (docs.size < 2) return emptyList()
        val entries = KeywordIndex(docs, config).entries
        val out = ArrayList<LinkSuggestion>()
        for (i in entries.indices) {
            for (j in i + 1 until entries.size) {
                val a = entries[i]
                val b = entries[j]
                if (a.doc.id == b.doc.id) continue
                val key = pairKey(a.doc.id, b.doc.id)
                if (key in existingPairs || key in rejectedKeys) continue
                val score = scoreOf(a, b)
                val shared = sharedTerms(a, b)
                if (shared.isEmpty()) continue
                val possible = score < config.similarityThreshold
                // الدرجات الضعيفة تُعرض فقط ضمن نطاق «ارتباط محتمل» المحدد في الإعدادات
                if (possible && score !in config.minScore until config.possibleBelow) continue
                val strength = when {
                    possible -> LinkStrength.WEAK
                    score >= config.strongScore -> LinkStrength.STRONG
                    else -> LinkStrength.MEDIUM
                }
                val refined = if (possible) Refined(SuggestionType.POSSIBLE, a, b, emptyList()) else refine(a, b)
                out.add(
                    LinkSuggestion(
                        refined.first.doc.id, refined.second.doc.id, score, strength, shared, refined.type, refined.cues,
                    )
                )
            }
        }
        return out
            .sortedWith(
                compareByDescending<LinkSuggestion> { it.score }
                    .thenBy { minOf(it.firstId, it.secondId) }
                    .thenBy { maxOf(it.firstId, it.secondId) }
            )
            .take(config.maxSuggestions)
    }

    private class Refined(val type: SuggestionType, val first: Entry, val second: Entry, val cues: List<String>)

    /** يحدد نوع الرابط من الإشارات الصريحة فقط، ويرتّب الطرفين (السبب أولًا، المشكلة أولًا). */
    private fun refine(a: Entry, b: Entry): Refined {
        val aCause = a.cueWords(Lexicon.CAUSE)
        val aEffect = a.cueWords(Lexicon.EFFECT)
        val bCause = b.cueWords(Lexicon.CAUSE)
        val bEffect = b.cueWords(Lexicon.EFFECT)
        when {
            aCause.isNotEmpty() && aEffect.isEmpty() && bCause.isEmpty() -> return Refined(SuggestionType.CAUSE_EFFECT, a, b, aCause)
            bCause.isNotEmpty() && bEffect.isEmpty() && aCause.isEmpty() -> return Refined(SuggestionType.CAUSE_EFFECT, b, a, bCause)
            aEffect.isNotEmpty() && aCause.isEmpty() && bEffect.isEmpty() -> return Refined(SuggestionType.CAUSE_EFFECT, b, a, aEffect)
            bEffect.isNotEmpty() && bCause.isEmpty() && aEffect.isEmpty() -> return Refined(SuggestionType.CAUSE_EFFECT, a, b, bEffect)
        }
        val aProblem = a.cueWords(Lexicon.PROBLEM)
        val aSolution = a.cueWords(Lexicon.SOLUTION)
        val bProblem = b.cueWords(Lexicon.PROBLEM)
        val bSolution = b.cueWords(Lexicon.SOLUTION)
        when {
            aProblem.isNotEmpty() && aSolution.isEmpty() && bSolution.isNotEmpty() ->
                return Refined(SuggestionType.PROBLEM_SOLUTION, a, b, aProblem + bSolution)
            bProblem.isNotEmpty() && bSolution.isEmpty() && aSolution.isNotEmpty() ->
                return Refined(SuggestionType.PROBLEM_SOLUTION, b, a, bProblem + aSolution)
        }
        val aAction = a.cueKeys(Lexicon.ACTION)
        val bAction = b.cueKeys(Lexicon.ACTION)
        if (aAction.isNotEmpty() && bAction.isNotEmpty() && aAction.intersect(bAction).isEmpty()) {
            return Refined(SuggestionType.COMPLEMENT, a, b, a.cueWords(Lexicon.ACTION) + b.cueWords(Lexicon.ACTION))
        }
        // فرصة دمج: إحداهما «وسيلة» (فعل عمل أو أداة) والأخرى موضوع بلا أي إشارة نوعية
        fun isMethod(e: Entry) = e.cueKeys(Lexicon.ACTION).isNotEmpty() || e.cueKeys(Lexicon.SOLUTION).isNotEmpty()
        fun isPlain(e: Entry) = !isMethod(e) && e.cueKeys(Lexicon.PROBLEM).isEmpty() &&
            e.cueKeys(Lexicon.CAUSE).isEmpty() && e.cueKeys(Lexicon.EFFECT).isEmpty()
        fun methodCues(e: Entry) = e.cueWords(Lexicon.ACTION) + e.cueWords(Lexicon.SOLUTION)
        when {
            isMethod(a) && isPlain(b) -> return Refined(SuggestionType.MERGE_OPPORTUNITY, a, b, methodCues(a))
            isMethod(b) && isPlain(a) -> return Refined(SuggestionType.MERGE_OPPORTUNITY, b, a, methodCues(b))
        }
        return Refined(SuggestionType.SIMILARITY, a, b, emptyList())
    }
}
