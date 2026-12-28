// SPDX-FileCopyrightText: 2026 Kim Daniel Geisthardt
// SPDX-License-Identifier: GPL-3.0-or-later
package app.keyrook.app

import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.material.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.input.key.*
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextRange
import androidx.compose.ui.text.input.TextFieldValue
import androidx.compose.ui.unit.dp
import app.keyrook.core.model.*
import app.keyrook.core.security.HealthIssue
import javax.swing.SwingUtilities

/** The unlocked vault: toolbar, organizer and the entry list, next to the entry details when the window is wide. */
@Composable
internal fun Workspace(state: AppState, current: Vault, settings: SettingsStore, shortcuts: ShortcutActions, mac: Boolean,
                       warningsByEntry: Map<String, Set<HealthIssue>>) {
    val controller = state.controller
    val dialogs = state.dialogs
    val live = state.live
    val busy by state::busy
    var message by state::message
    var editing by state::editing
    var creating by state::creating
    var listView by state::listView
    var selection by state::selection
    var reveal by state::reveal
    var organizer by state::organizer
    // The entry whose layout the save-as-template dialog is naming; null while it is closed.
    var templateSource by remember { mutableStateOf<Entry?>(null) }
    fun operation(onSuccess: () -> Unit = {}, action: () -> Vault?) = state.operation(onSuccess, action)
    val actions = dataActions(controller, settings, dialogs, { action -> operation(action = action) }, settingsFailed = {
        SwingUtilities.invokeLater { if (live.get()) message = UiText.text("settings.saveFailed") }
    })
    val toolbar: @Composable () -> Unit = { AppToolbar(actions, busy, organizer, onOrganizer = { organizer = !organizer }) }
    if (organizer) OrganizationTools(current, controller, busy, ::operation, onClose = { organizer = false })
    BoxWithConstraints(Modifier.fillMaxSize()) {
        val entryList: @Composable (Boolean) -> Unit = { compact ->
            VaultList(current, controller, busy, shortcuts, mac, listView, { listView = it }, selection,
                { selection = it }, warningsByEntry, compact, state.recent.of(current.id), onUsed = state::used,
                onCreate = { context -> state.template = null; state.newEntry = context.copy(type = context.type ?: state.lastType); creating = true },
                onCreateFromTemplate = { template -> state.template = template; state.newEntry = null; creating = true },
                onSaveTemplate = { templateSource = it },
                onEdit = { state.used(it.id); editing = it },
                // A duplicate opens in the editor without its secrets and is saved only from there.
                onDuplicate = { entry -> state.template = null; state.newEntry = NewEntryContext(copyOf = entry); creating = true },
                onTrash = { id -> operation { controller.trash(id, false) } },
                onRestore = { id -> operation { controller.trash(id, true) } },
                onPurge = { id -> operation { controller.purge(setOf(id)) } },
                onEmptyTrash = { operation { controller.emptyTrash() } },
                onBulkTrash = { ids, restore -> operation { controller.trashAll(ids, restore) } },
                onBulkTag = { ids, tag, add -> operation { controller.tagAll(ids, tag, add) } },
                onBulkAssign = { ids, customer, project -> operation { controller.assignAll(ids, customer, project) } },
                onFavorite = { ids, favorite -> operation { controller.setFavorite(ids, favorite) } }, toolbar = toolbar)
        }
        if (workspaceLayout(maxWidth.value) == WorkspaceLayout.LIST_DETAIL) {
            Row(Modifier.fillMaxSize(), horizontalArrangement = Arrangement.spacedBy(20.dp)) {
                Column(Modifier.weight(0.45f).fillMaxHeight(), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                    entryList(true)
                }
                val selected = current.entries.firstOrNull { it.id == selection.selectedId }
                Surface(Modifier.weight(0.55f).fillMaxHeight(), shape = MaterialTheme.shapes.medium,
                    border = BorderStroke(1.dp, LocalChrome.current.outline), color = MaterialTheme.colors.surface) {
                    EntryDetailPane(current, selected, selected?.let { warningsByEntry[it.id] }.orEmpty(), reveal, busy,
                        onReveal = { reveal = it }, onEdit = { state.used(it.id); editing = it },
                        onUsed = { state.used(it.id) },
                        onFavorite = { entry -> operation { controller.setFavorite(setOf(entry.id), !entry.pinned) } },
                        onSaveTemplate = { templateSource = it },
                        modifier = Modifier.fillMaxSize())
                }
            }
        } else Column(verticalArrangement = Arrangement.spacedBy(12.dp)) { entryList(false) }
    }
    templateSource?.let { entry ->
        // Closes only once the template is saved; a refused name keeps the dialog open with its input.
        SaveTemplateDialog(entry, busy, onDismiss = { templateSource = null }) { name ->
            operation(onSuccess = { templateSource = null }) { controller.saveTemplate(entry.id, name) }
        }
    }
}

/**
 * Search, filters and entry cards. [view] and [selectionState] are owned by the caller so they survive the editor.
 * [compact] arranges the controls for the narrower list pane next to the entry details.
 */
@Composable
private fun VaultList(vault: Vault, controller: VaultController, busy: Boolean, shortcuts: ShortcutActions, mac: Boolean,
                      view: ListView, onView: (ListView) -> Unit, selectionState: EntrySelection,
                      onSelection: (EntrySelection) -> Unit, issues: Map<String, Set<HealthIssue>>, compact: Boolean,
                      recent: List<String>, onUsed: (String) -> Unit, onCreate: (NewEntryContext) -> Unit,
                      onCreateFromTemplate: (EntryTemplate) -> Unit, onSaveTemplate: (Entry) -> Unit, onEdit: (Entry) -> Unit,
                      onDuplicate: (Entry) -> Unit, onTrash: (String) -> Unit, onRestore: (String) -> Unit,
                      onPurge: (String) -> Unit, onEmptyTrash: () -> Unit,
                      onBulkTrash: (Set<String>, Boolean) -> Unit, onBulkTag: (Set<String>, String, Boolean) -> Unit,
                      onBulkAssign: (Set<String>, String?, String?) -> Unit,
                      onFavorite: (Set<String>, Boolean) -> Unit, toolbar: @Composable () -> Unit) {
    val search = view.search
    val includeHidden = view.includeHidden
    // Keyed on the snapshot instance: every save presents a new one, and a list of 5,000–10,000 entries is filtered,
    // sorted and scanned for tags only when the snapshot, the search results or the filters change.
    val snapshot = SameInstance(vault)
    val activeFilters = remember(view.filters, snapshot) { view.filters.normalized(vault) }
    val trash = activeFilters.trash
    SideEffect { if (view.filters != activeFilters) onView(view.copy(filters = activeFilters)) }
    fun applyFilters(next: EntryListFilters) = onView(view.copy(filters = next))
    val matches = searchResults(vault, controller, search, includeHidden)
    val searchFocus = remember { FocusRequester() }
    val listFocus = remember { FocusRequester() }
    var listFocused by remember { mutableStateOf(false) }
    var help by remember { mutableStateOf(false) }
    var confirmation by remember { mutableStateOf<ListConfirmation?>(null) }
    var notice by remember { mutableStateOf("") }
    // Open bulk tag dialog: true adds a tag to the marked entries, false removes one.
    var bulkTag by remember { mutableStateOf<Boolean?>(null) }
    // Open bulk customer/project assignment for the marked entries.
    var bulkAssign by remember { mutableStateOf(false) }
    var choosingTemplate by remember { mutableStateOf(false) }
    val trashCount = remember(snapshot) { vault.entries.count { it.deletedAt != null } }
    // A new entry starts with the type, customer and project the list is filtered by.
    fun create() = onCreate(NewEntryContext(activeFilters.type, activeFilters.customerId, activeFilters.projectId))
    val latestNew by rememberUpdatedState({ if (!busy && !trash && confirmation == null) create() })
    DisposableEffect(shortcuts) {
        shortcuts.newEntry = { latestNew() }
        shortcuts.search = { searchFocus.requestFocus() }
        onDispose { shortcuts.newEntry = null; shortcuts.search = null }
    }
    // The list takes the focus when shown and again after its dialogs close, so arrow keys work immediately.
    val listIdle = confirmation == null && !help && bulkTag == null && !bulkAssign && !choosingTemplate
    LaunchedEffect(listIdle) { if (listIdle) { val _ = runCatching { listFocus.requestFocus() } } }
    val today by rememberToday()
    val entries = remember(activeFilters, snapshot, matches, today, recent) {
        activeFilters.select(vault, matches.orEmpty(), today, recent, ranked = search.isNotBlank())
    }
    val entryIds = remember(SameInstance(entries)) { entries.map { it.id } }
    val selection = selectionState.update(view.query(activeFilters), matches?.let { entryIds })
    SideEffect { if (selectionState != selection) onSelection(selection) }
    val selectedIndex = remember(entryIds, selection.selectedId) { entryIds.indexOf(selection.selectedId) }
    val selectedEntry = entries.getOrNull(selectedIndex)
    val visibleTags = remember(snapshot) { vault.entries.flatMap { ReservedTags.visible(it.tags) }.distinct().sorted() }
    fun quickAction(entry: Entry, kind: QuickField) {
        if (entry.data.quickField(kind) != null) onUsed(entry.id)
        if (kind == QuickField.TOTP) { notice = EntryQuickActions.copyTotpNotice(entry.data); return }
        val field = entry.data.quickField(kind)?.takeIf { EntryQuickActions.available(it) }
        notice = when {
            field == null -> UiText.text("list.noQuickField")
            kind == QuickField.URL ->
                if (runCatching { EntryQuickActions.open(field) }.isSuccess) "" else UiText.text("list.openFailed")
            runCatching { EntryQuickActions.copy(field) }.isSuccess -> UiText.text("list.copied", entry.data.quickLabel(field))
            else -> UiText.text("list.copyFailed")
        }
    }
    fun commandAction(entry: Entry) {
        val command = entry.data.connectionCommand()
        if (command != null) onUsed(entry.id)
        notice = when {
            command == null -> UiText.text("list.noCommand")
            runCatching { SecretClipboard.copy(command.second) }.isSuccess -> UiText.text("command.copied", command.first)
            else -> UiText.text("command.failed")
        }
    }
    // The search field's text and selection; the text follows the view so a lock or reset clears it.
    var searchValue by remember { mutableStateOf(TextFieldValue(search, TextRange(search.length))) }
    val searchFieldValue = if (searchValue.text == search) searchValue else TextFieldValue(search, TextRange(search.length))
    fun shortcutContext(focus: ShortcutFocus) = ShortcutContext(unlocked = true, busy = busy, editing = false,
        modal = confirmation != null || help || bulkTag != null || bulkAssign || choosingTemplate, focus = focus, selection = selectedEntry != null, trash = trash,
        textSelected = focus == ShortcutFocus.SEARCH && !searchFieldValue.selection.collapsed)
    fun handleListKey(event: KeyEvent, focus: ShortcutFocus = ShortcutFocus.LIST): Boolean {
        val action = keyboardShortcut(event, mac, shortcutContext(focus)) ?: return false
        when (action) {
            ShortcutAction.FOCUS_LIST -> return runCatching { listFocus.requestFocus() }.isSuccess
            ShortcutAction.CLEAR_SEARCH -> if (search.isEmpty()) return false else onView(view.copy(search = ""))
            ShortcutAction.SELECT_PREVIOUS -> onSelection(selection.previous())
            ShortcutAction.SELECT_NEXT -> onSelection(selection.next())
            ShortcutAction.SELECT_FIRST -> onSelection(selection.first())
            ShortcutAction.SELECT_LAST -> onSelection(selection.last())
            ShortcutAction.MARK_ALL -> onSelection(selection.markAll())
            // Delete acts on the marked entries when there are any, otherwise on the selected one.
            ShortcutAction.TRASH_ENTRY -> {
                val entry = selectedEntry
                confirmation = when {
                    selection.marked.isNotEmpty() -> ListConfirmation.TrashMarked(selection.markedIds.toSet())
                    entry != null -> ListConfirmation.Trash(entry.id, entry.title)
                    else -> return false
                }
            }
            else -> {
                val entry = selectedEntry ?: return false
                when (action) {
                    ShortcutAction.COPY_PASSWORD -> quickAction(entry, QuickField.SECRET)
                    ShortcutAction.COPY_USERNAME -> quickAction(entry, QuickField.USERNAME)
                    ShortcutAction.COPY_TOTP -> quickAction(entry, QuickField.TOTP)
                    ShortcutAction.OPEN_URL -> quickAction(entry, QuickField.URL)
                    ShortcutAction.COPY_HOST -> quickAction(entry, QuickField.HOST)
                    ShortcutAction.COPY_COMMAND -> commandAction(entry)
                    ShortcutAction.EDIT_ENTRY -> onEdit(entry)
                    ShortcutAction.TOGGLE_MARK -> onSelection(selection.toggleMark(entry.id))
                    else -> return false
                }
            }
        }
        return true
    }
    val searchField: @Composable (Modifier) -> Unit = { modifier ->
        OutlinedTextField(searchFieldValue, { value ->
            if (value.text.length <= 256) { searchValue = value; if (value.text != search) onView(view.copy(search = value.text)) }
        }, label = { Text(UiText.text("shell.search")) },
            leadingIcon = { Icon(KeyrookIcons.Search, contentDescription = null, modifier = Modifier.size(20.dp)) },
            modifier = modifier.focusRequester(searchFocus).onPreviewKeyEvent { event -> handleListKey(event, ShortcutFocus.SEARCH) },
            singleLine = true, colors = TextFieldDefaults.outlinedTextFieldColors(backgroundColor = MaterialTheme.colors.surface))
    }
    val createButtons: @Composable () -> Unit = {
        Button(onClick = ::create, enabled = !busy && !trash) { ButtonIcon(KeyrookIcons.Add); Text(UiText.text("shell.newEntry")) }
        OutlinedButton(onClick = { choosingTemplate = true }, enabled = !busy && !trash) {
            Text(UiText.text("template.new"))
        }
    }
    if (compact) {
        searchField(Modifier.fillMaxWidth())
        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            createButtons(); toolbar()
        }
    } else Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        searchField(Modifier.weight(1f))
        Row(Modifier.padding(top = 8.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) { createButtons(); toolbar() }
    }
    // Customer and project stay visible in the first row, so only the other filters open the second one.
    val filterCount = listOf(activeFilters.type != null,
        activeFilters.tag != null, activeFilters.expiry != ExpiryFilter.ALL, activeFilters.sort != EntrySort.TITLE).count { it }
    var showFilters by remember { mutableStateOf(false) }
    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        SegmentedControl(listOf(false to UiText.text("shell.active"), true to "${UiText.text("shell.trash")} ($trashCount)"), trash,
            enabled = !busy, modifier = Modifier.selectableGroup()) { applyFilters(activeFilters.copy(trash = it)) }
        if (trash) TextButton(enabled = !busy && trashCount > 0, onClick = { confirmation = ListConfirmation.EmptyTrash(trashCount) }) {
            Text(UiText.text("list.emptyTrash"), color = MaterialTheme.colors.error)
        }
        Spacer(Modifier.weight(1f))
        TextButton(onClick = { help = true }) { Text(UiText.text("shortcuts.title")) }
    }
    FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp),
        itemVerticalAlignment = Alignment.CenterVertically) {
        FilterChip(activeFilters.favorites, UiText.text("filters.favoritesShort"), description = UiText.text("filters.favorites")) {
            applyFilters(activeFilters.copy(favorites = it))
        }
        FilterChip(activeFilters.recent, UiText.text("filters.recentShort"), description = UiText.text("filters.recent")) {
            applyFilters(activeFilters.copy(recent = it))
        }
        FilterChip(includeHidden, UiText.text("filters.hiddenShort"), description = UiText.text("shell.hiddenSearch")) {
            onView(view.copy(includeHidden = it))
        }
        if (vault.customers.isNotEmpty()) Choice(UiText.text("shell.customer"), activeFilters.customerId, vault.customers.map { it.id to it.name }) {
            applyFilters(activeFilters.copy(customerId = it).normalized(vault))
        }
        val projectOptions = activeFilters.projects(vault)
        if (projectOptions.isNotEmpty() || activeFilters.projectId != null)
            Choice(UiText.text("shell.project"), activeFilters.projectId, projectOptions.map { it.id to it.name }) {
                applyFilters(activeFilters.copy(projectId = it))
            }
        val filterState = UiText.text(if (showFilters || filterCount > 0) "a11y.expanded" else "a11y.collapsed")
        TextButton(onClick = { showFilters = !showFilters }, enabled = filterCount == 0,
            modifier = Modifier.semantics { stateDescription = filterState }) {
            Text(UiText.text("filters.more") + (if (filterCount > 0) " ($filterCount)" else "") +
                if (showFilters || filterCount > 0) " ▴" else " ▾")
        }
    }
    if (showFilters || filterCount > 0) FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp),
        itemVerticalAlignment = Alignment.CenterVertically) {
        Choice(UiText.text("shell.type"), activeFilters.type?.name, EntryType.entries.map { it.name to it.label }) {
            applyFilters(activeFilters.copy(type = it?.let(EntryType::valueOf)))
        }
        Choice(UiText.text("shell.tag"), activeFilters.tag, visibleTags.map { it to it }) {
            applyFilters(activeFilters.copy(tag = it))
        }
        Choice(UiText.text("shell.expiry"), activeFilters.expiry.name, ExpiryFilter.entries.map { it.name to it.label }, nullable = false) {
            applyFilters(activeFilters.copy(expiry = ExpiryFilter.valueOf(requireNotNull(it))))
        }
        Choice(UiText.text("shell.sort"), activeFilters.sort.name, EntrySort.entries.map { it.name to it.label }, nullable = false) {
            applyFilters(activeFilters.copy(sort = EntrySort.valueOf(requireNotNull(it))))
        }
        TextButton(onClick = { onView(ListView()); showFilters = false }) { Text(UiText.text("shell.reset")) }
    }
    if (entries.isNotEmpty()) BulkBar(selection, entries, trash, busy, onSelection,
        onTrash = { confirmation = ListConfirmation.TrashMarked(selection.markedIds.toSet()) },
        onRestore = { onBulkTrash(selection.markedIds.toSet(), true) }, onTag = { bulkTag = it },
        onAssign = if (vault.customers.isEmpty() && vault.projects.isEmpty()) null else ({ bulkAssign = true }),
        onFavorite = { onFavorite(selection.markedIds.toSet(), it) })
    if (notice.isNotEmpty()) Banner(notice, BannerKind.INFO, onClose = { notice = "" })
    if (matches == null) HintText(UiText.text("shell.searching"))
    else if (entries.isEmpty()) Box(Modifier.fillMaxWidth().padding(vertical = 32.dp), contentAlignment = Alignment.Center) {
        HintText(UiText.text("shell.noEntries"))
    }
    val listState = rememberLazyListState()
    LaunchedEffect(selectedIndex, selection.selectedId) {
        if (selectedIndex < 0) return@LaunchedEffect
        val layout = listState.layoutInfo
        val shown = layout.visibleItemsInfo.firstOrNull { it.index == selectedIndex }
        if (shown == null || shown.offset < layout.viewportStartOffset || shown.offset + shown.size > layout.viewportEndOffset) {
            listState.scrollToItem(selectedIndex)
        }
    }
    LazyColumn(Modifier.focusRequester(listFocus).onFocusChanged { listFocused = it.hasFocus }
        .onKeyEvent { handleListKey(it) }.focusable(), state = listState, verticalArrangement = Arrangement.spacedBy(8.dp)) {
        items(entries, key = { it.id }) { entry ->
            val info = remember(entry.id, entry.modifiedAt, vault.id, vault.revision, today, UiText.locale) {
                entryCardInfo(entry, vault, today)
            }
            EntryCardView(entry, info, isSelected = entry.id == selection.selectedId, listFocused = listFocused,
                trash = trash, busy = busy,
                onClick = { onSelection(selection.select(entry.id)); val _ = runCatching { listFocus.requestFocus() } },
                onFocusInside = { onSelection(selection.select(entry.id)) },
                onQuick = { kind -> quickAction(entry, kind) }, onCommand = { commandAction(entry) },
                onEdit = { onEdit(entry) }, onDuplicate = { onDuplicate(entry) }, onRestore = { onRestore(entry.id) },
                onPurge = { confirmation = ListConfirmation.Purge(entry.id, entry.title) },
                onTrash = { confirmation = ListConfirmation.Trash(entry.id, entry.title) },
                markers = passwordMarkers(issues[entry.id].orEmpty()), compact = compact,
                marked = entry.id in selection.marked, onMark = { onSelection(selection.toggleMark(entry.id)) },
                onFavorite = if (trash) null else ({ onFavorite(setOf(entry.id), !entry.pinned) }),
                onSaveTemplate = if (trash) null else ({ onSaveTemplate(entry) }))
        }
    }
    if (choosingTemplate) TemplateChooserDialog(vault, busy, onDismiss = { choosingTemplate = false }, onChoose = { template ->
        choosingTemplate = false
        onCreateFromTemplate(template)
    }, onChooseStarter = { starter ->
        choosingTemplate = false
        onCreate(NewEntryContext(customerId = activeFilters.customerId, projectId = activeFilters.projectId, starter = starter))
    })
    if (help) AlertDialog(onDismissRequest = { help = false }, title = { Text(UiText.text("shortcuts.title")) },
        text = { ShortcutHelpTable(mac) },
        confirmButton = { TextButton(onClick = { help = false }) { Text(UiText.text("shell.close")) } })
    fun dismiss() { confirmation = null }
    when (val pending = confirmation) {
        is ListConfirmation.Trash -> ConfirmationDialog(UiText.text("list.trashTitle"), UiText.text("list.trashBody", pending.title),
            UiText.text("list.trashConfirm"), busy, irreversible = false,
            onConfirm = { dismiss(); onTrash(pending.id) }, onDismiss = ::dismiss)
        is ListConfirmation.TrashMarked -> ConfirmationDialog(UiText.text("list.trashTitle"),
            UiText.text("bulk.trashBody", pending.ids.size), UiText.text("list.trashConfirm"), busy, irreversible = false,
            onConfirm = { dismiss(); onBulkTrash(pending.ids, false) }, onDismiss = ::dismiss)
        is ListConfirmation.Purge -> ConfirmationDialog(UiText.text("list.purgeTitle"), UiText.text("list.purgeBody", pending.title),
            UiText.text("list.purgeConfirm"), busy, irreversible = true,
            onConfirm = { dismiss(); onPurge(pending.id) }, onDismiss = ::dismiss)
        is ListConfirmation.EmptyTrash -> ConfirmationDialog(UiText.text("list.emptyTrashTitle"),
            UiText.text("list.emptyTrashBody", pending.count), UiText.text("list.emptyTrashConfirm"), busy, irreversible = true,
            onConfirm = { dismiss(); onEmptyTrash() }, onDismiss = ::dismiss)
        null -> Unit
    }
    if (bulkAssign) {
        val ids = selection.markedIds.toSet()
        BulkAssignDialog(vault, vault.entries.filter { it.id in ids }, busy, onDismiss = { bulkAssign = false }) { customer, project ->
            bulkAssign = false
            onBulkAssign(ids, customer, project)
        }
    }
    bulkTag?.let { add ->
        val ids = selection.markedIds.toSet()
        BulkTagDialog(add, vault.entries.filter { it.id in ids }, busy, onDismiss = { bulkTag = null }) { tag ->
            bulkTag = null
            onBulkTag(ids, tag, add)
        }
    }
}

/** Count of marked entries and the actions for them; shown above the list while it has entries. */
@Composable
private fun BulkBar(selection: EntrySelection, entries: List<Entry>, trash: Boolean, busy: Boolean,
                    onSelection: (EntrySelection) -> Unit, onTrash: () -> Unit, onRestore: () -> Unit,
                    onTag: (Boolean) -> Unit, onAssign: (() -> Unit)?, onFavorite: (Boolean) -> Unit) {
    val count = selection.markedIds.size
    val anyTag = remember(SameInstance(entries), selection.marked) {
        entries.any { it.id in selection.marked && ReservedTags.visible(it.tags).isNotEmpty() }
    }
    Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(8.dp),
        verticalAlignment = androidx.compose.ui.Alignment.CenterVertically) {
        TextButton(onClick = { onSelection(selection.markAll()) }) {
            Text(UiText.text(if (count == entries.size) "bulk.clear" else "bulk.selectAll"))
        }
        if (count > 0) {
            Text(UiText.text("bulk.count", count), Modifier.semantics { liveRegion = LiveRegionMode.Polite })
            if (trash) TextButton(enabled = !busy, onClick = onRestore) { Text(UiText.text("bulk.restore")) }
            else TextButton(enabled = !busy, onClick = onTrash) { Text(UiText.text("bulk.trash")) }
            TextButton(enabled = !busy, onClick = { onTag(true) }) { Text(UiText.text("bulk.addTag")) }
            TextButton(enabled = !busy && anyTag, onClick = { onTag(false) }) { Text(UiText.text("bulk.removeTag")) }
            if (!trash && onAssign != null) TextButton(enabled = !busy, onClick = onAssign) { Text(UiText.text("bulk.assign")) }
            if (!trash) {
                TextButton(enabled = !busy, onClick = { onFavorite(true) }) { Text(UiText.text("bulk.favorite")) }
                TextButton(enabled = !busy, onClick = { onFavorite(false) }) { Text(UiText.text("bulk.unfavorite")) }
            }
            if (count < entries.size) TextButton(onClick = { onSelection(selection.clearMarks()) }) { Text(UiText.text("bulk.clear")) }
        }
    }
}

/** Asks for the tag to add, or offers the tags of the marked [entries] to remove. */
@Composable
private fun BulkTagDialog(add: Boolean, entries: List<Entry>, busy: Boolean, onDismiss: () -> Unit,
                          onConfirm: (String) -> Unit) {
    var text by remember { mutableStateOf("") }
    var chosen by remember { mutableStateOf<String?>(null) }
    val tags = entries.flatMap { ReservedTags.visible(it.tags) }.distinct().sorted()
    val tag = if (add) text.trim() else chosen.orEmpty()
    val error = bulkTagError(tag)
    fun confirm() { if (!busy && error == null) onConfirm(tag) }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(UiText.text(if (add) "bulk.addTagTitle" else "bulk.removeTagTitle", entries.size)) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                if (add) {
                    OutlinedTextField(text, { if (it.length <= MAX_TAG_CHARS + 16) text = it }, enabled = !busy,
                        label = { Text(UiText.text("shell.tag")) }, singleLine = true,
                        isError = text.isNotEmpty() && error != null,
                        modifier = Modifier.focusRequester(rememberInitialFocus()).submitOnEnter(::confirm))
                    if (text.isNotEmpty()) FieldError(error)
                } else Choice(UiText.text("shell.tag"), chosen, tags.map { it to it }, !busy,
                    modifier = Modifier.focusRequester(rememberInitialFocus())) { chosen = it }
            }
        },
        confirmButton = {
            Button(enabled = !busy && error == null, onClick = ::confirm) {
                Text(UiText.text(if (add) "bulk.addTag" else "bulk.removeTag"))
            }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text(UiText.text("common.cancel")) } },
    )
}

/**
 * Chooses the customer and project for the marked [entries]; "–" clears either. It starts with the values the entries
 * share. Choosing a project of a customer selects that customer, and a customer drops a project of another customer.
 */
@Composable
private fun BulkAssignDialog(vault: Vault, entries: List<Entry>, busy: Boolean, onDismiss: () -> Unit,
                             onConfirm: (String?, String?) -> Unit) {
    var customerId by remember { mutableStateOf(entries.map { it.customerId }.distinct().singleOrNull()) }
    var projectId by remember { mutableStateOf(entries.map { it.projectId }.distinct().singleOrNull()) }
    fun confirm() { if (!busy) onConfirm(customerId, projectId) }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(UiText.text("bulk.assignTitle", entries.size)) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Choice(UiText.text("common.customer"), customerId, vault.customers.map { it.id to it.name }, !busy,
                    modifier = Modifier.focusRequester(rememberInitialFocus())) {
                    customerId = it
                    if (vault.projects.find { project -> project.id == projectId }?.customerId?.let { owner -> owner != it } == true) projectId = null
                }
                Choice(UiText.text("common.project"), projectId,
                    vault.projects.filter { customerId == null || it.customerId == null || it.customerId == customerId }.map { it.id to it.name }, !busy) {
                    projectId = it
                    vault.projects.find { project -> project.id == it }?.customerId?.let { owner -> customerId = owner }
                }
                HintText(UiText.text("bulk.assignHint"))
            }
        },
        confirmButton = { Button(enabled = !busy, onClick = ::confirm) { Text(UiText.text("bulk.assignConfirm")) } },
        dismissButton = { TextButton(onClick = onDismiss) { Text(UiText.text("common.cancel")) } },
    )
}
