package kr.local.vault

import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.work.testing.TestListenableWorkerBuilder
import android.app.NotificationManager
import kotlinx.coroutines.runBlocking
import org.junit.*
import org.junit.runner.RunWith
import org.robolectric.*
import org.robolectric.annotation.Config
import org.robolectric.annotation.LooperMode

@RunWith(RobolectricTestRunner::class)
@Config(sdk=[34],application=ScreenApplication::class,qualifiers="w360dp-h780dp")
@LooperMode(LooperMode.Mode.PAUSED)
class ScreenTest {
    @get:Rule val ui=createAndroidComposeRule<MainActivity>()
    @Test fun libraryEditorAndSettings() {
        ui.onNodeWithText("영상보관함").assertIsDisplayed()
        ui.onNodeWithContentDescription("영상 추가").performClick()
        ui.onNodeWithText("유튜브 URL").performTextInput("wrong")
        ui.onNodeWithText("유튜브 영상 링크를 확인해 주세요.").assertIsDisplayed()
        ui.onNodeWithContentDescription("닫기").performClick()
        ui.onNodeWithText("설정").performClick()
        ui.onNodeWithText("테스트 알림").performScrollTo().assertIsDisplayed()
        ui.onNodeWithText("병합 복원").performScrollTo().assertIsDisplayed()
    }
}

@RunWith(RobolectricTestRunner::class)
@Config(sdk=[34])
class WorkerTest {
    @Test fun onceADay() = runBlocking {
        val app=RuntimeEnvironment.getApplication()
        Shadows.shadowOf(app).grantPermissions(android.Manifest.permission.POST_NOTIFICATIONS)
        val manager=app.getSystemService(NotificationManager::class.java)
        val dao=Vault.get(app).store()
        dao.save(Prefs(minute=0))
        dao.insert(Video("jNQXAC9IVRw",added=0))
        TestListenableWorkerBuilder<Reminder>(app).build().doWork()
        Assert.assertEquals(1,manager.activeNotifications.size)
        manager.cancelAll()
        TestListenableWorkerBuilder<Reminder>(app).build().doWork()
        Assert.assertEquals(0,manager.activeNotifications.size)
    }
}

@RunWith(RobolectricTestRunner::class)
@Config(sdk=[34],application=ScreenApplication::class,qualifiers="w360dp-h780dp")
@LooperMode(LooperMode.Mode.PAUSED)
class ShareScreenTest {
    @get:Rule val ui=androidx.compose.ui.test.junit4.createEmptyComposeRule()
    @Test fun openReminderList() {
        val app=RuntimeEnvironment.getApplication()
        val dao=Vault.get(app).store()
        runBlocking {
            dao.insert(Video("jNQXAC9IVRw",title="대상 영상",added=0))
            dao.insert(Video("dQw4w9WgXcQ",title="방금 저장"))
        }
        val intent=android.content.Intent(app,MainActivity::class.java).setAction(DUE)
        val activity=Robolectric.buildActivity(MainActivity::class.java,intent).setup()
        try {
            ui.onNodeWithText("리마인더").assertIsDisplayed()
            ui.waitUntil(10000) { ui.onAllNodesWithText("대상 영상").fetchSemanticsNodes().isNotEmpty() }
            ui.onNodeWithText("방금 저장").assertDoesNotExist()
        } finally { activity.pause().stop().destroy() }
    }
}

@RunWith(RobolectricTestRunner::class)
@Config(sdk=[34],application=ScreenApplication::class,qualifiers="w360dp-h780dp")
@LooperMode(LooperMode.Mode.PAUSED)
class SaveTest {
    @get:Rule val ui=androidx.compose.ui.test.junit4.createEmptyComposeRule()
    @Test fun shareAndSave() {
        val app=RuntimeEnvironment.getApplication()
        Shadows.shadowOf(app).grantPermissions(android.Manifest.permission.POST_NOTIFICATIONS)
        val intent=android.content.Intent(app,ShareActivity::class.java)
            .setAction(android.content.Intent.ACTION_SEND).setType("text/plain")
            .putExtra(android.content.Intent.EXTRA_TEXT,"공유 https://youtu.be/jNQXAC9IVRw?si=sample")
        val activity=Robolectric.buildActivity(ShareActivity::class.java,intent).setup()
        try {
            ui.onNodeWithText("영상 추가").assertIsDisplayed()
            ui.onNodeWithText(url("jNQXAC9IVRw")).assertExists()
            ui.onNodeWithText("제목").performTextInput("공유 테스트")
            ui.onNode(hasClickAction() and (hasText("저장") or hasText("현재 정보로 저장"))).performScrollTo().performClick()
            ui.waitUntil(10000) { Shadows.shadowOf(android.os.Looper.getMainLooper()).idle(); activity.get().isFinishing }
            Assert.assertEquals("공유 테스트",runBlocking { Vault.get(app).store().find("jNQXAC9IVRw")?.title })
        } finally { activity.pause().stop().destroy() }
    }
}

// Robolectric does not run AndroidX Startup content providers on this test path.
class ScreenApplication:android.app.Application() {
    override fun onCreate() {
        super.onCreate()
        androidx.work.testing.WorkManagerTestInitHelper.initializeTestWorkManager(this)
    }
}
