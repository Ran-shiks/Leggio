package app.leggio.core.model

/** Version of the .zip layout written by this build. See the design notes "Backup format". */
const val BACKUP_FORMAT_VERSION = 1

/** Fixed names inside the .zip. */
object BackupEntries {
    const val MANIFEST = "manifest.json"
    const val DATABASE = "database.json"
    const val BOOKS_DIR = "books/"
    const val COVERS_DIR = "covers/"
}

/** `manifest.json`. `createdAt` is epoch ms (UTC). */
data class BackupManifest(
    val formatVersion: Int,
    val appVersion: String,
    val createdAt: Long,
)

/** What a created backup contains, for the confirmation on the phone and in tests. */
data class BackupSummary(
    val fileName: String,
    val manifest: BackupManifest,
    val bookCount: Int,
    val sizeBytes: Long,
)

/** What a restore brought in. */
data class RestoreSummary(
    val manifest: BackupManifest,
    val bookCount: Int,
)

/** Result of checking a file without changing anything. */
sealed interface BackupCheck {
    data class Valid(
        val manifest: BackupManifest,
    ) : BackupCheck

    /** Not a zip, no `manifest.json`, no `database.json`, ... Message `backup.not_leggio`. */
    data object NotLeggio : BackupCheck

    /** `formatVersion` newer than [BACKUP_FORMAT_VERSION]. Message `backup.newer_version`. */
    data class TooNew(
        val formatVersion: Int,
    ) : BackupCheck
}

/** The "Back up now?" reminder (US-5.04). [message] is `backup.reminder` with `{days}`. */
data class BackupReminder(
    val daysSinceLast: Int,
    val message: Message,
)

/** Result of one translation check over a catalogue pair (US-5.06). */
data class CatalogReport(
    /** Name of the catalogue, e.g. `core messages`, `android strings`, `web reader`, `web library`. */
    val catalog: String,
    /** Keys present in English and absent (or blank) in Italian. */
    val missingInItalian: List<String>,
    /** Keys present in Italian and absent in English. */
    val missingInEnglish: List<String>,
    /** Keys whose `{placeholders}` differ between the two languages. */
    val placeholderMismatch: List<String>,
) {
    val ok: Boolean get() = missingInItalian.isEmpty() && missingInEnglish.isEmpty() && placeholderMismatch.isEmpty()
}
