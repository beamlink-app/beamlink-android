package com.getbeamlink

import android.app.NotificationManager
import android.content.Context
import com.getbeamlink.storage.AppLanguage
import com.getbeamlink.storage.AppSettings
import com.getbeamlink.storage.AppSettingsStorage
import com.getbeamlink.terminal.TerminalNotifications
import org.junit.Assert.assertEquals
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35])
class AppTextTest {
    private val context: Context = RuntimeEnvironment.getApplication()

    private fun choose(language: AppLanguage) =
        AppSettingsStorage(context).saveSettings(AppSettings(language = language))

    /** Android 12 and older: the application context does not carry the app language. */
    private fun textBeforeAndroid13() =
        AppText.localized(context, systemAppliesAppLanguage = false).getString(R.string.agent_status_blocked)

    @Test
    @Config(qualifiers = "ko")
    fun theChosenLanguageWinsOverAKoreanPhone() {
        assertEquals("입력 필요", textBeforeAndroid13())
        choose(AppLanguage.ENGLISH)
        assertEquals("Needs input", textBeforeAndroid13())
        choose(AppLanguage.SYSTEM)
        assertEquals("입력 필요", textBeforeAndroid13())
    }

    @Test
    @Config(qualifiers = "en")
    fun theChosenLanguageWinsOverAnEnglishPhone() {
        assertEquals("Needs input", textBeforeAndroid13())
        choose(AppLanguage.KOREAN)
        assertEquals("입력 필요", textBeforeAndroid13())
    }

    @Test
    @Config(qualifiers = "ko")
    fun ensuringTheChannelsAgainRenamesThem() {
        val manager = context.getSystemService(NotificationManager::class.java)
        val notifications = TerminalNotifications(context)
        fun names() = listOf(TerminalNotifications.CHANNEL_ATTENTION, TerminalNotifications.CHANNEL_DONE)
            .map { manager.getNotificationChannel(it).name.toString() }

        notifications.ensureChannels()
        assertEquals(listOf("에이전트 입력 필요", "에이전트 작업 종료"), names())

        RuntimeEnvironment.setQualifiers("+en")
        notifications.ensureChannels()
        assertEquals(listOf("Agent needs input", "Agent finished"), names())
        assertEquals(2, manager.notificationChannels.size)
    }
}
