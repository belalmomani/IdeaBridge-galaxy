package com.ideabridge.app.engine

/**
 * رابط غير مباشر محتمل: مسار من ملاحظة إلى أخرى عبر ملاحظة وسيطة أو أكثر، بلا رابط محفوظ مباشر بينهما.
 * هو مسار فقط وليس علاقة محفوظة، ولا يدل على سببية ولا على تشابه المعنى.
 *
 * @param path معرفات الملاحظات بالترتيب من الطرف الأول إلى الأخير (بلا تكرار، فلا دورات).
 * @param usesSuggested true إن احتوى المسار حلقة واحدة على الأقل من اقتراح لم يُقبل بعد (وليس رابطًا محفوظًا).
 */
data class IndirectLink(val path: List<Long>, val usesSuggested: Boolean) {
    val firstId: Long get() = path.first()
    val secondId: Long get() = path.last()
    /** الملاحظات الوسيطة بين الطرفين. */
    val viaIds: List<Long> get() = path.subList(1, path.size - 1)
    /** عدد الحلقات في المسار (2 = عبر ملاحظة واحدة). */
    val hops: Int get() = path.size - 1
    val key: String get() = pairKey(firstId, secondId)
}

/**
 * اكتشاف روابط غير مباشرة من الروابط المحفوظة (واقتراحات اختيارية تُميَّز عنها).
 * لا يخترع أي علاقة: كل حلقة في كل مسار موجودة فعلًا في المدخلات. الاتجاه يُهمل لأن المسار للعرض فقط.
 */
object IndirectLinks {
    const val DEFAULT_MAX_HOPS = 3
    const val DEFAULT_MAX_RESULTS = 10
    /** حد أعلى لعدد الملاحظات التي يبدأ منها البحث، حتى لا يتجمد التطبيق مع بيانات كبيرة. */
    const val MAX_START_NODES = 300

    /**
     * @param savedEdges الروابط المحفوظة (أزواج معرفات؛ الاتجاه لا يهم).
     * @param suggestedEdges اقتراحات لم تُقبل بعد؛ تُستعمل فقط حين لا يوجد مسار من الروابط المحفوظة، ويُعلَّم الناتج بذلك.
     * @param rejectedKeys أزواج (pairKey) رفضها المستخدم؛ لا تُعرض كرابط غير مباشر.
     * @param maxHops أقصى عدد حلقات في المسار (2 على الأقل).
     */
    fun find(
        savedEdges: Collection<Pair<Long, Long>>,
        suggestedEdges: Collection<Pair<Long, Long>> = emptyList(),
        rejectedKeys: Set<String> = emptySet(),
        maxHops: Int = DEFAULT_MAX_HOPS,
        maxResults: Int = DEFAULT_MAX_RESULTS,
    ): List<IndirectLink> {
        if (maxHops < 2 || maxResults <= 0) return emptyList()
        val saved = savedEdges.filter { it.first != it.second }
        val suggested = suggestedEdges.filter { it.first != it.second }
        val savedKeys = saved.map { pairKey(it.first, it.second) }.toSet()
        val suggestedKeys = suggested.map { pairKey(it.first, it.second) }.toSet()

        val found = LinkedHashMap<String, IndirectLink>()
        // أولًا: مسارات من الروابط المحفوظة فقط. ثانيًا: مسارات تحتاج اقتراحًا واحدًا على الأقل (مُعلَّمة).
        collect(adjacency(saved), maxHops, savedKeys, suggestedKeys, rejectedKeys, found, onlySaved = true)
        collect(adjacency(saved + suggested), maxHops, savedKeys, suggestedKeys, rejectedKeys, found, onlySaved = false)

        return found.values
            .sortedWith(
                compareBy<IndirectLink> { it.usesSuggested }
                    .thenBy { it.hops }
                    .thenBy { it.firstId }
                    .thenBy { it.secondId }
            )
            .take(maxResults)
    }

    private fun adjacency(edges: Collection<Pair<Long, Long>>): Map<Long, Set<Long>> {
        val graph = HashMap<Long, MutableSet<Long>>()
        for ((a, b) in edges) {
            graph.getOrPut(a) { HashSet() }.add(b)
            graph.getOrPut(b) { HashSet() }.add(a)
        }
        return graph
    }

    private fun collect(
        graph: Map<Long, Set<Long>>,
        maxHops: Int,
        savedKeys: Set<String>,
        suggestedKeys: Set<String>,
        rejectedKeys: Set<String>,
        found: MutableMap<String, IndirectLink>,
        onlySaved: Boolean,
    ) {
        for (start in graph.keys.sorted().take(MAX_START_NODES)) {
            val paths = shortestPaths(graph, start, maxHops)
            for ((end, path) in paths) {
                if (end <= start || path.size < 3) continue
                val key = pairKey(start, end)
                // لا نعرض زوجًا بينهما رابط محفوظ أو اقتراح مباشر أو رفضه المستخدم، ولا نكرر الزوج
                if (key in savedKeys || key in suggestedKeys || key in rejectedKeys || key in found) continue
                val usesSuggested = path.zipWithNext().any { pairKey(it.first, it.second) !in savedKeys }
                if (onlySaved && usesSuggested) continue
                found[key] = IndirectLink(path, usesSuggested)
            }
        }
    }

    /** أقصر مسار بسيط (بلا تكرار عقد) من البداية إلى كل عقدة ضمن maxHops، بترتيب حتمي. */
    private fun shortestPaths(graph: Map<Long, Set<Long>>, start: Long, maxHops: Int): Map<Long, List<Long>> {
        val paths = LinkedHashMap<Long, List<Long>>()
        paths[start] = listOf(start)
        var frontier = listOf(start)
        for (depth in 1..maxHops) {
            val next = ArrayList<Long>()
            for (node in frontier) {
                val current = paths.getValue(node)
                for (neighbor in graph[node].orEmpty().sorted()) {
                    if (neighbor in paths) continue
                    paths[neighbor] = current + neighbor
                    next.add(neighbor)
                }
            }
            if (next.isEmpty()) break
            frontier = next
        }
        return paths
    }
}
