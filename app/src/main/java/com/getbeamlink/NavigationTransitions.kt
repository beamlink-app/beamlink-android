package com.getbeamlink

import androidx.compose.animation.ContentTransform
import androidx.compose.animation.EnterTransition
import androidx.compose.animation.ExitTransition
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.tween
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.animation.slideOutVertically
import androidx.compose.animation.togetherWith
import androidx.compose.ui.unit.IntOffset

/**
 * BeamLink 페이지 전환 스펙. 모든 페이지 전환이 이 스펙을 공유한다:
 * 350ms FastOutSlowInEasing 슬라이드, 페이드 없음.
 *
 * - push: 새 화면이 풀폭으로 오른쪽에서 들어오고 밑 화면은 1/4 패럴랙스로 밀려난다.
 * - pop: 밑 화면이 1/4 패럴랙스에서 돌아오고 윗 화면이 풀폭으로 오른쪽으로 나간다.
 * - modal: 풀높이 세로 슬라이드업. 밑 화면은 가만히 있다.
 *
 * 라우트 상태 + AnimatedContent 구조라 ContentTransform을 직접 쓴다.
 */
object NavigationTransitions {
    private const val DURATION_MILLIS = 350
    private const val PARALLAX_DIVISOR = 4

    private val slide = tween<IntOffset>(DURATION_MILLIS, easing = FastOutSlowInEasing)

    fun push(): ContentTransform =
        slideInHorizontally(slide) { it } togetherWith slideOutHorizontally(slide) { -it / PARALLAX_DIVISOR }

    fun pop(): ContentTransform =
        slideInHorizontally(slide) { -it / PARALLAX_DIVISOR } togetherWith slideOutHorizontally(slide) { it }

    fun modalShow(): ContentTransform =
        // ExitTransition.None은 전환이 끝날 때까지 밑 화면을 그대로 둬서
        // 모달 슬라이드업 동안 배경이 움직이지 않는다.
        slideInVertically(slide) { it } togetherWith ExitTransition.None

    fun modalDismiss(): ContentTransform =
        EnterTransition.None togetherWith slideOutVertically(slide) { it }

    /** AnimatedVisibility 기반 모달(QR·탐색기 오버레이)용 진입/퇴장. */
    val modalEnter: EnterTransition = slideInVertically(slide) { it }

    val modalExit: ExitTransition = slideOutVertically(slide) { it }
}
