package app.leggio.ui.theme

import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Shapes
import androidx.compose.ui.unit.dp

/** Corner radii of docs/design/tokens.json ("shapes"); buttons are pills and need no token. */
object LeggioShapes {
    val label = RoundedCornerShape(4.dp)
    val cover = RoundedCornerShape(8.dp)
    val field = RoundedCornerShape(8.dp)
    val card = RoundedCornerShape(12.dp)
    val statusCard = RoundedCornerShape(16.dp)
    val selectionBar = RoundedCornerShape(16.dp)
    val sheetTop = RoundedCornerShape(topStart = 28.dp, topEnd = 28.dp)
}

val LeggioMaterialShapes =
    Shapes(
        extraSmall = LeggioShapes.label,
        small = LeggioShapes.cover,
        medium = LeggioShapes.card,
        large = LeggioShapes.statusCard,
        extraLarge = RoundedCornerShape(28.dp),
    )

/** Spacing and layout measures of docs/design/tokens.json ("spacing", "layout"). */
object LeggioSpacing {
    val xs = 4.dp
    val sm = 8.dp
    val md = 12.dp
    val lg = 16.dp
    val xl = 24.dp
    val xxl = 32.dp
    val xxxl = 48.dp
    val screenMargin = 16.dp
    val coverGap = 12.dp
    val minTouch = 48.dp
    val gridMinColumn = 104.dp
    val continueCardWidth = 280.dp
    val qrSize = 192.dp
}

/** The mark at the left of the Library title (UI.md "Logo"): 28 dp, 10 dp before the title. */
object LeggioLogo {
    val size = 28.dp
    val gap = 10.dp
}

/** Library grid: 3 columns on a 320 dp phone (UI.md asks for 3; with 104 dp columns a phone under 368 dp gets 2). */
object LeggioGrid {
    val minColumn = 88.dp
}
