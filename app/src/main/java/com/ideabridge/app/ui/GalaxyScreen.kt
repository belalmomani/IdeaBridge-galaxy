package com.ideabridge.app.ui

import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import com.ideabridge.app.Loaded
import com.ideabridge.app.R
import com.ideabridge.app.data.GalaxyEntity
import com.ideabridge.app.data.IdeaEntity
import com.ideabridge.app.data.RelationEntity
import com.ideabridge.app.engine.IdeaDoc
import com.ideabridge.app.engine.IndirectLink
import com.ideabridge.app.engine.IndirectLinks
import com.ideabridge.app.engine.LinkStrength
import com.ideabridge.app.engine.LinkSuggestion
import com.ideabridge.app.engine.MergeResult
import com.ideabridge.app.engine.NoteMerger
import com.ideabridge.app.engine.SuggestionType
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/** عدد الاقتراحات في كل صفحة داخل «اكتشف الروابط»؛ زر «اقتراحات أخرى» ينتقل إلى الصفحة التالية. */
private const val DISCOVER_PAGE_SIZE = 3

/** داخل المجرة: عرض الكواكب (الافتراضي) أو القائمة، مع اقتراحات الروابط وإجراءات المجرة. */
@Composable
fun GalaxyScreen(
    state: Loaded<GalaxyEntity>?,
    allNotes: List<IdeaEntity>,
    listNotes: List<IdeaEntity>?,
    relations: List<RelationEntity>,
    suggestions: List<LinkSuggestion>,
    query: String,
    onQueryChange: (String) -> Unit,
    onBack: () -> Unit,
    onOpenNote: (Long) -> Unit,
    onNewNote: () -> Unit,
    onRename: (name: String, colorIndex: Int) -> Unit,
    onDelete: () -> Unit,
    onAcceptSuggestion: (LinkSuggestion) -> Unit,
    onRejectSuggestion: (String) -> Unit,
    onSaveMerged: (title: String, body: String, done: (Boolean) -> Unit) -> Unit,
) {
    var showRename by rememberSaveable { mutableStateOf(false) }
    var showDelete by rememberSaveable { mutableStateOf(false) }
    var planetsMode by rememberSaveable { mutableStateOf(true) }
    var showSuggestions by rememberSaveable { mutableStateOf(true) }
    var mergeFor by remember { mutableStateOf<LinkSuggestion?>(null) }
    val galaxy = state?.value

    // «اكتشف الروابط»: الاقتراحات المباشرة محسوبة تلقائيًا، أما المسارات غير المباشرة فتُحسب هنا خارج الخيط الرئيسي
    var discoverOpen by remember { mutableStateOf(false) }
    var discoverLoading by remember { mutableStateOf(false) }
    var discoverFailed by remember { mutableStateOf(false) }
    var discoverPage by remember { mutableStateOf(0) }
    var indirect by remember { mutableStateOf<List<IndirectLink>>(emptyList()) }
    val scope = rememberCoroutineScope()
    val titles = remember(allNotes) { allNotes.associate { it.id to it.title } }

    fun runDiscovery() {
        discoverOpen = true
        discoverLoading = true
        discoverFailed = false
        discoverPage = 0
        val saved = relations.map { it.firstIdeaId to it.secondIdeaId }
        val suggested = suggestions.map { it.firstId to it.secondId }
        scope.launch {
            try {
                indirect = withContext(Dispatchers.Default) { IndirectLinks.find(saved, suggested) }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                indirect = emptyList()
                discoverFailed = true
            }
            discoverLoading = false
        }
    }

    SpaceBackground {
        SubScreen(
            title = galaxy?.name ?: stringResource(R.string.loading),
            onBack = onBack,
            actions = {
                if (galaxy != null) {
                    IconButton(onClick = { showRename = true }) {
                        Icon(Icons.Filled.Edit, contentDescription = stringResource(R.string.rename))
                    }
                    IconButton(onClick = { showDelete = true }) {
                        Icon(Icons.Filled.Delete, contentDescription = stringResource(R.string.delete), tint = MaterialTheme.colorScheme.error)
                    }
                }
            },
        ) {
            when {
                state == null -> Unit
                galaxy == null -> Text(stringResource(R.string.galaxy_not_found), Modifier.padding(16.dp))
                else -> {
                    Row(
                        Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()).padding(horizontal = 16.dp),
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        FilterChip(
                            selected = planetsMode, onClick = { planetsMode = true },
                            label = { Text(stringResource(R.string.mode_planets)) },
                        )
                        FilterChip(
                            selected = !planetsMode, onClick = { planetsMode = false },
                            label = { Text(stringResource(R.string.mode_list)) },
                        )
                        if (planetsMode) {
                            FilterChip(
                                selected = showSuggestions, onClick = { showSuggestions = !showSuggestions },
                                label = { Text(stringResource(R.string.suggestions_chip, suggestions.size)) },
                            )
                        }
                        FilledTonalButton(onClick = { runDiscovery() }, enabled = !discoverLoading) {
                            Text(stringResource(R.string.discover_button))
                        }
                    }
                    if (planetsMode) {
                        Box(Modifier.weight(1f).fillMaxWidth()) {
                            GalaxyGraph(
                                notes = allNotes,
                                relations = relations,
                                suggestions = suggestions,
                                showSuggestions = showSuggestions,
                                style = planetStyle(galaxy.colorIndex),
                                onOpenNote = onOpenNote,
                                modifier = Modifier.fillMaxSize(),
                            )
                            ExtendedFloatingActionButton(
                                onClick = onNewNote,
                                modifier = Modifier.align(Alignment.BottomEnd).padding(16.dp),
                                icon = { Icon(Icons.Filled.Add, contentDescription = null) },
                                text = { Text(stringResource(R.string.new_note)) },
                            )
                        }
                    } else {
                        IdeasScreen(
                            ideas = listNotes,
                            query = query,
                            onQueryChange = onQueryChange,
                            onOpen = onOpenNote,
                            onAdd = onNewNote,
                            modifier = Modifier.weight(1f).fillMaxWidth(),
                            emptyTitle = stringResource(R.string.galaxy_empty_title),
                            emptyBody = stringResource(R.string.galaxy_empty_body),
                        )
                    }
                    if (discoverOpen) {
                        DiscoverPanel(
                            loading = discoverLoading,
                            failed = discoverFailed,
                            noteCount = allNotes.size,
                            suggestions = suggestions,
                            indirect = indirect,
                            titles = titles,
                            page = discoverPage,
                            onPageChange = { discoverPage = it },
                            onAccept = onAcceptSuggestion,
                            onReject = onRejectSuggestion,
                            onMerge = { mergeFor = it },
                            onOpen = onOpenNote,
                            onClose = { discoverOpen = false },
                        )
                    } else if (planetsMode && showSuggestions && suggestions.isNotEmpty()) {
                        SuggestionPanel(suggestions, titles, onAcceptSuggestion, onRejectSuggestion, onOpenNote) { mergeFor = it }
                    }
                }
            }
        }
    }

    if (showRename && galaxy != null) {
        GalaxyEditDialog(
            title = stringResource(R.string.galaxy_rename_title),
            confirmLabel = stringResource(R.string.save),
            initialName = galaxy.name,
            initialColor = galaxy.colorIndex,
            onConfirm = { name, color -> showRename = false; onRename(name, color) },
            onDismiss = { showRename = false },
        )
    }
    if (showDelete && galaxy != null) {
        ConfirmDialog(
            title = stringResource(R.string.delete_galaxy_title),
            message = stringResource(R.string.delete_galaxy_message, galaxy.name),
            confirmLabel = stringResource(R.string.delete),
            onConfirm = { showDelete = false; onDelete() },
            onDismiss = { showDelete = false },
        )
    }

    val merging = mergeFor
    if (merging != null) {
        val result = remember(merging, allNotes) {
            val byId = allNotes.associateBy { it.id }
            val a = byId[merging.firstId]
            val b = byId[merging.secondId]
            if (a == null || b == null) {
                MergeResult.NeedMore("إحدى الملاحظتين لم تعد موجودة.")
            } else {
                NoteMerger.propose(
                    IdeaDoc(a.id, a.title, a.description), IdeaDoc(b.id, b.title, b.description),
                    merging.type, merging.sharedTerms, merging.cues,
                )
            }
        }
        MergeDialog(result = result, onSave = onSaveMerged, onDismiss = { mergeFor = null })
    }
}

@Composable
private fun SuggestionPanel(
    suggestions: List<LinkSuggestion>,
    titles: Map<Long, String>,
    onAccept: (LinkSuggestion) -> Unit,
    onReject: (String) -> Unit,
    onOpen: (Long) -> Unit,
    onMerge: (LinkSuggestion) -> Unit,
) {
    Column(Modifier.fillMaxWidth().heightIn(max = 260.dp).padding(horizontal = 16.dp)) {
        Text(
            stringResource(R.string.suggestions_disclaimer),
            style = MaterialTheme.typography.labelSmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.padding(vertical = 4.dp),
        )
        LazyColumn(verticalArrangement = Arrangement.spacedBy(8.dp), contentPadding = PaddingValues(bottom = 8.dp)) {
            items(suggestions, key = { it.key }) { s ->
                SuggestionCard(s, titles, onAccept, onReject, onOpen, onMerge)
            }
        }
    }
}

/** لوحة «اكتشف الروابط»: حالة تحميل، أو رسالة واضحة عند غياب النتائج، أو اقتراحات (صفحة بصفحة) ومسارات غير مباشرة. */
@Composable
private fun DiscoverPanel(
    loading: Boolean,
    failed: Boolean,
    noteCount: Int,
    suggestions: List<LinkSuggestion>,
    indirect: List<IndirectLink>,
    titles: Map<Long, String>,
    page: Int,
    onPageChange: (Int) -> Unit,
    onAccept: (LinkSuggestion) -> Unit,
    onReject: (String) -> Unit,
    onMerge: (LinkSuggestion) -> Unit,
    onOpen: (Long) -> Unit,
    onClose: () -> Unit,
) {
    Column(Modifier.fillMaxWidth().heightIn(max = 380.dp).padding(horizontal = 16.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(
                stringResource(R.string.discover_button),
                style = MaterialTheme.typography.titleSmall,
                modifier = Modifier.weight(1f),
            )
            TextButton(onClick = onClose) { Text(stringResource(R.string.discover_close)) }
        }
        when {
            loading -> Row(
                Modifier.padding(vertical = 8.dp),
                horizontalArrangement = Arrangement.spacedBy(12.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                CircularProgressIndicator(Modifier.size(20.dp), strokeWidth = 2.dp)
                Text(stringResource(R.string.discover_loading), style = MaterialTheme.typography.bodyMedium)
            }
            failed -> Text(stringResource(R.string.discover_error), style = MaterialTheme.typography.bodyMedium)
            noteCount < 2 -> Text(stringResource(R.string.discover_need_two), style = MaterialTheme.typography.bodyMedium)
            suggestions.isEmpty() && indirect.isEmpty() ->
                Text(stringResource(R.string.discover_empty), style = MaterialTheme.typography.bodyMedium)
            else -> {
                val pages = if (suggestions.isEmpty()) 1 else (suggestions.size + DISCOVER_PAGE_SIZE - 1) / DISCOVER_PAGE_SIZE
                val current = page % pages
                val shown = suggestions.drop(current * DISCOVER_PAGE_SIZE).take(DISCOVER_PAGE_SIZE)
                LazyColumn(verticalArrangement = Arrangement.spacedBy(8.dp), contentPadding = PaddingValues(bottom = 8.dp)) {
                    if (suggestions.isNotEmpty()) {
                        item(key = "disclaimer") {
                            Text(
                                stringResource(R.string.suggestions_disclaimer),
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                    }
                    items(shown, key = { "s-" + it.key }) { s ->
                        SuggestionCard(s, titles, onAccept, onReject, onOpen, onMerge)
                    }
                    if (suggestions.size > DISCOVER_PAGE_SIZE) {
                        item(key = "more") {
                            val from = current * DISCOVER_PAGE_SIZE + 1
                            val to = minOf(suggestions.size, from + DISCOVER_PAGE_SIZE - 1)
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                Text(
                                    stringResource(R.string.discover_page, from, to, suggestions.size),
                                    style = MaterialTheme.typography.labelMedium,
                                    modifier = Modifier.weight(1f),
                                )
                                OutlinedButton(onClick = { onPageChange(current + 1) }) {
                                    Text(stringResource(R.string.discover_more))
                                }
                            }
                        }
                    }
                    if (indirect.isNotEmpty()) {
                        item(key = "indirect-title") {
                            Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                                Text(stringResource(R.string.discover_indirect_title), style = MaterialTheme.typography.titleSmall)
                                Text(
                                    stringResource(R.string.discover_indirect_note),
                                    style = MaterialTheme.typography.labelSmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                )
                            }
                        }
                        items(indirect, key = { "i-" + it.key }) { link ->
                            Card(Modifier.fillMaxWidth()) {
                                Column(Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                                    Text(
                                        link.path.joinToString("  ←  ") { "«" + titles[it].orEmpty() + "»" },
                                        style = MaterialTheme.typography.bodyMedium,
                                    )
                                    Text(
                                        stringResource(
                                            if (link.usesSuggested) R.string.discover_indirect_suggested
                                            else R.string.discover_indirect_saved
                                        ),
                                        style = MaterialTheme.typography.labelMedium,
                                    )
                                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                        TextButton(onClick = { onOpen(link.firstId) }) { Text(stringResource(R.string.discover_open_first)) }
                                        TextButton(onClick = { onOpen(link.secondId) }) { Text(stringResource(R.string.discover_open_second)) }
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun SuggestionCard(
    s: LinkSuggestion,
    titles: Map<Long, String>,
    onAccept: (LinkSuggestion) -> Unit,
    onReject: (String) -> Unit,
    onOpen: (Long) -> Unit,
    onMerge: (LinkSuggestion) -> Unit,
) {
    val strength = stringResource(
        when (s.strength) {
            LinkStrength.STRONG -> R.string.strength_strong
            LinkStrength.MEDIUM -> R.string.strength_medium
            LinkStrength.WEAK -> R.string.strength_weak
        }
    )
    Card(
        modifier = Modifier.fillMaxWidth(),
        colors = CardDefaults.cardColors(
            containerColor = MaterialTheme.colorScheme.tertiaryContainer,
            contentColor = MaterialTheme.colorScheme.onTertiaryContainer,
        ),
    ) {
        Column(Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            Text(
                stringResource(R.string.suggestion_pair, titles[s.firstId].orEmpty(), titles[s.secondId].orEmpty()),
                style = MaterialTheme.typography.titleSmall,
            )
            Text(
                stringResource(
                    R.string.suggestion_reason,
                    s.sharedTerms.joinToString("، ") { "«$it»" }, s.score, strength,
                ),
                style = MaterialTheme.typography.bodySmall,
            )
            val cuesText = s.cues.distinct().joinToString("، ") { "«$it»" }
            val typeText: String? = when (s.type) {
                SuggestionType.PROBLEM_SOLUTION -> stringResource(R.string.suggestion_type_problem, cuesText)
                SuggestionType.CAUSE_EFFECT -> stringResource(R.string.suggestion_type_cause, cuesText)
                SuggestionType.COMPLEMENT -> stringResource(R.string.suggestion_type_complement, cuesText)
                SuggestionType.MERGE_OPPORTUNITY -> stringResource(R.string.suggestion_type_merge, cuesText)
                SuggestionType.POSSIBLE -> stringResource(R.string.suggestion_type_possible)
                SuggestionType.SIMILARITY -> null
            }
            if (typeText != null) Text(typeText, style = MaterialTheme.typography.labelMedium)
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Button(onClick = { onAccept(s) }) { Text(stringResource(R.string.suggestion_accept)) }
                OutlinedButton(onClick = { onReject(s.key) }) { Text(stringResource(R.string.suggestion_reject)) }
                TextButton(onClick = { onMerge(s) }) { Text(stringResource(R.string.merge_button)) }
            }
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                TextButton(onClick = { onOpen(s.firstId) }) { Text(stringResource(R.string.discover_open_first)) }
                TextButton(onClick = { onOpen(s.secondId) }) { Text(stringResource(R.string.discover_open_second)) }
            }
        }
    }
}
