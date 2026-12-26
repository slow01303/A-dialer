package com.example.widgets

import android.content.Context
import androidx.compose.runtime.Composable
import androidx.compose.ui.unit.DpSize
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.glance.GlanceId
import androidx.glance.GlanceModifier
import androidx.glance.GlanceTheme
import androidx.glance.LocalSize
import androidx.glance.action.actionParametersOf
import androidx.glance.action.clickable
import androidx.glance.appwidget.GlanceAppWidget
import androidx.glance.appwidget.GlanceAppWidgetReceiver
import androidx.glance.appwidget.SizeMode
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

class SpeedDialWidget : GlanceAppWidget() {

  companion object {
    private val COMPACT = DpSize(180.dp, 120.dp)
    private val EXPANDED = DpSize(260.dp, 220.dp)
  }

  override val sizeMode = SizeMode.Responsive(setOf(COMPACT, EXPANDED))

  override suspend fun provideGlance(context: Context, id: GlanceId) {
    val cells = WidgetDataLoader.loadSpeedDialsForWidget(context)
    provideContent {
      GlanceTheme {
        val size = LocalSize.current
        val showAllNine = size.height >= 190.dp
        SpeedDialWidgetContent(cells = cells, showAllNine = showAllNine)
      }
    }
  }
}

@Composable
private fun SpeedDialWidgetContent(
  cells: List<WidgetSpeedDialCell>,
  showAllNine: Boolean,
) {
  val rows = if (showAllNine) cells.chunked(3) else cells.take(6).chunked(3)
  Column(
    modifier =
      GlanceModifier.fillMaxSize()
        .background(GlanceTheme.colors.widgetBackground)
        .cornerRadius(20.dp)
        .padding(10.dp)
  ) {
    Text(
      text = "Speed Dial 1–9",
      style =
        TextStyle(
          color = GlanceTheme.colors.primary,
          fontSize = 14.sp,
          fontWeight = FontWeight.Bold,
        ),
      modifier = GlanceModifier.padding(bottom = 6.dp),
    )

    rows.forEach { rowCells ->
      Row(
        modifier = GlanceModifier.fillMaxWidth().defaultWeight().padding(bottom = 5.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
      ) {
        rowCells.forEachIndexed { idx, cell ->
          val assigned = cell.phoneNumber.isNotBlank()
          Box(
            modifier =
              GlanceModifier.defaultWeight()
                .fillMaxSize()
                .background(
                  if (assigned) GlanceTheme.colors.surface
                  else GlanceTheme.colors.surfaceVariant
                )
                .cornerRadius(12.dp)
                .clickable(
                  actionRunCallback<WidgetCallActionCallback>(
                    actionParametersOf(
                      WidgetKeys.PARAM_PHONE_NUMBER to cell.phoneNumber,
                      WidgetKeys.PARAM_DISPLAY_NAME to cell.displayName,
                    )
                  )
                )
                .padding(4.dp),
            contentAlignment = Alignment.Center,
          ) {
            Column(horizontalAlignment = Alignment.CenterHorizontally) {
              Text(
                text = "${cell.slot}",
                style =
                  TextStyle(
                    color = GlanceTheme.colors.primary,
                    fontSize = 15.sp,
                    fontWeight = FontWeight.Bold,
                  ),
              )
              Spacer(GlanceModifier.height(2.dp))
              Text(
                text = cell.displayName,
                style =
                  TextStyle(
                    color =
                      if (assigned) GlanceTheme.colors.onSurface
                      else GlanceTheme.colors.onSurfaceVariant,
                    fontSize = 10.sp,
                  ),
                maxLines = 1,
              )
            }
          }
          if (idx < rowCells.lastIndex) {
            Spacer(GlanceModifier.width(5.dp))
          }
        }
      }
    }
  }
}

class SpeedDialWidgetReceiver : GlanceAppWidgetReceiver() {
  override val glanceAppWidget: GlanceAppWidget = SpeedDialWidget()
}
