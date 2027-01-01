package com.getbeamlink

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.Sort
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.ArrowUpward
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.ContentCopy
import androidx.compose.material.icons.filled.ContentCut
import androidx.compose.material.icons.filled.ContentPaste
import androidx.compose.material.icons.filled.Link
import androidx.compose.material.icons.filled.CreateNewFolder
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Download
import androidx.compose.material.icons.filled.DriveFileRenameOutline
import androidx.compose.material.icons.filled.Folder
import androidx.compose.material.icons.filled.SelectAll
import androidx.compose.material.icons.outlined.Circle
import androidx.compose.material.icons.filled.InsertDriveFile
import androidx.compose.material.icons.filled.KeyboardArrowRight
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.Save
import androidx.compose.material.icons.filled.Upload
import androidx.compose.material.icons.filled.Visibility
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.TextButton
import androidx.compose.material3.Surface
import androidx.compose.material3.pulltorefresh.PullToRefreshBox
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.TextRange
import androidx.compose.ui.text.input.TextFieldValue
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.getbeamlink.protocol.FileEntry
import java.io.File
import java.util.UUID

/** A listing row with its size string precomputed, so scrolling does no formatting. */
private data class VisibleEntry(
    val entry: FileEntry,
    val sizeLabel: String?,
)

private enum class SortKey { NAME, MODIFIED, SIZE }

private fun SortKey.labelRes(): Int = when (this) {
    SortKey.NAME -> R.string.sort_name
    SortKey.MODIFIED -> R.string.sort_modified
    SortKey.SIZE -> R.string.sort_size
}

/**
 * Mobile-optimized remote file explorer. Lists the host filesystem over the
 * FILE_LIST control messages; folder taps navigate and file taps are delegated
 * to the caller (screen-control still downloads; Terminal Workspace opens the
 * shared viewer/editor). Mounted as a sibling overlay so the live session is
 * never torn down.
 */
/*
 변경 전 정책 - file row의 enabled가 isReadable에 묶여 있어 binary/미리보기
 불가 파일도 다운로드 action까지 막힐 수 있었다.
 변경 후 정책 - download callback이 있는 explorer에서는 모든 일반 파일을 선택해
 다운로드할 수 있고, 열기만 isReadable 조건을 따른다. Dialog Download는 dialog
 제거 뒤 composition effect에서 callback을 실행해 SAF launcher와 충돌하지 않는다.
 변경 이유 - 파일을 편집·미리볼 수 있는지와 원본 바이트를 저장할 수 있는지는
 별개이며 terminal/project explorer는 binary artifact도 내려받아야 한다. 일부
 Android 기기에서는 AlertDialog 위에서 launcher를 즉시 열면 action이 유실된다.
 영향 범위 - shared explorer의 일반 파일 row와 dialog Download action. 디렉터리
 탐색, Host read 권한, viewer/editor의 UTF-8 제한은 그대로다.
*/
@OptIn(ExperimentalMaterial3Api::class, ExperimentalFoundationApi::class)
@Composable
fun FileExplorerScreen(
    currentDir: String,
    entries: List<FileEntry>,
    loading: Boolean,
    error: String?,
    downloads: List<DownloadProgress>,
    onNavigate: (String) -> Unit,
    onOpenFile: (FileEntry) -> Unit,
    /** Existing screen-control download stream; terminal callers can omit it. */
    onDownloadFile: ((FileEntry) -> Unit)? = null,
    onUploadFile: () -> Unit,
    onCancelDownload: (UUID) -> Unit,
    onPathCopied: () -> Unit,
    onRefresh: () -> Unit,
    onBack: () -> Unit,
    selected: Set<String>,
    onSelectionChange: (Set<String>) -> Unit,
    clipboard: FileClipboard?,
    operationPending: Boolean,
    onCut: (List<String>) -> Unit,
    onCopy: (List<String>) -> Unit,
    onPaste: () -> Unit,
    onDelete: (List<String>) -> Unit,
    onRename: (String, String) -> Unit,
    onCreateFolder: (String) -> Unit,
    /** Optional because legacy screen-control explorer has no inline CREATE_FILE yet. */
    onCreateFile: ((String) -> Unit)? = null,
    /** Non-null only for a terminal-rooted explorer; suppresses parent escape in UI. */
    rootDirectory: String? = null,
    modifier: Modifier = Modifier,
) {
    val selectionMode = selected.isNotEmpty()
    // Back leaves selection first, then walks the directory history, and only
    // closes the explorer once there is nothing left to step out of.
    BackHandler {
        if (selectionMode) onSelectionChange(emptySet()) else onBack()
    }
    var renameTarget by remember { mutableStateOf<String?>(null) }
    var fileActionTarget by remember { mutableStateOf<FileEntry?>(null) }
    /** Download picked from a dialog; dispatched after that dialog leaves composition. */
    var pendingDialogDownload by remember { mutableStateOf<FileEntry?>(null) }
    var createMenuOpen by remember { mutableStateOf(false) }
    var showCreateFolder by remember { mutableStateOf(false) }
    var showCreateFile by remember { mutableStateOf(false) }
    // Deleting and moving change what is on the Mac in ways a stray tap should
    // not be able to trigger, so both confirm before anything is sent.
    var pendingDelete by remember { mutableStateOf<List<String>?>(null) }
    var confirmPaste by remember { mutableStateOf(false) }
    val parent = parentPath(currentDir)
    val atRoot = rootDirectory != null && currentDir == rootDirectory
    var showHidden by remember { mutableStateOf(false) }
    var sortKey by remember { mutableStateOf(SortKey.NAME) }
    var sortDescending by remember { mutableStateOf(false) }
    var filterMenuOpen by remember { mutableStateOf(false) }

    // Size strings are formatted once per listing rather than on every scroll
    // frame — String.format per visible row was enough to make scrolling stutter.
    val visibleEntries: List<VisibleEntry> = remember(entries, showHidden, sortKey, sortDescending) {
        val filtered = entries.filter { showHidden || !it.name.startsWith(".") }
        val comparator = Comparator<FileEntry> { a, b ->
            val result = when (sortKey) {
                SortKey.NAME -> a.name.lowercase().compareTo(b.name.lowercase())
                SortKey.SIZE -> a.sizeBytes.compareTo(b.sizeBytes)
                SortKey.MODIFIED -> (a.modifiedAtUs ?: 0L).compareTo(b.modifiedAtUs ?: 0L)
            }
            if (sortDescending) -result else result
        }
        val dirFirst = Comparator<FileEntry> { a, b ->
            when {
                a.isDirectory == b.isDirectory -> 0
                a.isDirectory -> -1
                else -> 1
            }
        }
        filtered.sortedWith(dirFirst.thenComparing(comparator)).map { entry ->
            VisibleEntry(
                entry = entry,
                sizeLabel = if (entry.isDirectory) null else formatBytes(entry.sizeBytes),
            )
        }
    }

    LaunchedEffect(pendingDialogDownload) {
        val entry = pendingDialogDownload ?: return@LaunchedEffect
        pendingDialogDownload = null
        onDownloadFile?.invoke(entry)
    }

    Scaffold(
        modifier = modifier,
        topBar = {
            if (selectionMode) {
                SelectionTopBar(
                    count = selected.size,
                    allSelected = selected.size == visibleEntries.size && visibleEntries.isNotEmpty(),
                    onClear = { onSelectionChange(emptySet()) },
                    onSelectAll = { onSelectionChange(visibleEntries.map { it.entry.name }.toSet()) },
                )
            } else {
            TopAppBar(
                title = {
                    // A long path would otherwise push the action icons off the
                    // bar entirely, so the title yields its width to them.
                    // Long-press copies the path — it is often the thing you
                    // want to paste into a terminal on the other side.
                    val clipboard = LocalClipboardManager.current
                    val path = currentDir.ifEmpty { "/" }
                    Text(
                        text = path,
                        maxLines = 1,
                        overflow = TextOverflow.MiddleEllipsis,
                        style = MaterialTheme.typography.bodyMedium,
                        modifier = Modifier
                            .fillMaxWidth()
                            .combinedClickable(
                                onClick = {},
                                onLongClick = {
                                    clipboard.setText(AnnotatedString(path))
                                    onPathCopied()
                                },
                            ),
                    )
                },
                navigationIcon = {
                    IconButton(onClick = onBack) {
                        Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = stringResource(R.string.back))
                    }
                },
                actions = {
                    Box {
                        IconButton(onClick = { createMenuOpen = true }) {
                            Icon(Icons.Filled.Add, contentDescription = stringResource(R.string.add))
                        }
                        DropdownMenu(expanded = createMenuOpen, onDismissRequest = { createMenuOpen = false }) {
                            DropdownMenuItem(
                                text = { Text(stringResource(R.string.upload)) },
                                leadingIcon = { Icon(Icons.Filled.Upload, contentDescription = null) },
                                onClick = { createMenuOpen = false; onUploadFile() },
                            )
                            if (onCreateFile != null) {
                                DropdownMenuItem(
                                    text = { Text(stringResource(R.string.new_file)) },
                                    leadingIcon = { Icon(Icons.Filled.InsertDriveFile, contentDescription = null) },
                                    onClick = { createMenuOpen = false; showCreateFile = true },
                                )
                            }
                            DropdownMenuItem(
                                text = { Text(stringResource(R.string.new_folder)) },
                                leadingIcon = { Icon(Icons.Filled.CreateNewFolder, contentDescription = null) },
                                onClick = { createMenuOpen = false; showCreateFolder = true },
                            )
                        }
                    }
                    IconButton(onClick = onRefresh) {
                        Icon(Icons.Filled.Refresh, contentDescription = stringResource(R.string.refresh))
                    }
                    IconButton(onClick = { filterMenuOpen = true }) {
                        Icon(Icons.AutoMirrored.Filled.Sort, contentDescription = stringResource(R.string.sort_filter))
                    }
                    DropdownMenu(expanded = filterMenuOpen, onDismissRequest = { filterMenuOpen = false }) {
                        DropdownMenuItem(
                            text = { Text(stringResource(R.string.show_hidden_files)) },
                            onClick = { showHidden = !showHidden },
                            leadingIcon = { if (showHidden) Icon(Icons.Filled.Check, contentDescription = null) },
                            trailingIcon = { Icon(Icons.Filled.Visibility, contentDescription = null) },
                        )
                        HorizontalDivider()
                        SortKey.entries.forEach { key ->
                            DropdownMenuItem(
                                text = { Text(stringResource(R.string.sort_by, stringResource(key.labelRes()))) },
                                onClick = {
                                    if (sortKey == key) sortDescending = !sortDescending
                                    else { sortKey = key; sortDescending = false }
                                },
                                leadingIcon = { if (sortKey == key) Icon(Icons.Filled.Check, contentDescription = null) },
                                trailingIcon = {
                                    if (sortKey == key) {
                                        Text(
                                            text = arrowLabel(sortDescending),
                                            style = MaterialTheme.typography.labelSmall,
                                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                                        )
                                    }
                                },
                            )
                        }
                    }
                },
                colors = TopAppBarDefaults.topAppBarColors(containerColor = MaterialTheme.colorScheme.surface),
            )
            }
        },
        bottomBar = {
            Column {
                if (downloads.isNotEmpty()) {
                    Surface(tonalElevation = 3.dp) {
                        Column(modifier = Modifier.fillMaxWidth()) {
                            downloads.forEachIndexed { index, download ->
                                if (index > 0) HorizontalDivider()
                                DownloadRow(download = download, onCancel = { onCancelDownload(download.transferId) })
                            }
                        }
                    }
                }
                if (selectionMode) {
                    val clipboard = LocalClipboardManager.current
                    SelectionActionBar(
                        selectionCount = selected.size,
                        enabled = !operationPending,
                        onCut = { onCut(selected.map { pathIn(currentDir, it) }) },
                        onCopy = { onCopy(selected.map { pathIn(currentDir, it) }) },
                        onCopyPaths = {
                            clipboard.setText(AnnotatedString(selected.map { pathIn(currentDir, it) }.joinToString("\n")))
                            onPathCopied()
                        },
                        onRename = { renameTarget = selected.first() },
                        onDelete = { pendingDelete = selected.map { pathIn(currentDir, it) } },
                    )
                } else if (clipboard != null) {
                    PasteBar(
                        count = clipboard.paths.size,
                        isCut = clipboard.isCut,
                        enabled = !operationPending,
                        // Copying leaves everything where it is; moving does not.
                        onPaste = { if (clipboard.isCut) confirmPaste = true else onPaste() },
                    )
                }
            }
        },
    ) { padding ->
        PullToRefreshBox(
            isRefreshing = loading,
            onRefresh = onRefresh,
            modifier = Modifier.fillMaxSize().padding(padding),
        ) {
            if (loading && entries.isEmpty()) {
                CircularProgressIndicator(modifier = Modifier.align(Alignment.Center))
            }

            LazyColumn(modifier = Modifier.fillMaxSize()) {
                if (parent != null && !atRoot) {
                    item(key = "__parent__") {
                        FileRow(
                            name = stringResource(R.string.parent_folder),
                            isDirectory = true,
                            sizeLabel = null,
                            isParent = true,
                            onClick = { onNavigate(parent) },
                        )
                    }
                }

                if (error != null && entries.isEmpty() && !loading) {
                    item {
                        // A failed listing is usually a dropped link, which comes
                        // back on its own — without a way to ask again the
                        // explorer just sat on the error until it was reopened.
                        Column(
                            modifier = Modifier.fillMaxWidth().padding(24.dp),
                            horizontalAlignment = Alignment.CenterHorizontally,
                        ) {
                            Text(
                                text = error,
                                color = MaterialTheme.colorScheme.error,
                                style = MaterialTheme.typography.bodyMedium,
                            )
                            Spacer(modifier = Modifier.height(12.dp))
                            TextButton(onClick = onRefresh) {
                                Icon(Icons.Filled.Refresh, contentDescription = null, modifier = Modifier.size(18.dp))
                                Spacer(modifier = Modifier.width(8.dp))
                                Text(stringResource(R.string.retry))
                            }
                        }
                    }
                }

                if (visibleEntries.isEmpty() && !loading && error == null) {
                    item {
                        Text(
                            text = stringResource(R.string.empty_folder),
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.padding(16.dp),
                        )
                    }
                }

                items(
                    visibleEntries,
                    key = { it.entry.name },
                    // Rows are uniform, so telling Compose that keeps it from
                    // remeasuring every item while the list scrolls.
                    contentType = { "file_row" },
                ) { row ->
                    val entry = row.entry
                    FileRow(
                        name = entry.name,
                        isDirectory = entry.isDirectory,
                        sizeLabel = row.sizeLabel,
                        isParent = false,
                        enabled = entry.isDirectory || entry.isReadable || onDownloadFile != null,
                        selected = entry.name in selected,
                        selectionMode = selectionMode,
                        onClick = {
                            // In selection mode a tap toggles instead of acting,
                            // so picking several files never triggers a download.
                            if (selectionMode) {
                                onSelectionChange(
                                    if (entry.name in selected) selected - entry.name else selected + entry.name
                                )
                            } else if (entry.isDirectory) {
                                onNavigate(File(currentDir, entry.name).path)
                            } else {
                                // A file tap is a decision, not an implicit
                                // download: open in the viewer/editor or keep
                                // the original bytes through Download.
                                fileActionTarget = entry
                            }
                        },
                        onDownload = if (!entry.isDirectory && !selectionMode) {
                            onDownloadFile?.let { download -> { download(entry) } }
                        } else {
                            null
                        },
                        onLongClick = { onSelectionChange(selected + entry.name) },
                    )
                }
            }
        }
    }

    fileActionTarget?.let { entry ->
        AlertDialog(
            onDismissRequest = { fileActionTarget = null },
            title = { Text(entry.name, maxLines = 1, overflow = TextOverflow.Ellipsis) },
            text = {
                Text(
                    if (entry.isReadable) stringResource(R.string.file_action_hint)
                    else stringResource(R.string.file_action_hint_unreadable),
                )
            },
            confirmButton = {
                TextButton(
                    enabled = entry.isReadable,
                    onClick = { fileActionTarget = null; onOpenFile(entry) },
                ) { Text(stringResource(R.string.open)) }
            },
            dismissButton = {
                Row {
                    onDownloadFile?.let {
                        TextButton(onClick = {
                            fileActionTarget = null
                            pendingDialogDownload = entry
                        }) { Text(stringResource(R.string.download)) }
                    }
                    TextButton(onClick = { fileActionTarget = null }) { Text(stringResource(R.string.cancel)) }
                }
            },
        )
    }

    renameTarget?.let { target ->
        NameInputDialog(
            title = stringResource(R.string.rename),
            initialName = target,
            confirmLabel = stringResource(R.string.change),
            onConfirm = { newName ->
                renameTarget = null
                onRename(pathIn(currentDir, target), newName)
            },
            onDismiss = { renameTarget = null },
        )
    }

    if (showCreateFolder) {
        NameInputDialog(
            title = stringResource(R.string.new_folder),
            initialName = "",
            confirmLabel = stringResource(R.string.create),
            onConfirm = { name ->
                showCreateFolder = false
                onCreateFolder(name)
            },
            onDismiss = { showCreateFolder = false },
        )
    }

    if (showCreateFile && onCreateFile != null) {
        NameInputDialog(
            title = stringResource(R.string.new_file),
            initialName = "",
            confirmLabel = stringResource(R.string.create),
            onConfirm = { name ->
                showCreateFile = false
                onCreateFile(name)
            },
            onDismiss = { showCreateFile = false },
        )
    }

    pendingDelete?.let { paths ->
        ConfirmDialog(
            title = stringResource(R.string.delete),
            message = stringResource(R.string.delete_confirm, describeTargets(paths)),
            confirmLabel = stringResource(R.string.delete),
            destructive = true,
            onConfirm = {
                pendingDelete = null
                onDelete(paths)
            },
            onDismiss = { pendingDelete = null },
        )
    }

    if (confirmPaste && clipboard != null) {
        ConfirmDialog(
            title = stringResource(R.string.move),
            message = stringResource(R.string.move_confirm, describeTargets(clipboard.paths)),
            confirmLabel = stringResource(R.string.move),
            destructive = false,
            onConfirm = {
                confirmPaste = false
                onPaste()
            },
            onDismiss = { confirmPaste = false },
        )
    }
}

/** "'파일.txt'" for one, "3개 항목" for several — enough to see what is at stake. */
@Composable
private fun describeTargets(paths: List<String>): String =
    if (paths.size == 1) "'${File(paths.first()).name}'" else stringResource(R.string.item_count, paths.size)

@Composable
private fun ConfirmDialog(
    title: String,
    message: String,
    confirmLabel: String,
    destructive: Boolean,
    onConfirm: () -> Unit,
    onDismiss: () -> Unit,
) {
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(title) },
        text = { Text(message) },
        confirmButton = {
            TextButton(onClick = onConfirm) {
                Text(
                    text = confirmLabel,
                    color = if (destructive) MaterialTheme.colorScheme.error
                    else MaterialTheme.colorScheme.primary,
                )
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text(stringResource(R.string.cancel)) }
        },
    )
}

private fun arrowLabel(descending: Boolean): String = if (descending) "↓" else "↑"

/** Joins a directory and a name the way the host will read it back. */
private fun pathIn(directory: String, name: String): String = File(directory, name).path

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun SelectionTopBar(
    count: Int,
    allSelected: Boolean,
    onClear: () -> Unit,
    onSelectAll: () -> Unit,
) {
    TopAppBar(
        title = { Text(stringResource(R.string.items_selected, count)) },
        navigationIcon = {
            IconButton(onClick = onClear) {
                Icon(Icons.Filled.Close, contentDescription = stringResource(R.string.deselect))
            }
        },
        actions = {
            IconButton(onClick = if (allSelected) onClear else onSelectAll) {
                Icon(
                    imageVector = Icons.Filled.SelectAll,
                    contentDescription = stringResource(if (allSelected) R.string.select_none else R.string.select_all),
                )
            }
        },
        colors = TopAppBarDefaults.topAppBarColors(
            containerColor = MaterialTheme.colorScheme.primaryContainer,
        ),
    )
}

/*
 변경 전 정책 - 선택 모드 하단 툴바에는 잘라내기/복사/이름 변경/삭제만 있었고
 항목의 전체 경로를 복사하려면 상단 경로 텍스트 롱터치로 현재 폴더 경로만
 복사할 수 있었다.
 변경 후 정책 - 툴바에 경로 복사 버튼을 추가해 선택된 항목들의 전체 경로를
 클립보드로 복사한다. 다중 선택 시 경로는 줄바꿈으로 구분되며, onPathCopied로
 복사 피드백을 띄운다. 이름 변경과 달리 개수 제한이 없다.
 변경 이유 - 터미널/원격 작업에서 선택한 파일의 정확한 경로를 바로 붙여넣어야
 하는 경우가 잦아 툴바에서 바로 복사할 수 있어야 한다.
 영향 범위 - 선택 모드 툴바. 잘라내기/복사/삭제 동작과 기존 상단 경로 복사는
 그대로다.
*/
@Composable
private fun SelectionActionBar(
    selectionCount: Int,
    enabled: Boolean,
    onCut: () -> Unit,
    onCopy: () -> Unit,
    onCopyPaths: () -> Unit,
    onRename: () -> Unit,
    onDelete: () -> Unit,
) {
    Surface(tonalElevation = 3.dp) {
        Row(
            modifier = Modifier.fillMaxWidth().padding(vertical = 4.dp),
            horizontalArrangement = Arrangement.SpaceEvenly,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            ActionButton(Icons.Filled.ContentCut, stringResource(R.string.cut), enabled, onCut)
            ActionButton(Icons.Filled.ContentCopy, stringResource(R.string.copy), enabled, onCopy)
            ActionButton(Icons.Filled.Link, stringResource(R.string.copy_path), enabled, onCopyPaths)
            // Renaming more than one file at a time has no obvious meaning.
            ActionButton(Icons.Filled.DriveFileRenameOutline, stringResource(R.string.rename), enabled && selectionCount == 1, onRename)
            ActionButton(Icons.Filled.Delete, stringResource(R.string.delete), enabled, onDelete, tint = MaterialTheme.colorScheme.error)
        }
    }
}

@Composable
private fun PasteBar(count: Int, isCut: Boolean, enabled: Boolean, onPaste: () -> Unit) {
    Surface(tonalElevation = 3.dp) {
        Row(
            modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 10.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(
                text = if (isCut) stringResource(R.string.cut_count, count) else stringResource(R.string.copy_count, count),
                style = MaterialTheme.typography.bodyMedium,
                modifier = Modifier.weight(1f),
            )
            TextButton(onClick = onPaste, enabled = enabled) {
                Icon(Icons.Filled.ContentPaste, contentDescription = null, modifier = Modifier.size(18.dp))
                Spacer(modifier = Modifier.width(8.dp))
                Text(stringResource(R.string.paste_here))
            }
        }
    }
}

@Composable
private fun ActionButton(
    icon: androidx.compose.ui.graphics.vector.ImageVector,
    label: String,
    enabled: Boolean,
    onClick: () -> Unit,
    tint: androidx.compose.ui.graphics.Color = MaterialTheme.colorScheme.onSurface,
) {
    Column(
        modifier = Modifier
            .clickable(enabled = enabled, onClick = onClick)
            .padding(horizontal = 12.dp, vertical = 8.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        val shade = if (enabled) tint else tint.copy(alpha = 0.38f)
        Icon(icon, contentDescription = label, tint = shade, modifier = Modifier.size(22.dp))
        Spacer(modifier = Modifier.height(4.dp))
        Text(label, style = MaterialTheme.typography.labelSmall, color = shade)
    }
}

/** Shared by rename and new-folder, which differ only in wording and initial text. */
@Composable
private fun NameInputDialog(
    title: String,
    initialName: String,
    confirmLabel: String,
    onConfirm: (String) -> Unit,
    onDismiss: () -> Unit,
) {
    // Selection starts on the base name so renaming does not wipe the
    // extension, and typing replaces the part you actually mean to change.
    var text by remember {
        val selectionEnd = initialName.lastIndexOf('.').takeIf { it > 0 } ?: initialName.length
        mutableStateOf(
            TextFieldValue(initialName, selection = TextRange(0, selectionEnd))
        )
    }
    val focusRequester = remember { FocusRequester() }
    // The dialog is here to be typed into, so it opens with the keyboard up.
    LaunchedEffect(Unit) { focusRequester.requestFocus() }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(title) },
        text = {
            OutlinedTextField(
                value = text,
                onValueChange = { text = it },
                singleLine = true,
                label = { Text(stringResource(R.string.name)) },
                modifier = Modifier.focusRequester(focusRequester),
            )
        },
        confirmButton = {
            TextButton(
                onClick = { onConfirm(text.text.trim()) },
                enabled = text.text.isNotBlank() && text.text.trim() != initialName,
            ) { Text(confirmLabel) }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text(stringResource(R.string.cancel)) }
        },
    )
}

@Composable
internal fun DownloadRow(download: DownloadProgress, onCancel: () -> Unit) {
    Row(
        modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 12.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = if (download.isUpload) "↑ ${download.name}" else download.name,
                style = MaterialTheme.typography.bodyMedium,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            Spacer(modifier = Modifier.height(8.dp))
            val progress = if (download.total > 0) {
                (download.received.toFloat() / download.total).coerceIn(0f, 1f)
            } else 0f
            LinearProgressIndicator(progress = { progress }, modifier = Modifier.fillMaxWidth())
            Spacer(modifier = Modifier.height(4.dp))
            Text(
                text = buildString {
                    append(formatBytes(download.received))
                    append(" / ")
                    append(formatBytes(download.total))
                    if (download.bytesPerSecond > 0) {
                        append("  ·  ")
                        append(formatBytes(download.bytesPerSecond))
                        append("/s")
                    }
                },
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
        Spacer(modifier = Modifier.width(16.dp))
        IconButton(onClick = onCancel) {
            Icon(
                imageVector = Icons.Filled.Close,
                contentDescription = stringResource(R.string.cancel),
                tint = MaterialTheme.colorScheme.error,
            )
        }
    }
}

@Composable
private fun FileRow(
    name: String,
    isDirectory: Boolean,
    sizeLabel: String?,
    isParent: Boolean,
    onClick: () -> Unit,
    enabled: Boolean = true,
    selected: Boolean = false,
    selectionMode: Boolean = false,
    onDownload: (() -> Unit)? = null,
    onLongClick: (() -> Unit)? = null,
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .background(
                if (selected) MaterialTheme.colorScheme.primaryContainer
                else MaterialTheme.colorScheme.surface
            )
            .combinedClickable(
                enabled = enabled,
                onClick = onClick,
                onLongClick = onLongClick,
            )
            .padding(horizontal = 16.dp, vertical = 12.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        if (selectionMode) {
            Icon(
                imageVector = if (selected) Icons.Filled.CheckCircle else Icons.Outlined.Circle,
                contentDescription = null,
                tint = if (selected) MaterialTheme.colorScheme.primary
                else MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.size(22.dp),
            )
            Spacer(modifier = Modifier.width(12.dp))
        }
        Icon(
            imageVector = when {
                isParent -> Icons.Filled.ArrowUpward
                isDirectory -> Icons.Filled.Folder
                else -> Icons.Filled.InsertDriveFile
            },
            contentDescription = null,
            tint = when {
                isDirectory -> MaterialTheme.colorScheme.primary
                else -> MaterialTheme.colorScheme.onSurfaceVariant
            }.let { if (enabled) it else it.copy(alpha = 0.4f) },
            modifier = Modifier.size(24.dp),
        )
        Spacer(modifier = Modifier.width(16.dp))
        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = name,
                style = MaterialTheme.typography.bodyLarge,
                color = if (enabled) MaterialTheme.colorScheme.onSurface else MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            if (sizeLabel != null) {
                Text(
                    text = sizeLabel,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }
        if (isDirectory) {
            Icon(
                imageVector = Icons.Filled.KeyboardArrowRight,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        } else if (onDownload != null) {
            IconButton(onClick = onDownload, enabled = enabled) {
                Icon(Icons.Filled.Download, contentDescription = stringResource(R.string.download))
            }
        }
    }
}

/** Returns the parent directory of a host path, or null at the filesystem root. */
private fun parentPath(dir: String): String? {
    if (dir.isEmpty() || dir == "/") return null
    return File(dir).parent ?: "/"
}

private fun formatBytes(bytes: Long): String {
    if (bytes < 1024) return "$bytes B"
    val units = arrayOf("KB", "MB", "GB", "TB")
    var value = bytes.toDouble() / 1024
    var unitIndex = 0
    while (value >= 1024 && unitIndex < units.size - 1) {
        value /= 1024
        unitIndex++
    }
    return String.format("%.1f %s", value, units[unitIndex])
}


/** An inline text document supplied by either the screen-control Host file API
 * or Terminal Host Tools. The explorer UI deliberately owns no transport. */
data class FileTextDocument(
    val path: String,
    val content: String,
    val byteCount: Int,
)

/**
 * Shared text viewer/editor used by both explorers.
 *
 * 변경 전 정책 - file tap always started a download, so source/config files had
 * to leave Android before they could be inspected; edits had no UI at all.
 * 변경 후 정책 - explorer callers provide a UTF-8 [FileTextDocument], this
 * screen previews it in Monospace, enters edit mode on demand, and asks the
 * caller to persist a save. Dirty back navigation confirms discard.
 * 변경 이유 - terminal/project files are usually read and adjusted in place;
 * downloading first is a desktop workflow awkward on a phone.
 * 영향 범위 - shared explorer presenter only. Transport, root enforcement and
 * byte limits stay with its caller/Host.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun FileTextViewerScreen(
    document: FileTextDocument,
    onBack: () -> Unit,
    onSave: (String) -> Unit,
    /** Optional because a terminal inline viewer has a text snapshot while the
     * global explorer can re-run its original streamed file download. */
    onDownload: (() -> Unit)? = null,
) {
    var draft by remember(document.path) { mutableStateOf(document.content) }
    var editing by remember(document.path) { mutableStateOf(false) }
    var discardDialog by remember { mutableStateOf(false) }
    val dirty = draft != document.content

    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text(File(document.path).name, maxLines = 1, overflow = TextOverflow.Ellipsis) },
                navigationIcon = {
                    IconButton(onClick = { if (dirty) discardDialog = true else onBack() }) {
                        Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = stringResource(R.string.file_list))
                    }
                },
                actions = {
                    onDownload?.let { download ->
                        IconButton(onClick = download) {
                            Icon(Icons.Filled.Download, contentDescription = stringResource(R.string.download))
                        }
                    }
                    if (editing) {
                        IconButton(onClick = { onSave(draft); editing = false }, enabled = dirty) {
                            Icon(Icons.Filled.Save, contentDescription = stringResource(R.string.save))
                        }
                    } else {
                        IconButton(onClick = { editing = true }) {
                            Icon(Icons.Filled.Edit, contentDescription = stringResource(R.string.edit))
                        }
                    }
                },
            )
        },
    ) { padding ->
        if (editing) {
            OutlinedTextField(
                value = draft,
                onValueChange = { draft = it },
                modifier = Modifier.fillMaxSize().padding(padding).padding(12.dp),
                textStyle = androidx.compose.ui.text.TextStyle(fontFamily = FontFamily.Monospace, fontSize = 13.sp),
                singleLine = false,
                maxLines = Int.MAX_VALUE,
                keyboardActions = KeyboardActions(onDone = { onSave(draft) }),
            )
        } else {
            Text(
                draft,
                modifier = Modifier.fillMaxSize().padding(padding).padding(12.dp).verticalScroll(rememberScrollState()),
                fontFamily = FontFamily.Monospace,
                fontSize = 13.sp,
            )
        }
    }

    if (discardDialog) {
        ConfirmDialog(
            title = stringResource(R.string.discard_changes_title),
            message = stringResource(R.string.discard_changes_body),
            confirmLabel = stringResource(R.string.discard),
            destructive = true,
            onConfirm = { discardDialog = false; onBack() },
            onDismiss = { discardDialog = false },
        )
    }
}
