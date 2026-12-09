package com.example.ui.screens

import android.app.Activity
import android.appwidget.AppWidgetManager
import android.content.ComponentName
import android.content.Context
import android.content.ContextWrapper
import android.graphics.Bitmap
import android.net.Uri
import android.os.Build
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import com.example.data.JumboCardStore
import com.example.model.JumboCardConfig
import com.example.ui.components.*
import com.example.widget.JumboCardWidgetProvider
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import kotlin.math.hypot
import kotlin.math.min

private const val MIN_CROP_SPAN = 0.08f

private enum class CropDragHandle {
    NONE,
    TOP_LEFT,
    TOP_RIGHT,
    BOTTOM_LEFT,
    BOTTOM_RIGHT,
    MOVE
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun JumboCardScreen(
    cardConfig: JumboCardConfig,
    onImportScreenshot: (Uri) -> Result<Bitmap>,
    onSaveCrop: (Float, Float, Float, Float, String) -> Result<Bitmap>,
    onDeleteCard: () -> Unit,
    modifier: Modifier = Modifier
) {
    val context = LocalContext.current
    val haptics = rememberAgendaHaptics()
    val oneUiInsets = LocalOneUiScreenInsets.current

    var originalBitmap by remember { mutableStateOf<Bitmap?>(null) }
    var croppedBitmap by remember { mutableStateOf<Bitmap?>(null) }
    var isEditingCrop by remember { mutableStateOf(false) }
    var showFullScreenScan by remember { mutableStateOf(false) }
    var showDeleteConfirm by remember { mutableStateOf(false) }
    var feedbackMessage by remember { mutableStateOf<String?>(null) }
    var isErrorFeedback by remember { mutableStateOf(false) }

    var cropLeft by remember { mutableFloatStateOf(cardConfig.cropLeft) }
    var cropTop by remember { mutableFloatStateOf(cardConfig.cropTop) }
    var cropRight by remember { mutableFloatStateOf(cardConfig.cropRight) }
    var cropBottom by remember { mutableFloatStateOf(cardConfig.cropBottom) }
    var cardTitleInput by remember(cardConfig.cardTitle) { mutableStateOf(cardConfig.cardTitle) }

    LaunchedEffect(cardConfig.hasCard, cardConfig.updatedAtMs) {
        originalBitmap = JumboCardStore.loadOriginalBitmap(context)
        croppedBitmap = if (cardConfig.hasCard) JumboCardStore.loadCroppedBitmap(context) else null
        if (!isEditingCrop) {
            cropLeft = cardConfig.cropLeft
            cropTop = cardConfig.cropTop
            cropRight = cardConfig.cropRight
            cropBottom = cardConfig.cropBottom
        }
    }

    val photoPickerLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.PickVisualMedia()
    ) { uri ->
        if (uri != null) {
            val result = onImportScreenshot(uri)
            result.onSuccess { imported ->
                haptics.confirm()
                originalBitmap = imported
                // Default to a clean wide center band ideal for barcodes on phone screenshots
                cropLeft = 0.08f
                cropTop = 0.34f
                cropRight = 0.92f
                cropBottom = 0.66f
                isEditingCrop = true
                feedbackMessage = "Screenshot geladen. Sleep het kader precies om je barcode of QR-code."
                isErrorFeedback = false
            }.onFailure { err ->
                feedbackMessage = err.message ?: "Kon screenshot niet laden."
                isErrorFeedback = true
            }
        }
    }

    fun launchScreenshotPicker() {
        haptics.tick()
        photoPickerLauncher.launch(
            PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly)
        )
    }

    LazyColumn(
        modifier = modifier
            .fillMaxSize()
            .padding(horizontal = appScreenHorizontalPadding())
            .testTag("jumbo_card_screen"),
        verticalArrangement = Arrangement.spacedBy(12.dp),
        contentPadding = PaddingValues(
            top = 12.dp,
            bottom = oneUiInsets.calculateBottomPadding() + 28.dp
        )
    ) {
        if (!feedbackMessage.isNullOrBlank()) {
            item(key = "jumbo_feedback_banner") {
                Surface(
                    shape = appCardShape(standard = 16.dp, nothing = 18.dp),
                    color = if (isErrorFeedback) {
                        MaterialTheme.colorScheme.errorContainer
                    } else {
                        MaterialTheme.colorScheme.primaryContainer
                    },
                    border = nothingCardBorder(isAlert = isErrorFeedback),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 14.dp, vertical = 10.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Icon(
                            imageVector = if (isErrorFeedback) Icons.Default.ErrorOutline else Icons.Default.CheckCircleOutline,
                            contentDescription = null,
                            tint = if (isErrorFeedback) {
                                MaterialTheme.colorScheme.onErrorContainer
                            } else {
                                MaterialTheme.colorScheme.onPrimaryContainer
                            }
                        )
                        Spacer(modifier = Modifier.width(10.dp))
                        Text(
                            text = feedbackMessage.orEmpty(),
                            style = MaterialTheme.typography.bodySmall,
                            color = if (isErrorFeedback) {
                                MaterialTheme.colorScheme.onErrorContainer
                            } else {
                                MaterialTheme.colorScheme.onPrimaryContainer
                            },
                            modifier = Modifier.weight(1f)
                        )
                    }
                }
            }
        }

        if (isEditingCrop && originalBitmap != null) {
            val orig = originalBitmap!!
            item(key = "jumbo_crop_editor") {
                Surface(
                    shape = appCardShape(standard = 20.dp, nothing = 24.dp),
                    color = appLiquidGlassContainerColor(MaterialTheme.colorScheme.surfaceContainerLow),
                    border = nothingCardBorder(),
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("jumbo_crop_editor_card")
                ) {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(16.dp),
                        verticalArrangement = Arrangement.spacedBy(12.dp)
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.SpaceBetween,
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = "Selecteer codegebied",
                                    style = MaterialTheme.typography.titleMedium,
                                    fontWeight = FontWeight.Bold
                                )
                                Text(
                                    text = "Sleep de hoeken of verplaats het kader om de streepjescode of QR-code.",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                        }

                        // Quick aspect presets
                        FlowRow(
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                            verticalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            FilterChip(
                                selected = false,
                                onClick = {
                                    haptics.tick()
                                    cropLeft = 0.08f
                                    cropTop = 0.36f
                                    cropRight = 0.92f
                                    cropBottom = 0.64f
                                },
                                label = { Text("Streepjescode") },
                                modifier = Modifier.testTag("jumbo_preset_barcode")
                            )
                            FilterChip(
                                selected = false,
                                onClick = {
                                    haptics.tick()
                                    val aspect = orig.width.toFloat() / orig.height.toFloat().coerceAtLeast(1f)
                                    val halfSpanW = if (aspect >= 1f) 0.28f / aspect else 0.28f
                                    val halfSpanH = if (aspect >= 1f) 0.28f else 0.28f * aspect
                                    cropLeft = (0.5f - halfSpanW).coerceIn(0.05f, 0.42f)
                                    cropRight = (0.5f + halfSpanW).coerceIn(0.58f, 0.95f)
                                    cropTop = (0.5f - halfSpanH).coerceIn(0.05f, 0.42f)
                                    cropBottom = (0.5f + halfSpanH).coerceIn(0.58f, 0.95f)
                                },
                                label = { Text("QR-code (1:1)") },
                                modifier = Modifier.testTag("jumbo_preset_qr")
                            )
                            FilterChip(
                                selected = false,
                                onClick = {
                                    haptics.tick()
                                    cropLeft = 0f
                                    cropTop = 0f
                                    cropRight = 1f
                                    cropBottom = 1f
                                },
                                label = { Text("Hele foto") },
                                modifier = Modifier.testTag("jumbo_preset_full")
                            )
                        }

                        // Interactive Screenshot + Draggable Crop Overlay
                        InteractiveCropCanvas(
                            bitmap = orig,
                            cropLeft = cropLeft,
                            cropTop = cropTop,
                            cropRight = cropRight,
                            cropBottom = cropBottom,
                            onCropChanged = { l, t, r, b ->
                                cropLeft = l
                                cropTop = t
                                cropRight = r
                                cropBottom = b
                            },
                            onDragFeedback = { haptics.tick() }
                        )

                        OutlinedTextField(
                            value = cardTitleInput,
                            onValueChange = { cardTitleInput = it },
                            label = { Text("Kaartnaam (voor tab & widget)") },
                            singleLine = true,
                            modifier = Modifier
                                .fillMaxWidth()
                                .testTag("jumbo_title_input")
                        )

                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(10.dp)
                        ) {
                            if (cardConfig.hasCard) {
                                OutlinedButton(
                                    onClick = {
                                        haptics.tick()
                                        cropLeft = cardConfig.cropLeft
                                        cropTop = cardConfig.cropTop
                                        cropRight = cardConfig.cropRight
                                        cropBottom = cardConfig.cropBottom
                                        isEditingCrop = false
                                    },
                                    shape = appButtonShape(),
                                    modifier = Modifier
                                        .weight(1f)
                                        .heightIn(min = 48.dp)
                                        .testTag("jumbo_cancel_crop_button")
                                ) {
                                    Text("Annuleren")
                                }
                            }
                            Button(
                                onClick = {
                                    val saveRes = onSaveCrop(
                                        cropLeft,
                                        cropTop,
                                        cropRight,
                                        cropBottom,
                                        cardTitleInput
                                    )
                                    saveRes.onSuccess { savedCrop ->
                                        haptics.confirm()
                                        croppedBitmap = savedCrop
                                        isEditingCrop = false
                                        feedbackMessage = "Jumbo Plus kaart opgeslagen en widget bijgewerkt!"
                                        isErrorFeedback = false
                                    }.onFailure { err ->
                                        feedbackMessage = err.message ?: "Opslaan mislukt."
                                        isErrorFeedback = true
                                    }
                                },
                                shape = appButtonShape(),
                                modifier = Modifier
                                    .weight(1.4f)
                                    .heightIn(min = 48.dp)
                                    .testTag("jumbo_save_crop_button")
                            ) {
                                Icon(
                                    imageVector = Icons.Default.Check,
                                    contentDescription = null,
                                    modifier = Modifier.size(18.dp)
                                )
                                Spacer(modifier = Modifier.width(6.dp))
                                Text("Opslaan & Widget bijwerken")
                            }
                        }
                    }
                }
            }
        } else if (cardConfig.hasCard && croppedBitmap != null) {
            val cropImg = croppedBitmap!!
            item(key = "jumbo_saved_pass") {
                Surface(
                    shape = appCardShape(standard = 20.dp, nothing = 24.dp),
                    color = appLiquidGlassContainerColor(MaterialTheme.colorScheme.surfaceContainerLow),
                    border = nothingCardBorder(),
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("jumbo_saved_pass_container")
                ) {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(16.dp),
                        verticalArrangement = Arrangement.spacedBy(14.dp)
                    ) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = cardConfig.cardTitle,
                                    style = MaterialTheme.typography.titleMedium,
                                    fontWeight = FontWeight.Bold
                                )
                                if (cardConfig.updatedAtMs > 0L) {
                                    val formattedTime = remember(cardConfig.updatedAtMs) {
                                        SimpleDateFormat("d MMM HH:mm", Locale("nl", "NL"))
                                            .format(Date(cardConfig.updatedAtMs))
                                    }
                                    Text(
                                        text = "Bijgewerkt op $formattedTime • Tik op de code voor maximaal schermlicht",
                                        style = MaterialTheme.typography.bodySmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant
                                    )
                                }
                            }
                            IconButton(
                                onClick = {
                                    haptics.tick()
                                    showFullScreenScan = true
                                },
                                modifier = Modifier
                                    .minimumInteractiveComponentSize()
                                    .testTag("jumbo_fullscreen_button")
                            ) {
                                Icon(
                                    imageVector = Icons.Default.Fullscreen,
                                    contentDescription = "Volledig scherm openen"
                                )
                            }
                        }

                        // Always-white high-contrast scan pad so dark themes never invert/dim scanner contrast
                        Surface(
                            shape = appInnerCardShape(standard = 16.dp, nothing = 16.dp),
                            color = Color.White,
                            border = BorderStroke(1.dp, Color(0xFFE0E0E0)),
                            modifier = Modifier
                                .fillMaxWidth()
                                .clip(appInnerCardShape(standard = 16.dp, nothing = 16.dp))
                                .clickable {
                                    haptics.tick()
                                    showFullScreenScan = true
                                }
                                .testTag("jumbo_saved_code_card")
                        ) {
                            Column(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(18.dp),
                                horizontalAlignment = Alignment.CenterHorizontally
                            ) {
                                Image(
                                    bitmap = cropImg.asImageBitmap(),
                                    contentDescription = "Opgeslagen Jumbo Plus streepjescode of QR-code",
                                    contentScale = ContentScale.Fit,
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .heightIn(min = 120.dp, max = 260.dp)
                                )
                                Spacer(modifier = Modifier.height(8.dp))
                                Text(
                                    text = "Tik om schermhelderheid op maximaal te zetten",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = Color(0xFF555555),
                                    textAlign = TextAlign.Center
                                )
                            }
                        }

                        Button(
                            onClick = { launchScreenshotPicker() },
                            shape = appButtonShape(),
                            modifier = Modifier
                                .fillMaxWidth()
                                .heightIn(min = 48.dp)
                                .testTag("jumbo_upload_button")
                        ) {
                            Icon(
                                imageVector = Icons.Default.AddPhotoAlternate,
                                contentDescription = null,
                                modifier = Modifier.size(18.dp)
                            )
                            Spacer(modifier = Modifier.width(8.dp))
                            Text("Nieuwe screenshot uploaden")
                        }

                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(10.dp)
                        ) {
                            OutlinedButton(
                                onClick = {
                                    haptics.tick()
                                    if (originalBitmap != null) {
                                        isEditingCrop = true
                                    } else {
                                        launchScreenshotPicker()
                                    }
                                },
                                shape = appButtonShape(),
                                modifier = Modifier
                                    .weight(1f)
                                    .heightIn(min = 48.dp)
                                    .testTag("jumbo_edit_crop_button")
                            ) {
                                Icon(
                                    imageVector = Icons.Default.Crop,
                                    contentDescription = null,
                                    modifier = Modifier.size(18.dp)
                                )
                                Spacer(modifier = Modifier.width(6.dp))
                                Text("Gebied aanpassen")
                            }

                            OutlinedButton(
                                onClick = {
                                    haptics.tick()
                                    showDeleteConfirm = true
                                },
                                shape = appButtonShape(),
                                colors = ButtonDefaults.outlinedButtonColors(
                                    contentColor = MaterialTheme.colorScheme.error
                                ),
                                modifier = Modifier
                                    .weight(1f)
                                    .heightIn(min = 48.dp)
                                    .testTag("jumbo_delete_button")
                            ) {
                                Icon(
                                    imageVector = Icons.Default.DeleteOutline,
                                    contentDescription = null,
                                    modifier = Modifier.size(18.dp)
                                )
                                Spacer(modifier = Modifier.width(6.dp))
                                Text("Verwijderen")
                            }
                        }
                    }
                }
            }
        } else {
            // Empty state
            item(key = "jumbo_empty_state") {
                Surface(
                    shape = appCardShape(standard = 20.dp, nothing = 24.dp),
                    color = appLiquidGlassContainerColor(MaterialTheme.colorScheme.surfaceContainerLow),
                    border = nothingCardBorder(),
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("jumbo_empty_card")
                ) {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(20.dp),
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.spacedBy(12.dp)
                    ) {
                        Surface(
                            shape = appThumbnailShape(standard = 16.dp, nothing = 16.dp),
                            color = MaterialTheme.colorScheme.primaryContainer,
                            modifier = Modifier.size(56.dp)
                        ) {
                            Box(contentAlignment = Alignment.Center) {
                                Icon(
                                    imageVector = Icons.Default.QrCode2,
                                    contentDescription = null,
                                    tint = MaterialTheme.colorScheme.onPrimaryContainer,
                                    modifier = Modifier.size(30.dp)
                                )
                            }
                        }

                        Text(
                            text = "Jumbo Plus kaart toevoegen",
                            style = MaterialTheme.typography.titleMedium,
                            fontWeight = FontWeight.Bold,
                            textAlign = TextAlign.Center
                        )

                        Text(
                            text = "1. Maak een screenshot van je Jumbo Plus pas.\n" +
                                "2. Upload de afbeelding hier (geen opslagrechten nodig).\n" +
                                "3. Selecteer precies het deel met de barcode of QR-code.\n" +
                                "4. Scan direct vanaf je startscherm via de widget.",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )

                        Button(
                            onClick = { launchScreenshotPicker() },
                            shape = appButtonShape(),
                            modifier = Modifier
                                .fillMaxWidth()
                                .heightIn(min = 48.dp)
                                .testTag("jumbo_upload_button")
                        ) {
                            Icon(
                                imageVector = Icons.Default.UploadFile,
                                contentDescription = null,
                                modifier = Modifier.size(18.dp)
                            )
                            Spacer(modifier = Modifier.width(8.dp))
                            Text("Screenshot uploaden")
                        }
                    }
                }
            }
        }

        // Home screen widget helper card
        item(key = "jumbo_widget_helper") {
            val canPinWidget = remember(context) {
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                    runCatching {
                        AppWidgetManager.getInstance(context).isRequestPinAppWidgetSupported
                    }.getOrDefault(false)
                } else {
                    false
                }
            }

            Surface(
                shape = appCardShape(standard = 20.dp, nothing = 24.dp),
                color = appLiquidGlassContainerColor(MaterialTheme.colorScheme.surfaceContainerLow),
                border = nothingCardBorder(),
                modifier = Modifier
                    .fillMaxWidth()
                    .testTag("jumbo_widget_helper_card")
            ) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(16.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Icon(
                            imageVector = Icons.Default.Widgets,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.primary
                        )
                        Spacer(modifier = Modifier.width(10.dp))
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = "Startscherm-widget: Jumbo Plus kaart",
                                style = MaterialTheme.typography.titleSmall,
                                fontWeight = FontWeight.Bold
                            )
                            Text(
                                text = "Toont je uitgesneden code op een helder wit scanvlak en volgt automatisch je gekozen app-thema.",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                    }

                    if (canPinWidget && Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                        OutlinedButton(
                            onClick = {
                                haptics.confirm()
                                val mgr = AppWidgetManager.getInstance(context)
                                val provider = ComponentName(context, JumboCardWidgetProvider::class.java)
                                val requested = runCatching {
                                    mgr.requestPinAppWidget(provider, null, null)
                                }.getOrDefault(false)
                                if (!requested) {
                                    feedbackMessage = "Voeg de widget handmatig toe via je startscherm (Widgets -> Agenda+ -> Jumbo Plus kaart)."
                                    isErrorFeedback = false
                                }
                            },
                            shape = appButtonShape(),
                            modifier = Modifier
                                .fillMaxWidth()
                                .heightIn(min = 48.dp)
                                .testTag("jumbo_pin_widget_button")
                        ) {
                            Icon(
                                imageVector = Icons.Default.AddToHomeScreen,
                                contentDescription = null,
                                modifier = Modifier.size(18.dp)
                            )
                            Spacer(modifier = Modifier.width(8.dp))
                            Text("Plaats widget op startscherm")
                        }
                    } else {
                        Text(
                            text = "Tip: Houd je startscherm ingedrukt -> Widgets -> Agenda+ -> Jumbo Plus kaart.",
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }
            }
        }
    }

    if (showFullScreenScan && croppedBitmap != null) {
        FullScreenJumboScanDialog(
            title = cardConfig.cardTitle,
            bitmap = croppedBitmap!!,
            onDismiss = { showFullScreenScan = false }
        )
    }

    if (showDeleteConfirm) {
        AlertDialog(
            onDismissRequest = { showDeleteConfirm = false },
            title = { Text("Jumbo Plus kaart verwijderen?") },
            text = { Text("Je screenshot en uitgesneden code worden lokaal verwijderd en de widget wordt gewist.") },
            confirmButton = {
                TextButton(
                    onClick = {
                        showDeleteConfirm = false
                        haptics.confirm()
                        onDeleteCard()
                        originalBitmap = null
                        croppedBitmap = null
                        isEditingCrop = false
                        feedbackMessage = "Jumbo Plus kaart verwijderd."
                        isErrorFeedback = false
                    }
                ) {
                    Text("Verwijderen", color = MaterialTheme.colorScheme.error)
                }
            },
            dismissButton = {
                TextButton(onClick = { showDeleteConfirm = false }) {
                    Text("Annuleren")
                }
            }
        )
    }
}

@Composable
private fun InteractiveCropCanvas(
    bitmap: Bitmap,
    cropLeft: Float,
    cropTop: Float,
    cropRight: Float,
    cropBottom: Float,
    onCropChanged: (Float, Float, Float, Float) -> Unit,
    onDragFeedback: () -> Unit
) {
    val primaryColor = MaterialTheme.colorScheme.primary
    val aspect = (bitmap.width.toFloat() / bitmap.height.toFloat().coerceAtLeast(1f)).coerceIn(0.35f, 3.0f)
    val imageBitmap = remember(bitmap) { bitmap.asImageBitmap() }
    val density = LocalDensity.current
    val hitRadiusPx = with(density) { 36.dp.toPx() }

    val latestLeft by rememberUpdatedState(cropLeft)
    val latestTop by rememberUpdatedState(cropTop)
    val latestRight by rememberUpdatedState(cropRight)
    val latestBottom by rememberUpdatedState(cropBottom)
    val latestCallback by rememberUpdatedState(onCropChanged)

    BoxWithConstraints(
        modifier = Modifier
            .fillMaxWidth()
            .aspectRatio(aspect)
            .clip(appInnerCardShape(standard = 14.dp, nothing = 14.dp))
            .background(Color.Black)
            .testTag("jumbo_crop_canvas")
    ) {
        Image(
            bitmap = imageBitmap,
            contentDescription = "Geüploade screenshot om codegebied te selecteren",
            contentScale = ContentScale.FillBounds,
            modifier = Modifier.fillMaxSize()
        )

        var activeHandle by remember { mutableStateOf(CropDragHandle.NONE) }

        Canvas(
            modifier = Modifier
                .fillMaxSize()
                .pointerInput(bitmap) {
                    detectDragGestures(
                        onDragStart = { startOffset ->
                            val w = size.width.toFloat().coerceAtLeast(1f)
                            val h = size.height.toFloat().coerceAtLeast(1f)

                            val lPx = latestLeft * w
                            val tPx = latestTop * h
                            val rPx = latestRight * w
                            val bPx = latestBottom * h

                            val dTL = hypot(startOffset.x - lPx, startOffset.y - tPx)
                            val dTR = hypot(startOffset.x - rPx, startOffset.y - tPx)
                            val dBL = hypot(startOffset.x - lPx, startOffset.y - bPx)
                            val dBR = hypot(startOffset.x - rPx, startOffset.y - bPx)

                            val minCornerDist = min(min(dTL, dTR), min(dBL, dBR))
                            activeHandle = when {
                                minCornerDist <= hitRadiusPx -> when (minCornerDist) {
                                    dTL -> CropDragHandle.TOP_LEFT
                                    dTR -> CropDragHandle.TOP_RIGHT
                                    dBL -> CropDragHandle.BOTTOM_LEFT
                                    else -> CropDragHandle.BOTTOM_RIGHT
                                }
                                startOffset.x in lPx..rPx && startOffset.y in tPx..bPx -> CropDragHandle.MOVE
                                else -> when (minCornerDist) {
                                    dTL -> CropDragHandle.TOP_LEFT
                                    dTR -> CropDragHandle.TOP_RIGHT
                                    dBL -> CropDragHandle.BOTTOM_LEFT
                                    else -> CropDragHandle.BOTTOM_RIGHT
                                }
                            }
                            onDragFeedback()
                        },
                        onDragEnd = {
                            activeHandle = CropDragHandle.NONE
                            onDragFeedback()
                        },
                        onDragCancel = {
                            activeHandle = CropDragHandle.NONE
                        },
                        onDrag = { change, dragAmount ->
                            change.consume()
                            val w = size.width.toFloat().coerceAtLeast(1f)
                            val h = size.height.toFloat().coerceAtLeast(1f)
                            val dx = dragAmount.x / w
                            val dy = dragAmount.y / h

                            var l = latestLeft
                            var t = latestTop
                            var r = latestRight
                            var b = latestBottom

                            when (activeHandle) {
                                CropDragHandle.TOP_LEFT -> {
                                    l = (l + dx).coerceIn(0f, r - MIN_CROP_SPAN)
                                    t = (t + dy).coerceIn(0f, b - MIN_CROP_SPAN)
                                }
                                CropDragHandle.TOP_RIGHT -> {
                                    r = (r + dx).coerceIn(l + MIN_CROP_SPAN, 1f)
                                    t = (t + dy).coerceIn(0f, b - MIN_CROP_SPAN)
                                }
                                CropDragHandle.BOTTOM_LEFT -> {
                                    l = (l + dx).coerceIn(0f, r - MIN_CROP_SPAN)
                                    b = (b + dy).coerceIn(t + MIN_CROP_SPAN, 1f)
                                }
                                CropDragHandle.BOTTOM_RIGHT -> {
                                    r = (r + dx).coerceIn(l + MIN_CROP_SPAN, 1f)
                                    b = (b + dy).coerceIn(t + MIN_CROP_SPAN, 1f)
                                }
                                CropDragHandle.MOVE -> {
                                    val boxW = r - l
                                    val boxH = b - t
                                    val newL = (l + dx).coerceIn(0f, 1f - boxW)
                                    val newT = (t + dy).coerceIn(0f, 1f - boxH)
                                    l = newL
                                    t = newT
                                    r = newL + boxW
                                    b = newT + boxH
                                }
                                CropDragHandle.NONE -> Unit
                            }
                            latestCallback(l, t, r, b)
                        }
                    )
                }
        ) {
            val lPx = cropLeft * size.width
            val tPx = cropTop * size.height
            val rPx = cropRight * size.width
            val bPx = cropBottom * size.height
            val scrimColor = Color.Black.copy(alpha = 0.58f)

            // Draw 4 surrounding scrim panels so the crop area stays crisp and unshaded
            if (tPx > 0f) {
                drawRect(color = scrimColor, topLeft = Offset.Zero, size = Size(size.width, tPx))
            }
            if (bPx < size.height) {
                drawRect(
                    color = scrimColor,
                    topLeft = Offset(0f, bPx),
                    size = Size(size.width, size.height - bPx)
                )
            }
            if (lPx > 0f && bPx > tPx) {
                drawRect(
                    color = scrimColor,
                    topLeft = Offset(0f, tPx),
                    size = Size(lPx, bPx - tPx)
                )
            }
            if (rPx < size.width && bPx > tPx) {
                drawRect(
                    color = scrimColor,
                    topLeft = Offset(rPx, tPx),
                    size = Size(size.width - rPx, bPx - tPx)
                )
            }

            // Selection outline
            drawRect(
                color = Color.White,
                topLeft = Offset(lPx, tPx),
                size = Size(rPx - lPx, bPx - tPx),
                style = Stroke(width = 2.5.dp.toPx())
            )
            drawRect(
                color = primaryColor.copy(alpha = 0.85f),
                topLeft = Offset(lPx, tPx),
                size = Size(rPx - lPx, bPx - tPx),
                style = Stroke(width = 1.5.dp.toPx())
            )

            // Subtle rule-of-thirds alignment lines
            val boxW = rPx - lPx
            val boxH = bPx - tPx
            val gridColor = Color.White.copy(alpha = 0.35f)
            drawLine(
                color = gridColor,
                start = Offset(lPx + boxW / 3f, tPx),
                end = Offset(lPx + boxW / 3f, bPx),
                strokeWidth = 1.dp.toPx()
            )
            drawLine(
                color = gridColor,
                start = Offset(lPx + 2f * boxW / 3f, tPx),
                end = Offset(lPx + 2f * boxW / 3f, bPx),
                strokeWidth = 1.dp.toPx()
            )
            drawLine(
                color = gridColor,
                start = Offset(lPx, tPx + boxH / 3f),
                end = Offset(rPx, tPx + boxH / 3f),
                strokeWidth = 1.dp.toPx()
            )
            drawLine(
                color = gridColor,
                start = Offset(lPx, tPx + 2f * boxH / 3f),
                end = Offset(rPx, tPx + 2f * boxH / 3f),
                strokeWidth = 1.dp.toPx()
            )

            // Tactile corner handles
            val handleRadius = 8.dp.toPx()
            val handleInnerRadius = 5.dp.toPx()
            listOf(
                Offset(lPx, tPx),
                Offset(rPx, tPx),
                Offset(lPx, bPx),
                Offset(rPx, bPx)
            ).forEach { corner ->
                drawCircle(color = Color.White, radius = handleRadius, center = corner)
                drawCircle(color = primaryColor, radius = handleInnerRadius, center = corner)
            }
        }
    }
}

@Composable
private fun FullScreenJumboScanDialog(
    title: String,
    bitmap: Bitmap,
    onDismiss: () -> Unit
) {
    val context = LocalContext.current
    DisposableEffect(context) {
        val activity = context.findActivity()
        val window = activity?.window
        val previousBrightness = window?.attributes?.screenBrightness ?: -1f
        if (window != null) {
            val params = window.attributes
            params.screenBrightness = 1f
            window.attributes = params
        }
        onDispose {
            if (window != null) {
                val params = window.attributes
                params.screenBrightness = previousBrightness
                window.attributes = params
            }
        }
    }

    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(usePlatformDefaultWidth = false)
    ) {
        Surface(
            color = Color.White,
            modifier = Modifier
                .fillMaxSize()
                .testTag("jumbo_fullscreen_dialog")
        ) {
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(24.dp)
            ) {
                IconButton(
                    onClick = onDismiss,
                    modifier = Modifier
                        .align(Alignment.TopEnd)
                        .size(48.dp)
                        .background(Color(0xFFF2F2F2), CircleShape)
                        .testTag("jumbo_fullscreen_close")
                ) {
                    Icon(
                        imageVector = Icons.Default.Close,
                        contentDescription = "Sluit volledig scherm",
                        tint = Color.Black
                    )
                }

                Column(
                    modifier = Modifier
                        .align(Alignment.Center)
                        .fillMaxWidth(),
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(18.dp)
                ) {
                    Text(
                        text = title,
                        style = MaterialTheme.typography.titleLarge,
                        fontWeight = FontWeight.Bold,
                        color = Color.Black
                    )
                    Image(
                        bitmap = bitmap.asImageBitmap(),
                        contentDescription = "Jumbo Plus scanbare code op volledig scherm",
                        contentScale = ContentScale.Fit,
                        modifier = Modifier
                            .fillMaxWidth()
                            .heightIn(min = 180.dp, max = 420.dp)
                    )
                    Text(
                        text = "Schermhelderheid tijdelijk maximaal voor snel scannen",
                        style = MaterialTheme.typography.bodySmall,
                        color = Color(0xFF555555),
                        textAlign = TextAlign.Center
                    )
                }
            }
        }
    }
}

private tailrec fun Context.findActivity(): Activity? = when (this) {
    is Activity -> this
    is ContextWrapper -> baseContext.findActivity()
    else -> null
}
