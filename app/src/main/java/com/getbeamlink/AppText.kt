package com.getbeamlink

import android.content.Context
import android.content.res.Configuration
import android.os.Build
import androidx.annotation.StringRes
import com.getbeamlink.storage.AppSettingsStorage
import java.util.Locale

/*
 * 화면 밖 코드의 문구
 *
 * 변경 전 정책 - Context가 없는 코드(연결 오류, 세션 기본 이름)와 에이전트 알림은 한국어 문구를
 *   코드에 직접 썼다. 앱 언어가 영어여도 한국어로 보였다.
 * 변경 후 정책 - 문자열 리소스를 앱에서 고른 언어로 읽는다. Android 13 이상은 시스템이 앱 언어를
 *   application context에 적용하므로 그대로 쓰고, 그 아래는 저장된 언어 설정으로 Context를 만든다.
 *   읽을 때마다 현재 설정을 보므로 언어를 바꾼 뒤 따로 갱신할 것이 없다.
 * 변경 이유 - 앱 언어와 알림·오류 문구의 언어가 같아야 한다.
 * 영향 범위 - MsQuicClient 연결 오류, TerminalInfo.displayName의 마지막 대체 이름, 에이전트 알림과
 *   알림 채널 이름. 화면 코드는 stringResource/getString을 그대로 쓴다.
 */
object AppText {
    @Volatile
    private var appContext: Context? = null

    /** Called from MainActivity.onCreate; only the application context is kept. */
    fun init(context: Context) {
        appContext = context.applicationContext
    }

    /** The text in the app language; empty before [init] (plain JVM tests). */
    fun get(@StringRes id: Int, vararg args: Any): String {
        val context = localized(appContext ?: return "")
        return if (args.isEmpty()) context.getString(id) else context.getString(id, *args)
    }

    /** [context] with the language chosen in the app; also works in a process without an Activity. */
    fun localized(
        context: Context,
        systemAppliesAppLanguage: Boolean = Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU,
    ): Context {
        if (systemAppliesAppLanguage) return context
        val tag = AppSettingsStorage(context).language().localeTag ?: return context
        val configuration = Configuration(context.resources.configuration)
        configuration.setLocale(Locale.forLanguageTag(tag))
        return context.createConfigurationContext(configuration)
    }
}
