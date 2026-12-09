package com.example.ui.dialogs

import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import com.example.data.LessonNotesStore
import com.example.model.Appointment
import com.example.model.LessonNoteAttachment
import com.example.model.cleanSchoolText
import com.example.ui.components.OneUiPillBadge
import com.example.ui.components.appButtonShape
import com.example.ui.components.appCardShape
import com.example.ui.components.appInnerCardShape
import com.example.ui.components.appScreenHorizontalPadding
import com.example.ui.components.appSheetContainerColor
import com.example.ui.components.appSheetShape
import com.example.ui.components.appThumbnailShape
import com.example.ui.components.isOneUi85
import com.example.ui.components.isWindowsPhone
import com.example.ui.components.nothingCardBorder
import com.example.ui.components.rememberAgendaHaptics
import com.example.ui.components.rememberSubjectDisplay
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun LessonDetailSheet(
    appointment: Appointment,
    changedDiff: String? = null,
    isKwtSelectable: Boolean = false,
    lessonNotes: List<LessonNoteAttachment> = emptyList(),
    onDismiss: () -> Unit,
    onOpenTestPrep: (key: String, subject: String, title: String, toetsstof: String, targetDateIso: String?) -> Unit = { _, _, _, _, _ -> },
    onOpenKwtSlot: (Appointment) -> Unit = {},
    onEditSubject: (code: String, detectedName: String) -> Unit = { _, _ -> },
    onPlanStudyBlock: (Appointment) -> Unit = {},
    onAddTextNote: (Appointment, String) -> Unit = { _, _ -> },
    onAddPhotoNote: (Appointment, Uri, String) -> Unit = { _, _, _ -> },
    onDeleteNote: (String) -> Unit = {}
) {
    val context = LocalContext.current
    val haptics = rememberAgendaHaptics()
    val windowsPhone = isWindowsPhone
    val subjDisplay = rememberSubjectDisplay(
        rawTitleOrName = appointment.subjectName.cleanSchoolText() ?: appointment.title,
        rawCode = appointment.subjectCode
    )
    val subjectColor = subjDisplay.customColor ?: MaterialTheme.colorScheme.primary
    val subjectIcon = subjDisplay.icon
    val cleanRoom = appointment.classroom.cleanSchoolText() ?: "Lokaal onbekend"
    val cleanTeacher = appointment.teacherName.cleanSchoolText()
        ?: appointment.teacherInitials.cleanSchoolText()
        ?: "Docent onbekend"
    val cleanHomework = appointment.homework.cleanSchoolText()

    var noteDraft by remember(appointment.id) { mutableStateOf("") }
    var fullScreenPhotoNote by remember { mutableStateOf<LessonNoteAttachment?>(null) }

    val photoPickerLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.PickVisualMedia()
    ) { uri ->
        if (uri != null) {
            haptics.confirm()
            onAddPhotoNote(appointment, uri, noteDraft.trim())
            noteDraft = ""
        }
    }

    val thisLessonNotes = remember(lessonNotes, appointment.id, appointment.dateIso, subjDisplay) {
        lessonNotes.filter { note ->
            note.appointmentId == appointment.id ||
                (note.dateIso == appointment.dateIso &&
                    LessonNotesStore.matchesSubject(note, subjDisplay.normalizedCode, subjDisplay.displayName))
        }
    }
    val earlierSubjectNotes = remember(lessonNotes, thisLessonNotes, subjDisplay) {
        val currentIds = thisLessonNotes.map { it.id }.toSet()
        lessonNotes.filter { note ->
            note.id !in currentIds &&
                LessonNotesStore.matchesSubject(note, subjDisplay.normalizedCode, subjDisplay.displayName)
        }
    }

    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true),
        shape = appSheetShape(),
        containerColor = appSheetContainerColor(),
        tonalElevation = if (isOneUi85) 0.dp else BottomSheetDefaults.Elevation,
        modifier = Modifier.testTag("lesson_detail_sheet")
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = appScreenHorizontalPadding(standard = 20.dp))
                .padding(bottom = 32.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            // Header with Subject Icon, Name, Time & Status Badges
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Surface(
                    shape = appThumbnailShape(standard = 14.dp, nothing = 14.dp),
                    color = if (appointment.isCanceled) {
                        MaterialTheme.colorScheme.errorContainer
                    } else {
                        subjectColor.copy(alpha = 0.16f)
                    },
                    modifier = Modifier.size(48.dp)
                ) {
                    Box(contentAlignment = Alignment.Center) {
                        Icon(
                            imageVector = if (appointment.isCanceled) Icons.Default.Cancel else subjectIcon,
                            contentDescription = subjDisplay.displayName,
                            tint = if (appointment.isCanceled) MaterialTheme.colorScheme.error else subjectColor,
                            modifier = Modifier.size(24.dp)
                        )
                    }
                }
                Spacer(modifier = Modifier.width(12.dp))
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = if (windowsPhone) subjDisplay.displayName.lowercase() else subjDisplay.displayName,
                        style = MaterialTheme.typography.titleLarge,
                        fontWeight = FontWeight.Bold,
                        textDecoration = if (appointment.isCanceled) TextDecoration.LineThrough else null,
                        color = MaterialTheme.colorScheme.onSurface,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis
                    )
                    Text(
                        text = "${appointment.periodIndex}e uur • ${appointment.startTime} - ${appointment.endTime}",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
                IconButton(
                    onClick = onDismiss,
                    modifier = Modifier.minimumInteractiveComponentSize()
                ) {
                    Icon(Icons.Default.Close, contentDescription = "Sluiten")
                }
            }

            // Status Banner (Uitval, Gewijzigd, KWT, Toets)
            if (appointment.isCanceled || appointment.isRelocated || appointment.isSubstitution || changedDiff != null || appointment.isTestOrExam || isKwtSelectable) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    if (appointment.isCanceled) {
                        OneUiPillBadge(text = "Uitval", isError = true)
                    }
                    if (appointment.isRelocated || appointment.isSubstitution || changedDiff != null) {
                        OneUiPillBadge(
                            text = changedDiff ?: if (appointment.isRelocated) "Lokaal gewijzigd" else "Docent gewijzigd"
                        )
                    }
                    if (isKwtSelectable && !appointment.isCanceled) {
                        OneUiPillBadge(text = "KWT / Keuzeles")
                    }
                    if (appointment.isTestOrExam && !appointment.isCanceled) {
                        OneUiPillBadge(
                            text = appointment.testBadgeLabel ?: "Toets",
                            isError = true
                        )
                    }
                }
            }

            // Classroom & Teacher Details Card
            Surface(
                shape = appCardShape(standard = 18.dp, nothing = 20.dp),
                color = MaterialTheme.colorScheme.surfaceContainerLow,
                border = nothingCardBorder(),
                modifier = Modifier.fillMaxWidth()
            ) {
                Column(
                    modifier = Modifier.padding(16.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Icon(
                            imageVector = Icons.Default.MeetingRoom,
                            contentDescription = "Lokaal",
                            tint = subjectColor,
                            modifier = Modifier.size(18.dp)
                        )
                        Spacer(modifier = Modifier.width(10.dp))
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = "Lokaal",
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                            Text(
                                text = buildString {
                                    append(cleanRoom)
                                    appointment.originalClassroom?.takeIf {
                                        appointment.isRelocated && !it.equals(cleanRoom, ignoreCase = true)
                                    }?.let { orig ->
                                        append(" (was $orig)")
                                    }
                                },
                                style = MaterialTheme.typography.bodyMedium,
                                fontWeight = FontWeight.SemiBold,
                                color = MaterialTheme.colorScheme.onSurface
                            )
                        }
                    }

                    HorizontalDivider(color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.5f))

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Icon(
                            imageVector = Icons.Default.Person,
                            contentDescription = "Docent",
                            tint = subjectColor,
                            modifier = Modifier.size(18.dp)
                        )
                        Spacer(modifier = Modifier.width(10.dp))
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = "Docent",
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                            Text(
                                text = cleanTeacher,
                                style = MaterialTheme.typography.bodyMedium,
                                fontWeight = FontWeight.SemiBold,
                                color = MaterialTheme.colorScheme.onSurface
                            )
                        }
                    }
                }
            }

            // Homework / Notes Box
            if (!cleanHomework.isNullOrBlank()) {
                Surface(
                    shape = appInnerCardShape(standard = 16.dp, nothing = 18.dp),
                    color = MaterialTheme.colorScheme.surfaceContainer,
                    border = BorderStroke(1.dp, subjectColor.copy(alpha = 0.25f)),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column(
                        modifier = Modifier.padding(16.dp),
                        verticalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Icon(
                                imageVector = Icons.Default.EditNote,
                                contentDescription = null,
                                tint = subjectColor,
                                modifier = Modifier.size(18.dp)
                            )
                            Spacer(modifier = Modifier.width(6.dp))
                            Text(
                                text = if (appointment.isTestOrExam) "Toetsstof & info" else "Huiswerk & notities",
                                style = MaterialTheme.typography.titleSmall,
                                fontWeight = FontWeight.Bold,
                                color = MaterialTheme.colorScheme.onSurface
                            )
                        }
                        Text(
                            text = cleanHomework,
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurface
                        )
                    }
                }
            }

            // Whiteboard Photos & Quick Lesson Notes (automatically tagged to subject)
            Surface(
                shape = appCardShape(standard = 18.dp, nothing = 20.dp),
                color = MaterialTheme.colorScheme.surfaceContainerLow,
                border = nothingCardBorder(),
                modifier = Modifier
                    .fillMaxWidth()
                    .testTag("lesson_notes_section")
            ) {
                Column(
                    modifier = Modifier.padding(14.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Icon(
                                imageVector = Icons.Default.PhotoCamera,
                                contentDescription = null,
                                tint = subjectColor,
                                modifier = Modifier.size(18.dp)
                            )
                            Spacer(modifier = Modifier.width(6.dp))
                            Text(
                                text = "Lesnotities & Bordfoto's",
                                style = MaterialTheme.typography.titleSmall,
                                fontWeight = FontWeight.Bold,
                                color = MaterialTheme.colorScheme.onSurface
                            )
                        }
                        OneUiPillBadge(text = subjDisplay.displayName)
                    }

                    OutlinedTextField(
                        value = noteDraft,
                        onValueChange = { noteDraft = it },
                        label = { Text("Snelle lesnotitie of bijschrift") },
                        placeholder = { Text("Bijv. formules van het bord, blz. 42...") },
                        singleLine = false,
                        maxLines = 3,
                        shape = appInnerCardShape(standard = 14.dp, nothing = 14.dp),
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("lesson_note_input")
                    )

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        FilledTonalButton(
                            onClick = {
                                val cleaned = noteDraft.trim()
                                if (cleaned.isNotEmpty()) {
                                    haptics.confirm()
                                    onAddTextNote(appointment, cleaned)
                                    noteDraft = ""
                                }
                            },
                            enabled = noteDraft.isNotBlank(),
                            shape = appButtonShape(),
                            modifier = Modifier
                                .weight(1f)
                                .heightIn(min = 48.dp)
                                .testTag("lesson_note_save_button")
                        ) {
                            Icon(Icons.Default.BookmarkAdd, contentDescription = null, modifier = Modifier.size(16.dp))
                            Spacer(modifier = Modifier.width(6.dp))
                            Text("Bewaar notitie", maxLines = 1, overflow = TextOverflow.Ellipsis)
                        }

                        OutlinedButton(
                            onClick = {
                                haptics.tick()
                                photoPickerLauncher.launch(
                                    PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly)
                                )
                            },
                            shape = appButtonShape(),
                            modifier = Modifier
                                .weight(1f)
                                .heightIn(min = 48.dp)
                                .testTag("lesson_note_add_photo_button")
                        ) {
                            Icon(Icons.Default.AddPhotoAlternate, contentDescription = null, modifier = Modifier.size(16.dp))
                            Spacer(modifier = Modifier.width(6.dp))
                            Text("Bordfoto", maxLines = 1, overflow = TextOverflow.Ellipsis)
                        }
                    }

                    if (thisLessonNotes.isNotEmpty()) {
                        thisLessonNotes.forEach { note ->
                            LessonNoteItemRow(
                                note = note,
                                accentColor = subjectColor,
                                onViewPhoto = { fullScreenPhotoNote = note },
                                onDelete = {
                                    haptics.tick()
                                    onDeleteNote(note.id)
                                }
                            )
                        }
                    } else {
                        Text(
                            text = "Nog geen eigen notities of bordfoto's voor deze les.",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }

                    if (earlierSubjectNotes.isNotEmpty()) {
                        HorizontalDivider(color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.5f))
                        Text(
                            text = "Eerdere notities voor ${subjDisplay.displayName} (${earlierSubjectNotes.size})",
                            style = MaterialTheme.typography.labelMedium,
                            fontWeight = FontWeight.Bold,
                            color = subjectColor
                        )
                        earlierSubjectNotes.take(5).forEach { note ->
                            LessonNoteItemRow(
                                note = note,
                                accentColor = subjectColor,
                                onViewPhoto = { fullScreenPhotoNote = note },
                                onDelete = {
                                    haptics.tick()
                                    onDeleteNote(note.id)
                                }
                            )
                        }
                    }
                }
            }

            // Action Buttons
            if (appointment.isTestOrExam && !appointment.isCanceled) {
                Button(
                    onClick = {
                        haptics.confirm()
                        onDismiss()
                        onOpenTestPrep(
                            "appt_${appointment.id}",
                            subjDisplay.displayName,
                            "${appointment.testBadgeLabel ?: "Toets"} ${subjDisplay.displayName}",
                            cleanHomework ?: appointment.title,
                            appointment.dateIso.takeIf { it.isNotBlank() }
                        )
                    },
                    shape = appButtonShape(),
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(min = 48.dp)
                        .testTag("lesson_detail_test_prep_button")
                ) {
                    Icon(Icons.Default.Checklist, contentDescription = null, modifier = Modifier.size(18.dp))
                    Spacer(modifier = Modifier.width(8.dp))
                    Text("Open Studiechecklist", fontWeight = FontWeight.Bold)
                }
            }

            if (isKwtSelectable) {
                Button(
                    onClick = {
                        haptics.tick()
                        onDismiss()
                        onOpenKwtSlot(appointment)
                    },
                    shape = appButtonShape(),
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(min = 48.dp)
                        .testTag("lesson_detail_kwt_button")
                ) {
                    Icon(Icons.Default.FactCheck, contentDescription = null, modifier = Modifier.size(18.dp))
                    Spacer(modifier = Modifier.width(8.dp))
                    Text("Keuzeles (KWT) kiezen", fontWeight = FontWeight.Bold)
                }
            }

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                OutlinedButton(
                    onClick = {
                        haptics.confirm()
                        onDismiss()
                        onPlanStudyBlock(appointment)
                    },
                    shape = appButtonShape(),
                    modifier = Modifier
                        .weight(1f)
                        .heightIn(min = 48.dp)
                        .testTag("lesson_detail_plan_study_button")
                ) {
                    Icon(Icons.Default.AddTask, contentDescription = null, modifier = Modifier.size(16.dp))
                    Spacer(modifier = Modifier.width(6.dp))
                    Text("Plan blok", maxLines = 1, overflow = TextOverflow.Ellipsis)
                }
                OutlinedButton(
                    onClick = {
                        haptics.tick()
                        onDismiss()
                        onEditSubject(subjDisplay.normalizedCode, subjDisplay.displayName)
                    },
                    shape = appButtonShape(),
                    modifier = Modifier
                        .weight(1f)
                        .heightIn(min = 48.dp)
                        .testTag("lesson_detail_edit_subject_button")
                ) {
                    Icon(Icons.Default.Palette, contentDescription = null, modifier = Modifier.size(16.dp))
                    Spacer(modifier = Modifier.width(6.dp))
                    Text("Vak aanpassen", maxLines = 1, overflow = TextOverflow.Ellipsis)
                }
            }
        }
    }

    fullScreenPhotoNote?.let { photoNote ->
        val fullBitmap by produceState<android.graphics.Bitmap?>(initialValue = null, photoNote.photoFileName) {
            value = withContext(Dispatchers.IO) {
                photoNote.photoFileName?.let { LessonNotesStore.loadPhotoBitmap(context, it) }
            }
        }
        Dialog(
            onDismissRequest = { fullScreenPhotoNote = null },
            properties = DialogProperties(usePlatformDefaultWidth = false)
        ) {
            Surface(
                modifier = Modifier
                    .fillMaxSize()
                    .testTag("lesson_note_photo_dialog"),
                color = Color.Black
            ) {
                Box(modifier = Modifier.fillMaxSize()) {
                    val bmp = fullBitmap
                    if (bmp != null) {
                        Image(
                            bitmap = bmp.asImageBitmap(),
                            contentDescription = photoNote.noteText.ifBlank { "Bordfoto ${photoNote.subjectName}" },
                            contentScale = ContentScale.Fit,
                            modifier = Modifier.fillMaxSize()
                        )
                    } else {
                        CircularProgressIndicator(
                            color = Color.White,
                            modifier = Modifier.align(Alignment.Center)
                        )
                    }

                    IconButton(
                        onClick = { fullScreenPhotoNote = null },
                        modifier = Modifier
                            .align(Alignment.TopEnd)
                            .padding(16.dp)
                            .size(48.dp)
                            .background(Color.Black.copy(alpha = 0.6f), CircleShape)
                    ) {
                        Icon(
                            imageVector = Icons.Default.Close,
                            contentDescription = "Sluit bordfoto",
                            tint = Color.White
                        )
                    }

                    if (photoNote.noteText.isNotBlank() || photoNote.dateIso.isNotBlank()) {
                        Surface(
                            color = Color.Black.copy(alpha = 0.65f),
                            modifier = Modifier
                                .align(Alignment.BottomCenter)
                                .fillMaxWidth()
                        ) {
                            Column(modifier = Modifier.padding(16.dp)) {
                                Text(
                                    text = "${photoNote.subjectName} • ${photoNote.dateIso}",
                                    style = MaterialTheme.typography.labelMedium,
                                    color = Color.White.copy(alpha = 0.8f)
                                )
                                if (photoNote.noteText.isNotBlank()) {
                                    Spacer(modifier = Modifier.height(4.dp))
                                    Text(
                                        text = photoNote.noteText,
                                        style = MaterialTheme.typography.bodyMedium,
                                        color = Color.White
                                    )
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun LessonNoteItemRow(
    note: LessonNoteAttachment,
    accentColor: Color,
    onViewPhoto: () -> Unit,
    onDelete: () -> Unit
) {
    val context = LocalContext.current
    val thumbBitmap by produceState<android.graphics.Bitmap?>(initialValue = null, note.photoFileName) {
        value = withContext(Dispatchers.IO) {
            note.photoFileName?.let { LessonNotesStore.loadPhotoBitmap(context, it, maxWidth = 420, maxHeight = 420) }
        }
    }
    val itemShape = appInnerCardShape(standard = 14.dp, nothing = 14.dp)

    Surface(
        shape = itemShape,
        color = MaterialTheme.colorScheme.surfaceContainer,
        border = BorderStroke(1.dp, accentColor.copy(alpha = 0.22f)),
        modifier = Modifier
            .fillMaxWidth()
            .testTag("lesson_note_item_${note.id}")
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(10.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            if (note.photoFileName != null) {
                val bmp = thumbBitmap
                Box(
                    modifier = Modifier
                        .size(64.dp)
                        .clip(appThumbnailShape(standard = 10.dp, nothing = 10.dp))
                        .background(MaterialTheme.colorScheme.surfaceContainerHighest)
                        .clickable(onClick = onViewPhoto),
                    contentAlignment = Alignment.Center
                ) {
                    if (bmp != null) {
                        Image(
                            bitmap = bmp.asImageBitmap(),
                            contentDescription = "Bordfoto bekijken",
                            contentScale = ContentScale.Crop,
                            modifier = Modifier.fillMaxSize()
                        )
                    } else {
                        Icon(
                            imageVector = Icons.Default.Image,
                            contentDescription = "Bordfoto",
                            tint = accentColor
                        )
                    }
                }
            }

            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = note.dateIso.ifBlank { "Notitie" },
                    style = MaterialTheme.typography.labelSmall,
                    color = accentColor,
                    fontWeight = FontWeight.SemiBold
                )
                Text(
                    text = note.noteText.ifBlank { "Bordfoto bijlage" },
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurface,
                    maxLines = 4,
                    overflow = TextOverflow.Ellipsis
                )
            }

            IconButton(
                onClick = onDelete,
                modifier = Modifier
                    .minimumInteractiveComponentSize()
                    .testTag("lesson_note_delete_${note.id}")
            ) {
                Icon(
                    imageVector = Icons.Default.DeleteOutline,
                    contentDescription = "Notitie verwijderen",
                    tint = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        }
    }
}

