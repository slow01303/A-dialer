package com.example.ui.components

import android.graphics.Bitmap
import android.net.Uri
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.detectTransformGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.RotateRight
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.ZoomIn
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Slider
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathFillType
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.withTransform
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import com.example.domain.model.ContactItem
import com.example.util.ImageCropUtils
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

@Composable
fun ProfilePhotoCropDialog(
  contact: ContactItem,
  imageUri: Uri,
  onDismiss: () -> Unit,
  onCroppedUriReady: (Uri) -> Unit,
) {
  val context = LocalContext.current
  val scope = rememberCoroutineScope()
  val density = LocalDensity.current

  var loadedBitmap by remember(imageUri) { mutableStateOf<Bitmap?>(null) }
  var isLoading by remember(imageUri) { mutableStateOf(true) }
  var loadError by remember(imageUri) { mutableStateOf(false) }
  var isSaving by remember { mutableStateOf(false) }

  var zoom by remember(imageUri) { mutableFloatStateOf(1f) }
  var offsetX by remember(imageUri) { mutableFloatStateOf(0f) }
  var offsetY by remember(imageUri) { mutableFloatStateOf(0f) }
  var rotationDegrees by remember(imageUri) { mutableIntStateOf(0) }
  var cropDiameterPx by remember(imageUri) { mutableFloatStateOf(0f) }

  val animatedRotation by
    animateFloatAsState(
      targetValue = rotationDegrees.toFloat(),
      animationSpec = spring(stiffness = Spring.StiffnessMediumLow),
      label = "cropRotation",
    )

  LaunchedEffect(imageUri) {
    isLoading = true
    loadError = false
    val bmp = ImageCropUtils.loadSampledBitmap(context, imageUri, maxDimension = 1600)
    loadedBitmap = bmp
    isLoading = false
    loadError = bmp == null
  }

  DisposableEffect(imageUri) {
    onDispose {
      loadedBitmap?.let { bmp ->
        if (!bmp.isRecycled) bmp.recycle()
      }
      loadedBitmap = null
    }
  }

  Dialog(
    onDismissRequest = { if (!isSaving) onDismiss() },
    properties = DialogProperties(usePlatformDefaultWidth = false),
  ) {
    Surface(
      shape = RoundedCornerShape(26.dp),
      color = MaterialTheme.colorScheme.surface,
      tonalElevation = 4.dp,
      modifier =
        Modifier.fillMaxWidth()
          .padding(horizontal = 16.dp, vertical = 12.dp)
          .widthIn(max = 500.dp)
          .testTag("profile_photo_crop_dialog"),
    ) {
      Column(
        modifier =
          Modifier.fillMaxWidth()
            .verticalScroll(rememberScrollState())
            .padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
      ) {
        Row(
          modifier = Modifier.fillMaxWidth(),
          verticalAlignment = Alignment.CenterVertically,
          horizontalArrangement = Arrangement.SpaceBetween,
        ) {
          Column(modifier = Modifier.weight(1f)) {
            Text(
              text = "Crop Profile Photo",
              style = MaterialTheme.typography.titleLarge,
              fontWeight = FontWeight.SemiBold,
            )
            Text(
              text = contact.displayName,
              style = MaterialTheme.typography.bodyMedium,
              color = MaterialTheme.colorScheme.onSurfaceVariant,
              maxLines = 1,
              overflow = TextOverflow.Ellipsis,
            )
          }
          IconButton(
            onClick = { if (!isSaving) onDismiss() },
            modifier = Modifier.size(48.dp).testTag("crop_photo_close_button"),
          ) {
            Icon(Icons.Rounded.Close, contentDescription = "Cancel photo crop")
          }
        }

        BoxWithConstraints(
          modifier =
            Modifier.fillMaxWidth()
              .aspectRatio(1f)
              .clip(RoundedCornerShape(20.dp))
              .background(Color(0xFF101318))
              .clipToBounds()
              .testTag("crop_photo_viewport"),
          contentAlignment = Alignment.Center,
        ) {
          val canvasWidthPx = with(density) { maxWidth.toPx() }
          val currentDiameterPx = (canvasWidthPx * 0.86f).coerceAtLeast(1f)
          LaunchedEffect(currentDiameterPx) { cropDiameterPx = currentDiameterPx }

          val bmp = loadedBitmap
          when {
            isLoading -> {
              CircularProgressIndicator(color = Color.White)
            }
            loadError || bmp == null -> {
              Column(
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(8.dp),
                modifier = Modifier.padding(20.dp),
              ) {
                Text(
                  text = "Could not load selected image.",
                  color = Color.White,
                  style = MaterialTheme.typography.bodyLarge,
                )
                TextButton(onClick = onDismiss) {
                  Text("Close", color = MaterialTheme.colorScheme.primaryContainer)
                }
              }
            }
            else -> {
              val imageBitmap = remember(bmp) { bmp.asImageBitmap() }
              val gestureModifier =
                Modifier.fillMaxSize().pointerInput(bmp, rotationDegrees, currentDiameterPx) {
                  detectTransformGestures { _, pan, gestureZoom, _ ->
                    val nextZoom = (zoom * gestureZoom).coerceIn(1f, 5f)
                    val bounds =
                      ImageCropUtils.computeCropBounds(
                        bitmapWidth = bmp.width,
                        bitmapHeight = bmp.height,
                        rotationDegrees = rotationDegrees,
                        cropDiameterPx = currentDiameterPx,
                        zoom = nextZoom,
                      )
                    zoom = nextZoom
                    offsetX = (offsetX + pan.x).coerceIn(-bounds.maxOffsetX, bounds.maxOffsetX)
                    offsetY = (offsetY + pan.y).coerceIn(-bounds.maxOffsetY, bounds.maxOffsetY)
                  }
                }

              Canvas(modifier = gestureModifier) {
                val bounds =
                  ImageCropUtils.computeCropBounds(
                    bitmapWidth = bmp.width,
                    bitmapHeight = bmp.height,
                    rotationDegrees = rotationDegrees,
                    cropDiameterPx = currentDiameterPx,
                    zoom = zoom,
                  )
                val clampedX = offsetX.coerceIn(-bounds.maxOffsetX, bounds.maxOffsetX)
                val clampedY = offsetY.coerceIn(-bounds.maxOffsetY, bounds.maxOffsetY)
                val cx = size.width / 2f
                val cy = size.height / 2f

                withTransform({
                  translate(left = cx + clampedX, top = cy + clampedY)
                  scale(scaleX = bounds.totalScale, scaleY = bounds.totalScale, pivot = Offset.Zero)
                  rotate(degrees = animatedRotation, pivot = Offset.Zero)
                }) {
                  drawImage(
                    image = imageBitmap,
                    dstOffset = IntOffset(-bmp.width / 2, -bmp.height / 2),
                    dstSize = IntSize(bmp.width, bmp.height),
                  )
                }

                // Dim outside the circular avatar crop region
                val radius = currentDiameterPx / 2f
                val overlayPath =
                  Path().apply {
                    fillType = PathFillType.EvenOdd
                    addRect(Rect(0f, 0f, size.width, size.height))
                    addOval(Rect(cx - radius, cy - radius, cx + radius, cy + radius))
                  }
                drawPath(path = overlayPath, color = Color.Black.copy(alpha = 0.56f))

                drawCircle(
                  color = Color.White.copy(alpha = 0.92f),
                  radius = radius,
                  center = Offset(cx, cy),
                  style = Stroke(width = 2.dp.toPx()),
                )
              }
            }
          }
        }

        if (loadedBitmap != null && !isLoading) {
          Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp),
          ) {
            Icon(
              imageVector = Icons.Rounded.ZoomIn,
              contentDescription = "Zoom",
              tint = MaterialTheme.colorScheme.onSurfaceVariant,
              modifier = Modifier.size(20.dp),
            )
            Slider(
              value = zoom,
              onValueChange = { nextZoom ->
                val bmp = loadedBitmap ?: return@Slider
                val clampedZoom = nextZoom.coerceIn(1f, 5f)
                val bounds =
                  ImageCropUtils.computeCropBounds(
                    bitmapWidth = bmp.width,
                    bitmapHeight = bmp.height,
                    rotationDegrees = rotationDegrees,
                    cropDiameterPx = cropDiameterPx,
                    zoom = clampedZoom,
                  )
                zoom = clampedZoom
                offsetX = offsetX.coerceIn(-bounds.maxOffsetX, bounds.maxOffsetX)
                offsetY = offsetY.coerceIn(-bounds.maxOffsetY, bounds.maxOffsetY)
              },
              valueRange = 1f..5f,
              modifier = Modifier.weight(1f).testTag("crop_photo_zoom_slider"),
            )
            OutlinedButton(
              onClick = {
                val bmp = loadedBitmap ?: return@OutlinedButton
                rotationDegrees = (rotationDegrees + 90) % 360
                val bounds =
                  ImageCropUtils.computeCropBounds(
                    bitmapWidth = bmp.width,
                    bitmapHeight = bmp.height,
                    rotationDegrees = rotationDegrees,
                    cropDiameterPx = cropDiameterPx,
                    zoom = zoom,
                  )
                offsetX = offsetX.coerceIn(-bounds.maxOffsetX, bounds.maxOffsetX)
                offsetY = offsetY.coerceIn(-bounds.maxOffsetY, bounds.maxOffsetY)
              },
              modifier = Modifier.testTag("crop_photo_rotate_button"),
            ) {
              Icon(
                imageVector = Icons.AutoMirrored.Rounded.RotateRight,
                contentDescription = "Rotate 90 degrees",
                modifier = Modifier.size(18.dp),
              )
            }
            IconButton(
              onClick = {
                zoom = 1f
                offsetX = 0f
                offsetY = 0f
                rotationDegrees = 0
              },
              modifier = Modifier.size(48.dp).testTag("crop_photo_reset_button"),
            ) {
              Icon(Icons.Rounded.Refresh, contentDescription = "Reset crop")
            }
          }

          Text(
            text = "Drag to position • Pinch or slide to zoom",
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
          )
        }

        Row(
          modifier = Modifier.fillMaxWidth(),
          horizontalArrangement = Arrangement.End,
          verticalAlignment = Alignment.CenterVertically,
        ) {
          TextButton(
            onClick = onDismiss,
            enabled = !isSaving,
            modifier = Modifier.testTag("crop_photo_cancel_button"),
          ) {
            Text("Cancel")
          }
          Spacer(Modifier.width(8.dp))
          Button(
            enabled = loadedBitmap != null && !isLoading && !isSaving,
            onClick = {
              val bmp = loadedBitmap ?: return@Button
              isSaving = true
              scope.launch {
                val croppedUri =
                  withContext(Dispatchers.Default) {
                    val cropped =
                      ImageCropUtils.cropToSquareBitmap(
                        source = bmp,
                        cropDiameterPx = cropDiameterPx.coerceAtLeast(1f),
                        zoom = zoom,
                        offsetX = offsetX,
                        offsetY = offsetY,
                        rotationDegrees = rotationDegrees,
                        outputSize = 512,
                      )
                    try {
                      ImageCropUtils.saveCroppedBitmapToCacheUri(context, cropped)
                    } finally {
                      if (!cropped.isRecycled) cropped.recycle()
                    }
                  }
                isSaving = false
                if (croppedUri != null) {
                  onCroppedUriReady(croppedUri)
                } else {
                  onDismiss()
                }
              }
            },
            modifier = Modifier.testTag("crop_photo_confirm_button"),
          ) {
            if (isSaving) {
              CircularProgressIndicator(
                modifier = Modifier.size(18.dp),
                strokeWidth = 2.dp,
                color = MaterialTheme.colorScheme.onPrimary,
              )
            } else {
              Icon(
                imageVector = Icons.Rounded.Check,
                contentDescription = null,
                modifier = Modifier.size(18.dp),
              )
            }
            Spacer(Modifier.width(6.dp))
            Text(if (isSaving) "Saving..." else "Save Photo")
          }
        }
      }
    }
  }
}
