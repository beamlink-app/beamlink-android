package com.getbeamlink.terminal

import android.content.Context
import org.json.JSONArray
import org.json.JSONObject

/*
 변경 전 정책 - 허브는 세션을 평평한 목록(또는 폰에서 손으로 만든 그룹)으로만 보였다.
 Mac 워크스페이스의 프로젝트·워크트리 구성은 폰이 알 수 없었다.
 변경 후 정책 - Mac 워크스페이스가 런타임에 올린 메타(workspace.meta.get /
 workspace.meta.updated)로 세션을 프로젝트 → 워크트리 순으로 묶는다. 세션 소속은
 Mac이 정한 폴더(sessionFolders)를 먼저 쓰고, 없으면 세션 cwd를 담은 가장 깊은
 폴더로 정한다. 어디에도 안 속하면 "기타 세션"이다. 손으로 만들던 그룹은 이 구성과
 겹쳐서 없앴다.
 변경 이유 - 폰과 Mac이 같은 프로젝트별 목록을 보고 어느 쪽에서든 이어서 작업하기 위해서다.
 영향 범위 - 허브 목록과 세션 전환 시트의 묶음·순서. 세션 생성/종료/이름 변경 wire는
 그대로이고, 메타가 없으면(옛 Mac/런타임) 모든 세션이 한 목록에 나온다.
*/

/** One folder of a project: its main checkout, a git worktree, or an inner
 *  repository checkout (submodule or an independent repo inside the folder). */
data class WorkspaceFolder(
    val path: String,
    val name: String,
    val branch: String?,
    val isMain: Boolean,
    /** true면 워크트리가 아니라 프로젝트 폴더 안의 내부 저장소(서브모듈 또는 독립
     *  저장소) 체크아웃이다(Mac meta의 kind: submodule/repo). */
    val isInnerRepo: Boolean = false,
    /** An independent repo inside a project folder that is not a repo itself (kind: repo). */
    val isNestedRepo: Boolean = false,
)

data class WorkspaceProject(
    val name: String,
    val path: String,
    /** Main checkout first, then the other worktrees. */
    val folders: List<WorkspaceFolder>,
) {
    /*
     * 변경 전 정책 - 폴더가 둘 이상일 때만 폴더 행을 보였다. 워크트리가 1개인 저장소는 세션만 나왔고,
     *   저장소가 아닌 폴더 안에 독립 저장소가 있으면 그 폴더에도 "기본" 행이 붙었다.
     * 변경 후 정책 - git 저장소는 폴더가 하나여도 기본 행(브랜치)을 보인다. 저장소가 아닌 폴더는 기본 행
     *   없이 세션을 바로 보인다. Mac은 저장소가 아니어도 기본 폴더를 보내므로, 브랜치가 없고 혼자이거나
     *   안에 독립 저장소가 있으면 저장소가 아닌 것으로 본다.
     * 변경 이유 - Mac 사이드바와 같은 모양으로, 프로젝트마다 달라지지 않게.
     * 영향 범위 - 허브의 프로젝트 카드. 세션을 묶는 규칙과 탭 구성은 그대로다.
     */
    fun showsRow(folder: WorkspaceFolder): Boolean {
        val plain = folders.size == 1 || folders.any { it.isNestedRepo }
        return !(plain && folder.isMain && folder.branch == null)
    }
}

/** Projects and session folders the Mac workspace published (version 1). */
data class WorkspaceMeta(
    val projects: List<WorkspaceProject> = emptyList(),
    val sessionFolders: Map<String, String> = emptyMap(),
) {
    companion object {
        val EMPTY = WorkspaceMeta()
    }
}

object WorkspaceMetaWire {
    fun parse(meta: JSONObject?): WorkspaceMeta {
        if (meta == null || meta.optInt("version", 0) != 1) return WorkspaceMeta.EMPTY
        val projects = buildList {
            val array = meta.optJSONArray("projects") ?: JSONArray()
            for (index in 0 until array.length()) {
                val item = array.optJSONObject(index) ?: continue
                val path = item.optString("path").takeIf { it.isNotEmpty() } ?: continue
                val folders = buildList {
                    val trees = item.optJSONArray("worktrees") ?: JSONArray()
                    for (treeIndex in 0 until trees.length()) {
                        val tree = trees.optJSONObject(treeIndex) ?: continue
                        val treePath = tree.optString("path").takeIf { it.isNotEmpty() } ?: continue
                        add(
                            WorkspaceFolder(
                                path = treePath,
                                name = tree.optString("name").ifEmpty { treePath.substringAfterLast('/') },
                                branch = tree.optString("branch").takeIf { it.isNotEmpty() && it != "null" },
                                isMain = tree.optBoolean("isMain"),
                                isInnerRepo = tree.optString("kind") in setOf("submodule", "repo"),
                                isNestedRepo = tree.optString("kind") == "repo",
                            ),
                        )
                    }
                    // The main folder's own name is not shown: the hub labels it by isMain.
                }.ifEmpty { listOf(WorkspaceFolder(path, path.substringAfterLast('/'), null, true)) }
                add(
                    WorkspaceProject(
                        name = item.optString("name").ifEmpty { path.substringAfterLast('/') },
                        path = path,
                        folders = folders.sortedByDescending { it.isMain },
                    ),
                )
            }
        }
        val sessionFolders = buildMap {
            val map = meta.optJSONObject("sessionFolders") ?: JSONObject()
            for (key in map.keys()) {
                map.optString(key).takeIf { it.isNotEmpty() }?.let { put(key, it) }
            }
        }
        return WorkspaceMeta(projects, sessionFolders)
    }
}

data class FolderSection(val folder: WorkspaceFolder, val terminals: List<TerminalInfo>)

data class ProjectSection(val project: WorkspaceProject, val folders: List<FolderSection>) {
    val terminals: List<TerminalInfo> get() = folders.flatMap { it.terminals }

    /** The most urgent agent state in the project (blocked > working > done). */
    val activity: AgentStatus?
        get() = listOf(AgentStatus.BLOCKED, AgentStatus.WORKING, AgentStatus.DONE)
            .firstOrNull { state -> terminals.any { it.status == state } }
}

data class HubGrouping(val projects: List<ProjectSection>, val others: List<TerminalInfo>)

/** Groups sessions by project → folder, projects in name order. */
fun groupByProject(terminals: List<TerminalInfo>, meta: WorkspaceMeta): HubGrouping {
    /*
     * 변경 전 정책 - 프로젝트를 Mac이 등록한 순서(workspace meta 순서) 그대로 나열했다.
     * 변경 후 정책 - 프로젝트를 이름순(대소문자 무시)으로 정렬해 나열한다. 허브 카드와
     *   세션 전환 시트가 같은 groupByProject를 쓰므로 둘 다 이름순이 된다.
     * 변경 이유 - 워크스페이스 프로젝트 목록을 이름순으로 보여달라는 요구.
     * 영향 범위 - 표시 순서만. 그룹 판정(가장 깊은 폴더)·세션 정렬(상태 우선)은 그대로.
     */
    val projectsByName = meta.projects.sortedWith(compareBy(String.CASE_INSENSITIVE_ORDER) { it.name })
    val folders = projectsByName.flatMap { it.folders }
    // Deepest first, so a worktree nested inside its project folder wins.
    val byDepth = folders.sortedByDescending { normalizePath(it.path).length }
    fun folderOf(terminal: TerminalInfo): String? {
        meta.sessionFolders[terminal.id]?.let { pinned ->
            if (folders.any { it.path == pinned }) return pinned
        }
        val cwd = terminal.cwd?.let(::normalizePath) ?: return null
        return byDepth.firstOrNull { folder ->
            val candidate = normalizePath(folder.path)
            cwd == candidate || cwd.startsWith("$candidate/")
        }?.path
    }
    val assigned = terminals.groupBy(::folderOf)
    val sections = projectsByName.map { project ->
        ProjectSection(
            project = project,
            folders = project.folders.map { folder ->
                FolderSection(folder, assigned[folder.path].orEmpty().sortedBy { agentStatusRank(it.status) })
            },
        )
    }
    return HubGrouping(sections, assigned[null].orEmpty().sortedBy { agentStatusRank(it.status) })
}

/** The sessions shown as tabs next to one session, and the project it belongs to. */
data class SessionGroup(
    val terminals: List<TerminalInfo>,
    val projectPath: String?,
    val projectName: String?,
    /** Where a new tab of this group starts (its worktree/project folder), null outside projects. */
    val folderPath: String? = null,
)

/**
 * Tabs for [terminalId]: the sessions of its folder (worktree), or of its project
 * when the project has one folder, or the "other sessions" list. Ordered by creation
 * (runtime ids are `w<N>`), not by agent state, so a tab never jumps while you look at it.
 */
fun sessionGroupOf(terminalId: String, grouping: HubGrouping): SessionGroup {
    grouping.projects.forEach { section ->
        section.folders.forEach { folder ->
            if (folder.terminals.any { it.id == terminalId }) {
                val members = if (section.folders.size > 1) folder.terminals else section.terminals
                return SessionGroup(
                    members.sortedWith(SessionTabOrder),
                    section.project.path,
                    section.project.name,
                    folder.folder.path,
                )
            }
        }
    }
    val others = grouping.others.takeIf { list -> list.any { it.id == terminalId } }.orEmpty()
    return SessionGroup(others.sortedWith(SessionTabOrder), null, null)
}

private val SessionTabOrder: Comparator<TerminalInfo> =
    compareBy<TerminalInfo>({ it.id.takeLastWhile(Char::isDigit).toLongOrNull() ?: Long.MAX_VALUE }, { it.id })

/** git reports /private/tmp/…, saved projects say /tmp/…: compare without it. */
internal fun normalizePath(path: String): String {
    var result = path.trimEnd('/').ifEmpty { "/" }
    for (prefix in listOf("/private/tmp", "/private/var", "/private/etc")) {
        if (result == prefix || result.startsWith("$prefix/")) {
            result = result.removePrefix("/private")
            break
        }
    }
    return result
}

/** Collapsed projects in the hub, kept on the phone (project path set). */
object HubCollapseStore {
    private const val PREFS = "beamlink_terminal_hub"
    private const val KEY = "collapsed_projects_v1"

    fun load(context: Context): Set<String> {
        val text = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).getString(KEY, null)
            ?: return emptySet()
        return runCatching {
            val array = JSONArray(text)
            (0 until array.length()).mapNotNull { array.optString(it).takeIf(String::isNotEmpty) }.toSet()
        }.getOrDefault(emptySet())
    }

    fun save(context: Context, collapsed: Set<String>) {
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit()
            .putString(KEY, JSONArray(collapsed.sorted()).toString())
            .apply()
    }
}
