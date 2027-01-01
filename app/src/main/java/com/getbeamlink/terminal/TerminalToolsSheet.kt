package com.getbeamlink.terminal

import android.content.Context
import android.provider.OpenableColumns
import com.getbeamlink.NavigationTransitions
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.core.tween
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.FilterChip
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Save
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.getbeamlink.DownloadProgress
import com.getbeamlink.FileClipboard
import com.getbeamlink.FileExplorerScreen
import com.getbeamlink.FileTextDocument
import com.getbeamlink.FileTextViewerScreen
import com.getbeamlink.R
import com.getbeamlink.SharedFileDownloadCoordinator
import com.getbeamlink.protocol.FileEntry
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File
import java.util.UUID

/** Top-right terminal tools: files, worktrees and Git each get a separate,
 * dismissible sheet in BeamLink's Material surface/radius/color system. */
enum class TerminalToolSheet {
    FILES,
    WORKTREES,
    GIT,
}

private data class TerminalTextEditor(
    val file: TerminalTextFile,
)

private data class TerminalDownloadTarget(
    val path: String,
    val name: String,
    val totalBytes: Long,
)

/*
 변경 전 정책
 - Terminal session action bar had history/resync only. The global screen-control
   explorer could browse arbitrary paths, downloaded a file on tap, and had no
   way to bind itself to a terminal cwd, preview text, or save an edit.

 변경 후 정책
 - A terminal action opens a root-bound Files sheet; all list/read/write/upload/
   operation calls are terminal Host Tools and the Host derives root from that
   terminal's live PaneGet.cwd. FileExplorerScreen is reused as the shared
   browser UI. Git and Worktrees are separate read-only sheets.

 변경 이유
 - The terminal is the user's project context. A file tool that can climb to
   unrelated paths or only downloads to Android breaks that context and cannot
   be safely reused by CLI workflows.

 영향 범위
 - Terminal Workspace only. The screen-control explorer keeps its existing
   download flow, but shares the improved browser controls (root boundary hook,
   + menu). Host enforces the terminal root independently of this UI.
*/
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun TerminalToolActivity(
    tool: TerminalToolSheet,
    repository: TerminalRepository,
    downloadCoordinator: SharedFileDownloadCoordinator,
    terminal: TerminalInfo,
    onDismiss: () -> Unit,
) {
    when (tool) {
        TerminalToolSheet.FILES -> TerminalFilesActivity(repository, downloadCoordinator, terminal, onDismiss)
        TerminalToolSheet.GIT,
        TerminalToolSheet.WORKTREES -> TerminalGitActivity(tool, repository, terminal, onDismiss)
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun TerminalFilesActivity(
    repository: TerminalRepository,
    downloadCoordinator: SharedFileDownloadCoordinator,
    terminal: TerminalInfo,
    onDismiss: () -> Unit,
) {
    val scope = rememberCoroutineScope()
    val context = androidx.compose.ui.platform.LocalContext.current
    var root by remember(terminal.id) { mutableStateOf<String?>(null) }
    var currentDir by remember(terminal.id) { mutableStateOf<String?>(null) }
    var history by remember(terminal.id) { mutableStateOf<List<String>>(emptyList()) }
    var entries by remember(terminal.id) { mutableStateOf<List<FileEntry>>(emptyList()) }
    var loading by remember { mutableStateOf(true) }
    var error by remember { mutableStateOf<String?>(null) }
    var selected by remember { mutableStateOf<Set<String>>(emptySet()) }
    var clipboard by remember { mutableStateOf<FileClipboard?>(null) }
    var operationPending by remember { mutableStateOf(false) }
    var uploads by remember { mutableStateOf<List<DownloadProgress>>(emptyList()) }
    var editor by remember { mutableStateOf<TerminalTextEditor?>(null) }
    var pendingBinaryDownload by remember { mutableStateOf<TerminalDownloadTarget?>(null) }

    fun load(directory: String, pushHistory: Boolean = false) {
        scope.launch {
            loading = true
            error = null
            runCatching { repository.terminalFileList(terminal.id, directory) }
                .onSuccess { listing ->
                    if (pushHistory && currentDir != null && currentDir != listing.directory) {
                        history = history + currentDir!!
                    }
                    root = listing.root
                    currentDir = listing.directory
                    entries = listing.entries
                    selected = emptySet()
                }
                .onFailure { failure -> error = failure.message ?: context.getString(R.string.tool_files_failed) }
            loading = false
        }
    }

    fun refresh() {
        currentDir?.let(::load)
    }

    fun operate(
        operation: String,
        paths: List<String> = emptyList(),
        destination: String? = null,
        newName: String? = null,
        path: String? = null,
    ) {
        scope.launch {
            operationPending = true
            runCatching {
                repository.terminalFileOperation(terminal.id, operation, paths, destination, newName, path)
            }.onSuccess {
                selected = emptySet()
                if (operation == "COPY" || operation == "MOVE") clipboard = null
                refresh()
            }.onFailure { failure -> error = failure.message ?: context.getString(R.string.tool_file_operation_failed) }
            operationPending = false
        }
    }

    fun openFile(entry: FileEntry) {
        val directory = currentDir ?: return
        scope.launch {
            loading = true
            runCatching { repository.terminalFileRead(terminal.id, File(directory, entry.name).path) }
                .onSuccess { editor = TerminalTextEditor(it) }
                .onFailure { failure -> error = failure.message ?: context.getString(R.string.tool_text_open_failed) }
            loading = false
        }
    }

    fun createFile(name: String) {
        val directory = currentDir ?: return
        scope.launch {
            operationPending = true
            runCatching {
                repository.terminalFileWrite(terminal.id, File(directory, name).path, "", createOnly = true)
            }.onSuccess { refresh() }
                .onFailure { failure -> error = failure.message ?: context.getString(R.string.tool_file_create_failed) }
            operationPending = false
        }
    }

    val uploadLauncher = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        val directory = currentDir
        if (uri == null || directory == null) return@rememberLauncherForActivityResult
        scope.launch {
            val meta = queryUploadMeta(context, uri)
            if (meta == null) {
                error = context.getString(R.string.tool_upload_info_failed)
                return@launch
            }
            val (name, totalBytes) = meta
            val progressId = UUID.randomUUID()
            uploads = uploads + DownloadProgress(progressId, name, 0L, totalBytes, isUpload = true)
            var uploadId: String? = null
            try {
                uploadId = repository.terminalUploadBegin(terminal.id, directory, name, totalBytes)
                context.contentResolver.openInputStream(uri)?.use { input ->
                    val buffer = ByteArray(96 * 1024)
                    var sent = 0L
                    while (true) {
                        val count = withContext(Dispatchers.IO) { input.read(buffer) }
                        if (count <= 0) break
                        repository.terminalUploadChunk(terminal.id, uploadId, buffer.copyOf(count))
                        sent += count
                        uploads = uploads.map {
                            if (it.transferId == progressId) it.withProgress(sent, totalBytes, System.currentTimeMillis()) else it
                        }
                    }
                } ?: throw IllegalStateException(context.getString(R.string.tool_upload_open_failed))
                repository.terminalUploadFinish(terminal.id, uploadId)
                refresh()
            } catch (failure: Exception) {
                uploadId?.let { repository.terminalUploadAbort(terminal.id, it) }
                error = failure.message ?: context.getString(R.string.tool_upload_failed)
            } finally {
                uploads = uploads.filterNot { it.transferId == progressId }
            }
        }
    }

    val binaryDownloadLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.CreateDocument("application/octet-stream"),
    ) { uri ->
        val target = pendingBinaryDownload
        pendingBinaryDownload = null
        if (uri == null || target == null) return@rememberLauncherForActivityResult
        val output = runCatching { context.contentResolver.openOutputStream(uri) }.getOrNull()
        if (output == null) {
            error = context.getString(R.string.tool_download_location_failed)
            return@rememberLauncherForActivityResult
        }
        val client = repository.activeFileTransferClient()
        if (client == null) {
            runCatching { output.close() }
            error = context.getString(R.string.tool_download_link_lost)
            return@rememberLauncherForActivityResult
        }
        try {
            downloadCoordinator.start(
                client = client,
                path = target.path,
                totalBytes = target.totalBytes,
                outputStream = output,
                terminalId = terminal.id,
                onStarted = { transferId ->
                    uploads = uploads + DownloadProgress(transferId, target.name, 0L, target.totalBytes)
                },
                onProgress = { transferId, received, total ->
                    uploads = uploads.map {
                        if (it.transferId == transferId) it.withProgress(received, total, System.currentTimeMillis()) else it
                    }
                },
                onFinished = { completion ->
                    val wasVisible = uploads.any { it.transferId == completion.transferId }
                    uploads = uploads.filterNot { it.transferId == completion.transferId }
                    if (!wasVisible || completion.cancelled) return@start
                    if (completion.success) {
                        refresh()
                        android.widget.Toast.makeText(context, context.getString(R.string.download_done_named, target.name), android.widget.Toast.LENGTH_SHORT).show()
                    } else {
                        error = context.getString(R.string.tool_download_failed)
                        android.widget.Toast.makeText(context, context.getString(R.string.download_failed_named, target.name), android.widget.Toast.LENGTH_SHORT).show()
                    }
                },
            )
        } catch (failure: Exception) {
            runCatching { output.close() }
            error = failure.message ?: context.getString(R.string.tool_download_request_failed)
        }
    }

    /*
     * 변경 전 정책 - terminal Files가 자체 progress/callback/cancel state를 가져
     * global explorer와 다른 download coordinator를 만들었다.
     * 변경 후 정책 - SharedFileDownloadCoordinator의 lifecycle 결과를 그대로
     * 렌더링하고 terminalId만 request scope로 전달한다. 취소 성공 시 global
     * explorer와 같은 즉시 `파일명 취소됨` Toast를 표시한다.
     * 변경 이유 - 화면 연결/terminal Files가 동일한 transferId와 cancel semantics,
     * 그리고 사용자 피드백을 사용해야 하며 UI용 UUID와 wire UUID가 갈라질 여지를
     * 없애기 위해서다.
     * 영향 범위 - terminal Files download UI만. upload, terminal Host Tools,
     * global explorer의 file browsing behavior는 유지된다.
     */
    fun downloadFile(entry: FileEntry) {
        val directory = currentDir ?: return
        pendingBinaryDownload = TerminalDownloadTarget(
            path = File(directory, entry.name).path,
            name = entry.name,
            totalBytes = entry.sizeBytes,
        )
        binaryDownloadLauncher.launch(entry.name)
    }

    fun downloadPath(path: String, totalBytes: Long) {
        pendingBinaryDownload = TerminalDownloadTarget(path, File(path).name, totalBytes)
        binaryDownloadLauncher.launch(File(path).name)
    }

    LaunchedEffect(terminal.id) {
        loading = true
        runCatching { repository.terminalContext(terminal.id) }
            .onSuccess { contextInfo ->
                root = contextInfo.root
                currentDir = contextInfo.root
                load(contextInfo.root)
            }
            .onFailure { failure ->
                loading = false
                error = failure.message ?: context.getString(R.string.tool_terminal_path_failed)
            }
    }

    BackHandler { onDismiss() }
    val openEditor = editor
    // 뷰어/에디터는 탐색기 위의 한 단계 깊은 페이지 — 좌우 슬라이드로
    // 구분한다. 열림/닫힘뿐 아니라 로딩 오류 화면과의 전환도 같은 스펙.
    AnimatedContent(
        targetState = openEditor,
        transitionSpec = {
            if (targetState != null) NavigationTransitions.push() else NavigationTransitions.pop()
        },
        label = "terminal_editor_transition",
    ) { openEditor ->
    if (openEditor != null) {
        FileTextViewerScreen(
                document = FileTextDocument(
                    path = openEditor.file.path,
                    content = openEditor.file.content,
                    byteCount = openEditor.file.byteCount,
                ),
                onBack = { editor = null },
                onSave = { text ->
                    scope.launch {
                        runCatching { repository.terminalFileWrite(terminal.id, openEditor.file.path, text) }
                            .onSuccess {
                                editor = TerminalTextEditor(
                                    openEditor.file.copy(content = text, byteCount = text.toByteArray().size),
                                )
                            }
                            .onFailure { failure -> error = failure.message ?: context.getString(R.string.tool_file_save_failed) }
                    }
                },
                onDownload = { downloadPath(openEditor.file.path, openEditor.file.byteCount.toLong()) },
            )
        } else if (root != null && currentDir != null) {
            FileExplorerScreen(
                currentDir = currentDir!!,
                entries = entries,
                loading = loading,
                error = error,
                downloads = uploads,
                onNavigate = { next -> load(next, pushHistory = true) },
                onOpenFile = ::openFile,
                onDownloadFile = ::downloadFile,
                onUploadFile = { uploadLauncher.launch(arrayOf("*/*")) },
                onCancelDownload = { id ->
                    val transfer = uploads.firstOrNull { it.transferId == id }
                    if (transfer?.isUpload == false) {
                        val cancelled = downloadCoordinator.cancel(id)
                        // Keep the UI responsive even if the transport callback is
                        // delayed or a link is already collapsing.
                        uploads = uploads.filterNot { it.transferId == id }
                        if (cancelled) {
                            android.widget.Toast.makeText(
                                context,
                                context.getString(R.string.transfer_canceled_named, transfer.name),
                                android.widget.Toast.LENGTH_SHORT,
                            ).show()
                        }
                    } else {
                        uploads = uploads.filterNot { it.transferId == id }
                    }
                },
                onPathCopied = {},
                onRefresh = ::refresh,
                onBack = {
                    if (history.isEmpty()) onDismiss()
                    else {
                        val previous = history.last()
                        history = history.dropLast(1)
                        load(previous)
                    }
                },
                selected = selected,
                onSelectionChange = { selected = it },
                clipboard = clipboard,
                operationPending = operationPending,
                onCut = { paths -> clipboard = FileClipboard(paths, isCut = true) },
                onCopy = { paths -> clipboard = FileClipboard(paths, isCut = false) },
                onPaste = {
                    val staged = clipboard ?: return@FileExplorerScreen
                    operate(if (staged.isCut) "MOVE" else "COPY", staged.paths, currentDir)
                },
                onDelete = { paths -> operate("DELETE", paths) },
                onRename = { path, name -> operate("RENAME", path = path, newName = name) },
                onCreateFolder = { name -> currentDir?.let { operate("CREATE_DIRECTORY", path = File(it, name).path) } },
                onCreateFile = ::createFile,
                rootDirectory = root,
                modifier = Modifier.fillMaxSize(),
            )
        } else {
            Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                if (loading) CircularProgressIndicator() else Text(error ?: stringResource(R.string.tool_explorer_failed))
            }
        }
    }

}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun TerminalGitActivity(
    tool: TerminalToolSheet,
    repository: TerminalRepository,
    terminal: TerminalInfo,
    onDismiss: () -> Unit,
) {
    val scope = rememberCoroutineScope()
    val context = androidx.compose.ui.platform.LocalContext.current
    var status by remember { mutableStateOf<TerminalGitStatus?>(null) }
    var worktrees by remember { mutableStateOf<TerminalWorktreeList?>(null) }
    var loading by remember { mutableStateOf(true) }
    var error by remember { mutableStateOf<String?>(null) }

    /*
     * Git 이력(2026-10-31): 상태 탭 아래에 '이력' 보기를 추가한다.
     * 변경 전 정책 - GIT 도구는 status(브랜치·변경 파일)만 보였다.
     * 변경 후 정책 - [상태 | 이력] 세그먼트로 나뉜다. 이력은 저장소
     *   칩(submodule 다중 저장소) → 커밋 목록(페이징) → 커밋 탭 시 diff.
     *   저장소·커밋은 모두 Host의 읽기 전용 git 도구로만 조회한다.
     * 영향 범위 - GIT 도구 화면. 기존 상태 뷰·worktree 도구는 그대로다.
     */
    var historyMode by remember { mutableStateOf(false) }
    var repos by remember { mutableStateOf<TerminalGitRepoList?>(null) }
    var selectedRepo by remember { mutableStateOf("") }
    var commits by remember { mutableStateOf<List<TerminalGitCommit>>(emptyList()) }
    var hasMore by remember { mutableStateOf(false) }
    var logLoading by remember { mutableStateOf(false) }
    var logError by remember { mutableStateOf<String?>(null) }
    var diff by remember { mutableStateOf<TerminalGitDiff?>(null) }
    var diffLoading by remember { mutableStateOf(false) }

    fun refresh() {
        scope.launch {
            loading = true
            error = null
            runCatching {
                if (tool == TerminalToolSheet.GIT) repository.terminalGitStatus(terminal.id)
                else repository.terminalWorktrees(terminal.id)
            }.onSuccess {
                when (it) {
                    is TerminalGitStatus -> status = it
                    is TerminalWorktreeList -> worktrees = it
                }
            }.onFailure { failure -> error = failure.message ?: context.getString(R.string.git_info_failed) }
            loading = false
        }
    }

    fun loadLog(repo: String, skip: Int) {
        scope.launch {
            logLoading = true
            logError = null
            runCatching { repository.terminalGitLog(terminal.id, repo, skip = skip) }
                .onSuccess { page ->
                    commits = if (skip == 0) page.commits else commits + page.commits
                    hasMore = page.hasMore
                }
                .onFailure { failure -> logError = failure.message ?: context.getString(R.string.git_commits_failed) }
            logLoading = false
        }
    }

    fun openRepos() {
        scope.launch {
            logLoading = true
            logError = null
            runCatching { repository.terminalGitRepos(terminal.id) }
                .onSuccess { list ->
                    repos = list
                    val repo = list.repos.firstOrNull { it.isMain }?.path
                        ?: list.repos.firstOrNull()?.path.orEmpty()
                    selectedRepo = repo
                    commits = emptyList()
                    loadLog(repo, skip = 0)
                }
                .onFailure { failure ->
                    logError = failure.message ?: context.getString(R.string.git_repositories_failed)
                    logLoading = false
                }
        }
    }

    fun openDiff(commit: TerminalGitCommit) {
        scope.launch {
            diffLoading = true
            logError = null
            runCatching { repository.terminalGitDiff(terminal.id, selectedRepo, commit.hash) }
                .onSuccess { diff = it }
                .onFailure { failure -> logError = failure.message ?: context.getString(R.string.git_diff_failed) }
            diffLoading = false
        }
    }

    LaunchedEffect(terminal.id, tool) { refresh() }
    LaunchedEffect(historyMode) { if (historyMode && repos == null) openRepos() }
    BackHandler {
        when {
            diff != null || diffLoading -> { diff = null; diffLoading = false }
            historyMode -> historyMode = false
            else -> onDismiss()
        }
    }
    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text(if (tool == TerminalToolSheet.GIT) "Git" else "Worktrees") },
                navigationIcon = { IconButton(onClick = onDismiss) { Icon(Icons.Filled.Close, contentDescription = stringResource(R.string.close)) } },
                actions = { IconButton(onClick = ::refresh) { Icon(Icons.Filled.Refresh, contentDescription = stringResource(R.string.refresh)) } },
            )
        },
    ) { padding ->
        when {
            loading -> Box(Modifier.fillMaxWidth().height(300.dp).padding(padding), contentAlignment = Alignment.Center) { CircularProgressIndicator() }
            error != null -> Box(Modifier.fillMaxWidth().height(300.dp).padding(padding), contentAlignment = Alignment.Center) { Text(error ?: stringResource(R.string.error_label)) }
            tool != TerminalToolSheet.GIT -> WorktreeContents(worktrees, Modifier.padding(padding))
            diff != null || diffLoading -> GitDiffView(diff, diffLoading, Modifier.padding(padding), onBack = { diff = null })
            historyMode -> GitHistoryContents(
                repos = repos,
                selectedRepo = selectedRepo,
                commits = commits,
                hasMore = hasMore,
                loading = logLoading,
                error = logError,
                onSelectRepo = { repo ->
                    if (repo != selectedRepo) {
                        selectedRepo = repo
                        commits = emptyList()
                        loadLog(repo, skip = 0)
                    }
                },
                onOpenCommit = ::openDiff,
                onLoadMore = { loadLog(selectedRepo, skip = commits.size) },
                modifier = Modifier.padding(padding),
            )
            else -> Column(Modifier.padding(padding)) {
                // [상태 | 이력] 세그먼트 — 이력 진입 시 저장소·커밋을 불러온다.
                Row(
                    Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 12.dp, vertical = 4.dp),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    FilterChip(selected = true, onClick = {}, label = { Text(stringResource(R.string.git_tab_status)) })
                    FilterChip(
                        selected = false,
                        onClick = { historyMode = true },
                        label = { Text(stringResource(R.string.git_tab_history)) },
                    )
                }
                GitStatusContents(status, Modifier.weight(1f))
            }
        }
    }

}

@Composable
private fun GitHistoryContents(
    repos: TerminalGitRepoList?,
    selectedRepo: String,
    commits: List<TerminalGitCommit>,
    hasMore: Boolean,
    loading: Boolean,
    error: String?,
    onSelectRepo: (String) -> Unit,
    onOpenCommit: (TerminalGitCommit) -> Unit,
    onLoadMore: () -> Unit,
    modifier: Modifier = Modifier,
) {
    Column(modifier.fillMaxSize()) {
        // 저장소 칩: 서브모듈이 있으면 저장소별로 이력을 고를 수 있다.
        if (repos != null && repos.repos.size > 1) {
            LazyRow(
                Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 12.dp, vertical = 4.dp),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                items(repos.repos, key = { it.path }) { repo ->
                    FilterChip(
                        selected = repo.path == selectedRepo,
                        onClick = { onSelectRepo(repo.path) },
                        label = { Text(repo.name.ifEmpty { stringResource(R.string.git_repository) }) },
                    )
                }
            }
        }
        when {
            loading && commits.isEmpty() -> Box(Modifier.fillMaxWidth().padding(top = 40.dp), contentAlignment = Alignment.Center) { CircularProgressIndicator() }
            error != null -> Box(Modifier.fillMaxWidth().padding(top = 40.dp), contentAlignment = Alignment.Center) {
                Text(error, color = MaterialTheme.colorScheme.error, textAlign = androidx.compose.ui.text.style.TextAlign.Center)
            }
            commits.isEmpty() -> Box(Modifier.fillMaxWidth().padding(top = 40.dp), contentAlignment = Alignment.Center) {
                Text(stringResource(R.string.git_no_commits), color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
            else -> LazyColumn(Modifier.fillMaxSize(), contentPadding = androidx.compose.foundation.layout.PaddingValues(bottom = 16.dp)) {
                items(commits, key = { it.hash }) { commit ->
                    Column(
                        Modifier
                            .fillMaxWidth()
                            .clickable { onOpenCommit(commit) }
                            .padding(horizontal = 16.dp, vertical = 10.dp),
                    ) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Text(
                                commit.subject,
                                Modifier.weight(1f),
                                fontWeight = FontWeight.SemiBold,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                            Spacer(Modifier.width(8.dp))
                            Text(commit.short, fontFamily = FontFamily.Monospace, fontSize = 11.sp, color = MaterialTheme.colorScheme.primary)
                        }
                        Text(
                            "${commit.author} · ${relativeTime(commit.date)}",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                        commit.refs?.takeIf { it.isNotBlank() }?.let {
                            Text(it, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.tertiary, maxLines = 1, overflow = TextOverflow.Ellipsis)
                        }
                    }
                }
                if (hasMore) item(key = "more") {
                    TextButton(onClick = onLoadMore, enabled = !loading, modifier = Modifier.fillMaxWidth()) {
                        if (loading) CircularProgressIndicator(Modifier.size(16.dp), strokeWidth = 2.dp)
                        else Text(stringResource(R.string.git_load_more))
                    }
                }
            }
        }
    }
}

@Composable
private fun GitDiffView(diff: TerminalGitDiff?, loading: Boolean, modifier: Modifier = Modifier, onBack: () -> Unit) {
    if (loading) {
        Box(modifier.fillMaxSize(), contentAlignment = Alignment.Center) { CircularProgressIndicator() }
        return
    }
    val page = diff ?: run {
        Box(modifier.fillMaxSize(), contentAlignment = Alignment.Center) { Text(stringResource(R.string.git_diff_failed)) }
        return
    }
    LazyColumn(modifier.fillMaxSize(), contentPadding = androidx.compose.foundation.layout.PaddingValues(bottom = 16.dp)) {
        item(key = "meta") {
            Column(Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 10.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    IconButton(onClick = onBack, modifier = Modifier.size(28.dp)) {
                        Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = stringResource(R.string.git_back_to_history), modifier = Modifier.size(18.dp))
                    }
                    Spacer(Modifier.width(6.dp))
                    Text(page.commit?.subject ?: stringResource(R.string.git_working_tree_changes), fontWeight = FontWeight.SemiBold, maxLines = 2, overflow = TextOverflow.Ellipsis)
                }
                page.commit?.let { commit ->
                    Text(
                        "${commit.author} · ${relativeTime(commit.date)} · ${commit.short}",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
                if (page.isTruncated) {
                    Text(stringResource(R.string.git_diff_truncated), style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.tertiary)
                }
            }
        }
        page.files.forEach { file ->
            item(key = "f-${file.path}-${file.status}") {
                Row(Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 6.dp), verticalAlignment = Alignment.CenterVertically) {
                    val (letter, tint) = when (file.status) {
                        "A" -> "A" to DiffAddColor
                        "D" -> "D" to DiffDeleteColor
                        "R" -> "R" to DiffRenameColor
                        else -> "M" to DiffModifyColor
                    }
                    Text(letter, color = tint, fontWeight = FontWeight.Bold, fontSize = 13.sp, modifier = Modifier.width(18.dp))
                    Text(file.path, fontFamily = FontFamily.Monospace, fontSize = 12.sp, maxLines = 1, overflow = TextOverflow.MiddleEllipsis)
                }
            }
            val lines = file.patch.split("\n")
            items(lines.size, key = { "l-${file.path}-$it" }) { index ->
                val line = lines[index]
                val (color, bg) = when {
                    line.startsWith("+") -> DiffAddColor to DiffAddColor.copy(alpha = 0.08f)
                    line.startsWith("-") -> DiffDeleteColor to DiffDeleteColor.copy(alpha = 0.08f)
                    line.startsWith("@@") -> DiffHunkColor to Color.Transparent
                    else -> MaterialTheme.colorScheme.onSurface to Color.Transparent
                }
                Text(
                    line,
                    fontFamily = FontFamily.Monospace,
                    fontSize = 11.sp,
                    color = color,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier
                        .fillMaxWidth()
                        .background(bg)
                        .padding(horizontal = 16.dp),
                )
            }
        }
        if (page.files.isEmpty()) item { Text(stringResource(R.string.git_no_changed_files), Modifier.padding(16.dp), color = MaterialTheme.colorScheme.onSurfaceVariant) }
    }
}

private val DiffAddColor = Color(0xFF3FB950)
private val DiffDeleteColor = Color(0xFFE5534B)
private val DiffRenameColor = Color(0xFFA371F7)
private val DiffModifyColor = Color(0xFF4DA3FF)
private val DiffHunkColor = Color(0xFF39C5CF)

/** ISO-8601 날짜를 '방금/3분 전/2일 전' 형태로. 파싱 실패 시 날짜 부분. */
@Composable
internal fun relativeTime(iso: String): String {
    val seconds = runCatching {
        val instant = java.time.OffsetDateTime.parse(iso).toInstant()
        java.time.Duration.between(instant, java.time.Instant.now()).seconds
    }.getOrNull()
    return when {
        seconds == null || seconds < 0 -> iso.substringBefore('T')
        seconds < 60 -> stringResource(R.string.time_just_now)
        seconds < 3600 -> stringResource(R.string.time_minutes_ago, (seconds / 60).toInt())
        seconds < 86_400 -> stringResource(R.string.time_hours_ago, (seconds / 3600).toInt())
        seconds < 86_400 * 30 -> (seconds / 86_400).toInt().let { pluralStringResource(R.plurals.time_days_ago, it, it) }
        else -> iso.substringBefore('T')
    }
}

@Composable
private fun GitStatusContents(status: TerminalGitStatus?, modifier: Modifier = Modifier) {
    if (status == null || !status.isRepository) {
        Box(modifier.fillMaxSize(), contentAlignment = Alignment.Center) { Text(stringResource(R.string.git_not_repository)) }
        return
    }
    LazyColumn(modifier.fillMaxSize()) {
        item {
            Card(Modifier.fillMaxWidth().padding(12.dp)) {
                Column(Modifier.padding(12.dp)) {
                    Text(status.branch ?: "detached HEAD", fontWeight = FontWeight.Bold)
                    status.upstream?.let { Text(it, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant) }
                    if (status.ahead != 0 || status.behind != 0) {
                        Text("↑ ${status.ahead} · ↓ ${status.behind}", style = MaterialTheme.typography.bodySmall)
                    }
                    Text(status.root, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1, overflow = TextOverflow.MiddleEllipsis)
                }
            }
            Text(stringResource(R.string.git_changed_files), fontWeight = FontWeight.Bold, modifier = Modifier.padding(horizontal = 16.dp, vertical = 8.dp))
        }
        if (status.changes.isEmpty()) item { Text(stringResource(R.string.git_no_changes), modifier = Modifier.padding(16.dp), color = MaterialTheme.colorScheme.onSurfaceVariant) }
        items(status.changes) { change ->
            Row(Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 10.dp)) {
                Text(change.kind, fontFamily = FontFamily.Monospace, color = MaterialTheme.colorScheme.primary, modifier = Modifier.width(28.dp))
                Text(change.path, maxLines = 1, overflow = TextOverflow.Ellipsis)
            }
        }
        if (status.isTruncated) item { Text(stringResource(R.string.git_changes_truncated), modifier = Modifier.padding(16.dp), style = MaterialTheme.typography.bodySmall) }
    }
}

@Composable
private fun WorktreeContents(worktrees: TerminalWorktreeList?, modifier: Modifier = Modifier) {
    if (worktrees == null || !worktrees.isRepository) {
        Box(modifier.fillMaxSize(), contentAlignment = Alignment.Center) { Text(stringResource(R.string.git_not_repository)) }
        return
    }
    LazyColumn(modifier.fillMaxSize()) {
        items(worktrees.worktrees) { worktree ->
            Card(Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 5.dp)) {
                Column(Modifier.padding(12.dp)) {
                    Text(worktree.branch ?: if (worktree.detached) "detached HEAD" else "worktree", fontWeight = FontWeight.SemiBold)
                    Text(worktree.path, fontFamily = FontFamily.Monospace, fontSize = 12.sp, maxLines = 1, overflow = TextOverflow.MiddleEllipsis)
                    worktree.head?.let { Text(it.take(12), style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant) }
                    if (worktree.locked) Text(stringResource(R.string.git_worktree_locked), style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.error)
                }
            }
        }
    }
}

private fun queryUploadMeta(context: Context, uri: android.net.Uri): Pair<String, Long>? {
    var name = "upload"
    var size = -1L
    context.contentResolver.query(uri, null, null, null, null)?.use { cursor ->
        val nameIndex = cursor.getColumnIndex(OpenableColumns.DISPLAY_NAME)
        val sizeIndex = cursor.getColumnIndex(OpenableColumns.SIZE)
        if (cursor.moveToFirst()) {
            if (nameIndex >= 0) name = cursor.getString(nameIndex) ?: name
            if (sizeIndex >= 0 && !cursor.isNull(sizeIndex)) size = cursor.getLong(sizeIndex)
        }
    }
    if (size < 0) size = context.contentResolver.openAssetFileDescriptor(uri, "r")?.use { it.length } ?: -1L
    return if (size >= 0) name to size else null
}
