package com.example.widgets

import android.content.Context
import androidx.compose.runtime.Composable
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.glance.GlanceId
import androidx.glance.GlanceModifier
import androidx.glance.GlanceTheme
import androidx.glance.Image
import androidx.glance.ImageProvider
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
import androidx.glance.layout.height
import androidx.glance.layout.padding
import androidx.glance.layout.size
import androidx.glance.layout.width
import androidx.glance.text.FontWeight
import androidx.glance.text.Text
import androidx.glance.text.TextStyle
import com.example.data.system.DialerSystemRepository

class FavoritesWidget : GlanceAppWidget() {
  override suspend fun provideGlance(context: Context, id: GlanceId) {
    val (hasCallPerm, favorites) = WidgetDataLoader.loadFavoritesForWidget(context)
    provideContent {
      GlanceTheme {
        FavoritesWidgetContent(hasCallPerm = hasCallPerm, favorites = favorites)
      }
    }
  }
}

@Composable
private fun FavoritesWidgetContent(
  hasCallPerm: Boolean,
  favorites: List<WidgetFavoriteRow>,
) {
  Column(
    modifier =
      GlanceModifier.fillMaxSize()
        .background(GlanceTheme.colors.widgetBackground)
        .cornerRadius(20.dp)
        .padding(12.dp)
  ) {
    Row(
      modifier = GlanceModifier.fillMaxWidth().padding(bottom = 8.dp),
      verticalAlignment = Alignment.CenterVertically,
    ) {
      Text(
        text = "A-Dailer Favorites",
        style =
          TextStyle(
            color = GlanceTheme.colors.primary,
            fontSize = 15.sp,
            fontWeight = FontWeight.Bold,
          ),
        modifier = GlanceModifier.defaultWeight(),
      )
      Text(
        text = if (hasCallPerm) "Tap to Call" else "Tap to Open",
        style = TextStyle(color = GlanceTheme.colors.onSurfaceVariant, fontSize = 11.sp),
      )
    }

    if (favorites.isEmpty()) {
      Box(
        modifier =
          GlanceModifier.fillMaxSize()
            .background(GlanceTheme.colors.surfaceVariant)
            .cornerRadius(14.dp)
            .clickable(
              actionRunCallback<WidgetNavigateActionCallback>(
                actionParametersOf(WidgetKeys.PARAM_ACTION_ROUTE to DialerSystemRepository.ACTION_OPEN_KEYPAD_FROM_WIDGET)
              )
            )
            .padding(12.dp),
        contentAlignment = Alignment.Center,
      ) {
        Text(
          text = "No favorites pinned yet. Open A-Dailer to add favorites.",
          style = TextStyle(color = GlanceTheme.colors.onSurfaceVariant, fontSize = 13.sp),
        )
      }
    } else {
      LazyColumn(modifier = GlanceModifier.fillMaxSize()) {
        items(favorites) { fav ->
          Column(modifier = GlanceModifier.fillMaxWidth().padding(bottom = 6.dp)) {
            Row(
              modifier =
                GlanceModifier.fillMaxWidth()
                  .background(GlanceTheme.colors.surface)
                  .cornerRadius(14.dp)
                  .clickable(
                    actionRunCallback<WidgetCallActionCallback>(
                      actionParametersOf(
                        WidgetKeys.PARAM_PHONE_NUMBER to fav.phoneNumber,
                        WidgetKeys.PARAM_DISPLAY_NAME to fav.displayName,
                      )
                    )
                  )
                  .padding(horizontal = 10.dp, vertical = 8.dp),
              verticalAlignment = Alignment.CenterVertically,
            ) {
              if (fav.avatarBitmap != null) {
                Image(
                  provider = ImageProvider(fav.avatarBitmap),
                  contentDescription = fav.displayName,
                  modifier = GlanceModifier.size(34.dp).cornerRadius(17.dp),
                )
              } else {
                Box(
                  modifier =
                    GlanceModifier.size(34.dp)
                      .background(GlanceTheme.colors.primaryContainer)
                      .cornerRadius(17.dp),
                  contentAlignment = Alignment.Center,
                ) {
                  Text(
                    text = fav.displayName.firstOrNull()?.uppercase() ?: "?",
                    style =
                      TextStyle(
                        color = GlanceTheme.colors.onPrimaryContainer,
                        fontSize = 14.sp,
                        fontWeight = FontWeight.Bold,
                      ),
                  )
                }
              }
              Spacer(GlanceModifier.width(10.dp))
              Column(modifier = GlanceModifier.defaultWeight()) {
                Text(
                  text = fav.displayName,
                  style =
                    TextStyle(
                      color = GlanceTheme.colors.onSurface,
                      fontSize = 14.sp,
                      fontWeight = FontWeight.Medium,
                    ),
                  maxLines = 1,
                )
                Text(
                  text = fav.formattedNumber,
                  style = TextStyle(color = GlanceTheme.colors.onSurfaceVariant, fontSize = 11.sp),
                  maxLines = 1,
                )
              }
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

class FavoritesWidgetReceiver : GlanceAppWidgetReceiver() {
  override val glanceAppWidget: GlanceAppWidget = FavoritesWidget()
}
