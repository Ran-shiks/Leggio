package app.leggio.ui.theme

import androidx.compose.ui.graphics.Color

/** A QR code is always black on white, also in the dark theme, so that cameras read it (docs/design/UI.md). */
object QrColors {
    val ink = Color.Black
    val paper = Color.White
}
