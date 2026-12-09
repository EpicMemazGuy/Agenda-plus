package com.example.widget

import android.app.PendingIntent
import android.appwidget.AppWidgetManager
import android.appwidget.AppWidgetProvider
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.view.View
import android.widget.RemoteViews
import com.example.MainActivity
import com.example.R
import com.example.data.AppPreferencesStore
import com.example.data.JumboCardStore
import com.example.model.AppThemeStyle
import com.example.model.AxolaTypographyStyle
import java.util.Locale

class JumboCardWidgetProvider : AppWidgetProvider() {

    override fun onUpdate(
        context: Context,
        appWidgetManager: AppWidgetManager,
        appWidgetIds: IntArray
    ) {
        for (appWidgetId in appWidgetIds) {
            updateSingleWidget(context, appWidgetManager, appWidgetId)
        }
    }

    override fun onReceive(context: Context, intent: Intent) {
        super.onReceive(context, intent)
        if (intent.action == ACTION_REFRESH || intent.action == AppWidgetManager.ACTION_APPWIDGET_UPDATE) {
            updateAllWidgets(context)
        }
    }

    companion object {
        const val ACTION_REFRESH = "com.example.widget.ACTION_REFRESH_JUMBO_CARD"

        fun updateAllWidgets(context: Context) {
            val manager = AppWidgetManager.getInstance(context)
            val componentName = ComponentName(context, JumboCardWidgetProvider::class.java)
            val ids = manager.getAppWidgetIds(componentName)
            for (id in ids) {
                updateSingleWidget(context, manager, id)
            }
        }

        private fun updateSingleWidget(
            context: Context,
            appWidgetManager: AppWidgetManager,
            appWidgetId: Int
        ) {
            val store = AppPreferencesStore(context)
            val themeStyle = store.getAppThemeStyle()
            val metroAccent = store.getMetroAccent()
            val axolaTheme = store.getAxolaCustomTheme()
            val isAxola = themeStyle == AppThemeStyle.AXOLA_CUSTOM
            val isNothing = themeStyle == AppThemeStyle.NOTHING_OS ||
                (isAxola && axolaTheme.typographyStyle == AxolaTypographyStyle.NOTHING_DOT_MATRIX && axolaTheme.backgroundStyle.isDark)
            val isMetro = themeStyle == AppThemeStyle.WINDOWS_PHONE ||
                (isAxola && axolaTheme.cornerRadiusDp <= 4)

            val layoutId = when (themeStyle) {
                AppThemeStyle.NOTHING_OS -> R.layout.widget_jumbo_card_nothing
                AppThemeStyle.ONE_UI -> R.layout.widget_jumbo_card_oneui
                AppThemeStyle.WINDOWS_PHONE -> R.layout.widget_jumbo_card_metro
                AppThemeStyle.IOS_LIQUID_GLASS -> R.layout.widget_jumbo_card_ios
                AppThemeStyle.AXOLA_CUSTOM -> when {
                    isMetro -> R.layout.widget_jumbo_card_metro
                    isNothing -> R.layout.widget_jumbo_card_nothing
                    else -> R.layout.widget_jumbo_card
                }
                AppThemeStyle.STANDARD -> R.layout.widget_jumbo_card
            }

            val views = RemoteViews(context.packageName, layoutId)
            val cardConfig = store.getJumboCardConfig()
            val croppedBitmap = if (cardConfig.hasCard) {
                JumboCardStore.loadCroppedBitmapForWidget(context)
            } else {
                null
            }

            val launchIntent = Intent(context, MainActivity::class.java).apply {
                flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP
                putExtra(WidgetUpdater.EXTRA_OPEN_TAB, "MEER")
                putExtra(WidgetUpdater.EXTRA_OPEN_MEER_SECTION, "JUMBO_KAART")
            }
            val launchPendingIntent = PendingIntent.getActivity(
                context,
                401,
                launchIntent,
                PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
            )
            views.setOnClickPendingIntent(R.id.widget_jumbo_root, launchPendingIntent)

            val refreshIntent = Intent(context, JumboCardWidgetProvider::class.java).apply {
                action = ACTION_REFRESH
            }
            val refreshPendingIntent = PendingIntent.getBroadcast(
                context,
                402,
                refreshIntent,
                PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
            )
            views.setOnClickPendingIntent(R.id.widget_jumbo_refresh_btn, refreshPendingIntent)

            if (isMetro) {
                views.setInt(R.id.widget_jumbo_badge, "setBackgroundColor", metroAccent.colorHex.toInt())
            }

            val subtitleText = when {
                isNothing -> cardConfig.cardTitle.uppercase(Locale("nl", "NL"))
                isMetro -> cardConfig.cardTitle.lowercase(Locale("nl", "NL"))
                else -> cardConfig.cardTitle
            }
            views.setTextViewText(R.id.widget_jumbo_subtitle, subtitleText)

            if (croppedBitmap != null) {
                views.setViewVisibility(R.id.widget_jumbo_scan_container, View.VISIBLE)
                views.setViewVisibility(R.id.widget_jumbo_empty_container, View.GONE)
                views.setImageViewBitmap(R.id.widget_jumbo_barcode_img, croppedBitmap)
            } else {
                views.setViewVisibility(R.id.widget_jumbo_scan_container, View.GONE)
                views.setViewVisibility(R.id.widget_jumbo_empty_container, View.VISIBLE)
            }

            appWidgetManager.updateAppWidget(appWidgetId, views)
        }
    }
}
