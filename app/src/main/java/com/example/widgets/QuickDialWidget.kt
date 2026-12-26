package com.example.widgets

import android.content.Context
import androidx.compose.runtime.Composable
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.glance.GlanceId
import androidx.glance.GlanceModifier
import androidx.glance.GlanceTheme
import androidx.glance.action.actionParametersOf
import androidx.glance.action.clickable
import androidx.glance.appwidget.GlanceAppWidget
import androidx.glance.appwidget.GlanceAppWidgetReceiver
import androidx.glance.appwidget.action.actionRunCallback
import androidx.glance.appwidget.cornerRadius
import androidx.glance.appwidget.provideContent
import androidx.glance.background
import androidx.glance.layout.Alignment
import androidx.glance.layout.Box
import androidx.glance.layout.Column
import androidx.glance.layout.Row
import androidx.glance.layout.Spacer
import androidx.glance.layout.fillMaxSize
import androidx.glance.layout.fillMaxWidth
import androidx.glance.layout.height
import androidx.glance.layout.padding
import androidx.glance.layout.width
import androidx.glance.text.FontWeight
import androidx.glance.text.Text
import androidx.glance.text.TextStyle
import com.example.data.system.DialerSystemRepository

class QuickDialWidget : GlanceAppWidget() {
  override suspend fun provideGlance(context: Context, id: GlanceId) {
    val data = WidgetDataLoader.loadQuickDialData(context)
    provideContent {
      GlanceTheme {
        QuickDialWidgetContent(data = data)
      }
    }
  }
}

@Composable
private fun QuickDialWidgetContent(data: WidgetQuickDialData) {
  Column(
    modifier =
      GlanceModifier.fillMaxSize()
        .background(GlanceTheme.colors.widgetBackground)
        .cornerRadius(20.dp)
        .padding(12.dp),
    verticalAlignment = Alignment.CenterVertically,
  ) {
    Text(
      text = "A-Dailer Quick Dial",
      style =
        TextStyle(
          color = GlanceTheme.colors.primary,
          fontSize = 14.sp,
          fontWeight = FontWeight.Bold,
        ),
    )
    Spacer(GlanceModifier.height(8.dp))

    Row(modifier = GlanceModifier.fillMaxWidth().defaultWeight()) {
      Box(
        modifier =
          GlanceModifier.defaultWeight()
            .fillMaxSize()
            .background(GlanceTheme.colors.primary)
            .cornerRadius(14.dp)
            .clickable(
              actionRunCallback<WidgetNavigateActionCallback>(
                actionParametersOf(
                  WidgetKeys.PARAM_ACTION_ROUTE to DialerSystemRepository.ACTION_OPEN_KEYPAD_FROM_WIDGET
                )
              )
            )
            .padding(8.dp),
        contentAlignment = Alignment.Center,
      ) {
        Text(
          text = "Open Keypad",
          style =
            TextStyle(
              color = GlanceTheme.colors.onPrimary,
              fontSize = 13.sp,
              fontWeight = FontWeight.Bold,
            ),
        )
      }
      Spacer(GlanceModifier.width(8.dp))
      val topNum = data.latestContactNumber
      val topName = data.latestContactName
      Box(
        modifier =
          GlanceModifier.defaultWeight()
            .fillMaxSize()
            .background(GlanceTheme.colors.primaryContainer)
            .cornerRadius(14.dp)
            .clickable(
              if (!topNum.isNullOrBlank()) {
                actionRunCallback<WidgetCallActionCallback>(
                  actionParametersOf(
                    WidgetKeys.PARAM_PHONE_NUMBER to topNum,
                    WidgetKeys.PARAM_DISPLAY_NAME to (topName ?: topNum),
                  )
                )
              } else {
                actionRunCallback<WidgetNavigateActionCallback>(
                  actionParametersOf(
                    WidgetKeys.PARAM_ACTION_ROUTE to DialerSystemRepository.ACTION_OPEN_REMINDERS
                  )
                )
              }
            )
            .padding(8.dp),
        contentAlignment = Alignment.Center,
      ) {
        Column(horizontalAlignment = Alignment.CenterHorizontally) {
          Text(
            text = if (!topName.isNullOrBlank()) "Call $topName" else "Reminders",
            style =
              TextStyle(
                color = GlanceTheme.colors.onPrimaryContainer,
                fontSize = 12.sp,
                fontWeight = FontWeight.Bold,
              ),
            maxLines = 1,
          )
        }
      }
    }
  }
}

class QuickDialWidgetReceiver : GlanceAppWidgetReceiver() {
  override val glanceAppWidget: GlanceAppWidget = QuickDialWidget()
}
