package app.leggio.data

import android.content.Context
import androidx.room.Room
import androidx.room.migration.Migration
import androidx.sqlite.db.SupportSQLiteDatabase
import app.leggio.core.port.AnnotationRepository
import app.leggio.core.port.AppliedOpRepository
import app.leggio.core.port.ApprovalRepository
import app.leggio.core.port.BackupStore
import app.leggio.core.port.BookFileStore
import app.leggio.core.port.BookRepository
import app.leggio.core.port.Clock
import app.leggio.core.port.ColorLabelRepository
import app.leggio.core.port.DeviceAccessRepository
import app.leggio.core.port.DeviceRepository
import app.leggio.core.port.DeviceSettingsRepository
import app.leggio.core.port.GuestStore
import app.leggio.core.port.IdGenerator
import app.leggio.core.port.PdfInspector
import app.leggio.core.port.ProfileRepository
import app.leggio.core.port.ReadingStateRepository
import app.leggio.core.port.ServerSettingsRepository
import app.leggio.core.port.SessionRepository
import app.leggio.core.port.SettingRepository
import app.leggio.core.port.ShelfRepository
import app.leggio.data.db.LeggioDatabase
import app.leggio.data.files.AndroidPdfInspector
import app.leggio.data.files.FilesDirBookFileStore
import app.leggio.data.repo.MemoryApprovalRepository
import app.leggio.data.repo.MemorySessionRepository
import app.leggio.data.repo.RoomAnnotationRepository
import app.leggio.data.repo.RoomAppliedOpRepository
import app.leggio.data.repo.RoomBackupStore
import app.leggio.data.repo.RoomBookRepository
import app.leggio.data.repo.RoomColorLabelRepository
import app.leggio.data.repo.RoomDeviceRepository
import app.leggio.data.repo.RoomDeviceSettingsRepository
import app.leggio.data.repo.RoomGuestStore
import app.leggio.data.repo.RoomProfileRepository
import app.leggio.data.repo.RoomReadingStateRepository
import app.leggio.data.repo.RoomServerSettingsRepository
import app.leggio.data.repo.RoomSettingRepository
import app.leggio.data.repo.RoomShelfRepository
import java.util.UUID

class SystemClock : Clock {
    override fun now(): Long = System.currentTimeMillis()
}

class UuidGenerator : IdGenerator {
    override fun newId(): String = UUID.randomUUID().toString()
}

/** Wires the Room database, the repositories and the file store from a [Context]. */
class DataModule(
    context: Context,
    databaseName: String? = DATABASE_NAME,
) {
    private val appContext = context.applicationContext

    val database: LeggioDatabase =
        (
            if (databaseName == null) {
                Room.inMemoryDatabaseBuilder(appContext, LeggioDatabase::class.java)
            } else {
                Room.databaseBuilder(appContext, LeggioDatabase::class.java, databaseName)
            }
        ).addMigrations(MIGRATION_1_2)
            // No destructive fallback: a missing migration or a downgrade fails loudly instead of wiping user data.
            .build()

    val books: BookRepository = RoomBookRepository(database)
    val shelves: ShelfRepository = RoomShelfRepository(database)
    val readingStates: ReadingStateRepository = RoomReadingStateRepository(database)
    val profiles: ProfileRepository = RoomProfileRepository(database)
    private val roomDevices = RoomDeviceRepository(database)
    val devices: DeviceRepository = roomDevices
    val deviceAccess: DeviceAccessRepository = roomDevices
    val approvals: ApprovalRepository = MemoryApprovalRepository()
    val sessions: SessionRepository = MemorySessionRepository()
    val settings: SettingRepository = RoomSettingRepository(database)
    val serverSettings: ServerSettingsRepository = RoomServerSettingsRepository(settings)
    val colorLabels: ColorLabelRepository = RoomColorLabelRepository(database)
    val annotations: AnnotationRepository = RoomAnnotationRepository(database)
    val deviceSettings: DeviceSettingsRepository = RoomDeviceSettingsRepository(database)
    val guestStore: GuestStore = RoomGuestStore(database)
    val fileStore: BookFileStore = FilesDirBookFileStore(appContext.filesDir)
    val appliedOps: AppliedOpRepository = RoomAppliedOpRepository(database)
    val backupStore: BackupStore = RoomBackupStore(database, appContext.filesDir)
    val pdfInspector: PdfInspector by lazy { AndroidPdfInspector(appContext) }
    val clock: Clock = SystemClock()
    val ids: IdGenerator = UuidGenerator()

    companion object {
        const val DATABASE_NAME = "leggio.db"

        /** T5: adds the `applied_op` table; nothing else changes, so existing data is kept. */
        val MIGRATION_1_2 =
            object : Migration(1, 2) {
                override fun migrate(db: SupportSQLiteDatabase) {
                    db.execSQL(
                        "CREATE TABLE IF NOT EXISTS `applied_op` (`op_id` TEXT NOT NULL, `applied_at` INTEGER NOT NULL, PRIMARY KEY(`op_id`))",
                    )
                }
            }
    }
}
