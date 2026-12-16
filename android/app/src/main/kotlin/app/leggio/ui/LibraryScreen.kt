package app.leggio.ui

import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.GridItemSpan
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.lazy.grid.rememberLazyGridState
import androidx.compose.foundation.lazy.layout.LazyLayoutCacheWindow
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.automirrored.rounded.LibraryBooks
import androidx.compose.material.icons.automirrored.rounded.Sort
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.CollectionsBookmark
import androidx.compose.material.icons.rounded.Delete
import androidx.compose.material.icons.rounded.Download
import androidx.compose.material.icons.rounded.Image
import androidx.compose.material.icons.rounded.Info
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material.icons.rounded.SearchOff
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarDuration
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.SnackbarResult
import androidx.compose.material3.Text
import androidx.compose.material3.TextField
import androidx.compose.material3.TextFieldDefaults
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.layout.layout
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.unit.dp
import app.leggio.R
import app.leggio.core.model.BookSource
import app.leggio.core.model.LibraryEntry
import app.leggio.core.model.ReadingStatus
import app.leggio.core.service.SortOrder
import app.leggio.ui.components.ContinueReadingCard
import app.leggio.ui.components.EmptyState
import app.leggio.ui.components.FilterChipRow
import app.leggio.ui.components.LeggioBottomSheet
import app.leggio.ui.components.LeggioFab
import app.leggio.ui.components.LeggioFilterChip
import app.leggio.ui.components.LeggioSnackbarHost
import app.leggio.ui.components.LeggioTopBar
import app.leggio.ui.components.SheetAction
import app.leggio.ui.theme.LeggioGrid
import app.leggio.ui.theme.LeggioLogo
import app.leggio.ui.theme.LeggioSpacing

private val STATUS_FILTERS =
    listOf(
        Triple("all", R.string.filter_all, null),
        Triple("reading", R.string.filter_reading, ReadingStatus.READING),
        Triple("to_read", R.string.filter_to_read, ReadingStatus.TO_READ),
        Triple("finished", R.string.filter_finished, ReadingStatus.FINISHED),
    )

private fun sortLabel(order: SortOrder) =
    when (order) {
        SortOrder.LAST_READ -> R.string.sort_last_read
        SortOrder.TITLE -> R.string.sort_title
        SortOrder.AUTHOR -> R.string.sort_author
        SortOrder.DATE_ADDED -> R.string.sort_date_added
    }

private enum class BookDialog { NONE, EDIT, SHELVES, DELETE }

private val IMPORT_MIME_TYPES = arrayOf("application/epub+zip", "application/pdf")

@OptIn(ExperimentalFoundationApi::class)
@Composable
fun LibraryScreen(
    vm: LibraryViewModel,
    onOpenBook: (String) -> Unit,
    onTab: (Tab) -> Unit,
    onOpenBackup: () -> Unit,
) {
    val context = LocalContext.current
    val snackbar = remember { SnackbarHostState() }
    var sheetBookId by remember { mutableStateOf<String?>(null) }
    var dialogBookId by remember { mutableStateOf<String?>(null) }
    var dialog by remember { mutableStateOf(BookDialog.NONE) }
    var showDetails by remember { mutableStateOf(false) }
    var searchOpen by remember { mutableStateOf(false) }
    val gridState =
        rememberLazyGridState(
            cacheWindow =
                LazyLayoutCacheWindow(
                    ahead = LeggioSpacing.xxxl * 20,
                    behind =
                        LeggioSpacing.xxxl * 4,
                ),
        )

    val picker =
        rememberLauncherForActivityResult(ActivityResultContracts.OpenMultipleDocuments()) { uris ->
            vm.importUris(uris, BookSource.IMPORT, highlight = false)
        }
    val coverPicker =
        rememberLauncherForActivityResult(ActivityResultContracts.GetContent()) { uri ->
            val target = vm.coverTargetBookId
            if (uri != null && target != null) vm.replaceCover(target, uri)
        }
    val import = { picker.launch(IMPORT_MIME_TYPES) }

    val summary = vm.importSummary
    val detailsLabel = stringResource(R.string.import_details)
    LaunchedEffect(summary) {
        if (summary != null) {
            val skipped = summary.skipped.isNotEmpty()
            val result =
                snackbar.showSnackbar(
                    summary.summary,
                    actionLabel = if (skipped) detailsLabel else null,
                    duration = if (skipped) SnackbarDuration.Long else SnackbarDuration.Short,
                )
            if (result == SnackbarResult.ActionPerformed) showDetails = true else vm.dismissImportSummary()
        }
    }

    val fabExpanded by remember { derivedStateOf { !gridState.canScrollBackward } }

    Scaffold(
        modifier = Modifier.testTag("library-screen"),
        topBar = { LibraryTopBar(vm, searchOpen) { searchOpen = it } },
        snackbarHost = { LeggioSnackbarHost(snackbar, tag = "import-summary") },
        floatingActionButton = {
            if (vm.totalBooks > 0) {
                LeggioFab(stringResource(R.string.import_button), import, Modifier.testTag("import-button"), expanded = fabExpanded)
            }
        },
        bottomBar = { AppBottomBar(Tab.LIBRARY, vm.container, onTab) },
    ) { padding ->
        Column(Modifier.padding(padding).fillMaxSize()) {
            BackupReminderCard(vm.container, onOpenBackup)
            when {
                vm.loading -> CircularProgressIndicator(Modifier.align(Alignment.CenterHorizontally).padding(LeggioSpacing.xl))
                vm.totalBooks == 0 ->
                    EmptyState(
                        icon = Icons.AutoMirrored.Rounded.LibraryBooks,
                        title = stringResource(R.string.library_empty),
                        message = "",
                        actionLabel = stringResource(R.string.import_button),
                        onAction = import,
                        actionModifier = Modifier.testTag("import-button"),
                        messageModifier = Modifier.testTag("library-empty-message"),
                    )
                else ->
                    LibraryGrid(
                        vm = vm,
                        gridState = gridState,
                        onOpenBook = {
                            vm.clearHighlights()
                            onOpenBook(it)
                        },
                        onActions = { sheetBookId = it },
                    )
            }
        }
    }

    val sheetBook = vm.entries.firstOrNull { it.book.id == sheetBookId }
    if (sheetBook != null) {
        BookActionsSheet(
            entry = sheetBook,
            vm = vm,
            onDismiss = { sheetBookId = null },
            onEdit = {
                dialogBookId = sheetBook.book.id
                dialog = BookDialog.EDIT
            },
            onChangeCover = {
                vm.coverTargetBookId = sheetBook.book.id
                coverPicker.launch("image/*")
            },
            onShelves = {
                dialogBookId = sheetBook.book.id
                dialog = BookDialog.SHELVES
            },
            onExport = { vm.shareExport(sheetBook.book.id, context) },
            onDelete = {
                dialogBookId = sheetBook.book.id
                dialog = BookDialog.DELETE
            },
        )
    }

    val book = vm.entries.firstOrNull { it.book.id == dialogBookId }?.book
    if (book != null) {
        val close = { dialog = BookDialog.NONE }
        when (dialog) {
            BookDialog.EDIT -> EditBookDialog(book, vm, close)
            BookDialog.SHELVES -> BookShelvesDialog(book.id, vm, close)
            BookDialog.DELETE -> DeleteBookDialog(book, vm, context, close)
            BookDialog.NONE -> Unit
        }
    }
    if (showDetails && summary != null) {
        ImportSummaryDialog(summary) {
            showDetails = false
            vm.dismissImportSummary()
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun LibraryTopBar(
    vm: LibraryViewModel,
    searchOpen: Boolean,
    setSearchOpen: (Boolean) -> Unit,
) {
    val expanded = searchOpen || vm.search.isNotEmpty()
    val focus = remember { FocusRequester() }
    LaunchedEffect(searchOpen) { if (searchOpen) focus.requestFocus() }
    // The field is always composed (zero size while collapsed) so that typing reaches it even before the bar expands.
    val fieldModifier =
        if (expanded) Modifier.fillMaxWidth() else Modifier.size(0.dp)
    val field: @Composable () -> Unit = {
        TextField(
            value = vm.search,
            onValueChange = vm::updateSearch,
            placeholder = { Text(stringResource(R.string.search_hint)) },
            singleLine = true,
            keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
            colors =
                TextFieldDefaults.colors(
                    focusedContainerColor = androidx.compose.ui.graphics.Color.Transparent,
                    unfocusedContainerColor = androidx.compose.ui.graphics.Color.Transparent,
                    focusedIndicatorColor = androidx.compose.ui.graphics.Color.Transparent,
                    unfocusedIndicatorColor = androidx.compose.ui.graphics.Color.Transparent,
                ),
            modifier = fieldModifier.focusRequester(focus).testTag("search-field"),
        )
    }
    if (expanded) {
        TopAppBar(
            title = field,
            navigationIcon = {
                IconButton(
                    onClick = {
                        vm.updateSearch("")
                        setSearchOpen(false)
                    },
                ) { Icon(Icons.AutoMirrored.Rounded.ArrowBack, contentDescription = stringResource(R.string.search_close)) }
            },
            colors =
                TopAppBarDefaults.topAppBarColors(
                    containerColor = MaterialTheme.colorScheme.surface,
                    navigationIconContentColor = MaterialTheme.colorScheme.onSurfaceVariant,
                ),
        )
    } else {
        val mark = if (isSystemInDarkTheme()) R.drawable.ic_leggio_mark_dark else R.drawable.ic_leggio_mark
        LeggioTopBar(
            title = stringResource(R.string.nav_library),
            leading = {
                Icon(
                    painterResource(mark),
                    contentDescription = null,
                    modifier = Modifier.size(LeggioLogo.size),
                    tint = androidx.compose.ui.graphics.Color.Unspecified,
                )
            },
            actions = {
                IconButton(onClick = { setSearchOpen(true) }, modifier = Modifier.testTag("search-button")) {
                    Icon(Icons.Rounded.Search, contentDescription = stringResource(R.string.search_action))
                }
            },
        )
        field()
    }
}

@Composable
private fun LibraryGrid(
    vm: LibraryViewModel,
    gridState: androidx.compose.foundation.lazy.grid.LazyGridState,
    onOpenBook: (String) -> Unit,
    onActions: (String) -> Unit,
) {
    LazyVerticalGrid(
        state = gridState,
        columns = GridCells.Adaptive(LeggioGrid.minColumn),
        modifier = Modifier.fillMaxSize().testTag("library-grid"),
        contentPadding =
            androidx.compose.foundation.layout
                .PaddingValues(start = LeggioSpacing.screenMargin, end = LeggioSpacing.screenMargin, bottom = LeggioSpacing.xxxl * 2),
        horizontalArrangement = Arrangement.spacedBy(LeggioSpacing.coverGap),
        verticalArrangement = Arrangement.spacedBy(LeggioSpacing.coverGap),
    ) {
        if (vm.continueEntries.isNotEmpty()) {
            item(span = { GridItemSpan(maxLineSpan) }) { ContinueRow(vm, onOpenBook) }
        }
        item(span = { GridItemSpan(maxLineSpan) }) { FilterRow(vm) }
        if (vm.entries.isEmpty()) {
            item(span = { GridItemSpan(maxLineSpan) }) {
                if (vm.search.isNotBlank()) {
                    EmptyState(
                        Icons.Rounded.SearchOff,
                        stringResource(R.string.search_no_match, vm.search.trim()),
                        "",
                        Modifier.padding(top = LeggioSpacing.xxl),
                        messageModifier = Modifier.testTag("search-empty-message"),
                    )
                } else {
                    EmptyState(
                        Icons.Rounded.SearchOff,
                        stringResource(R.string.filter_no_match),
                        "",
                        Modifier.padding(top = LeggioSpacing.xxl),
                        messageModifier = Modifier.testTag("library-no-results"),
                    )
                }
            }
        }
        items(vm.entries, key = { it.book.id }) { entry ->
            LibraryBookCard(
                entry = entry,
                container = vm.container,
                coverStamp = vm.coverStamp,
                highlighted = entry.book.id in vm.highlighted,
                onOpen = { onOpenBook(entry.book.id) },
                onActions = { onActions(entry.book.id) },
            )
        }
    }
}

@Composable
private fun ContinueRow(
    vm: LibraryViewModel,
    onOpenBook: (String) -> Unit,
) {
    Column(Modifier.fillMaxWidth()) {
        Text(stringResource(R.string.continue_reading), style = MaterialTheme.typography.titleMedium)
        // At most 5 cards: a plain scrolling row keeps all of them composed.
        val margin = LeggioSpacing.screenMargin
        Row(
            Modifier
                .padding(top = LeggioSpacing.xs)
                .layout { measurable, constraints ->
                    // Full bleed: the row scrolls under the screen margins instead of being clipped by them.
                    val extra = margin.roundToPx() * 2
                    val placeable =
                        measurable.measure(
                            constraints.copy(
                                maxWidth = constraints.maxWidth + extra,
                                minWidth =
                                    constraints.maxWidth + extra,
                            ),
                        )
                    layout(constraints.maxWidth, placeable.height) { placeable.place(-extra / 2, 0) }
                }.horizontalScroll(rememberScrollState())
                .padding(horizontal = margin),
            horizontalArrangement = Arrangement.spacedBy(LeggioSpacing.coverGap),
        ) {
            vm.continueEntries.forEach { entry ->
                val book = entry.book
                val progress = entry.state?.progression?.toFloat() ?: 0f
                val image = book.coverPath?.let { rememberCover(vm.container, it, vm.coverStamp) }
                ContinueReadingCard(
                    bookId = book.id,
                    title = book.title,
                    author = book.author,
                    image = image,
                    progress = progress,
                    summary = stringResource(R.string.continue_progress, (progress * 100).toInt()),
                    onContinue = { onOpenBook(book.id) },
                    modifier = Modifier.testTag("continue-card-${book.id}"),
                    progressModifier = Modifier.testTag("continue-progress-${book.id}"),
                )
            }
        }
    }
}

@Composable
private fun FilterRow(vm: LibraryViewModel) {
    var sortOpen by remember { mutableStateOf(false) }
    Row(
        Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        FilterChipRow(Modifier.weight(1f)) {
            vm.shelves.forEach { shelf ->
                LeggioFilterChip(
                    shelf.name,
                    selected = vm.shelfId == shelf.id,
                    onClick = { vm.setShelf(if (vm.shelfId == shelf.id) null else shelf.id) },
                    modifier = Modifier.testTag("shelf-chip-${shelf.id}"),
                )
            }
            STATUS_FILTERS.forEach { (key, label, value) ->
                LeggioFilterChip(
                    stringResource(label),
                    selected = vm.status == value,
                    onClick = { vm.updateStatus(value) },
                    modifier = Modifier.testTag("filter-chip-$key"),
                )
            }
            if (vm.hasUploads) {
                LeggioFilterChip(
                    stringResource(R.string.filter_uploaded),
                    selected = vm.uploadedOnly,
                    onClick = { vm.filterUploaded(!vm.uploadedOnly) },
                    modifier = Modifier.testTag("filter-chip-uploaded"),
                )
            }
        }
        IconButton(onClick = { sortOpen = true }, modifier = Modifier.testTag("sort-button")) {
            Icon(Icons.AutoMirrored.Rounded.Sort, contentDescription = stringResource(R.string.sort_button))
            DropdownMenu(expanded = sortOpen, onDismissRequest = { sortOpen = false }) {
                SortOrder.entries.forEach { order ->
                    DropdownMenuItem(
                        text = { Text(stringResource(sortLabel(order))) },
                        leadingIcon = if (order == vm.sort) ({ Icon(Icons.Rounded.CheckCircle, null) }) else null,
                        onClick = {
                            sortOpen = false
                            vm.updateSort(order)
                        },
                        modifier = Modifier.testTag("sort-option-" + LibraryViewModel.keyOf(order)),
                    )
                }
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun BookActionsSheet(
    entry: LibraryEntry,
    vm: LibraryViewModel,
    onDismiss: () -> Unit,
    onEdit: () -> Unit,
    onChangeCover: () -> Unit,
    onShelves: () -> Unit,
    onExport: () -> Unit,
    onDelete: () -> Unit,
) {
    var marking by remember { mutableStateOf(false) }
    val book = entry.book
    val percent = entry.state?.takeIf { it.lastOpenedAt != null }?.let { (it.progression * 100).toInt() }
    val subtitle =
        listOfNotNull(book.author.ifEmpty { null }, book.format.name, percent?.let { stringResource(R.string.continue_progress, it) })

    fun then(action: () -> Unit) =
        {
            onDismiss()
            action()
        }
    LeggioBottomSheet(onDismiss) {
        Column(Modifier.padding(horizontal = LeggioSpacing.screenMargin, vertical = LeggioSpacing.sm)) {
            Text(book.title, style = MaterialTheme.typography.titleMedium, maxLines = 2)
            Text(
                subtitle.joinToString(" · "),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
        if (marking) {
            listOf(
                ReadingStatus.TO_READ to R.string.filter_to_read,
                ReadingStatus.READING to R.string.filter_reading,
                ReadingStatus.FINISHED to R.string.filter_finished,
            ).forEach { (status, label) ->
                SheetAction(
                    stringResource(label),
                    Icons.Rounded.CheckCircle,
                    then { vm.setBookStatus(book.id, status) },
                    Modifier.testTag("mark-${status.name.lowercase()}"),
                )
            }
        } else {
            SheetAction(stringResource(R.string.menu_details), Icons.Rounded.Info, then(onEdit), Modifier.testTag("menu-edit"))
            SheetAction(
                stringResource(R.string.menu_change_cover),
                Icons.Rounded.Image,
                then(onChangeCover),
                Modifier.testTag("menu-change-cover"),
            )
            SheetAction(
                stringResource(R.string.menu_shelves),
                Icons.Rounded.CollectionsBookmark,
                then(onShelves),
                Modifier.testTag("menu-shelves"),
            )
            SheetAction(
                stringResource(R.string.menu_mark_as),
                Icons.Rounded.CheckCircle,
                { marking = true },
                Modifier.testTag("menu-mark-as"),
            )
            SheetAction(
                stringResource(R.string.menu_export_annotations),
                Icons.Rounded.Download,
                then(onExport),
                Modifier.testTag("menu-export-annotations"),
            )
            SheetAction(
                stringResource(R.string.menu_delete),
                Icons.Rounded.Delete,
                then(onDelete),
                Modifier.testTag("menu-delete"),
                destructive = true,
            )
        }
    }
}
