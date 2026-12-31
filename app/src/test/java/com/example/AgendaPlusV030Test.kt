package com.example

import android.content.Context
import androidx.test.core.app.ApplicationProvider
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import com.example.automation.CalendarBridgeManager
import com.example.automation.IcsScope
import com.example.automation.LessonDndScheduler
import com.example.data.AppPreferencesStore
import com.example.data.JumboCardStore
import com.example.data.LessonNotesStore
import com.example.model.Appointment
import com.example.model.AppThemeStyle
import com.example.model.AxolaBackgroundStyle
import com.example.model.AxolaBorderStyle
import com.example.model.AxolaCustomTheme
import com.example.model.AxolaTypographyStyle
import com.example.model.CalendarBridgeConfig
import com.example.model.CommuteModeType
import com.example.model.GradeItem
import com.example.model.HomeworkTask
import com.example.model.JumboCardConfig
import com.example.model.LessonDndConfig
import com.example.model.LessonDndMode
import com.example.model.MetroAccent
import com.example.model.SmartBusAdvice
import com.example.model.SubjectCustomization
import com.example.model.SubjectCustomizationState
import com.example.model.TaskCategory
import com.example.model.WeatherInfo
import com.example.notifications.UitvalNotificationHelper
import com.example.ui.components.buildToetsweekScheduleLoad
import com.example.ui.components.computeSubjectGradeTrend
import com.example.ui.components.weekKeyForDateIso
import com.example.widget.JumboCardWidgetProvider
import com.example.ui.screens.UpcomingTestEntry
import com.example.ui.screens.computeTodayHeroStatus
import com.example.util.DayStoryMode
import com.example.util.RoosterExportAspect
import com.example.util.RoosterExportScope
import com.example.util.StoryAndScheduleExporter
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.io.File
import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Date
import java.util.Locale
import java.util.TimeZone

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class AgendaPlusV030Test {

    private val context: Context
        get() = ApplicationProvider.getApplicationContext()

    // =========================================================================
    // 1. AXOLA Studio Theme Builder & Codec Tests
    // =========================================================================

    @Test
    fun test_axola_custom_theme_codec_round_trip() {
        val original = AxolaCustomTheme(
            basePreset = AppThemeStyle.NOTHING_OS,
            cornerRadiusDp = 18,
            backgroundStyle = AxolaBackgroundStyle.DEEP_SLATE,
            primaryAccentHex = "#00FFA3",
            secondaryAccentHex = "#7928CA",
            borderStyle = AxolaBorderStyle.NEON_GLOW,
            typographyStyle = AxolaTypographyStyle.TERMINAL_MONO
        )

        val code = original.encodeToThemeCode()
        assertTrue("Theme code must start with prefix", code.startsWith("AXOLA-THEME://"))

        val decodedResult = AxolaCustomTheme.decodeFromThemeCode(code)
        assertTrue("Decoding valid theme code must succeed", decodedResult.isSuccess)

        val decoded = decodedResult.getOrThrow()
        assertEquals(original.basePreset, decoded.basePreset)
        assertEquals(original.cornerRadiusDp, decoded.cornerRadiusDp)
        assertEquals(original.backgroundStyle, decoded.backgroundStyle)
        assertEquals(original.primaryAccentHex, decoded.primaryAccentHex)
        assertEquals(original.secondaryAccentHex, decoded.secondaryAccentHex)
        assertEquals(original.borderStyle, decoded.borderStyle)
        assertEquals(original.typographyStyle, decoded.typographyStyle)
    }

    @Test
    fun test_axola_custom_theme_codec_invalid_inputs_rejected() {
        assertFalse(AxolaCustomTheme.decodeFromThemeCode("").isSuccess)
        assertFalse(AxolaCustomTheme.decodeFromThemeCode("HTTP://example.com").isSuccess)
        assertFalse(AxolaCustomTheme.decodeFromThemeCode("AXOLA-THEME://not_valid_json_base64!").isSuccess)
        assertFalse(AxolaCustomTheme.decodeFromThemeCode("AXOLA-THEME://e30=").isSuccess) // empty json "{}"
    }

    // =========================================================================
    // 2. Calendar Bridge & .ICS RFC 5545 Tests
    // =========================================================================

    @Test
    fun test_calendar_ics_content_rfc5545_compliance() {
        val appts = listOf(
            Appointment(
                id = 101L,
                title = "Wi - wfre - emkg2b",
                subjectCode = "wi",
                subjectName = "Wiskunde B",
                teacherName = "W. Frederik",
                teacherInitials = "WFRE",
                classroom = "G0411",
                periodIndex = 2,
                startTime = "09:20",
                endTime = "10:10",
                dayOfWeek = 1,
                dateIso = "2026-11-23",
                homework = "Opgaven 14 t/m 28"
            ),
            Appointment(
                id = 102L,
                title = "Ne - mvdl - emkg2b",
                subjectCode = "ne",
                subjectName = "Nederlands",
                teacherName = "M. van der Laan",
                teacherInitials = "MVDL",
                classroom = "A102",
                periodIndex = 3,
                startTime = "10:30",
                endTime = "11:20",
                dayOfWeek = 1,
                dateIso = "2026-11-23",
                isCanceled = true
            )
        )

        val customState = SubjectCustomizationState(
            customizations = mapOf(
                "wi" to SubjectCustomization("wi", "Wiskunde Turbo", 0xFF1BA1E2L)
            ),
            smartDefaultNamesEnabled = true
        )

        // Test with hideCanceled = true
        val icsOmitCanceled = CalendarBridgeManager.buildIcsContent(
            appointments = appts,
            customItems = emptyList(),
            scope = IcsScope.ACTIVE_WEEK,
            customState = customState,
            hideCanceled = true,
            referenceDateIso = "2026-11-23"
        )

        assertTrue(icsOmitCanceled.contains("BEGIN:VCALENDAR"))
        assertTrue(icsOmitCanceled.contains("VERSION:2.0"))
        assertTrue(icsOmitCanceled.contains("PRODID:-//Agenda+//Schoolrooster//NL"))
        assertTrue(icsOmitCanceled.contains("SUMMARY:Wiskunde Turbo"))
        assertTrue(icsOmitCanceled.contains("LOCATION:Lokaal G0411"))
        assertTrue(icsOmitCanceled.contains("Docent: W. Frederik"))
        assertFalse("Canceled class should be omitted when hideCanceled = true", icsOmitCanceled.contains("Nederlands"))
        assertTrue(icsOmitCanceled.contains("END:VCALENDAR"))

        // Test with hideCanceled = false
        val icsWithCanceled = CalendarBridgeManager.buildIcsContent(
            appointments = appts,
            customItems = emptyList(),
            scope = IcsScope.ACTIVE_WEEK,
            customState = customState,
            hideCanceled = false,
            referenceDateIso = "2026-11-23"
        )
        assertTrue(icsWithCanceled.contains("[UITVAL]"))
        assertTrue(icsWithCanceled.contains("Nederlands"))
    }

    // =========================================================================
    // 3. Lesson DND Scheduler (Silent-in-Class) Tests
    // =========================================================================

    @Test
    fun test_lesson_dnd_window_computation_and_merging() {
        val todayIso = SimpleDateFormat("yyyy-MM-dd", Locale.US).format(Date())
        val config = LessonDndConfig(
            enabled = true,
            mode = LessonDndMode.FULL_DND,
            startBufferMinutes = 5,
            endBufferMinutes = 2,
            forceDndDuringExams = true
        )

        val appts = listOf(
            // Lesson 1: 08:30 - 09:20
            Appointment(
                id = 201L,
                title = "Wiskunde",
                subjectCode = "wi",
                subjectName = "Wiskunde",
                teacherName = "Docent 1",
                teacherInitials = "D1",
                classroom = "101",
                periodIndex = 1,
                startTime = "08:30",
                endTime = "09:20",
                dayOfWeek = 1,
                dateIso = todayIso
            ),
            // Lesson 2: 09:20 - 10:10 (Contiguous with Lesson 1 -> should merge!)
            Appointment(
                id = 202L,
                title = "Wiskunde",
                subjectCode = "wi",
                subjectName = "Wiskunde",
                teacherName = "Docent 1",
                teacherInitials = "D1",
                classroom = "101",
                periodIndex = 2,
                startTime = "09:20",
                endTime = "10:10",
                dayOfWeek = 1,
                dateIso = todayIso
            ),
            // Lesson 3: 11:20 - 12:10 (Separated by gap -> distinct window)
            Appointment(
                id = 203L,
                title = "Engels",
                subjectCode = "en",
                subjectName = "Engels",
                teacherName = "Docent 2",
                teacherInitials = "D2",
                classroom = "102",
                periodIndex = 4,
                startTime = "11:20",
                endTime = "12:10",
                dayOfWeek = 1,
                dateIso = todayIso
            ),
            // Lesson 4: Canceled -> should be skipped!
            Appointment(
                id = 204L,
                title = "Geschiedenis",
                subjectCode = "gs",
                subjectName = "Geschiedenis",
                teacherName = "Docent 3",
                teacherInitials = "D3",
                classroom = "103",
                periodIndex = 5,
                startTime = "12:30",
                endTime = "13:20",
                dayOfWeek = 1,
                dateIso = todayIso,
                isCanceled = true
            )
        )

        val tz = TimeZone.getTimeZone("Europe/Amsterdam")
        val nowCal = Calendar.getInstance(tz).apply {
            val parts = todayIso.split("-")
            set(Calendar.YEAR, parts[0].toInt())
            set(Calendar.MONTH, parts[1].toInt() - 1)
            set(Calendar.DAY_OF_MONTH, parts[2].toInt())
            set(Calendar.HOUR_OF_DAY, 7)
            set(Calendar.MINUTE, 0)
            set(Calendar.SECOND, 0)
            set(Calendar.MILLISECOND, 0)
        }
        val morningEpoch = nowCal.timeInMillis

        val windows = LessonDndScheduler.computeSilentWindows(appts, config, nowMs = morningEpoch)
        assertEquals("Contiguous lessons should merge and canceled lesson skipped, leaving 2 windows", 2, windows.size)

        val firstMerged = windows[0]
        val expectedStartMs = CalendarBridgeManager.parseAmsterdamDateTimeMs(todayIso, "08:30", tz)!! - (5 * 60_000L)
        val expectedEndMs = CalendarBridgeManager.parseAmsterdamDateTimeMs(todayIso, "10:10", tz)!! + (2 * 60_000L)
        assertEquals(expectedStartMs, firstMerged.startMs)
        assertEquals(expectedEndMs, firstMerged.endMs)

        val secondWindow = windows[1]
        val expectedSecondStartMs = CalendarBridgeManager.parseAmsterdamDateTimeMs(todayIso, "11:20", tz)!! - (5 * 60_000L)
        val expectedSecondEndMs = CalendarBridgeManager.parseAmsterdamDateTimeMs(todayIso, "12:10", tz)!! + (2 * 60_000L)
        assertEquals(expectedSecondStartMs, secondWindow.startMs)
        assertEquals(expectedSecondEndMs, secondWindow.endMs)
    }

    // =========================================================================
    // 4. Story & Schedule Exporter Canvas Rendering Tests
    // =========================================================================

    @Test
    fun test_render_day_story_png() {
        val todayIso = SimpleDateFormat("yyyy-MM-dd", Locale.US).format(Date())
        val appts = listOf(
            Appointment(
                id = 301L,
                title = "Wiskunde",
                subjectCode = "wi",
                subjectName = "Wiskunde B",
                teacherName = "Bakker",
                teacherInitials = "BAK",
                classroom = "204",
                periodIndex = 1,
                startTime = "08:30",
                endTime = "09:20",
                dayOfWeek = 1,
                dateIso = todayIso
            )
        )

        val png = StoryAndScheduleExporter.renderDayOrExamStoryPng(
            context = context,
            appointments = appts,
            tasks = emptyList(),
            targetDateIso = todayIso,
            mode = DayStoryMode.TODAY_SCHEDULE,
            hideTeacherAndRoom = false,
            studentName = "Alex",
            customizationState = SubjectCustomizationState(),
            themeStyle = AppThemeStyle.NOTHING_OS
        )

        assertNotNull(png)
        assertTrue("Day Story PNG must exist", png.exists())
        assertTrue("Day Story PNG must have non-zero size", png.length() > 5000L)
    }

    @Test
    fun test_render_grade_story_png() {
        val grade = GradeItem(
            id = "g_test_story",
            subjectCode = "wi",
            subjectName = "Wiskunde B",
            score = 8.5,
            weight = 2.0,
            description = "Hoofdstuk 4 Analytische Meetkunde",
            date = "2026-11-20",
            period = 1
        )

        val png = StoryAndScheduleExporter.renderGradeStoryPng(
            context = context,
            grade = grade,
            subjectAverage = 8.2,
            overallAverage = 7.9,
            studentName = "Alex",
            customizationState = SubjectCustomizationState(),
            themeStyle = AppThemeStyle.ONE_UI,
            isDarkMode = true
        )

        assertNotNull(png)
        assertTrue("Grade Story PNG must exist", png.exists())
        assertTrue("Grade Story PNG must have non-zero size", png.length() > 5000L)
    }

    @Test
    fun test_render_rooster_png_aspect_ratios_and_scopes() {
        val todayIso = SimpleDateFormat("yyyy-MM-dd", Locale.US).format(Date())
        val appts = listOf(
            Appointment(
                id = 401L,
                title = "Engels",
                subjectCode = "en",
                subjectName = "Engels",
                teacherName = "De Vries",
                teacherInitials = "DVR",
                classroom = "101",
                periodIndex = 1,
                startTime = "08:30",
                endTime = "09:20",
                dayOfWeek = 1,
                dateIso = todayIso
            )
        )

        // 1. Lockscreen 9:19.5 (1080x2340)
        val lockscreenPng = StoryAndScheduleExporter.renderRoosterPng(
            context = context,
            appointments = appts,
            referenceDateIso = todayIso,
            scope = RoosterExportScope.DAY,
            aspect = RoosterExportAspect.LOCKSCREEN_9_195,
            useSubjectCustomizations = true,
            studentName = "Alex",
            customizationState = SubjectCustomizationState(),
            themeStyle = AppThemeStyle.WINDOWS_PHONE,
            metroAccent = MetroAccent.COBALT
        )
        assertTrue("Lockscreen PNG must exist", lockscreenPng.exists())
        assertTrue(lockscreenPng.length() > 5000L)

        // 2. Compact 4:5 (1080x1350)
        val compactPng = StoryAndScheduleExporter.renderRoosterPng(
            context = context,
            appointments = appts,
            referenceDateIso = todayIso,
            scope = RoosterExportScope.THREE_DAYS,
            aspect = RoosterExportAspect.COMPACT_4_5,
            useSubjectCustomizations = true,
            studentName = "Alex",
            customizationState = SubjectCustomizationState(),
            themeStyle = AppThemeStyle.IOS_LIQUID_GLASS
        )
        assertTrue("Compact PNG must exist", compactPng.exists())
        assertTrue(compactPng.length() > 5000L)

        // 3. Wide 16:9 (1920x1080)
        val widePng = StoryAndScheduleExporter.renderRoosterPng(
            context = context,
            appointments = appts,
            referenceDateIso = todayIso,
            scope = RoosterExportScope.WEEK,
            aspect = RoosterExportAspect.WIDE_16_9,
            useSubjectCustomizations = true,
            studentName = "Alex",
            customizationState = SubjectCustomizationState(),
            themeStyle = AppThemeStyle.STANDARD
        )
        assertTrue("Wide PNG must exist", widePng.exists())
        assertTrue(widePng.length() > 5000L)
    }

    // =========================================================================
    // 5. AppPreferencesStore v0.3.0 Engine Persistence & Backup Export/Import
    // =========================================================================

    @Test
    fun test_v030_preferences_and_backup_roundtrip() {
        val store = AppPreferencesStore(context)

        // 1. Calendar Bridge Config
        val customCal = CalendarBridgeConfig(
            enabled = true,
            hideCanceledLessons = true,
            lastSyncedAtMs = 123456789L,
            lastSyncedEventCount = 14
        )
        store.saveCalendarBridgeConfig(customCal)
        val loadedCal = store.getCalendarBridgeConfig()
        assertEquals(true, loadedCal.enabled)
        assertEquals(true, loadedCal.hideCanceledLessons)
        assertEquals(123456789L, loadedCal.lastSyncedAtMs)
        assertEquals(14, loadedCal.lastSyncedEventCount)

        // 2. Lesson DND Config
        val customDnd = LessonDndConfig(
            enabled = true,
            mode = LessonDndMode.VIBRATE,
            startBufferMinutes = 3,
            endBufferMinutes = 4,
            forceDndDuringExams = false
        )
        store.saveLessonDndConfig(customDnd)
        val loadedDnd = store.getLessonDndConfig()
        assertEquals(true, loadedDnd.enabled)
        assertEquals(LessonDndMode.VIBRATE, loadedDnd.mode)
        assertEquals(3, loadedDnd.startBufferMinutes)
        assertEquals(4, loadedDnd.endBufferMinutes)
        assertEquals(false, loadedDnd.forceDndDuringExams)

        // 3. AXOLA Custom Theme
        val customTheme = AxolaCustomTheme(
            basePreset = AppThemeStyle.NOTHING_OS,
            cornerRadiusDp = 12,
            backgroundStyle = AxolaBackgroundStyle.DEEP_SLATE,
            primaryAccentHex = "#E51400",
            secondaryAccentHex = "#00FFA3",
            borderStyle = AxolaBorderStyle.SUBTLE_1DP,
            typographyStyle = AxolaTypographyStyle.TERMINAL_MONO
        )
        store.saveAxolaCustomTheme(customTheme)
        val loadedTheme = store.getAxolaCustomTheme()
        assertEquals(AppThemeStyle.NOTHING_OS, loadedTheme.basePreset)
        assertEquals(12, loadedTheme.cornerRadiusDp)
        assertEquals(AxolaBackgroundStyle.DEEP_SLATE, loadedTheme.backgroundStyle)
        assertEquals("#E51400", loadedTheme.primaryAccentHex)
        assertEquals(AxolaBorderStyle.SUBTLE_1DP, loadedTheme.borderStyle)

        val backupJson = store.exportChoicesBackupJson()
        assertTrue(backupJson.contains("calendarBridgeEnabled"))
        assertTrue(backupJson.contains("lessonDndConfig"))
        assertTrue(backupJson.contains("axolaCustomTheme"))
        assertTrue(backupJson.contains("E51400"))

        // Reset to defaults
        store.saveCalendarBridgeConfig(CalendarBridgeConfig())
        store.saveLessonDndConfig(LessonDndConfig())
        store.saveAxolaCustomTheme(AxolaCustomTheme())

        // Restore backup and verify roundtrip
        val restoreResult = store.importChoicesBackupJson(backupJson)
        assertTrue("Restoring v0.3.0 backup must succeed", restoreResult.isSuccess)

        assertEquals(true, store.getCalendarBridgeConfig().enabled)
        assertEquals(LessonDndMode.VIBRATE, store.getLessonDndConfig().mode)
        assertEquals("#E51400", store.getAxolaCustomTheme().primaryAccentHex)
    }

    // =========================================================================
    // 6. Magister Official Test System (PW/SO/Toets/PO) & Presentation Checker Tests
    // =========================================================================

    @Test
    fun test_magister_official_test_system_and_presentation_checker() {
        // 1. Regular homework with "Oefenen SO" in homework notes MUST NOT be classified as a test
        val hwWithSoNotes = Appointment(
            id = 101L,
            title = "Wiskunde",
            subjectCode = "wi",
            subjectName = "Wiskunde",
            teacherName = "Bakker",
            teacherInitials = "BAK",
            classroom = "102",
            periodIndex = 1,
            startTime = "08:30",
            endTime = "09:20",
            dayOfWeek = 1,
            dateIso = "2026-11-25",
            infoType = 1, // Official Magister InfoType 1 = Huiswerk
            homework = "Oefenen SO hfst 3 opdrachten 1 t/m 15"
        )
        assertFalse("Huiswerk with 'Oefenen SO' in notes must NOT be a test", hwWithSoNotes.isTestOrExam)
        assertFalse("Huiswerk with 'Oefenen SO' is not a presentation", hwWithSoNotes.isPresentation)

        // 2. Regular homework with "Leren voor toets" in homework notes MUST NOT be a test
        val hwWithToetsNotes = Appointment(
            id = 102L,
            title = "Nederlands",
            subjectCode = "ne",
            subjectName = "Nederlands",
            teacherName = "De Vries",
            teacherInitials = "DVR",
            classroom = "104",
            periodIndex = 2,
            startTime = "09:20",
            endTime = "10:10",
            dayOfWeek = 1,
            dateIso = "2026-11-25",
            infoType = 1, // Official Magister InfoType 1 = Huiswerk
            homework = "Huiswerk: leren voor toets volgende week"
        )
        assertFalse("Huiswerk with 'leren voor toets' must NOT be a test", hwWithToetsNotes.isTestOrExam)

        // 3. Official Magister SO (InfoType 4) MUST be classified as a test
        val officialSo = Appointment(
            id = 103L,
            title = "Frans",
            subjectCode = "fa",
            subjectName = "Frans",
            teacherName = "Dubois",
            teacherInitials = "DUB",
            classroom = "201",
            periodIndex = 3,
            startTime = "10:30",
            endTime = "11:20",
            dayOfWeek = 1,
            dateIso = "2026-11-25",
            infoType = 4, // Official Magister InfoType 4 = SO
            homework = "Woordjes Unité 3"
        )
        assertTrue("InfoType 4 must be recognized as official Magister test", officialSo.isTestOrExam)

        // 4. Official Magister Proefwerk (InfoType 2) MUST be classified as a test
        val officialPw = Appointment(
            id = 104L,
            title = "Geschiedenis",
            subjectCode = "gs",
            subjectName = "Geschiedenis",
            teacherName = "Jansen",
            teacherInitials = "JAN",
            classroom = "205",
            periodIndex = 4,
            startTime = "11:20",
            endTime = "12:10",
            dayOfWeek = 1,
            dateIso = "2026-11-25",
            infoType = 2, // Official Magister InfoType 2 = PW
            homework = "Hfst 1 t/m 4"
        )
        assertTrue("InfoType 2 must be recognized as official Magister test", officialPw.isTestOrExam)

        // 5. Official Magister PO (Praktische Opdracht) on title
        val officialPo = Appointment(
            id = 105L,
            title = "PO Aardrijkskunde Onderzoek",
            subjectCode = "ak",
            subjectName = "Aardrijkskunde",
            teacherName = "Klaassen",
            teacherInitials = "KLA",
            classroom = "301",
            periodIndex = 5,
            startTime = "12:40",
            endTime = "13:30",
            dayOfWeek = 1,
            dateIso = "2026-11-25",
            infoType = 0,
            homework = "Inleveren verslag"
        )
        assertTrue("PO in title must be recognized as test/PO", officialPo.isTestOrExam)
        assertTrue("PO must be recognized as practical assignment", officialPo.isPracticalAssignment)

        // 6. Presentation checker: spreekbeurt / presentatie in homework MUST be recognized as Presentation
        val spreekbeurtAppt = Appointment(
            id = 106L,
            title = "Engels",
            subjectCode = "en",
            subjectName = "Engels",
            teacherName = "Smith",
            teacherInitials = "SMI",
            classroom = "108",
            periodIndex = 6,
            startTime = "13:30",
            endTime = "14:20",
            dayOfWeek = 1,
            dateIso = "2026-11-25",
            infoType = 1,
            homework = "Spreekbeurt voorbereiden over Londen (5 minuten)"
        )
        assertTrue("Presentation checker must detect 'spreekbeurt'", spreekbeurtAppt.isPresentation)

        // 7. Magister Type 7 = KWT (Keuzeles / Keuzewerktijd) MUST be KWT and MUST NOT be classified as a test!
        val kwtLesson = Appointment(
            id = 107L,
            title = "Nederlands",
            subjectCode = "ne",
            subjectName = "Nederlands",
            teacherName = "M.J. van de Laar",
            teacherInitials = "M.J",
            classroom = "G044",
            periodIndex = 2,
            startTime = "08:45",
            endTime = "10:00",
            dayOfWeek = 3,
            dateIso = "2026-11-25",
            appointmentType = 7, // Magister Type 7 = KWT
            infoType = 0,
            isKwt = false
        )
        assertTrue("AppointmentType 7 must be recognized as KWT", kwtLesson.isKwtAppointment)
        assertFalse("KWT (AppointmentType 7) must NEVER be marked as a test", kwtLesson.isTestOrExam)

        // 8. Test Upcoming Tests list behavior:
        // hwWithSoNotes, hwWithToetsNotes, and kwtLesson MUST NOT appear in the upcoming tests list!
        val allAppts = listOf(hwWithSoNotes, hwWithToetsNotes, officialSo, officialPw, officialPo, kwtLesson)
        val upcoming = com.example.ui.screens.buildUpcomingTestsList(
            appointments = allAppts,
            tasks = emptyList(),
            todayIsoOverride = "2026-11-25"
        )

        // Only official SO, PW, and PO should be in upcoming tests (size = 3)
        assertEquals(3, upcoming.size)
        val subjectsInUpcoming = upcoming.map { it.subject }
        assertFalse("Wiskunde with 'Oefenen SO' must NOT be in upcoming tests", subjectsInUpcoming.contains("Wiskunde"))
        assertFalse("Nederlands KWT or 'leren voor toets' must NOT be in upcoming tests", subjectsInUpcoming.contains("Nederlands"))

        val badges = upcoming.associate { it.subject to it.typeBadge }
        assertEquals("SO", badges["Frans"])
        assertEquals("PW", badges["Geschiedenis"])
        assertEquals("PO", badges["Aardrijkskunde"])
    }

    // =========================================================================
    // 7. Motion & Polish Preferences + Live Hero Status Tests
    // =========================================================================

    @Test
    fun test_haptics_and_skipped_login_preferences_and_backup() {
        val store = AppPreferencesStore(context)
        // Ensure clean baseline
        store.setHapticsEnabled(true)
        store.setHasSkippedLogin(false)

        assertTrue("Haptics must default to true", store.isHapticsEnabled())
        assertFalse("Skipped login must default to false", store.hasSkippedLogin())

        store.setHapticsEnabled(false)
        store.setHasSkippedLogin(true)
        assertFalse(store.isHapticsEnabled())
        assertTrue(store.hasSkippedLogin())

        val backupJson = store.exportChoicesBackupJson()
        assertTrue(backupJson.contains("hapticsEnabled"))

        store.setHapticsEnabled(true)
        assertTrue(store.isHapticsEnabled())

        val restoreResult = store.importChoicesBackupJson(backupJson)
        assertTrue("Restoring backup with hapticsEnabled must succeed", restoreResult.isSuccess)
        assertFalse("Restored hapticsEnabled should be false", store.isHapticsEnabled())

        store.setHasSkippedLogin(false)
        assertFalse(store.hasSkippedLogin())
    }

    @Test
    fun test_compute_today_hero_status_states() {
        val todayIso = "2026-11-23" // Monday
        fun calAt(hour: Int, minute: Int, second: Int = 0, day: Int = 23): Calendar =
            Calendar.getInstance().apply {
                set(2026, Calendar.NOVEMBER, day, hour, minute, second)
                set(Calendar.MILLISECOND, 0)
            }

        val lesson1 = Appointment(
            id = 501L,
            title = "Wi - wfre",
            subjectCode = "wi",
            subjectName = "Wiskunde",
            teacherName = "W. Frederik",
            teacherInitials = "WFRE",
            classroom = "101",
            periodIndex = 1,
            startTime = "08:30",
            endTime = "09:20",
            dayOfWeek = 1,
            dateIso = todayIso
        )
        val lesson2Canceled = Appointment(
            id = 502L,
            title = "Ne - mvdl",
            subjectCode = "ne",
            subjectName = "Nederlands",
            teacherName = "M. van der Laan",
            teacherInitials = "MVDL",
            classroom = "102",
            periodIndex = 2,
            startTime = "09:20",
            endTime = "10:10",
            dayOfWeek = 1,
            dateIso = todayIso,
            isCanceled = true
        )
        val lesson3 = Appointment(
            id = 503L,
            title = "En - dvr",
            subjectCode = "en",
            subjectName = "Engels",
            teacherName = "De Vries",
            teacherInitials = "DVR",
            classroom = "103",
            periodIndex = 3,
            startTime = "10:30",
            endTime = "11:20",
            dayOfWeek = 1,
            dateIso = todayIso
        )
        val lesson4Later = Appointment(
            id = 504L,
            title = "Gs - jan",
            subjectCode = "gs",
            subjectName = "Geschiedenis",
            teacherName = "Jansen",
            teacherInitials = "JAN",
            classroom = "104",
            periodIndex = 5,
            startTime = "12:30",
            endTime = "13:20",
            dayOfWeek = 1,
            dateIso = todayIso
        )
        val tuesdayTest = Appointment(
            id = 505L,
            title = "PW Biologie Hfst 4",
            subjectCode = "bi",
            subjectName = "Biologie",
            teacherName = "Smit",
            teacherInitials = "SMI",
            classroom = "202",
            periodIndex = 1,
            startTime = "08:30",
            endTime = "09:20",
            dayOfWeek = 2,
            dateIso = "2026-11-24",
            infoType = 2,
            homework = "Hfst 4"
        )
        val appts = listOf(lesson1, lesson2Canceled, lesson3, lesson4Later, tuesdayTest)

        // 1. InLesson (at 08:55 -> 25 min elapsed of 50 min = 0.5f, 25 min remaining)
        val inLesson = computeTodayHeroStatus(appts, emptyList(), calAt(8, 55, 0))
        assertTrue(inLesson is com.example.ui.screens.TodayHeroStatus.InLesson)
        val inLessonState = inLesson as com.example.ui.screens.TodayHeroStatus.InLesson
        assertEquals(501L, inLessonState.appointment.id)
        assertEquals(0.5f, inLessonState.progressFraction, 0.02f)
        assertEquals(25, inLessonState.remainingMinutes)

        // 2. GapOrUitval during canceled lesson (at 09:40 -> Nederlands canceled, next Engels)
        val uitval = computeTodayHeroStatus(appts, emptyList(), calAt(9, 40, 0))
        assertTrue(uitval is com.example.ui.screens.TodayHeroStatus.GapOrUitval)
        val uitvalState = uitval as com.example.ui.screens.TodayHeroStatus.GapOrUitval
        assertEquals(502L, uitvalState.canceledOrGapAppointment?.id)
        assertEquals(503L, uitvalState.nextActiveAppointment?.id)

        // 3. Break (at 10:15 -> 15 min until Engels, after earlier lesson1)
        val onBreak = computeTodayHeroStatus(appts, emptyList(), calAt(10, 15, 0))
        assertTrue(onBreak is com.example.ui.screens.TodayHeroStatus.Break)
        val breakState = onBreak as com.example.ui.screens.TodayHeroStatus.Break
        assertEquals(503L, breakState.nextAppointment.id)
        assertEquals(15, breakState.minutesUntil)

        // 4. GapOrUitval for >25 min gap (at 11:30 -> 60 min until Geschiedenis)
        val gap = computeTodayHeroStatus(appts, emptyList(), calAt(11, 30, 0))
        assertTrue(gap is com.example.ui.screens.TodayHeroStatus.GapOrUitval)
        val gapState = gap as com.example.ui.screens.TodayHeroStatus.GapOrUitval
        assertEquals(504L, gapState.nextActiveAppointment?.id)
        assertEquals(60, gapState.minutesUntilNext)

        // 5. WeekendOrEvening (at 19:00 -> no more lessons Monday, next Tuesday PW Biologie)
        val evening = computeTodayHeroStatus(appts, emptyList(), calAt(19, 0, 0))
        assertTrue(evening is com.example.ui.screens.TodayHeroStatus.WeekendOrEvening)
        val eveningState = evening as com.example.ui.screens.TodayHeroStatus.WeekendOrEvening
        assertEquals(505L, eveningState.nextActiveAppointment?.id)
        assertTrue(eveningState.countdownLabel.contains("Volgende les"))
        assertTrue(eveningState.upcomingTestsPreview.any { it.subject == "Biologie" })
    }

    // =========================================================================
    // 10. Jumbo Plus kaart Storage, Cropping & Home Widget Tests
    // =========================================================================

    @Test
    fun test_jumbo_card_config_persistence_round_trip() {
        val store = AppPreferencesStore(context)
        val initial = store.getJumboCardConfig()
        assertFalse(initial.hasCard)

        val saved = JumboCardConfig(
            hasCard = true,
            cropLeft = 0.10f,
            cropTop = 0.35f,
            cropRight = 0.90f,
            cropBottom = 0.65f,
            updatedAtMs = 1764000000000L,
            cardTitle = "Jumbo Plus Dirk"
        )
        store.saveJumboCardConfig(saved)

        val reloaded = store.getJumboCardConfig()
        assertTrue(reloaded.hasCard)
        assertEquals(0.10f, reloaded.cropLeft, 0.001f)
        assertEquals(0.35f, reloaded.cropTop, 0.001f)
        assertEquals(0.90f, reloaded.cropRight, 0.001f)
        assertEquals(0.65f, reloaded.cropBottom, 0.001f)
        assertEquals(1764000000000L, reloaded.updatedAtMs)
        assertEquals("Jumbo Plus Dirk", reloaded.cardTitle)
    }

    @Test
    fun test_jumbo_card_store_crop_widget_bitmap_and_delete() {
        JumboCardStore.deleteCard(context)

        val source = Bitmap.createBitmap(1000, 800, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(source)
        canvas.drawColor(Color.WHITE)
        val paint = android.graphics.Paint().apply { color = Color.BLACK }
        // Draw a high-contrast barcode-like band in the middle region
        canvas.drawRect(250f, 320f, 750f, 480f, paint)

        val origSaved = JumboCardStore.saveOriginalBitmap(context, source)
        assertTrue(origSaved.isSuccess)
        assertTrue(JumboCardStore.hasOriginalScreenshot(context))

        val cropResult = JumboCardStore.saveCropSelection(
            context = context,
            left = 0.25f,
            top = 0.40f,
            right = 0.75f,
            bottom = 0.60f,
            cardTitle = "Mijn Jumbo Pas"
        )
        assertTrue(cropResult.isSuccess)
        assertTrue(JumboCardStore.hasCroppedCode(context))

        val cropped = cropResult.getOrThrow()
        assertEquals(500, cropped.width)
        assertEquals(160, cropped.height)

        val persistedConfig = AppPreferencesStore(context).getJumboCardConfig()
        assertTrue(persistedConfig.hasCard)
        assertEquals("Mijn Jumbo Pas", persistedConfig.cardTitle)

        val widgetBmp = JumboCardStore.loadCroppedBitmapForWidget(context)
        assertNotNull(widgetBmp)
        assertEquals(Bitmap.Config.RGB_565, widgetBmp!!.config)
        assertTrue(widgetBmp.width <= 640)
        assertTrue(widgetBmp.height <= 340)

        JumboCardStore.deleteCard(context)
        assertFalse(JumboCardStore.hasOriginalScreenshot(context))
        assertFalse(JumboCardStore.hasCroppedCode(context))
        assertFalse(AppPreferencesStore(context).getJumboCardConfig().hasCard)
    }

    @Test
    fun test_jumbo_card_widget_update_all_themes() {
        val store = AppPreferencesStore(context)
        val bmp = Bitmap.createBitmap(400, 200, Bitmap.Config.ARGB_8888).apply {
            eraseColor(Color.WHITE)
        }
        JumboCardStore.saveOriginalBitmap(context, bmp)
        JumboCardStore.saveCropSelection(context, 0.1f, 0.2f, 0.9f, 0.8f, "Jumbo Plus kaart")

        AppThemeStyle.entries.forEach { style ->
            store.setAppThemeStyle(style)
            JumboCardWidgetProvider.updateAllWidgets(context)
        }

        JumboCardStore.deleteCard(context)
        JumboCardWidgetProvider.updateAllWidgets(context)
    }

    @Test
    fun test_jumbo_card_import_from_uri_succeeds() {
        JumboCardStore.deleteCard(context)
        val sampleFile = File(context.cacheDir, "test_jumbo_screenshot.png")
        val source = Bitmap.createBitmap(1080, 2400, Bitmap.Config.ARGB_8888).apply {
            eraseColor(Color.WHITE)
        }
        sampleFile.outputStream().use { fos ->
            source.compress(Bitmap.CompressFormat.PNG, 100, fos)
        }

        val result = JumboCardStore.importScreenshotFromUri(context, android.net.Uri.fromFile(sampleFile))
        assertTrue("Expected importScreenshotFromUri to succeed, got: ${result.exceptionOrNull()}", result.isSuccess)
        val imported = result.getOrThrow()
        assertTrue(imported.width > 0)
        assertTrue(imported.height > 0)
        assertTrue(imported.height <= 2048)
        assertTrue(JumboCardStore.hasOriginalScreenshot(context))

        sampleFile.delete()
        JumboCardStore.deleteCard(context)
    }

    // =========================================================================
    // 11. Toetsweek-modus, Grade Trend, Morning Notification & Lesson Notes Tests
    // =========================================================================

    @Test
    fun test_toetsweek_heatmap_grouping_and_3plus_overload_warning() {
        val todayIso = "2026-11-23" // Monday, Week 48
        val tests = listOf(
            // Week 48 (2 tests -> NOT overloaded)
            UpcomingTestEntry("t1", "Wiskunde", "PW", "2026-11-24", "Di 24 nov", "08:30", "Hfst 3", "Morgen", 1),
            UpcomingTestEntry("t2", "Engels", "SO", "2026-11-26", "Do 26 nov", "10:30", "Vocab", "Over 3 dagen", 3),
            // Week 49 (3 tests -> OVERLOADED! 2 on Tuesday, 1 on Friday)
            UpcomingTestEntry("t3", "Biologie", "PW", "2026-12-01", "Di 1 dec", "08:30", "Ecologie", "Over 8 dagen", 8),
            UpcomingTestEntry("t4", "Frans", "SO", "2026-12-01", "Di 1 dec", "11:20", "Grammaire", "Over 8 dagen", 8),
            UpcomingTestEntry("t5", "Geschiedenis", "MO", "2026-12-04", "Vr 4 dec", "09:20", "Koude Oorlog", "Over 11 dagen", 11)
        )

        val load = buildToetsweekScheduleLoad(tests, todayIsoOverride = todayIso)
        assertTrue(load.size >= 4)

        val week48 = load.first { it.weekKey == weekKeyForDateIso("2026-11-24") }
        assertEquals(2, week48.totalTests)
        assertEquals(2, week48.officialTests)
        assertFalse(week48.isOverloaded)
        assertEquals(1, week48.dayCounts[2]) // Tuesday
        assertEquals(1, week48.dayCounts[4]) // Thursday

        val week49 = load.first { it.weekKey == weekKeyForDateIso("2026-12-01") }
        assertEquals(3, week49.totalTests)
        assertEquals(3, week49.officialTests)
        assertTrue("Week with 3+ tests must trigger overload warning", week49.isOverloaded)
        assertEquals(2, week49.dayCounts[2]) // Tuesday has 2 tests
        assertEquals(1, week49.dayCounts[5]) // Friday has 1 test
    }

    @Test
    fun test_subject_grade_trend_chronological_delta_and_target_persistence() {
        // Test upward trend
        val upwardGrades = listOf(
            GradeItem("g2", "wi", "Wiskunde", 8.5, 2.0, "PW 2", "2026-11-10", 2, true),
            GradeItem("g1", "wi", "Wiskunde", 6.0, 1.0, "SO 1", "2026-10-05", 1, true)
        )
        val upTrend = computeSubjectGradeTrend(upwardGrades)
        assertEquals(2, upTrend.points.size)
        // Sorted chronologically: 6.0 first, then (6*1 + 8.5*2)/3 = 7.666 -> 7.7
        assertEquals(6.0, upTrend.points[0].cumulativeAverage, 0.01)
        assertEquals(7.7, upTrend.currentAverage, 0.05)
        assertEquals(1.7, upTrend.latestDelta ?: 0.0, 0.05)

        // Test downward trend
        val downwardGrades = listOf(
            GradeItem("d1", "ne", "Nederlands", 8.0, 2.0, "PW 1", "01-10-2026", 1, true),
            GradeItem("d2", "ne", "Nederlands", 5.0, 2.0, "PW 2", "15-11-2026", 2, true)
        )
        val downTrend = computeSubjectGradeTrend(downwardGrades)
        assertEquals(6.5, downTrend.currentAverage, 0.05)
        assertEquals(-1.5, downTrend.latestDelta ?: 0.0, 0.05)

        // Target grade persistence + backup roundtrip
        val store = AppPreferencesStore(context)
        store.setSubjectTargetGrade("wi", 7.8)
        store.setSubjectTargetGrade("ne", 6.4)
        assertEquals(7.8, store.getSubjectTargetGrades()["wi"] ?: 0.0, 0.01)
        assertEquals(6.4, store.getSubjectTargetGrades()["ne"] ?: 0.0, 0.01)

        val backup = store.exportChoicesBackupJson()
        assertTrue(backup.contains("subjectTargetGrades"))
        store.setSubjectTargetGrade("wi", 5.5)
        val restore = store.importChoicesBackupJson(backup)
        assertTrue(restore.isSuccess)
        assertEquals(7.8, store.getSubjectTargetGrades()["wi"] ?: 0.0, 0.01)
    }

    @Test
    fun test_morning_commute_notification_custom_lead_time_and_payload() {
        val store = AppPreferencesStore(context)
        // Default lead time is 60 min (1 hour)
        store.setMorningNotificationLeadMinutes(60)
        assertEquals(60, store.getMorningNotificationLeadMinutes())

        // Clamping checks
        store.setMorningNotificationLeadMinutes(5)
        assertEquals(15, store.getMorningNotificationLeadMinutes())
        store.setMorningNotificationLeadMinutes(90)
        assertEquals(90, store.getMorningNotificationLeadMinutes())

        val backup = store.exportChoicesBackupJson()
        assertTrue(backup.contains("morningNotificationLeadMinutes"))
        store.setMorningNotificationLeadMinutes(60)
        assertTrue(store.importChoicesBackupJson(backup).isSuccess)
        assertEquals(90, store.getMorningNotificationLeadMinutes())

        val todayIso = "2026-11-24"
        val firstActive = Appointment(
            id = 2L,
            title = "Wiskunde",
            subjectCode = "wi",
            subjectName = "Wiskunde",
            teacherName = "Bakker",
            teacherInitials = "BAK",
            classroom = "G041",
            periodIndex = 2,
            startTime = "09:20",
            endTime = "10:10",
            dayOfWeek = 2,
            dateIso = todayIso,
            isCanceled = false
        )
        val appts = listOf(
            Appointment(
                id = 1L,
                title = "Nederlands",
                subjectCode = "ne",
                subjectName = "Nederlands",
                teacherName = "Docent",
                teacherInitials = "DOC",
                classroom = "101",
                periodIndex = 1,
                startTime = "08:30",
                endTime = "09:20",
                dayOfWeek = 2,
                dateIso = todayIso,
                isCanceled = true
            ),
            firstActive
        )
        val busAdvice = SmartBusAdvice(
            busLine = "156",
            stopName = "Centrum",
            busDepartureTime = "08:47",
            leaveHomeTime = "08:40",
            firstActiveLesson = firstActive,
            commuteMode = CommuteModeType.BUS,
            delayMinutes = 2
        )
        val weather = WeatherInfo(
            cityName = "Schijndel",
            temperatureC = 11.4,
            minTempC = 7.0,
            maxTempC = 13.0,
            windKmh = 14.0,
            conditionDutch = "Licht bewolkt",
            weatherCode = 2,
            isDay = true,
            latitude = 51.6,
            longitude = 5.4
        )

        // First active lesson is 09:20 (560 min). With leadMinutes = 60, window is 08:20 (500)..09:30 (570).
        val tooEarly = UitvalNotificationHelper.computeMorningNotificationPayload(
            appointments = appts,
            busAdvice = busAdvice,
            weatherInfo = weather,
            leadMinutes = 60,
            nowMinutes = 7 * 60 + 50, // 07:50 -> outside window
            todayIso = todayIso
        )
        assertNull("Should not trigger before lead time window", tooEarly)

        val insideWindow = UitvalNotificationHelper.computeMorningNotificationPayload(
            appointments = appts,
            busAdvice = busAdvice,
            weatherInfo = weather,
            leadMinutes = 60,
            nowMinutes = 8 * 60 + 35, // 08:35 -> 45 min before 09:20
            todayIso = todayIso
        )
        assertNotNull("Should trigger 60 min before first active lesson", insideWindow)
        assertTrue(insideWindow!!.title.contains("Wiskunde"))
        assertTrue(insideWindow.title.contains("over 45 min"))
        assertTrue(insideWindow.title.contains("G041"))
        assertTrue(insideWindow.expandedText.contains("Uitval:"))
        assertTrue(insideWindow.expandedText.contains("11°C"))
        assertTrue(insideWindow.expandedText.contains("Lijn 156"))
        assertTrue(insideWindow.expandedText.contains("(+2m)"))
    }

    @Test
    fun test_lesson_notes_store_text_and_whiteboard_photo_tagging_and_delete() {
        LessonNotesStore.loadNotes(context).forEach {
            LessonNotesStore.deleteNote(context, it.id)
        }

        val mondayMath = Appointment(
            id = 801L,
            title = "Wiskunde B",
            subjectCode = "wiB",
            subjectName = "Wiskunde",
            teacherName = "Jansen",
            teacherInitials = "JAN",
            classroom = "B102",
            periodIndex = 2,
            startTime = "09:20",
            endTime = "10:10",
            dayOfWeek = 1,
            dateIso = "2026-11-23"
        )
        val wednesdayMath = mondayMath.copy(id = 802L, dayOfWeek = 3, dateIso = "2026-11-25")

        val textRes = LessonNotesStore.addTextNote(context, mondayMath, "Afgeleide van ln(x) = 1/x")
        assertTrue(textRes.isSuccess)
        val textNote = textRes.getOrThrow()
        assertEquals("wib", textNote.subjectCode)
        assertEquals("Wiskunde", textNote.subjectName)
        assertEquals("2026-11-23", textNote.dateIso)

        val wbBmp = Bitmap.createBitmap(800, 600, Bitmap.Config.ARGB_8888).apply {
            eraseColor(Color.WHITE)
        }
        val photoRes = LessonNotesStore.addBitmapPhotoNote(context, wednesdayMath, wbBmp, "Bordschema integraal")
        assertTrue(photoRes.isSuccess)
        val photoNote = photoRes.getOrThrow()
        assertNotNull(photoNote.photoFileName)
        assertTrue(LessonNotesStore.photoFile(context, photoNote.photoFileName!!).exists())

        val allLoaded = LessonNotesStore.loadNotes(context)
        assertEquals(2, allLoaded.size)
        // Both notes match Wiskunde across dates for pre-test revision
        assertTrue(allLoaded.all { LessonNotesStore.matchesSubject(it, "wib", "Wiskunde") })

        val loadedBmp = LessonNotesStore.loadPhotoBitmap(context, photoNote.photoFileName, maxWidth = 400, maxHeight = 400)
        assertNotNull(loadedBmp)
        assertTrue(loadedBmp!!.width <= 400)

        // Delete photo note and verify file cleanup
        val remaining = LessonNotesStore.deleteNote(context, photoNote.id)
        assertEquals(1, remaining.size)
        assertFalse(LessonNotesStore.photoFile(context, photoNote.photoFileName!!).exists())

        LessonNotesStore.deleteNote(context, textNote.id)
        assertTrue(LessonNotesStore.loadNotes(context).isEmpty())
    }

    @Test
    fun test_new_year_2027_popup_seen_once_and_web_sunset_notice() {
        val store = AppPreferencesStore(context)

        // Fresh install/update defaults to false so it pops up once
        assertFalse(store.hasSeenNewYear2027Popup())

        // After user dismisses, it stays marked seen across new store instances
        store.setNewYear2027PopupSeen(true)
        val reloaded = AppPreferencesStore(context)
        assertTrue(reloaded.hasSeenNewYear2027Popup())

        // Verify New Year 2027 & Agenda+ Web sunset copy
        assertEquals("Gelukkig Nieuwjaar!", context.getString(R.string.new_year_2027_title))
        assertTrue(context.getString(R.string.new_year_2027_message).contains("2027"))
        val sunsetTitle = context.getString(R.string.web_sunset_title)
        val sunsetBody = context.getString(R.string.web_sunset_body)
        assertTrue(sunsetTitle.contains("1 februari 2027"))
        assertTrue(sunsetBody.contains("Agenda+ voor Windows"))
        assertTrue(sunsetBody.contains("scannen"))
    }
}
