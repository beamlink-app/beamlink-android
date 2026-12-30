package com.getbeamlink.ui

import androidx.annotation.StringRes
import com.getbeamlink.R

/**
 * 하단 툴바 캡 카탈로그 — 화면연결/터미널이 각각 "넣을 수 있는 캡"과 그 페이지 배정.
 *
 * 변경 전 정책 - 캡 구성이 코드에 박혀 있었다. 화면연결 `ControlBar`는 main row에
 *   아이콘 4개와 2단 전개 row(ModifierChip·Fn Popup·Caps·Esc·Tab)를 하드코딩했고,
 *   터미널은 top-level `ToolbarSlots`(3장)가 전부였다. 사용자가 뺍니다 늘립니다가
 *   불가능했다.
 * 변경 후 정책 - 모든 캡에稳定的 `id`와 페이지 번호([page])를 부여하고, "켜질 캡"의
 *   id 집합만 설정에 저장한다. 페이지 경계는 카탈로그가 유지하므로 캡을 꺼도
 *   dots 개수는 예측 가능하고, 한 페이지가 완전히 비면 그 페이지는 사라진다.
 *   essential=true 캡은 집합에서 빠져도 항상 포함된다.
 * 이유 - 캡을 고정폭 + 페이지 내 수평 스크롤로 바꿔 용량 상한이 사라졌으니,
 *   "몇 개를 어느 장에 둘지"는 코드가 아니라 사용자가 정할 일이다. id만 저장하고
 *   라벨은 저장하지 않아 언어를 바꿔도 저장값이 깨지지 않는다.
 * 영향 범위 - 화면연결 `ControlBar`, 터미널 `ExtraKeysBar`, `SettingsScreen`,
 *   `AppSettings`(신규 키 2개). **id 문자열은 저장값이니 rename 시 마이그레이션이
 *   필요하다. 함부로 바꾸지 말 것.**
 */
data class ToolbarCapsule(
    val id: String,
    /** 한/영으로 바뀌는 라벨은 리소스를 쓴다. 둘 다 있으면 [labelRes]가 이긴다. */
    @StringRes val labelRes: Int? = null,
    val label: String? = null,
    /** false면 설정에서 숨길 수 없다 — 이게 마지막 접근 경로인 캡들. */
    val essential: Boolean = false,
    /** 세로 스와이프 몇 장째에 놓이나. 0부터. */
    val page: Int = 0,
)

/** 화면연결 하단 바 카탈로그. */
object ScreenToolbarCatalog {
    /**
     * 행(page) 배정. **F키만 한 행에 1~12 전부**이고 나머지는 기능별로 행을
     * 나눈다(owner 지시). F행이 길어지는 건 의도된 것으로, 캡이 균등 고정폭 +
     * 페이지 내 수평 스크롤이라 넘치면 좌우로 밀면 된다.
     *
     * 목록 순서가 곧 그 행 안의 좌→우 배치 순서이고, 설정 화면의 토글도 이 순서를
     * 따른다. `essential`은 모니터 전환과 드래그뿐 — 이 둘을 숨기면 그 기능의
     * 마지막 접근 경로가 사라진다(모니터 선택은 `selectedMonitorId` 리셋 경로를 겸한다).
     */
    val All: List<ToolbarCapsule> = listOf(
        // 0행 제어: 포인터·화면·클립보드
        ToolbarCapsule("screen.keyboard", labelRes = R.string.capsule_keyboard, page = 0),
        ToolbarCapsule("screen.monitor", labelRes = R.string.capsule_monitor, essential = true, page = 0),
        ToolbarCapsule("screen.drag", labelRes = R.string.drag, essential = true, page = 0),
        ToolbarCapsule("screen.paste_to_mac", labelRes = R.string.capsule_paste_to_mac, page = 0),
        // Dock 자동 숨기기를 켜 둔 Mac에서 Dock을 꺼내는 길(⌥⌘D). 원격 포인터로는
        // 화면 바닥을 "밀" 수 없어 다른 모니터의 Dock을 불러올 방법이 이것뿐이다.
        ToolbarCapsule("screen.dock", labelRes = R.string.capsule_dock, page = 0),
        // `screen.paste_from_mac`(Mac 클립보드 가져오기)는 owner 지시로 제거했다.
        //wire 경로(`CLIPBOARD_GET`)와 구 `ControlBar`의 버튼은 교체 시점까지 그대로
        // 두고, 새 바 카탈로그에서만 뺀다 — 저장값에 id가 남아도
        // `toolbarCapsulesOf`가 카탈로그 기준 filter라 조용히 무시된다.
        // 1행 문자: 소프트 키보드 없이 쳐지는 것들(터미널 바와 같은 세트)
        ToolbarCapsule("screen.char_slash", label = "/", page = 1),
        ToolbarCapsule("screen.char_dash", label = "-", page = 1),
        ToolbarCapsule("screen.char_underscore", label = "_", page = 1),
        ToolbarCapsule("screen.char_tilde", label = "~", page = 1),
        ToolbarCapsule("screen.char_pipe", label = "|", page = 1),
        ToolbarCapsule("screen.char_colon", label = ":", page = 1),
        // 2행 수식: 탭 = one-shot(다음 키 한 번에만 결합), 롱프레스 = sticky(고정)
        ToolbarCapsule("screen.mod_ctrl", label = "Ctrl", page = 2),
        ToolbarCapsule("screen.mod_shift", label = "Shift", page = 2),
        ToolbarCapsule("screen.mod_opt", label = "Opt", page = 2),
        ToolbarCapsule("screen.mod_cmd", label = "Cmd", page = 2),
        ToolbarCapsule("screen.caps", label = "Caps", page = 2),
        ToolbarCapsule("screen.esc", label = "Esc", page = 2),
        ToolbarCapsule("screen.tab", label = "Tab", page = 2),
        // 수식 행 맨 끝: Cmd 탭 → Space 탭이 ⌘Space(Spotlight)가 된다.
        ToolbarCapsule("screen.space", label = "Space", page = 2),
        // 3행 Fn: 1~12를 한 행에 전부
        ToolbarCapsule("screen.f1", label = "F1", page = 3),
        ToolbarCapsule("screen.f2", label = "F2", page = 3),
        ToolbarCapsule("screen.f3", label = "F3", page = 3),
        ToolbarCapsule("screen.f4", label = "F4", page = 3),
        ToolbarCapsule("screen.f5", label = "F5", page = 3),
        ToolbarCapsule("screen.f6", label = "F6", page = 3),
        ToolbarCapsule("screen.f7", label = "F7", page = 3),
        ToolbarCapsule("screen.f8", label = "F8", page = 3),
        ToolbarCapsule("screen.f9", label = "F9", page = 3),
        ToolbarCapsule("screen.f10", label = "F10", page = 3),
        ToolbarCapsule("screen.f11", label = "F11", page = 3),
        ToolbarCapsule("screen.f12", label = "F12", page = 3),
    )

    val DefaultIds: Set<String> = All.map { it.id }.toSet()
}

/**
 * 저장된 id 집합 → 실제로 쓸 캡 목록. 필수 캡은 집합에서 빠져도 되살리고,
 * 모르는 id(구 버전에 저장된 것)는 조용히 버린다.
 */
fun toolbarCapsulesOf(catalog: List<ToolbarCapsule>, enabledIds: Set<String>): List<ToolbarCapsule> =
    catalog.filter { it.essential || it.id in enabledIds }

/** 페이지 번호순으로 묶는다. 빈 페이지는 떨어뜨려 dots가 헛돌지 않게 한다. */
fun toolbarPagesOf(capsules: List<ToolbarCapsule>): List<List<ToolbarCapsule>> =
    capsules.groupBy { it.page }.toSortedMap().values.filter { it.isNotEmpty() }
