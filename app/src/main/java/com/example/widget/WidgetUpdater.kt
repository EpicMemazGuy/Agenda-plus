package com.example.widget

import android.content.Context

object WidgetUpdater {
    const val EXTRA_OPEN_TAB = "extra_open_tab"
    const val EXTRA_OPEN_MEER_SECTION = "extra_open_meer_section"

    fun updateAllWidgets(context: Context) {
        NextLessonWidgetProvider.updateAllWidgets(context)
        GradesWidgetProvider.updateAllWidgets(context)
        HomeworkWidgetProvider.updateAllWidgets(context)
        RoosterBusWidgetProvider.updateAllWidgets(context)
        JumboCardWidgetProvider.updateAllWidgets(context)
    }
}
