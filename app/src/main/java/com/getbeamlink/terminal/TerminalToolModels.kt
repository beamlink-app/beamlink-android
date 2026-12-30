package com.getbeamlink.terminal

import com.getbeamlink.protocol.FileEntry
import org.json.JSONArray
import org.json.JSONObject

/** Server-owned terminal directory context. `root` is resolved from herdr
 * PaneGet on the Mac — it is not a path the phone is allowed to choose. */
data class TerminalFileContext(
    val terminalId: String,
    val root: String,
)

data class TerminalFileListing(
    val root: String,
    val directory: String,
    val entries: List<FileEntry>,
    val isTruncated: Boolean,
)

data class TerminalTextFile(
    val path: String,
    val content: String,
    val byteCount: Int,
)

data class TerminalGitChange(
    val kind: String,
    val path: String,
)

data class TerminalGitStatus(
    val isRepository: Boolean,
    val root: String,
    val branch: String?,
    val upstream: String?,
    val ahead: Int,
    val behind: Int,
    val changes: List<TerminalGitChange>,
    val isTruncated: Boolean,
)

data class TerminalWorktree(
    val path: String,
    val branch: String?,
    val head: String?,
    val detached: Boolean,
    val locked: Boolean,
    val bare: Boolean,
)

data class TerminalWorktreeList(
    val isRepository: Boolean,
    val root: String,
    val worktrees: List<TerminalWorktree>,
)

/*
 * Git 이력 도구 모델(2026-10-31): 저장소 목록(submodule 포함)·커밋 로그·
 * 커밋 diff. Host의 terminal.git.repos / .log / .diff 응답을 담는다.
 */
data class TerminalGitRepo(
    /** 터미널 root 기준 상대경로. "" = 루트 저장소. */
    val path: String,
    val name: String,
    val isMain: Boolean,
)

data class TerminalGitRepoList(
    val isRepository: Boolean,
    val root: String,
    val repos: List<TerminalGitRepo>,
)

data class TerminalGitCommit(
    val hash: String,
    val short: String,
    val author: String,
    /** ISO-8601 (2026-10-31T16:00:00+09:00). */
    val date: String,
    val subject: String,
    /** HEAD -> main, tag: v1 등. 비면 null. */
    val refs: String?,
)

data class TerminalGitLogPage(
    val commits: List<TerminalGitCommit>,
    val hasMore: Boolean,
)

data class TerminalGitDiffFile(
    val path: String,
    /** A/D/R/M */
    val status: String,
    /** git의 unified diff 텍스트 전체(헤더 포함). */
    val patch: String,
)

data class TerminalGitDiff(
    /** 커밋 diff일 때만. 작업 트리 diff는 null. */
    val commit: TerminalGitCommit?,
    val files: List<TerminalGitDiffFile>,
    val isTruncated: Boolean,
)

internal object TerminalToolWire {
    fun fileContext(terminalId: String, json: JSONObject): TerminalFileContext =
        TerminalFileContext(
            terminalId = json.optString("terminalId", terminalId),
            root = json.optString("cwd").ifBlank { throw IllegalStateException("terminal root is missing") },
        )

    fun fileListing(json: JSONObject): TerminalFileListing {
        val entries = json.optJSONArray("entries") ?: JSONArray()
        return TerminalFileListing(
            root = json.optString("root"),
            directory = json.optString("directory"),
            entries = buildList {
                for (index in 0 until entries.length()) {
                    val entry = entries.optJSONObject(index) ?: continue
                    val modified = if (entry.has("modifiedAtUs") && !entry.isNull("modifiedAtUs")) {
                        entry.optLong("modifiedAtUs")
                    } else {
                        null
                    }
                    add(
                        FileEntry(
                            name = entry.optString("name"),
                            isDirectory = entry.optBoolean("isDirectory"),
                            sizeBytes = entry.optLong("sizeBytes"),
                            modifiedAtUs = modified,
                            isReadable = entry.optBoolean("isReadable", true),
                            isTruncated = entry.optBoolean("isTruncated"),
                        ),
                    )
                }
            },
            isTruncated = json.optBoolean("isTruncated"),
        )
    }

    fun textFile(json: JSONObject): TerminalTextFile = TerminalTextFile(
        path = json.optString("path"),
        content = String(
            java.util.Base64.getDecoder().decode(json.optString("contentB64")),
            Charsets.UTF_8,
        ),
        byteCount = json.optInt("byteCount"),
    )

    fun gitStatus(json: JSONObject): TerminalGitStatus {
        val changes = json.optJSONArray("changes") ?: JSONArray()
        return TerminalGitStatus(
            isRepository = json.optBoolean("isRepository"),
            root = json.optString("root"),
            branch = json.optString("branch").takeIf { json.has("branch") && !json.isNull("branch") && it.isNotBlank() },
            upstream = json.optString("upstream").takeIf { json.has("upstream") && !json.isNull("upstream") && it.isNotBlank() },
            ahead = json.optInt("ahead"),
            behind = json.optInt("behind"),
            changes = buildList {
                for (index in 0 until changes.length()) {
                    val change = changes.optJSONObject(index) ?: continue
                    add(TerminalGitChange(kind = change.optString("kind"), path = change.optString("path")))
                }
            },
            isTruncated = json.optBoolean("isTruncated"),
        )
    }

    fun worktrees(json: JSONObject): TerminalWorktreeList {
        val items = json.optJSONArray("worktrees") ?: JSONArray()
        return TerminalWorktreeList(
            isRepository = json.optBoolean("isRepository"),
            root = json.optString("root"),
            worktrees = buildList {
                for (index in 0 until items.length()) {
                    val item = items.optJSONObject(index) ?: continue
                    add(
                        TerminalWorktree(
                            path = item.optString("path"),
                            branch = item.optString("branch").takeIf { item.has("branch") && !item.isNull("branch") && it.isNotBlank() },
                            head = item.optString("head").takeIf { item.has("head") && !item.isNull("head") && it.isNotBlank() },
                            detached = item.optBoolean("detached"),
                            locked = item.optBoolean("locked"),
                            bare = item.optBoolean("bare"),
                        ),
                    )
                }
            },
        )
    }

    // ── Git 이력 도구 파싱(2026-10-31) ────────────────────────────────────

    fun gitRepos(json: JSONObject): TerminalGitRepoList {
        val items = json.optJSONArray("repos") ?: JSONArray()
        return TerminalGitRepoList(
            isRepository = json.optBoolean("isRepository"),
            root = json.optString("root"),
            repos = buildList {
                for (index in 0 until items.length()) {
                    val item = items.optJSONObject(index) ?: continue
                    add(
                        TerminalGitRepo(
                            path = item.optString("path"),
                            name = item.optString("name").ifEmpty { item.optString("path") },
                            isMain = item.optBoolean("isMain"),
                        ),
                    )
                }
            },
        )
    }

    private fun commitFrom(item: JSONObject): TerminalGitCommit = TerminalGitCommit(
        hash = item.optString("hash"),
        short = item.optString("short").ifEmpty { item.optString("hash").take(7) },
        author = item.optString("author"),
        date = item.optString("date"),
        subject = item.optString("subject"),
        refs = item.optString("refs").takeIf { it.isNotBlank() },
    )

    fun gitLog(json: JSONObject): TerminalGitLogPage {
        val items = json.optJSONArray("commits") ?: JSONArray()
        return TerminalGitLogPage(
            commits = buildList {
                for (index in 0 until items.length()) {
                    items.optJSONObject(index)?.let { add(commitFrom(it)) }
                }
            },
            hasMore = json.optBoolean("hasMore"),
        )
    }

    fun gitDiff(json: JSONObject): TerminalGitDiff {
        val files = json.optJSONArray("files") ?: JSONArray()
        return TerminalGitDiff(
            commit = json.optJSONObject("commit")?.let(::commitFrom),
            files = buildList {
                for (index in 0 until files.length()) {
                    val item = files.optJSONObject(index) ?: continue
                    add(
                        TerminalGitDiffFile(
                            path = item.optString("path"),
                            status = item.optString("status").ifEmpty { "M" },
                            patch = item.optString("patch"),
                        ),
                    )
                }
            },
            isTruncated = json.optBoolean("isTruncated"),
        )
    }
}
