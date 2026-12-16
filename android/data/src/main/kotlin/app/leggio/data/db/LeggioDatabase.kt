package app.leggio.data.db

import androidx.room.Database
import androidx.room.RoomDatabase

@Database(
    entities = [
        ProfileEntity::class,
        DeviceEntity::class,
        BookEntity::class,
        ShelfEntity::class,
        BookShelfEntity::class,
        GuestShelfAccessEntity::class,
        ReadingStateEntity::class,
        AnnotationEntity::class,
        ColorLabelEntity::class,
        OwnerOverlayEntity::class,
        SettingEntity::class,
        AppliedOpEntity::class,
    ],
    version = 2,
    exportSchema = true,
)
abstract class LeggioDatabase : RoomDatabase() {
    abstract fun books(): BookDao

    abstract fun shelves(): ShelfDao

    abstract fun readingStates(): ReadingStateDao

    abstract fun profiles(): ProfileDao

    abstract fun devices(): DeviceDao

    abstract fun settings(): SettingDao

    abstract fun colorLabels(): ColorLabelDao

    abstract fun annotations(): AnnotationDao

    abstract fun deviceSettings(): DeviceSettingsDao

    abstract fun guests(): GuestDao

    abstract fun appliedOps(): AppliedOpDao
}
