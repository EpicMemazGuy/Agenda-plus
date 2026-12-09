package com.example.automation

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import com.example.data.AppPreferencesStore
import com.example.model.CommuteModeType
import com.example.notifications.SmartBusPlanner
import com.example.notifications.UitvalNotificationHelper

class LessonDndReceiver : BroadcastReceiver() {

    override fun onReceive(context: Context, intent: Intent?) {
        val action = intent?.action ?: return
        val appCtx = context.applicationContext
        when (action) {
            LessonDndScheduler.ACTION_START_LESSON_SILENT,
            LessonDndScheduler.ACTION_END_LESSON_SILENT -> {
                LessonDndScheduler.rescheduleFromPrefs(appCtx)
            }
            UitvalNotificationHelper.ACTION_REFRESH_MORNING_NOTIF -> {
                refreshMorningNotification(appCtx)
            }
            Intent.ACTION_BOOT_COMPLETED,
            Intent.ACTION_TIME_CHANGED,
            Intent.ACTION_TIMEZONE_CHANGED -> {
                LessonDndScheduler.rescheduleFromPrefs(appCtx)
                refreshMorningNotification(appCtx)
            }
        }
    }

    private fun refreshMorningNotification(context: Context) {
        val store = AppPreferencesStore(context)
        val appointments = store.loadAppointments()
        val modes = store.getCommuteModes()
        val activeId = store.getActiveCommuteModeId()
        val activeMode = modes.firstOrNull { it.id == activeId } ?: modes.firstOrNull()
        val busLine = if (activeMode?.type == CommuteModeType.BUS && activeMode.busLine.isNotBlank()) {
            activeMode.busLine
        } else {
            store.getSavedBusLine()
        }
        val weather = store.loadWeatherInfoCache()
        val advice = SmartBusPlanner.computeAdvice(
            todayAppointments = appointments,
            previousAppointments = appointments,
            busTrackingState = null,
            walkMinutes = store.getBusWalkMinutes(),
            arrivalBufferMinutes = store.getBusArrivalBufferMinutes(),
            savedBusLine = busLine,
            activeCommuteMode = activeMode,
            weatherInfo = weather
        )
        UitvalNotificationHelper.postOrUpdateMorningOngoingNotification(
            context = context,
            appointments = appointments,
            busAdvice = advice,
            weatherInfo = weather
        )
        UitvalNotificationHelper.rescheduleMorningNotificationAlarms(context, appointments)
    }
}
