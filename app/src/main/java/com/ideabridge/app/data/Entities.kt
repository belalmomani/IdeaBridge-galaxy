package com.ideabridge.app.data

import androidx.room.ColumnInfo
import androidx.room.Entity
import androidx.room.ForeignKey
import androidx.room.Index
import androidx.room.PrimaryKey
import androidx.room.TypeConverter

/** COMPLEMENT (تكامل) أُضيف في المرحلة 3؛ يُخزَّن اسمه نصًا فلا يحتاج ترحيلًا لقاعدة البيانات. */
enum class RelationType { SIMILARITY, CAUSE, EFFECT, DEPENDENCY, MERGE, COMPLEMENT }

class Converters {
    @TypeConverter fun fromType(type: RelationType): String = type.name
    @TypeConverter fun toType(value: String): RelationType = RelationType.valueOf(value)
}

/** المجرة: دفتر يضم ملاحظات. */
@Entity(tableName = "galaxies")
data class GalaxyEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val name: String,
    val colorIndex: Int,
    val createdAt: Long,
)

/** صف عرض: مجرة مع عدد ملاحظاتها. */
data class GalaxyRow(
    val id: Long,
    val name: String,
    val colorIndex: Int,
    val createdAt: Long,
    val noteCount: Int,
)

/**
 * الملاحظة (اسم الجدول بقي "ideas" للحفاظ على بيانات النسخة السابقة).
 * title = العنوان، description = نص الملاحظة. galaxyId لا يملك قيد مفتاح أجنبي (يُدار في المستودع).
 */
@Entity(tableName = "ideas", indices = [Index("galaxyId")])
data class IdeaEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val title: String,
    val description: String? = null,
    val createdAt: Long,
    val updatedAt: Long,
    @ColumnInfo(defaultValue = "0") val galaxyId: Long = 0,
    /** ملاحظة مثبّتة تظهر أعلى القوائم. */
    @ColumnInfo(defaultValue = "0") val pinned: Boolean = false,
)

/** علاقة موجّهة: الملاحظة الأولى ← (النوع) ← الملاحظة الثانية. */
@Entity(
    tableName = "relations",
    foreignKeys = [
        ForeignKey(
            entity = IdeaEntity::class,
            parentColumns = ["id"], childColumns = ["firstIdeaId"],
            onDelete = ForeignKey.CASCADE,
        ),
        ForeignKey(
            entity = IdeaEntity::class,
            parentColumns = ["id"], childColumns = ["secondIdeaId"],
            onDelete = ForeignKey.CASCADE,
        ),
    ],
    indices = [
        Index("firstIdeaId"),
        Index("secondIdeaId"),
        Index(value = ["firstIdeaId", "secondIdeaId", "type"], unique = true),
    ],
)
data class RelationEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val firstIdeaId: Long,
    val secondIdeaId: Long,
    val type: RelationType,
    val createdAt: Long,
)

/** صف عرض: علاقة مع عنوانَي طرفيها. */
data class RelationRow(
    val id: Long,
    val firstIdeaId: Long,
    val secondIdeaId: Long,
    val type: RelationType,
    val createdAt: Long,
    @ColumnInfo(name = "firstTitle") val firstTitle: String,
    @ColumnInfo(name = "secondTitle") val secondTitle: String,
)

/** اقتراح رابط رفضه المستخدم؛ يُحفظ حتى لا يعود الاقتراح نفسه بعد إعادة تشغيل التطبيق. */
@Entity(tableName = "rejected_links")
data class RejectedLinkEntity(
    @PrimaryKey val pairKey: String,
    val rejectedAt: Long,
)

/** صف عرض لتبويب الروابط: رابط مع عنوانَي طرفيه واسمَي مجرتيهما. */
data class LinkRow(
    val id: Long,
    val firstIdeaId: Long,
    val secondIdeaId: Long,
    val type: RelationType,
    val firstTitle: String,
    val secondTitle: String,
    val firstGalaxy: String,
    val secondGalaxy: String,
)

object TrashKind {
    const val NOTE = "NOTE"
    const val GALAXY = "GALAXY"
}

/** عنصر في سلة المحذوفات: نسخة كاملة (JSON) مما حُذف لإمكان استعادته بمعرفاته وروابطه. */
@Entity(tableName = "trash")
data class TrashEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val kind: String,
    val title: String,
    val noteCount: Int,
    val deletedAt: Long,
    val payload: String,
)

/** صف عرض للسلة بلا النص الكامل (حتى لا يتجاوز حجم صف القراءة). */
data class TrashRow(
    val id: Long,
    val kind: String,
    val title: String,
    val noteCount: Int,
    val deletedAt: Long,
)
