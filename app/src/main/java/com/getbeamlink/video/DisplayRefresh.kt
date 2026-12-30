package com.getbeamlink.video

import android.content.Context
import android.hardware.display.DisplayManager
import android.view.Display

/** 폰 화면 주사율. 120fps 화면 연결은 120Hz 를 낼 수 있는 화면에서만 고를 수 있다. */
object DisplayRefresh {
    /** 120fps 로 보낼 때 요청하는 프레임 수. */
    const val HIGH_REFRESH_FPS = 120

    /** 기본 화면이 지원하는 모드 중 가장 높은 주사율(알 수 없으면 60). */
    fun maxRefreshRate(context: Context): Float = runCatching {
        context.getSystemService(DisplayManager::class.java)
            .getDisplay(Display.DEFAULT_DISPLAY)
            .supportedModes
            .maxOf { it.refreshRate }
    }.getOrDefault(60f)

    /** 120fps 를 그대로 보여 줄 수 있는 주사율인가(119.88Hz 같은 값도 120 으로 본다). */
    fun supportsHighRefresh(maxRefreshRate: Float): Boolean = maxRefreshRate >= 119f
}