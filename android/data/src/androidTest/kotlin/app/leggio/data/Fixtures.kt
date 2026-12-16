package app.leggio.data

import android.content.Context
import androidx.test.platform.app.InstrumentationRegistry
import app.leggio.core.model.Book
import app.leggio.core.model.BookFormat
import app.leggio.core.model.BookSource
import app.leggio.core.model.Device
import app.leggio.core.model.DeviceStatus
import app.leggio.core.model.Profile
import app.leggio.core.model.ReadingState
import app.leggio.core.model.ReadingStatus
import app.leggio.core.model.Role
import app.leggio.core.model.Shelf

val context: Context get() = InstrumentationRegistry.getInstrumentation().targetContext

fun profile(
    id: String = "p1",
    role: Role = Role.GUEST,
    createdAt: Long = 10,
) = Profile(id, "Name $id", role, canDownload = true, canUpload = false, createdAt = createdAt)

fun device(
    id: String = "d1",
    profileId: String = "p1",
) = Device(id, profileId, "Phone $id", "hash", DeviceStatus.REVOKED, "{\"a\":1}", 100, 200, 300)

fun book(
    id: String = "b1",
    sha: String = "sha-$id",
    profileId: String = "p1",
    addedAt: Long = 1000,
) = Book(
    id,
    sha,
    BookFormat.PDF,
    "Title $id",
    "Author $id",
    "/covers/$id.jpg",
    "/books/$id.pdf",
    123456789012L,
    false,
    BookSource.SHARE,
    profileId,
    addedAt,
)

fun shelf(
    id: String,
    name: String = "Shelf $id",
    sortOrder: Int = 0,
    createdAt: Long = 0,
) = Shelf(id, name, sortOrder, createdAt)

fun state(
    profileId: String = "p1",
    bookId: String = "b1",
    progression: Double = 0.42,
    status: ReadingStatus = ReadingStatus.READING,
    locator: String? = "{\"cfi\":\"x\"}",
) = ReadingState(profileId, bookId, locator, progression, status, 5000, 6000, "d1")

fun assetBytes(name: String): ByteArray =
    InstrumentationRegistry
        .getInstrumentation()
        .context.assets
        .open(name)
        .use { it.readBytes() }
