package app.leggio.test

import android.graphics.BitmapFactory
import org.junit.Test

class US105EditUiTest : LeggioUiTest() {
    /** Scenario: Replace the cover with an image from the phone */
    @Test
    fun replaceTheCoverWithAnImageFromThePhone() {
        // Background: Given the library contains a book with title "scan_0042" and no author
        val book = seedBook("scan_0042", "", withCover = false)
        stubImagePicker("rosa-cover.jpg")
        launch()
        waitForTag("book-placeholder-${book.id}")

        // When I choose "Change cover" and pick the image "rosa-cover.jpg"
        clickTag("book-menu-${book.id}")
        clickTag("menu-change-cover")

        // Then the library shows "rosa-cover.jpg" as the cover of the book
        waitForTag("book-cover-${book.id}")
        eventually("the placeholder is gone") { !tagExists("book-placeholder-${book.id}") }
        val stored =
            checkNotNull(
                container.data.books
                    .get(book.id)
                    ?.coverPath,
            ) { "the book has no cover path" }
        check(container.data.fileStore.exists(stored)) { "the new cover file is not stored" }
        val bitmap =
            container.data.fileStore
                .open(stored)
                .use { BitmapFactory.decodeStream(it) }
        check(bitmap != null) { "the stored cover is not an image" }
    }
}
