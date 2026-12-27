package app.vela.ui.settings.sections

import app.vela.ui.icons.Sym

import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.runtime.key
import app.vela.ui.KeypadLayout
import app.vela.ui.dpadClickable
import app.vela.ui.dpadAutoFocus
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.runtime.rememberCoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import app.vela.R
import app.vela.ui.map.MapViewModel
import app.vela.ui.settings.PageIntro
import app.vela.ui.settings.SettingsGroup
import app.vela.ui.settings.SettingsScaffold
import app.vela.ui.dpadRowSibling // D-pad-only operation (docs/dpad.md)
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import app.vela.ui.dpadHighlight
import app.vela.ui.dpadFieldEscape
import app.vela.ui.settings.Hint
import app.vela.ui.item

/** Saved places sub-screen: export/import the saved places and the local lists, and the
 *  parking history. */
@Composable
internal fun SavedPlacesSettingsScreen(vm: MapViewModel, onBack: () -> Unit, onCloseSettings: () -> Unit = onBack) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    SettingsScaffold(stringResource(R.string.settings_saved_places), onBack) { topRow ->
        Spacer(Modifier.height(4.dp))
        PageIntro(stringResource(R.string.settings_saved_places_hint))
        val importLauncher = androidx.activity.compose.rememberLauncherForActivityResult(
            OpenDocumentInDownload,
        ) { uri ->
            // Off the main thread: a large GPX or KML is read and regex-parsed in full.
            if (uri != null) scope.launch {
                val res = withContext(Dispatchers.IO) { vm.importSavedFromUri(uri) }
                toastImport(context, vm, res, places = true)
            }
        }
        SettingsGroup {
            ExportImportButtons(
                first = topRow,
                onExport = {
                    val intent = vm.exportSavedIntent()
                    if (intent != null) runCatching { context.startActivity(intent) }
                    else android.widget.Toast.makeText(context, context.getString(R.string.settings_no_saved_places), android.widget.Toast.LENGTH_SHORT).show()
                },
                onImport = { launchImport(context) { importLauncher.launch(IMPORT_MIME) } },
            )
        }

        // Lists export / import (issue #1) - same JSON-file flow as saved places.
        Spacer(Modifier.height(8.dp))
        val listImportLauncher = androidx.activity.compose.rememberLauncherForActivityResult(
            OpenDocumentInDownload,
        ) { uri ->
            if (uri != null) scope.launch {
                val res = withContext(Dispatchers.IO) { vm.importListsFromUri(uri) }
                toastImport(context, vm, res, places = false)
            }
        }
        SettingsGroup(title = stringResource(R.string.mapscreen_section_lists)) {
        app.vela.ui.settings.Hint(stringResource(R.string.settings_lists_export_hint))
        ExportImportButtons(
            onExport = {
                val intent = vm.exportListsIntent()
                if (intent != null) runCatching { context.startActivity(intent) }
                else android.widget.Toast.makeText(context, context.getString(R.string.settings_no_lists), android.widget.Toast.LENGTH_SHORT).show()
            },
            onImport = { launchImport(context) { listImportLauncher.launch(IMPORT_MIME) } },
        )
        }
        Spacer(Modifier.height(8.dp))
        SavedRoutesGroup(vm, onOpen = { vm.openSavedRoute(it); onCloseSettings() })
        Spacer(Modifier.height(8.dp))
        ParkingHistoryGroup(vm)
        Spacer(Modifier.height(24.dp))
    }
}

/** Full-width keypad actions, original L/R touch buttons preserved on wider screens. */
@Composable
private fun ExportImportButtons(
    first: Modifier = Modifier,
    onExport: () -> Unit,
    onImport: () -> Unit,
) {
    if (KeypadLayout.active()) Column(Modifier.fillMaxWidth().padding(horizontal = 8.dp)) {
        FilledTonalButton(onClick = onExport, modifier = first.fillMaxWidth().dpadHighlight()) {
            Text(stringResource(R.string.settings_export))
        }
        FilledTonalButton(onClick = onImport, modifier = Modifier.fillMaxWidth().dpadHighlight()) {
            Text(stringResource(R.string.settings_import))
        }
    } else Row(Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 4.dp)) {
        val focus = remember { List(2) { FocusRequester() } }
        FilledTonalButton(onClick = onExport, modifier = first.dpadRowSibling(focus, 0)) {
            Text(stringResource(R.string.settings_export))
        }
        Spacer(Modifier.width(8.dp))
        FilledTonalButton(onClick = onImport, modifier = Modifier.dpadRowSibling(focus, 1)) {
            Text(stringResource(R.string.settings_import))
        }
    }
}

// Mime filter for a picked export. The wildcard type is kept alongside the JSON one because a lot
// of file providers hand back application/octet-stream for a .json, and filtering that out makes
// the file look absent - the picker opens onto an empty folder and the feature reads as broken.
// (NB a literal wildcard mime in a KDoc block closes the comment early - see PoiPackStore.)
private val IMPORT_MIME = arrayOf(
    "application/json",
    "text/csv",
    "text/comma-separated-values",
    "application/gpx+xml",
    "application/vnd.google-earth.kml+xml",
    "application/xml",
    "text/xml",
    // Kept last and deliberately broad: providers hand back application/octet-stream for a .gpx or
    // .json often enough that filtering strictly makes the file look absent (issue #279).
    "*/*",
)

/**
 * The system picker opened in the phone's own storage at Download, not in its Downloads root.
 * The Downloads root lists the media index, and a file that an unzipper or a file manager has
 * just written sits there as pending, or not at all, until the index catches up: a Takeout
 * folder read as "No items" where the phone's storage root showed the same CSV (issue 761).
 * The storage root reads the file system. A picker that cannot honor the start place opens
 * where it always did.
 */
private object OpenDocumentInDownload : ActivityResultContracts.OpenDocument() {
    override fun createIntent(context: android.content.Context, input: Array<String>): android.content.Intent =
        super.createIntent(context, input).putExtra(
            android.provider.DocumentsContract.EXTRA_INITIAL_URI,
            android.provider.DocumentsContract.buildDocumentUri("com.android.externalstorage.documents", "primary:Download"),
        )
}

/**
 * Open the file picker, and SAY SO when there isn't one (issue #287).
 *
 * The launch used to be wrapped in a bare `runCatching`, so on a device with no documents provider
 * the exception was swallowed and the button genuinely did nothing at all - no picker, no message,
 * which is exactly what was reported. A stripped-down or degoogled ROM without DocumentsUI is a
 * realistic case for this app's users.
 */
private fun launchImport(context: android.content.Context, launch: () -> Unit) {
    runCatching { launch() }.onFailure {
        android.widget.Toast.makeText(
            context,
            context.getString(R.string.settings_import_no_picker),
            android.widget.Toast.LENGTH_LONG,
        ).show()
    }
}

/** One message per real outcome, instead of "nothing to import" for all of them. */
private fun toastImport(
    context: android.content.Context,
    vm: MapViewModel,
    result: app.vela.core.data.ImportResult,
    places: Boolean,
) {
    val msg = when (result) {
        is app.vela.core.data.ImportResult.Added ->
            if (places) context.getString(R.string.settings_places_imported, result.count)
            else context.getString(R.string.settings_lists_imported, result.count)
        app.vela.core.data.ImportResult.NothingNew -> context.getString(R.string.settings_import_nothing_new)
        app.vela.core.data.ImportResult.Unreadable -> context.getString(R.string.settings_import_unreadable)
        is app.vela.core.data.ImportResult.WrongFormat ->
            if (!places && result.placesFile) context.getString(R.string.settings_lists_import_is_places)
            else result.format?.let { context.getString(R.string.settings_import_wrong_format_named, it) }
                ?: context.getString(R.string.settings_import_wrong_format)
        is app.vela.core.data.ImportResult.ListAdded -> vm.takeoutOutcome(result)
        app.vela.core.data.ImportResult.Busy -> context.getString(R.string.settings_takeout_busy)
    }
    android.widget.Toast.makeText(context, msg, android.widget.Toast.LENGTH_LONG).show()
}

/** Saved routes (issue #622): each one's name and where it goes, with rename and delete. Always
 *  shown, so the settings search entry never leads to nothing. */
@Composable
private fun SavedRoutesGroup(vm: MapViewModel, onOpen: (app.vela.core.model.SavedRoute) -> Unit) {
    val context = LocalContext.current
    val state by vm.state.collectAsStateWithLifecycle()
    var renaming by remember { mutableStateOf<app.vela.core.model.SavedRoute?>(null) }
    var deleting by remember { mutableStateOf<app.vela.core.model.SavedRoute?>(null) }
    val compact = KeypadLayout.active()
    SettingsGroup(title = stringResource(R.string.settings_saved_routes)) {
        if (state.savedRoutes.isEmpty()) Hint(stringResource(R.string.settings_saved_routes_empty))
        state.savedRoutes.forEachIndexed { i, r ->
            key(r.id) {
                if (i > 0) app.vela.ui.settings.GroupDivider()
                var menu by remember { mutableStateOf(false) }
                Row(
                    Modifier.fillMaxWidth()
                        .then(if (compact) Modifier.dpadHighlight().dpadClickable { menu = true } else Modifier)
                        .padding(start = if (compact) 8.dp else 16.dp, end = 4.dp, top = 8.dp, bottom = 8.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Column(Modifier.weight(1f).then(if (compact) Modifier else Modifier.dpadHighlight().clickable { onOpen(r) })) {
                        Text(r.name, style = MaterialTheme.typography.bodyLarge)
                        val ends = if (r.originLabel.isNotBlank() && r.destLabel.isNotBlank()) stringResource(R.string.route_save_default_from, r.originLabel, r.destLabel)
                            else r.destLabel.takeIf { it.isNotBlank() }
                        val sub = listOfNotNull(
                            if (r.isRun) androidx.compose.ui.res.pluralStringResource(R.plurals.saved_route_stops, r.stops.size, r.stops.size) else null,
                            ends,
                        ).joinToString(" · ")
                        if (sub.isNotBlank()) Text(sub, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                    Box {
                        if (compact) Icon(Sym.MoreVert, contentDescription = null)
                        else IconButton(onClick = { menu = true }, modifier = Modifier.dpadHighlight(androidx.compose.foundation.shape.CircleShape)) {
                            Icon(Sym.MoreVert, contentDescription = stringResource(R.string.exp_chooser_more))
                        }
                        app.vela.ui.VelaMenu(expanded = menu, onDismissRequest = { menu = false }) {
                            if (compact) item(stringResource(R.string.debug_saved_route_open)) { menu = false; onOpen(r) }
                            item(stringResource(R.string.settings_saved_route_edit)) { menu = false; vm.flashStatus(context.getString(R.string.settings_saved_route_edit_hint)); onOpen(r) }
                            item(stringResource(if (r.pinned) R.string.saved_unpin else R.string.saved_pin)) { menu = false; vm.setSavedRoutePinned(r.id, !r.pinned) }
                            item(stringResource(R.string.settings_saved_route_rename)) { menu = false; renaming = r }
                            item(stringResource(R.string.settings_saved_route_delete)) { menu = false; deleting = r }
                        }
                    }
                }
            }
        }
    }
    deleting?.let { r ->
        app.vela.ui.VelaDialog(
            onDismissRequest = { deleting = null },
            title = stringResource(R.string.list_delete_title, r.name),
            confirmText = stringResource(R.string.list_delete),
            onConfirm = {
                if (state.savedRoutes.any { it.id == r.id }) vm.deleteSavedRoute(r.id)
                deleting = null
            },
            dismissText = stringResource(R.string.list_cancel),
            onDismiss = { deleting = null },
        ) { Text(stringResource(R.string.debug_saved_route_delete_confirm)) }
    }
    renaming?.let { r ->
        var draft by remember(r.id) { mutableStateOf(r.name) }
        app.vela.ui.VelaDialog(
            onDismissRequest = { renaming = null },
            title = stringResource(R.string.settings_saved_route_rename),
            confirmText = stringResource(R.string.list_save),
            onConfirm = { vm.renameSavedRoute(r.id, draft); renaming = null },
            dismissText = stringResource(R.string.list_cancel),
            onDismiss = { renaming = null },
        ) {
            OutlinedTextField(
                value = draft,
                onValueChange = { draft = it.take(60) },
                singleLine = true,
                label = { Text(stringResource(R.string.route_save_hint)) },
                modifier = Modifier.fillMaxWidth().dpadHighlight().dpadFieldEscape(),
            )
        }
    }
}
