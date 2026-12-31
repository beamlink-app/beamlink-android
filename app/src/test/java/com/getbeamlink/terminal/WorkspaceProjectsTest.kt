package com.getbeamlink.terminal

import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class WorkspaceProjectsTest {
    private val metaJson = JSONObject(
        """
        {
          "version": 1,
          "projects": [
            {"name": "BeamLink", "path": "/Users/me/BeamLink", "worktrees": [
              {"path": "/Users/me/BeamLink", "name": "기본", "branch": "main", "isMain": true},
              {"path": "/Users/me/BeamLink.worktrees/login", "name": "feature/login", "branch": "feature/login", "isMain": false}
            ]},
            {"name": "app", "path": "/tmp/demo/app", "worktrees": []}
          ],
          "sessionFolders": {"w2": "/Users/me/BeamLink"}
        }
        """.trimIndent(),
    )

    private fun terminal(id: String, cwd: String? = null, status: AgentStatus = AgentStatus.UNKNOWN) =
        TerminalInfo(id = id, label = id, paneId = "$id:p1", command = null, cols = 80, rows = 24,
            controllerAttached = false, status = status, cwd = cwd)

    @Test
    fun parsesProjectsFoldersAndSessionFolders() {
        val meta = WorkspaceMetaWire.parse(metaJson)
        assertEquals(listOf("BeamLink", "app"), meta.projects.map { it.name })
        assertEquals(2, meta.projects[0].folders.size)
        assertTrue(meta.projects[0].folders[0].isMain)
        assertEquals("feature/login", meta.projects[0].folders[1].branch)
        // A project without listed worktrees still has its own folder.
        assertEquals("/tmp/demo/app", meta.projects[1].folders.single().path)
        assertEquals("/Users/me/BeamLink", meta.sessionFolders["w2"])
    }

    @Test
    fun unknownVersionOrMissingMetaIsEmpty() {
        assertEquals(WorkspaceMeta.EMPTY, WorkspaceMetaWire.parse(null))
        assertEquals(WorkspaceMeta.EMPTY, WorkspaceMetaWire.parse(JSONObject("""{"version": 2}""")))
    }

    @Test
    fun groupsByDeepestFolderAndPinnedFolder() {
        val meta = WorkspaceMetaWire.parse(metaJson)
        val grouping = groupByProject(
            listOf(
                terminal("w1", cwd = "/Users/me/BeamLink/MacApp"),
                // Pinned by the Mac even though the shell moved elsewhere.
                terminal("w2", cwd = "/Users/me/elsewhere"),
                terminal("w3", cwd = "/Users/me/BeamLink.worktrees/login/src", status = AgentStatus.BLOCKED),
                terminal("w4", cwd = "/private/tmp/demo/app"),
                terminal("w5", cwd = "/Users/me"),
                terminal("w6"),
            ),
            meta,
        )
        // 프로젝트는 이름순(대소문자 무시): app이 BeamLink보다 앞선다.
        assertEquals(listOf("app", "BeamLink"), grouping.projects.map { it.project.name })
        val beamlink = grouping.projects[1]
        assertEquals(listOf("w1", "w2"), beamlink.folders[0].terminals.map { it.id }.sorted())
        assertEquals(listOf("w3"), beamlink.folders[1].terminals.map { it.id })
        assertEquals(AgentStatus.BLOCKED, beamlink.activity)
        assertEquals(listOf("w4"), grouping.projects[0].terminals.map { it.id })
        assertEquals(listOf("w5", "w6"), grouping.others.map { it.id }.sorted())
    }

    @Test
    fun withoutMetaEverythingIsOther() {
        val grouping = groupByProject(listOf(terminal("w1", cwd = "/x")), WorkspaceMeta.EMPTY)
        assertTrue(grouping.projects.isEmpty())
        assertEquals(1, grouping.others.size)
        assertNull(ProjectSection(WorkspaceProject("p", "/p", emptyList()), emptyList()).activity)
    }

    @Test
    fun normalizesPrivateTmpAndTrailingSlash() {
        assertEquals("/tmp/a", normalizePath("/private/tmp/a/"))
        assertEquals("/Users/me", normalizePath("/Users/me"))
        assertEquals("/", normalizePath("/"))
    }

    @Test
    fun groupsProjectsInNameOrder() {
        // Mac이 등록한 순서와 무관하게 허브는 이름순(대소문자 무시)으로 센다.
        val meta = WorkspaceMetaWire.parse(
            JSONObject(
                """
                {"version": 1, "projects": [
                  {"name": "zeta", "path": "/tmp/zeta", "worktrees": []},
                  {"name": "BeamLink", "path": "/tmp/BeamLink", "worktrees": []},
                  {"name": "alpha", "path": "/tmp/alpha", "worktrees": []}
                ]}
                """.trimIndent(),
            ),
        )
        val grouping = groupByProject(emptyList(), meta)
        assertEquals(listOf("alpha", "BeamLink", "zeta"), grouping.projects.map { it.project.name })
    }

    @Test
    fun parsesInnerRepoFolders() {
        // Mac meta의 kind == "submodule"/"repo" 폴더(내부 저장소). kind가 없으면(옛 Mac) 워크트리로 본다.
        val meta = WorkspaceMetaWire.parse(
            JSONObject(
                """
                {"version": 1, "projects": [
                  {"name": "BeamLink", "path": "/Users/me/BeamLink", "worktrees": [
                    {"path": "/Users/me/BeamLink", "name": "기본", "branch": "main", "isMain": true, "kind": "worktree"},
                    {"path": "/Users/me/BeamLink/MacApp", "name": "MacApp", "branch": "main", "isMain": false, "kind": "submodule"},
                    {"path": "/Users/me/BeamLink.worktrees/login", "name": "feature/login", "branch": "feature/login", "isMain": false}
                  ]},
                  {"name": "auto-money", "path": "/Users/me/auto-money", "worktrees": [
                    {"path": "/Users/me/auto-money", "name": "기본", "isMain": true, "kind": "worktree"},
                    {"path": "/Users/me/auto-money/Pawmit", "name": "Pawmit", "branch": "main", "isMain": false, "kind": "repo"}
                  ]}
                ]}
                """.trimIndent(),
            ),
        )
        val beamlink = meta.projects[0].folders
        assertFalse(beamlink[0].isInnerRepo)
        assertTrue(beamlink[1].isInnerRepo)
        assertFalse(beamlink[2].isInnerRepo)
        // 폴더 안 독립 저장소(kind == "repo")도 내부 저장소로 본다.
        assertTrue(meta.projects[1].folders[1].isInnerRepo)
        // 내부 저장소 폴더도 그룹 판정에 쓰인다: 그 안의 세션은 그 폴더로 묶인다.
        val grouping = groupByProject(listOf(terminal("w1", cwd = "/Users/me/BeamLink/MacApp/Sources")), meta)
        assertEquals(
            "/Users/me/BeamLink/MacApp",
            grouping.projects.first { it.project.name == "BeamLink" }
                .folders.firstOrNull { it.folder.isInnerRepo }?.folder?.path,
        )
        assertEquals(
            listOf("w1"),
            grouping.projects.first { it.project.name == "BeamLink" }
                .folders.firstOrNull { it.folder.isInnerRepo }?.terminals?.map { it.id },
        )
    }

    @Test
    fun aRepositoryShowsItsMainRowAndAPlainFolderDoesNot() {
        val meta = WorkspaceMetaWire.parse(
            JSONObject(
                """
                {"version": 1, "projects": [
                  {"name": "one", "path": "/p/one", "worktrees": [
                    {"path": "/p/one", "name": "기본", "branch": "main", "isMain": true, "kind": "worktree"}]},
                  {"name": "plain", "path": "/p/plain", "worktrees": [
                    {"path": "/p/plain", "name": "기본", "branch": null, "isMain": true, "kind": "worktree"}]},
                  {"name": "holder", "path": "/p/holder", "worktrees": [
                    {"path": "/p/holder", "name": "기본", "branch": null, "isMain": true, "kind": "worktree"},
                    {"path": "/p/holder/lib", "name": "lib", "branch": "main", "isMain": false, "kind": "repo"}]},
                  {"name": "detached", "path": "/p/detached", "worktrees": [
                    {"path": "/p/detached", "name": "기본", "branch": null, "isMain": true, "kind": "worktree"},
                    {"path": "/p/detached/sub", "name": "sub", "branch": "main", "isMain": false, "kind": "submodule"}]},
                  {"name": "unlisted", "path": "/p/unlisted", "worktrees": []}
                ]}
                """.trimIndent(),
            ),
        )
        val rows = meta.projects.associate { project ->
            project.name to project.folders.filter(project::showsRow).map { it.path }
        }
        assertEquals(listOf("/p/one"), rows["one"])
        assertEquals(emptyList<String>(), rows["plain"])
        assertEquals(listOf("/p/holder/lib"), rows["holder"])
        // 브랜치 없이 커밋을 꺼내 둔 저장소도 서브모듈이 있으면 기본 행을 지킨다.
        assertEquals(listOf("/p/detached", "/p/detached/sub"), rows["detached"])
        assertEquals(emptyList<String>(), rows["unlisted"])
    }

    @Test
    fun sessionTabsAreTheFolderInCreationOrder() {
        val meta = WorkspaceMetaWire.parse(metaJson)
        val grouping = groupByProject(
            listOf(
                terminal("w12", cwd = "/Users/me/BeamLink", status = AgentStatus.IDLE),
                terminal("w3", cwd = "/Users/me/BeamLink/MacApp", status = AgentStatus.BLOCKED),
                terminal("w2", cwd = "/Users/me/elsewhere"),
                terminal("w7", cwd = "/Users/me/BeamLink.worktrees/login"),
                terminal("w4", cwd = "/tmp/demo/app"),
                terminal("w9", cwd = "/Users/me"),
                terminal("w5"),
            ),
            meta,
        )
        // The project has two folders: tabs are that folder only, by id number not status.
        val main = sessionGroupOf("w12", grouping)
        assertEquals(listOf("w2", "w3", "w12"), main.terminals.map { it.id })
        assertEquals("/Users/me/BeamLink", main.projectPath)
        assertEquals("BeamLink", main.projectName)
        assertEquals(listOf("w7"), sessionGroupOf("w7", grouping).terminals.map { it.id })
        // A one-folder project uses all its sessions.
        assertEquals(listOf("w4"), sessionGroupOf("w4", grouping).terminals.map { it.id })
        // Other sessions group together without a project.
        val others = sessionGroupOf("w9", grouping)
        assertEquals(listOf("w5", "w9"), others.terminals.map { it.id })
        assertNull(others.projectPath)
    }
}
