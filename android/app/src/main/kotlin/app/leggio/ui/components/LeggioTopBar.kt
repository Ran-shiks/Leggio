package app.leggio.ui.components

import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.width
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import app.leggio.R
import app.leggio.ui.theme.LeggioLogo

/**
 * Flat top bar on `surface`. Main tabs: [title] in `headlineSmall`, icon [actions] on the right.
 * Sub-screens (pass [onBack]): back arrow described "Back", title in `titleLarge`, optional [LeggioTopBarTextAction].
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun LeggioTopBar(
    title: String,
    modifier: Modifier = Modifier,
    onBack: (() -> Unit)? = null,
    leading: (@Composable () -> Unit)? = null,
    actions: @Composable RowScope.() -> Unit = {},
) {
    val style = if (onBack == null) MaterialTheme.typography.headlineSmall else MaterialTheme.typography.titleLarge
    TopAppBar(
        title = {
            Row(verticalAlignment = Alignment.CenterVertically) {
                if (leading != null) {
                    leading()
                    Spacer(Modifier.width(LeggioLogo.gap))
                }
                Text(title, style = style, maxLines = 1, overflow = TextOverflow.Ellipsis)
            }
        },
        modifier = modifier,
        navigationIcon = {
            if (onBack != null) {
                IconButton(onClick = onBack, modifier = Modifier.testTag("back-button")) {
                    Icon(Icons.AutoMirrored.Rounded.ArrowBack, contentDescription = stringResource(R.string.back))
                }
            }
        },
        actions = actions,
        colors =
            TopAppBarDefaults.topAppBarColors(
                containerColor = MaterialTheme.colorScheme.surface,
                scrolledContainerColor = MaterialTheme.colorScheme.surface,
                titleContentColor = MaterialTheme.colorScheme.onSurface,
                navigationIconContentColor = MaterialTheme.colorScheme.onSurfaceVariant,
                actionIconContentColor = MaterialTheme.colorScheme.onSurfaceVariant,
            ),
    )
}

/** The text action at the right of a sub-screen bar, for example "Save". */
@Composable
fun LeggioTopBarTextAction(
    label: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
) {
    TextButton(onClick = onClick, modifier = modifier, enabled = enabled) { Text(label, style = MaterialTheme.typography.labelLarge) }
}

@LightDarkPreview
@Composable
private fun MainTabBarPreview() =
    PreviewSurface {
        LeggioTopBar(title = "Library", actions = {
            IconButton(onClick = {}) { Icon(Icons.Rounded.Search, contentDescription = stringResource(R.string.search_action)) }
        })
    }

@LightDarkPreview
@Composable
private fun SubScreenBarPreview() =
    PreviewSurface {
        LeggioTopBar(title = "Server settings", onBack = {}, actions = { LeggioTopBarTextAction("Save", onClick = {}) })
    }
