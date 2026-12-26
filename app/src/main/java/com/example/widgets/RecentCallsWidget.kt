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
import androidx.glance.appwidget.lazy.LazyColumn
import androidx.glance.appwidget.lazy.items
import androidx.glance.appwidget.provideContent
import androidx.glance.background
import androidx.glance.layout.Alignment
import androidx.glance.layout.Box
import androidx.glance.layout.Column
import androidx.glance.layout.Row
import androidx.glance.layout.Spacer
import androidx.glance.layout.fillMaxSize
import androidx.glance.layout.fillMaxWidth
import androidx.glance.layout.padding
import androidx.glance.text.FontWeight
import androidx.glance.text.Text
import androidx.glance.text.TextStyle
import com.example.data.system.DialerSystemRepository

class RecentCallsWidget : GlanceAppWidget() {
  override suspend fun provideGlance(context: Context, id: GlanceId) {
    val (hasLogPerm, _, recents) = WidgetDataLoader.loadRecentCallsForWidget(context)
    provideContent {
      GlanceTheme {
        RecentCallsWidgetContent(hasLogPerm = hasLogPerm, recents = recents)
      }
    }
  }
}

@Composable
private fun RecentCallsWidgetContent(
  hasLogPerm: Boolean,
  recents: List<WidgetRecentRow>,
) {
  Column(
    modifier =
      GlanceModifier.fillMaxSize()
        .background(GlanceTheme.colors.widgetBackground)
        .cornerRadius(20.dp)
        .padding(12.dp)
  ) {
    Text(
      text = "Recent Calls",
      style =
        TextStyle(
          color = GlanceTheme.colors.primary,
          fontSize = 15.sp,
          fontWeight = FontWeight.Bold,
        ),
      modifier = GlanceModifier.padding(bottom = 8.dp),
    )

    if (!hasLogPerm) {
      Box(
        modifier =
          GlanceModifier.fillMaxSize()
            .background(GlanceTheme.colors.surfaceVariant)
            .cornerRadius(14.dp)
            .clickable(
              actionRunCallback<WidgetNavigateActionCallback>(
                actionParametersOf(
                  WidgetKeys.PARAM_ACTION_ROUTE to DialerSystemRepository.ACTION_OPEN_KEYPAD_FROM_WIDGET
                )
              )
            )
            .padding(12.dp),
        contentAlignment = Alignment.Center,
      ) {
        Text(
          text = "Open A-Dailer to grant Call History permission.",
          style = TextStyle(color = GlanceTheme.colors.onSurfaceVariant, fontSize = 12.sp),
        )
      }
    } else if (recents.isEmpty()) {
      Box(
        modifier = GlanceModifier.fillMaxSize(),
        contentAlignment = Alignment.Center,
      ) {
        Text(
          text = "No recent calls yet.",
          style = TextStyle(color = GlanceTheme.colors.onSurfaceVariant, fontSize = 13.sp),
        )
      }
    } else {
      LazyColumn(modifier = GlanceModifier.fillMaxSize()) {
        items(recents) { item ->
          Column(modifier = GlanceModifier.fillMaxWidth().padding(bottom = 6.dp)) {
            Row(
              modifier =
                GlanceModifier.fillMaxWidth()
                  .background(GlanceTheme.colors.surface)
                  .cornerRadius(14.dp)
                  .clickable(
                    if (item.phoneNumber.isNotBlank()) {
                      actionRunCallback<WidgetCallActionCallback>(
                        actionParametersOf(
                          WidgetKeys.PARAM_PHONE_NUMBER to item.phoneNumber,
                          WidgetKeys.PARAM_DISPLAY_NAME to item.displayName,
                        )
                      )
                    } else {
                      actionRunCallback<WidgetNavigateActionCallback>(
                        actionParametersOf(
                          WidgetKeys.PARAM_ACTION_ROUTE to DialerSystemRepository.ACTION_OPEN_KEYPAD_FROM_WIDGET
                        )
                      )
                    }
                  )
                  .padding(horizontal = 10.dp, vertical = 8.dp),
              verticalAlignment = Alignment.CenterVertically,
            ) {
              Column(modifier = GlanceModifier.defaultWeight()) {
                Text(
                  text = item.displayName,
                  style =
                    TextStyle(
                      color =
                        if (item.isMissed) GlanceTheme.colors.error
                        else GlanceTheme.colors.onSurface,
                      fontSize = 14.sp,
                      fontWeight = FontWeight.Medium,
                    ),
                  maxLines = 1,
                )
                Text(
                  text = "${item.typeLabel} • ${item.timeLabel}",
                  style = TextStyle(color = GlanceTheme.colors.onSurfaceVariant, fontSize = 11.sp),
                  maxLines = 1,
                )
              }
              if (item.phoneNumber.isNotBlank()) {
                Text(
                  text = "Call",
                  style =
                    TextStyle(
                      color = GlanceTheme.colors.primary,
                      fontSize = 12.sp,
                      fontWeight = FontWeight.Bold,
                    ),
                )
              }
            }
          }
        }
      }
    }
  }
}

class RecentCallsWidgetReceiver : GlanceAppWidgetReceiver() {
  override val glanceAppWidget: GlanceAppWidget = RecentCallsWidget()
}
