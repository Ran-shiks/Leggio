package app.leggio.ui.components

import android.content.res.Configuration
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.runtime.Composable
import androidx.compose.ui.tooling.preview.Preview
import app.leggio.ui.theme.LeggioTheme

/** Every component preview is shown in the light and in the dark theme. */
@Preview(name = "Light", showBackground = true)
@Preview(name = "Dark", showBackground = true, uiMode = Configuration.UI_MODE_NIGHT_YES)
annotation class LightDarkPreview

/** Wraps a preview in the app theme on the screen background. */
@Composable
internal fun PreviewSurface(content: @Composable () -> Unit) {
    LeggioTheme {
        Surface(color = MaterialTheme.colorScheme.surface, content = content)
    }
}
