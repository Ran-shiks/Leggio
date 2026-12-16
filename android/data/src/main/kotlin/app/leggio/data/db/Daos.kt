package app.leggio.data.db

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import androidx.room.Transaction
import androidx.room.Update

@Dao
interface BookDao {
    @Query("SELECT * FROM book WHERE id = :id")
    fun get(id: String): BookEntity?

    @Query("SELECT * FROM book WHERE sha256 = :sha256")
    fun findBySha256(sha256: String): BookEntity?

    @Query("SELECT * FROM book ORDER BY added_at")
    fun list(): List<BookEntity>

    @Insert
    fun insert(book: BookEntity)

    @Update
    fun update(book: BookEntity)

    @Query("DELETE FROM book WHERE id = :id")
    fun delete(id: String)
}

@Dao
abstract class ShelfDao {
    @Query("SELECT * FROM shelf ORDER BY sort_order, created_at")
    abstract fun list(): List<ShelfEntity>

    @Insert
    abstract fun insert(shelf: ShelfEntity)

    @Update
    abstract fun update(shelf: ShelfEntity)

    @Query("DELETE FROM shelf WHERE id = :id")
    abstract fun delete(id: String)

    @Query("SELECT book_id FROM book_shelf WHERE shelf_id = :shelfId")
    abstract fun bookIds(shelfId: String): List<String>

    @Query("SELECT shelf_id FROM book_shelf WHERE book_id = :bookId")
    abstract fun shelfIds(bookId: String): List<String>

    @Query("DELETE FROM book_shelf WHERE book_id = :bookId")
    abstract fun clearBookShelves(bookId: String)

    @Insert(onConflict = OnConflictStrategy.IGNORE)
    abstract fun insertLinks(links: List<BookShelfEntity>)

    @Transaction
    open fun setBookShelves(
        bookId: String,
        shelfIds: List<String>,
    ) {
        clearBookShelves(bookId)
        insertLinks(shelfIds.distinct().map { BookShelfEntity(bookId, it) })
    }
}

@Dao
interface ReadingStateDao {
    @Query("SELECT * FROM reading_state WHERE profile_id = :profileId AND book_id = :bookId")
    fun get(
        profileId: String,
        bookId: String,
    ): ReadingStateEntity?

    @Query("SELECT * FROM reading_state WHERE profile_id = :profileId")
    fun listForProfile(profileId: String): List<ReadingStateEntity>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    fun upsert(state: ReadingStateEntity)
}

@Dao
interface ProfileDao {
    @Query("SELECT * FROM profile WHERE id = :id")
    fun get(id: String): ProfileEntity?

    @Query("SELECT * FROM profile ORDER BY created_at")
    fun list(): List<ProfileEntity>

    @Insert
    fun insert(profile: ProfileEntity)
}

@Dao
interface DeviceDao {
    @Query("SELECT * FROM device WHERE id = :id")
    fun get(id: String): DeviceEntity?

    @Query("SELECT * FROM device ORDER BY created_at")
    fun list(): List<DeviceEntity>

    @Insert
    fun insert(device: DeviceEntity)

    @Query("UPDATE device SET status = :status, approved_at = COALESCE(:approvedAt, approved_at) WHERE id = :id")
    fun updateStatus(
        id: String,
        status: String,
        approvedAt: Long?,
    )

    @Query("UPDATE device SET last_seen_at = :at WHERE id = :id")
    fun updateLastSeen(
        id: String,
        at: Long,
    )
}

@Dao
interface SettingDao {
    @Query("SELECT value FROM setting WHERE `key` = :key")
    fun get(key: String): String?

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    fun put(setting: SettingEntity)
}

@Dao
interface ColorLabelDao {
    @Query("SELECT name FROM color_label WHERE profile_id = :profileId AND color = :color")
    fun get(
        profileId: String,
        color: Int,
    ): String?

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    fun put(label: ColorLabelEntity)
}

@Dao
interface AnnotationDao {
    @Query("SELECT * FROM annotation WHERE id = :id")
    fun get(id: String): AnnotationEntity?

    @Query(
        "SELECT * FROM annotation WHERE book_id = :bookId AND profile_id = :profileId " +
            "AND (:includeDeleted = 1 OR deleted_at IS NULL) ORDER BY created_at, id",
    )
    fun list(
        bookId: String,
        profileId: String,
        includeDeleted: Boolean,
    ): List<AnnotationEntity>

    @Query("SELECT * FROM annotation WHERE book_id = :bookId AND deleted_at IS NULL ORDER BY created_at, id")
    fun listAllProfiles(bookId: String): List<AnnotationEntity>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    fun upsert(annotation: AnnotationEntity)
}

@Dao
interface DeviceSettingsDao {
    @Query("SELECT settings_json FROM device WHERE id = :deviceId")
    fun get(deviceId: String): String?

    @Query("UPDATE device SET settings_json = :settingsJson WHERE id = :deviceId")
    fun put(
        deviceId: String,
        settingsJson: String,
    )
}

@Dao
interface AppliedOpDao {
    @Query("SELECT EXISTS(SELECT 1 FROM applied_op WHERE op_id = :opId)")
    fun has(opId: String): Boolean

    @Insert(onConflict = OnConflictStrategy.IGNORE)
    fun insert(op: AppliedOpEntity)
}

/** Queries behind `RoomGuestStore` (T4): guest profiles, shared shelves, overlays, devices and data of a profile. */
@Dao
abstract class GuestDao {
    @Query("UPDATE profile SET name = :name, can_download = :canDownload, can_upload = :canUpload WHERE id = :id")
    abstract fun updateProfile(
        id: String,
        name: String,
        canDownload: Boolean,
        canUpload: Boolean,
    )

    @Query("DELETE FROM profile WHERE id = :id")
    abstract fun deleteProfile(id: String)

    @Query("SELECT shelf_id FROM guest_shelf_access WHERE profile_id = :profileId")
    abstract fun shelfIds(profileId: String): List<String>

    @Query("SELECT profile_id FROM guest_shelf_access WHERE shelf_id = :shelfId")
    abstract fun profileIdsWithShelf(shelfId: String): List<String>

    @Query("DELETE FROM guest_shelf_access WHERE profile_id = :profileId")
    abstract fun clearShelves(profileId: String)

    @Insert(onConflict = OnConflictStrategy.IGNORE)
    abstract fun insertShelves(rows: List<GuestShelfAccessEntity>)

    @Transaction
    open fun setShelves(
        profileId: String,
        shelfIds: List<String>,
    ) {
        clearShelves(profileId)
        insertShelves(shelfIds.distinct().map { GuestShelfAccessEntity(profileId, it) })
    }

    @Query("DELETE FROM guest_shelf_access WHERE shelf_id = :shelfId")
    abstract fun removeShelf(shelfId: String)

    @Query("SELECT guest_profile_id FROM owner_overlay WHERE book_id = :bookId")
    abstract fun overlayGuestIds(bookId: String): List<String>

    @Query("DELETE FROM owner_overlay WHERE book_id = :bookId")
    abstract fun removeBookOverlays(bookId: String)

    @Query("DELETE FROM owner_overlay WHERE guest_profile_id = :profileId")
    abstract fun removeProfileOverlays(profileId: String)

    @Insert(onConflict = OnConflictStrategy.IGNORE)
    abstract fun insertOverlays(rows: List<OwnerOverlayEntity>)

    @Transaction
    open fun setOverlayGuests(
        bookId: String,
        guestIds: List<String>,
    ) {
        removeBookOverlays(bookId)
        insertOverlays(guestIds.distinct().map { OwnerOverlayEntity(bookId, it) })
    }

    @Query("SELECT * FROM device WHERE profile_id = :profileId ORDER BY created_at")
    abstract fun devicesOf(profileId: String): List<DeviceEntity>

    @Query("UPDATE device SET profile_id = :profileId WHERE id = :deviceId")
    abstract fun moveDevice(
        deviceId: String,
        profileId: String,
    )

    @Query("DELETE FROM device WHERE profile_id = :profileId")
    abstract fun deleteDevicesOf(profileId: String)

    @Query("SELECT * FROM annotation WHERE profile_id = :profileId AND deleted_at IS NULL ORDER BY created_at, id")
    abstract fun annotationsOf(profileId: String): List<AnnotationEntity>

    @Query("DELETE FROM annotation WHERE profile_id = :profileId")
    abstract fun deleteAnnotationsOf(profileId: String)

    @Query("DELETE FROM reading_state WHERE profile_id = :profileId")
    abstract fun deleteStatesOf(profileId: String)

    @Query("DELETE FROM color_label WHERE profile_id = :profileId")
    abstract fun deleteLabelsOf(profileId: String)

    @Transaction
    open fun deleteDataOf(profileId: String) {
        deleteStatesOf(profileId)
        deleteAnnotationsOf(profileId)
        deleteLabelsOf(profileId)
    }
}
