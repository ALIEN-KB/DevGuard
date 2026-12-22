package com.example

import android.content.Context
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import com.example.core.AndroidAccessibilityWatchdog
import com.example.core.OemHelper
import com.example.data.db.DevGuardDatabase
import com.example.data.db.HistoryDao
import com.example.data.db.HistoryEntity
import com.example.data.model.DiagnosticStatus
import com.example.data.model.HistoryEventType
import com.example.data.model.HistoryResult
import kotlinx.coroutines.test.runTest
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class DevGuardRobolectricTest {

  private lateinit var context: Context
  private lateinit var database: DevGuardDatabase

  @Before
  fun setUp() {
    context = ApplicationProvider.getApplicationContext()
    database = Room.inMemoryDatabaseBuilder(context, DevGuardDatabase::class.java)
      .allowMainThreadQueries()
      .build()
  }

  @After
  fun tearDown() {
    database.close()
  }

  @Test
  fun `app name and adb command use real package id`() {
    assertEquals("DevGuard", context.getString(R.string.app_name))
    val cmd = (context as DevGuardApp).permissionManager.adbGrantCommand()
    assertTrue(cmd.contains(context.packageName))
    assertTrue(cmd.contains("WRITE_SECURE_SETTINGS"))
  }

  @Test
  fun `accessibility component parser preserves order and deduplicates equivalent forms`() {
    val raw = "com.pkg.a/.SvcA:com.pkg.b/com.pkg.b.SvcB:com.pkg.a/com.pkg.a.SvcA"
    val parsed = AndroidAccessibilityWatchdog.parseComponentListPreservingOrder(raw)
    assertEquals(2, parsed.size)
    assertEquals("com.pkg.a/.SvcA", parsed[0])
    assertEquals("com.pkg.b/com.pkg.b.SvcB", parsed[1])
  }

  @Test
  fun `history dao enforces 500 entry cap newest first`() = runTest {
    val dao = database.historyDao()
    for (i in 1..520) {
      dao.insertAndPrune(
        HistoryEntity(
          timestampMillis = i.toLong(),
          eventType = HistoryEventType.ACCESSIBILITY_STATUS_CHECKED.name,
          eventName = "Check $i",
          target = "Service",
          action = "Checked",
          result = HistoryResult.SUCCESS.name,
        ),
        HistoryDao.MAX_HISTORY_ENTRIES,
      )
    }

    assertEquals(500, dao.count())
    val latest = dao.getLatest(500)
    assertEquals(520L, latest.first().timestampMillis)
    assertEquals(21L, latest.last().timestampMillis)
  }

  @Test
  fun `non destructive diagnostics never claim pass for untested write capability`() = runTest {
    val app = context as DevGuardApp
    val checks = app.diagnosticsManager.runNonDestructiveDiagnostics()
    assertEquals(16, checks.size)

    val writeCheck = checks.first { it.id == "settings_write_capability" }
    val readbackCheck = checks.first { it.id == "settings_readback" }
    assertTrue(
      writeCheck.status == DiagnosticStatus.PERMISSION_REQUIRED ||
        writeCheck.status == DiagnosticStatus.NOT_TESTED,
    )
    assertTrue(
      readbackCheck.status == DiagnosticStatus.PERMISSION_REQUIRED ||
        readbackCheck.status == DiagnosticStatus.NOT_TESTED,
    )
  }

  @Test
  fun `removeComponentPreservingOrder removes only target and preserves others`() {
    val raw = "com.other/.Keep1:com.target/.PauseMe:com.other/.Keep2"
    val target = android.content.ComponentName.unflattenFromString("com.target/com.target.PauseMe")!!
    val remaining = AndroidAccessibilityWatchdog.removeComponentPreservingOrder(raw, target)
    assertEquals(listOf("com.other/.Keep1", "com.other/.Keep2"), remaining)
  }

  @Test
  fun `oem helper accurately detects xiaomi family without false positives`() {
    assertTrue(OemHelper.isXiaomiFamily(manufacturer = "Xiaomi", brand = "Redmi"))
    assertTrue(OemHelper.isXiaomiFamily(manufacturer = "POCO", brand = "poco"))
    assertFalse(OemHelper.isXiaomiFamily(manufacturer = "Google", brand = "google"))
  }

  @Test
  fun `banking compatibility audit reports clean zero overlay and no internet manifest`() {
    val app = context as DevGuardApp
    val report = app.diagnosticsManager.runBankingCompatibilityAudit()
    assertFalse(report.appRequestsOverlay)
    assertFalse(report.appHasAccessibilityService)
    assertFalse(report.appUsesMediaProjection)
    assertFalse(report.appHasInternetPermission)
  }
}
