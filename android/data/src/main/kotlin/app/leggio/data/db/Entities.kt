package app.leggio.data.db

import androidx.room.ColumnInfo
import androidx.room.Entity
import androidx.room.ForeignKey
import androidx.room.Index
import androidx.room.PrimaryKey

@Entity(tableName = "profile")
data class ProfileEntity(
    @PrimaryKey val id: String,
    val name: String,
    val role: String,
    @ColumnInfo(name = "can_download") val canDownload: Boolean,
    @ColumnInfo(name = "can_upload") val canUpload: Boolean,
    @ColumnInfo(name = "created_at") val createdAt: Long,
)

@Entity(
    tableName = "device",
    foreignKeys = [
        ForeignKey(ProfileEntity::class, ["id"], ["profile_id"], onDelete = ForeignKey.CASCADE),
    ],
    indices = [Index("profile_id")],
)
data class DeviceEntity(
    @PrimaryKey val id: String,
    @ColumnInfo(name = "profile_id") val profileId: String,
    val label: String,
    @ColumnInfo(name = "secret_hash") val secretHash: String?,
    val status: String,
    @ColumnInfo(name = "settings_json") val settingsJson: String?,
    @ColumnInfo(name = "created_at") val createdAt: Long,
    @ColumnInfo(name = "approved_at") val approvedAt: Long?,
    @ColumnInfo(name = "last_seen_at") val lastSeenAt: Long?,
)

@Entity(
    tableName = "book",
    indices = [Index("sha256", unique = true)],
)
data class BookEntity(
    @PrimaryKey val id: String,
    val sha256: String,
    val format: String,
    val title: String,
    val author: String,
    @ColumnInfo(name = "cover_path") val coverPath: String?,
    @ColumnInfo(name = "file_path") val filePath: String,
    @ColumnInfo(name = "size_bytes") val sizeBytes: Long,
    @ColumnInfo(name = "has_text") val hasText: Boolean?,
    val source: String,
    @ColumnInfo(name = "added_by_profile_id") val addedByProfileId: String,
    @ColumnInfo(name = "added_at") val addedAt: Long,
)

@Entity(
    tableName = "shelf",
    indices = [Index("name", unique = true)],
)
data class ShelfEntity(
    @PrimaryKey val id: String,
    val name: String,
    @ColumnInfo(name = "sort_order") val sortOrder: Int,
    @ColumnInfo(name = "created_at") val createdAt: Long,
)

@Entity(
    tableName = "book_shelf",
    primaryKeys = ["book_id", "shelf_id"],
    foreignKeys = [
        ForeignKey(BookEntity::class, ["id"], ["book_id"], onDelete = ForeignKey.CASCADE),
        ForeignKey(ShelfEntity::class, ["id"], ["shelf_id"], onDelete = ForeignKey.CASCADE),
    ],
    indices = [Index("shelf_id")],
)
data class BookShelfEntity(
    @ColumnInfo(name = "book_id") val bookId: String,
    @ColumnInfo(name = "shelf_id") val shelfId: String,
)

@Entity(
    tableName = "guest_shelf_access",
    primaryKeys = ["profile_id", "shelf_id"],
    foreignKeys = [
        ForeignKey(ProfileEntity::class, ["id"], ["profile_id"], onDelete = ForeignKey.CASCADE),
        ForeignKey(ShelfEntity::class, ["id"], ["shelf_id"], onDelete = ForeignKey.CASCADE),
    ],
    indices = [Index("shelf_id")],
)
data class GuestShelfAccessEntity(
    @ColumnInfo(name = "profile_id") val profileId: String,
    @ColumnInfo(name = "shelf_id") val shelfId: String,
)

@Entity(
    tableName = "reading_state",
    primaryKeys = ["profile_id", "book_id"],
    foreignKeys = [
        ForeignKey(ProfileEntity::class, ["id"], ["profile_id"], onDelete = ForeignKey.CASCADE),
        ForeignKey(BookEntity::class, ["id"], ["book_id"], onDelete = ForeignKey.CASCADE),
    ],
    indices = [Index("book_id")],
)
data class ReadingStateEntity(
    @ColumnInfo(name = "profile_id") val profileId: String,
    @ColumnInfo(name = "book_id") val bookId: String,
    @ColumnInfo(name = "locator_json") val locatorJson: String?,
    val progression: Double,
    val status: String,
    @ColumnInfo(name = "last_opened_at") val lastOpenedAt: Long?,
    @ColumnInfo(name = "updated_at") val updatedAt: Long,
    @ColumnInfo(name = "updated_by_device_id") val updatedByDeviceId: String,
)

@Entity(
    tableName = "annotation",
    foreignKeys = [
        ForeignKey(BookEntity::class, ["id"], ["book_id"], onDelete = ForeignKey.CASCADE),
        ForeignKey(ProfileEntity::class, ["id"], ["profile_id"], onDelete = ForeignKey.CASCADE),
    ],
    indices = [Index("book_id"), Index("profile_id")],
)
data class AnnotationEntity(
    @PrimaryKey val id: String,
    @ColumnInfo(name = "book_id") val bookId: String,
    @ColumnInfo(name = "profile_id") val profileId: String,
    val kind: String,
    val color: Int?,
    @ColumnInfo(name = "locator_json") val locatorJson: String,
    val quote: String?,
    val note: String?,
    @ColumnInfo(name = "created_at") val createdAt: Long,
    @ColumnInfo(name = "updated_at") val updatedAt: Long,
    @ColumnInfo(name = "deleted_at") val deletedAt: Long?,
    @ColumnInfo(name = "updated_by_device_id") val updatedByDeviceId: String,
)

@Entity(
    tableName = "color_label",
    primaryKeys = ["profile_id", "color"],
    foreignKeys = [
        ForeignKey(ProfileEntity::class, ["id"], ["profile_id"], onDelete = ForeignKey.CASCADE),
    ],
)
data class ColorLabelEntity(
    @ColumnInfo(name = "profile_id") val profileId: String,
    val color: Int,
    val name: String,
)

@Entity(
    tableName = "owner_overlay",
    primaryKeys = ["book_id", "guest_profile_id"],
    foreignKeys = [
        ForeignKey(BookEntity::class, ["id"], ["book_id"], onDelete = ForeignKey.CASCADE),
        ForeignKey(ProfileEntity::class, ["id"], ["guest_profile_id"], onDelete = ForeignKey.CASCADE),
    ],
    indices = [Index("guest_profile_id")],
)
data class OwnerOverlayEntity(
    @ColumnInfo(name = "book_id") val bookId: String,
    @ColumnInfo(name = "guest_profile_id") val guestProfileId: String,
)

@Entity(tableName = "setting")
data class SettingEntity(
    @PrimaryKey val key: String,
    val value: String,
)

/** T5: `opId`s of offline changes already applied by `POST /sync` (the design notes Q1). */
@Entity(tableName = "applied_op")
data class AppliedOpEntity(
    @PrimaryKey @ColumnInfo(name = "op_id") val opId: String,
    @ColumnInfo(name = "applied_at") val appliedAt: Long,
)
