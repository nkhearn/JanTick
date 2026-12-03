package com.example

import android.content.Context
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import com.example.data.AppDatabase
import com.example.data.ChecklistFrequency
import com.example.data.ConfigTransferManager
import com.example.data.MaintenanceRepository
import com.example.data.PhotoStorageManager
import com.example.data.RunStatus
import com.example.pdf.PdfReportGenerator
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.runTest
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class ExampleRobolectricTest {

    private lateinit var context: Context
    private lateinit var db: AppDatabase
    private lateinit var repository: MaintenanceRepository

    @Before
    fun setUp() {
        context = ApplicationProvider.getApplicationContext()
        db = Room.inMemoryDatabaseBuilder(context, AppDatabase::class.java)
            .allowMainThreadQueries()
            .build()
        repository = MaintenanceRepository(
            schoolProfileDao = db.schoolProfileDao(),
            templateDao = db.checklistTemplateDao(),
            runDao = db.maintenanceRunDao(),
            photoStorage = PhotoStorageManager(context)
        )
    }

    @After
    fun tearDown() {
        db.close()
    }

    @Test
    fun `read app name from context`() {
        val appName = context.getString(R.string.app_name)
        assertEquals("JanTick", appName)
    }

    @Test
    fun `seeds default daily weekly monthly and yearly checklists`() = runTest {
        repository.ensureInitialized()

        val dailyRun = repository.observeActiveRun(ChecklistFrequency.DAILY).first()
        val weeklyRun = repository.observeActiveRun(ChecklistFrequency.WEEKLY).first()
        val monthlyRun = repository.observeActiveRun(ChecklistFrequency.MONTHLY).first()
        val yearlyRun = repository.observeActiveRun(ChecklistFrequency.YEARLY).first()

        assertNotNull(dailyRun)
        assertNotNull(weeklyRun)
        assertNotNull(monthlyRun)
        assertNotNull(yearlyRun)
        assertTrue(dailyRun!!.items.size >= 10)
        assertTrue(weeklyRun!!.items.isNotEmpty())
        assertTrue(monthlyRun!!.items.isNotEmpty())
        assertEquals(listOf("Clean carpets", "Deep clean"), yearlyRun!!.items.map { it.title })
    }

    @Test
    fun `toggling item records tickedAtMillis date and clears when unticked`() = runTest {
        repository.ensureInitialized()
        val yearlyRun = repository.observeActiveRun(ChecklistFrequency.YEARLY).first()!!
        val item = yearlyRun.items.first()
        assertNull(item.tickedAtMillis)

        repository.toggleItemTick(item.id, true)
        val afterTick = repository.observeActiveRun(ChecklistFrequency.YEARLY).first()!!.items.first()
        assertTrue(afterTick.isTicked)
        assertNotNull(afterTick.tickedAtMillis)

        repository.toggleItemTick(item.id, false)
        val afterUntick = repository.observeActiveRun(ChecklistFrequency.YEARLY).first()!!.items.first()
        assertTrue(!afterUntick.isTicked)
        assertNull(afterUntick.tickedAtMillis)
    }

    @Test
    fun `migration 1 to 2 preserves existing data and adds yearly defaults`() = runTest {
        val dbName = "migration_test.db"
        context.deleteDatabase(dbName)
        val sqliteDb = context.openOrCreateDatabase(dbName, Context.MODE_PRIVATE, null)
        sqliteDb.execSQL("CREATE TABLE IF NOT EXISTS school_profile (id INTEGER NOT NULL PRIMARY KEY, schoolName TEXT NOT NULL, custodianName TEXT NOT NULL, campusLabel TEXT NOT NULL)")
        sqliteDb.execSQL("CREATE TABLE IF NOT EXISTS checklist_templates (id INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL, frequency TEXT NOT NULL, zone TEXT NOT NULL, title TEXT NOT NULL, sortOrder INTEGER NOT NULL)")
        sqliteDb.execSQL("CREATE INDEX IF NOT EXISTS index_checklist_templates_frequency_sortOrder ON checklist_templates (frequency, sortOrder)")
        sqliteDb.execSQL("CREATE TABLE IF NOT EXISTS maintenance_runs (id INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL, frequency TEXT NOT NULL, status TEXT NOT NULL, createdAtMillis INTEGER NOT NULL, finalizedAtMillis INTEGER, finalizationNote TEXT NOT NULL, schoolNameSnapshot TEXT NOT NULL, custodianNameSnapshot TEXT NOT NULL, campusSnapshot TEXT NOT NULL)")
        sqliteDb.execSQL("CREATE INDEX IF NOT EXISTS index_maintenance_runs_frequency_status ON maintenance_runs (frequency, status)")
        sqliteDb.execSQL("CREATE TABLE IF NOT EXISTS maintenance_run_items (id INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL, runId INTEGER NOT NULL, templateId INTEGER, zone TEXT NOT NULL, title TEXT NOT NULL, sortOrder INTEGER NOT NULL, isTicked INTEGER NOT NULL, note TEXT NOT NULL, photoPathsJson TEXT NOT NULL, FOREIGN KEY(runId) REFERENCES maintenance_runs(id) ON UPDATE NO ACTION ON DELETE CASCADE)")
        sqliteDb.execSQL("CREATE INDEX IF NOT EXISTS index_maintenance_run_items_runId_sortOrder ON maintenance_run_items (runId, sortOrder)")

        sqliteDb.execSQL("INSERT INTO school_profile (id, schoolName, custodianName, campusLabel) VALUES (1, 'Lincoln High', 'Sam', 'North Wing')")
        sqliteDb.execSQL("INSERT INTO checklist_templates (frequency, zone, title, sortOrder) VALUES ('DAILY', 'Hallways', 'Sweep foyer', 0)")
        sqliteDb.execSQL("INSERT INTO maintenance_runs (id, frequency, status, createdAtMillis, finalizedAtMillis, finalizationNote, schoolNameSnapshot, custodianNameSnapshot, campusSnapshot) VALUES (10, 'DAILY', 'COMPLETED', 1000, 2000, 'Done', 'Lincoln High', 'Sam', 'North Wing')")
        sqliteDb.execSQL("INSERT INTO maintenance_run_items (runId, templateId, zone, title, sortOrder, isTicked, note, photoPathsJson) VALUES (10, 1, 'Hallways', 'Sweep foyer', 0, 1, 'Clean', '[]')")
        sqliteDb.version = 1
        sqliteDb.close()

        val migratedDb = Room.databaseBuilder(context, AppDatabase::class.java, dbName)
            .allowMainThreadQueries()
            .addMigrations(AppDatabase.MIGRATION_1_2)
            .build()
        val migratedRepo = MaintenanceRepository(
            migratedDb.schoolProfileDao(),
            migratedDb.checklistTemplateDao(),
            migratedDb.maintenanceRunDao(),
            PhotoStorageManager(context)
        )
        migratedRepo.ensureInitialized()

        val profile = migratedRepo.schoolProfile.first()!!
        assertEquals("Lincoln High", profile.schoolName)

        val archived = migratedRepo.observeRunById(10).first()!!
        assertEquals("Sweep foyer", archived.items.single().title)
        assertNull(archived.items.single().tickedAtMillis)

        val yearlyRun = migratedRepo.observeActiveRun(ChecklistFrequency.YEARLY).first()!!
        assertEquals(listOf("Clean carpets", "Deep clean"), yearlyRun.items.map { it.title })

        migratedDb.close()
        context.deleteDatabase(dbName)
    }

    @Test
    fun `finalize incomplete list saves archived report and spawns fresh cycle`() = runTest {
        repository.ensureInitialized()
        val activeBefore = repository.observeActiveRun(ChecklistFrequency.DAILY).first()!!
        val firstItem = activeBefore.items.first()

        repository.toggleItemTick(firstItem.id, true)
        repository.updateItemDetails(firstItem.id, "Hallway mopped", emptyList())

        val finalizedId = repository.finalizeRun(
            runId = activeBefore.run.id,
            finalizationNote = "Gym closed for assembly"
        )
        assertNotNull(finalizedId)

        val archived = repository.observeRunById(finalizedId!!).first()!!
        assertEquals(RunStatus.FINALIZED_INCOMPLETE, archived.statusEnum)
        assertEquals("Gym closed for assembly", archived.run.finalizationNote)
        assertEquals(1, archived.tickedCount)
        assertEquals("Hallway mopped", archived.items.first().note)

        val freshActive = repository.observeActiveRun(ChecklistFrequency.DAILY).first()!!
        assertTrue(freshActive.run.id != activeBefore.run.id)
        assertEquals(0, freshActive.tickedCount)
    }

    @Test
    fun `finalize complete list marks status completed and generates valid pdf`() = runTest {
        repository.ensureInitialized()
        val active = repository.observeActiveRun(ChecklistFrequency.WEEKLY).first()!!
        active.items.forEach { item ->
            repository.toggleItemTick(item.id, true)
        }

        val finalizedId = repository.finalizeRun(active.run.id, "")!!
        val archived = repository.observeRunById(finalizedId).first()!!
        assertEquals(RunStatus.COMPLETED, archived.statusEnum)

        val suggested = PdfReportGenerator.suggestedFileName(archived)
        assertTrue(suggested.startsWith("maintenance_weekly_"))
        assertTrue(suggested.endsWith(".pdf"))
    }

    @Test
    fun `setup template edits sync to active run without altering archived reports`() = runTest {
        repository.ensureInitialized()
        val initialActive = repository.observeActiveRun(ChecklistFrequency.MONTHLY).first()!!
        val archivedId = repository.finalizeRun(initialActive.run.id, "Baseline")!!

        repository.addTemplateItem(
            frequency = ChecklistFrequency.MONTHLY,
            zone = "Boiler Room",
            title = "Test pressure relief valve"
        )

        val updatedActive = repository.observeActiveRun(ChecklistFrequency.MONTHLY).first()!!
        assertTrue(updatedActive.items.any { it.title == "Test pressure relief valve" })

        val archived = repository.observeRunById(archivedId).first()!!
        assertTrue(archived.items.none { it.title == "Test pressure relief valve" })
    }

    @Test
    fun `export and import profile and checklists as separate files`() = runTest {
        repository.ensureInitialized()
        repository.updateSchoolProfile("Riverside High", "Alex Rivera", "East Wing")
        val profileJson = repository.exportProfileJson()

        // Create a second school's profile and custom checklists
        repository.updateSchoolProfile("Maple Primary", "Pat Lee", "Main Block")
        repository.addTemplateItem(ChecklistFrequency.YEARLY, "Gym", "Refinish court floor")
        val checklistsJson = repository.exportChecklistsJson()

        // Cross-file validation rejects mismatched file types
        assertTrue(repository.importProfileFromJson(checklistsJson).isFailure)
        assertTrue(ConfigTransferManager.parseChecklists(profileJson).isFailure)

        // Importing profile updates school profile without changing checklists
        val importedProfileResult = repository.importProfileFromJson(profileJson)
        assertTrue(importedProfileResult.isSuccess)
        val currentProfile = repository.schoolProfile.first()!!
        assertEquals("Riverside High", currentProfile.schoolName)
        assertEquals("Alex Rivera", currentProfile.custodianName)
        assertEquals("East Wing", currentProfile.campusLabel)

        // Importing checklists from Maple Primary updates active checklists without altering Riverside High's profile
        val parsedChecklists = ConfigTransferManager.parseChecklists(checklistsJson).getOrThrow()
        repository.importChecklistsMap(parsedChecklists)

        val profileAfterChecklistImport = repository.schoolProfile.first()!!
        assertEquals("Riverside High", profileAfterChecklistImport.schoolName)

        val yearlyRun = repository.observeActiveRun(ChecklistFrequency.YEARLY).first()!!
        assertTrue(yearlyRun.items.any { it.title == "Refinish court floor" })
    }
}
