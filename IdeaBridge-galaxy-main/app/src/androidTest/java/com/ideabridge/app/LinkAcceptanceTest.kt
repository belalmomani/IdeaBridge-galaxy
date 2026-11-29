package com.ideabridge.app

import android.content.Context
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.ideabridge.app.data.IdeaBridgeDatabase
import com.ideabridge.app.data.IdeaRepository
import com.ideabridge.app.data.RelationType
import com.ideabridge.app.engine.IdeaDoc
import com.ideabridge.app.engine.IndirectLinks
import com.ideabridge.app.engine.LinkEngine
import com.ideabridge.app.engine.SuggestionType
import com.ideabridge.app.engine.pairKey
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith

/** قبول الاقتراحات ورفضها وحفظها عبر الطبقة نفسها التي تستعملها الواجهة (Room حقيقي في الذاكرة). */
@RunWith(AndroidJUnit4::class)
class LinkAcceptanceTest {
    private lateinit var db: IdeaBridgeDatabase
    private lateinit var repo: IdeaRepository
    private val engine = LinkEngine()

    @Before fun setUp() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        db = Room.inMemoryDatabaseBuilder(context, IdeaBridgeDatabase::class.java).build()
        repo = IdeaRepository(db)
    }

    @After fun tearDown() { db.close() }

    private fun id(r: SaveResult<Long>): Long = (r as SaveResult.Success).value

    private suspend fun docs() = (repo.loadSnapshot() as SaveResult.Success).value.notes.map { IdeaDoc(it.id, it.title, it.description) }

    @Test fun acceptingASuggestionSavesAComplementLinkOnceAndKeepsTheNotes() = runBlocking {
        val a = id(repo.addIdea("تسجيل مصروفات المزرعة الشهرية", null))
        val b = id(repo.addIdea("قياس إنتاج المزرعة الشهرية", null))
        val suggestion = engine.suggest(docs()).single()
        assertEquals(SuggestionType.COMPLEMENT, suggestion.type)

        assertTrue(repo.addRelation(suggestion.firstId, suggestion.secondId, RelationType.COMPLEMENT) is SaveResult.Success)
        val saved = (repo.loadSnapshot() as SaveResult.Success).value
        assertEquals(listOf(RelationType.COMPLEMENT), saved.relations.map { it.type })
        assertEquals(setOf(a, b), saved.notes.map { it.id }.toSet())

        // القبول الثاني للرابط نفسه يُرفض فلا تتكرر العلاقة
        val again = repo.addRelation(suggestion.firstId, suggestion.secondId, RelationType.COMPLEMENT)
        assertEquals(IdeaError.DuplicateRelation, (again as SaveResult.Failure).error)
        assertEquals(1, (repo.loadSnapshot() as SaveResult.Success).value.relations.size)

        // وبعد القبول لا يعود الاقتراح نفسه
        val existing = saved.relations.map { pairKey(it.firstIdeaId, it.secondIdeaId) }.toSet()
        assertTrue(engine.suggest(docs(), existing).isEmpty())
    }

    @Test fun rejectingASuggestionHidesItWithoutDeletingNotesOrManualLinks() = runBlocking {
        val a = id(repo.addIdea("تربية الدجاج البلدي", "وصف الأولى"))
        val b = id(repo.addIdea("متابعة إنتاج الدجاج البلدي", "وصف الثانية"))
        val c = id(repo.addIdea("فكرة أخرى مستقلة", null))
        id(repo.addRelation(a, c, RelationType.DEPENDENCY)) // رابط يدوي موجود
        val before = (repo.loadSnapshot() as SaveResult.Success).value

        val suggestion = engine.suggest(docs()).first { it.key == pairKey(a, b) }
        repo.rejectLink(suggestion.key)

        val rejected = repo.observeRejected().first()
        assertTrue(suggestion.key in rejected)
        assertTrue(engine.suggest(docs(), emptySet(), rejected).none { it.key == suggestion.key })

        val after = (repo.loadSnapshot() as SaveResult.Success).value
        assertEquals(before.notes, after.notes)
        assertEquals(before.relations, after.relations)
    }

    @Test fun indirectPathsComeOnlyFromSavedLinksAndDoNotChangeTheDatabase() = runBlocking {
        val a = id(repo.addIdea("أ", null))
        val b = id(repo.addIdea("ب", null))
        val c = id(repo.addIdea("ج", null))
        id(repo.addRelation(a, b, RelationType.SIMILARITY))
        id(repo.addRelation(b, c, RelationType.CAUSE))
        val before = (repo.loadSnapshot() as SaveResult.Success).value

        val edges = before.relations.map { it.firstIdeaId to it.secondIdeaId }
        val link = IndirectLinks.find(edges).single()
        assertEquals(listOf(a, b, c), link.path)

        // العرض فقط: لا علاقة جديدة تُحفظ تلقائيًا
        assertEquals(before.relations, (repo.loadSnapshot() as SaveResult.Success).value.relations)
    }
}
