package com.example.ui.components

import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Assistant
import androidx.compose.material.icons.filled.BubbleChart
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.DeleteOutline
import androidx.compose.material.icons.filled.Download
import androidx.compose.material.icons.filled.Image
import androidx.compose.material.icons.filled.Key
import androidx.compose.material.icons.filled.Psychology
import androidx.compose.material.icons.filled.RecordVoiceOver
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Save
import androidx.compose.material.icons.filled.Visibility
import androidx.compose.material.icons.filled.VisibilityOff
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.unit.dp
import coil.compose.AsyncImage
import coil.request.ImageRequest
import com.example.R
import com.example.data.MayaSettings
import com.example.data.PersonalMemory
import com.example.ui.theme.CyberBlue
import com.example.ui.theme.CyberBorder
import com.example.ui.theme.CyberCyan
import com.example.ui.theme.CyberDanger
import com.example.ui.theme.CyberEmerald
import com.example.ui.theme.CyberSurface
import com.example.ui.theme.CyberSurfaceElevated
import com.example.ui.theme.CyberTextPrimary
import com.example.ui.theme.CyberTextSecondary
import com.example.ui.theme.CyberVoid
import java.io.File

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun MayaSettingsSheet(
    settings: MayaSettings,
    memories: List<PersonalMemory>,
    isOverlayRunning: Boolean,
    isExportingZip: Boolean,
    onDismiss: () -> Unit,
    onPickPhoto: () -> Unit,
    onResetPhoto: () -> Unit,
    onSaveKeys: (geminiKey: String, elevenLabsKey: String, voiceId: String, wakeWords: String) -> Unit,
    onAddMemory: (String) -> Unit,
    onDeleteMemory: (String) -> Unit,
    onOpenDefaultAssistantSettings: () -> Unit,
    onToggleFloatingOrb: () -> Unit,
    onExportGitHubZip: () -> Unit
) {
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)

    var geminiKey by remember(settings.geminiApiKey) { mutableStateOf(settings.geminiApiKey) }
    var elevenKey by remember(settings.elevenLabsApiKey) { mutableStateOf(settings.elevenLabsApiKey) }
    var voiceId by remember(settings.elevenLabsVoiceId) { mutableStateOf(settings.elevenLabsVoiceId) }
    var wakeWords by remember(settings.wakeWordsRaw) { mutableStateOf(settings.wakeWordsRaw) }
    var newMemoryText by remember { mutableStateOf("") }
    var showGeminiKey by remember { mutableStateOf(false) }
    var showElevenKey by remember { mutableStateOf(false) }

    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = sheetState,
        containerColor = CyberSurface,
        contentColor = CyberTextPrimary,
        dragHandle = null,
        shape = RoundedCornerShape(topStart = 24.dp, topEnd = 24.dp)
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .navigationBarsPadding()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 20.dp, vertical = 16.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp)
        ) {
            // Header
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Text(
                    text = stringResource(R.string.settings_title),
                    style = MaterialTheme.typography.titleLarge,
                    color = CyberCyan
                )
                IconButton(
                    onClick = onDismiss,
                    modifier = Modifier.testTag("close_settings_button")
                ) {
                    Icon(
                        imageVector = Icons.Default.Close,
                        contentDescription = "Close",
                        tint = CyberTextSecondary
                    )
                }
            }

            HorizontalDivider(color = CyberBorder)

            // Section 1: Avatar / Photo Picker
            SectionHeader(text = stringResource(R.string.settings_section_avatar))
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(16.dp))
                    .background(CyberSurfaceElevated)
                    .border(1.dp, CyberBorder, RoundedCornerShape(16.dp))
                    .padding(12.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                val context = LocalContext.current
                val customFile = settings.avatarPath?.let { File(it) }?.takeIf { it.exists() }
                Box(
                    modifier = Modifier
                        .size(56.dp)
                        .clip(CircleShape)
                        .border(2.dp, CyberCyan, CircleShape)
                        .background(CyberVoid)
                ) {
                    if (customFile != null) {
                        AsyncImage(
                            model = ImageRequest.Builder(context)
                                .data(customFile)
                                .memoryCacheKey("preview_avatar_${settings.avatarVersion}")
                                .build(),
                            contentDescription = stringResource(R.string.orb_cd),
                            contentScale = ContentScale.Crop,
                            modifier = Modifier.fillMaxWidth()
                        )
                    } else {
                        Image(
                            painter = painterResource(id = R.drawable.img_maya_avatar_1796641096488),
                            contentDescription = stringResource(R.string.orb_cd),
                            contentScale = ContentScale.Crop,
                            modifier = Modifier.fillMaxWidth()
                        )
                    }
                }

                Column(
                    modifier = Modifier.weight(1f),
                    verticalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    Button(
                        onClick = onPickPhoto,
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(48.dp)
                            .testTag("pick_avatar_button"),
                        colors = ButtonDefaults.buttonColors(
                            containerColor = CyberCyan.copy(alpha = 0.16f),
                            contentColor = CyberCyan
                        ),
                        shape = RoundedCornerShape(12.dp)
                    ) {
                        Icon(Icons.Default.Image, contentDescription = null, modifier = Modifier.size(18.dp))
                        Spacer(Modifier.width(8.dp))
                        Text(stringResource(R.string.settings_pick_photo), style = MaterialTheme.typography.titleMedium)
                    }

                    if (customFile != null) {
                        OutlinedButton(
                            onClick = onResetPhoto,
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(40.dp)
                                .testTag("reset_avatar_button"),
                            border = androidx.compose.foundation.BorderStroke(1.dp, CyberBorder),
                            shape = RoundedCornerShape(10.dp)
                        ) {
                            Icon(Icons.Default.Refresh, contentDescription = null, modifier = Modifier.size(16.dp), tint = CyberTextSecondary)
                            Spacer(Modifier.width(6.dp))
                            Text(stringResource(R.string.settings_reset_photo), color = CyberTextSecondary)
                        }
                    }
                }
            }

            // Section 2: API Keys & Personality
            SectionHeader(text = stringResource(R.string.settings_section_keys))

            CyberTextField(
                value = geminiKey,
                onValueChange = { geminiKey = it },
                label = stringResource(R.string.settings_gemini_key_label),
                placeholder = stringResource(R.string.settings_gemini_key_hint),
                isSecret = !showGeminiKey,
                leadingIcon = { Icon(Icons.Default.Key, contentDescription = null, tint = CyberCyan) },
                trailingIcon = {
                    IconButton(onClick = { showGeminiKey = !showGeminiKey }) {
                        Icon(
                            imageVector = if (showGeminiKey) Icons.Default.VisibilityOff else Icons.Default.Visibility,
                            contentDescription = "Toggle visibility",
                            tint = CyberTextSecondary
                        )
                    }
                },
                testTag = "gemini_key_input"
            )

            CyberTextField(
                value = elevenKey,
                onValueChange = { elevenKey = it },
                label = stringResource(R.string.settings_elevenlabs_key_label),
                placeholder = stringResource(R.string.settings_elevenlabs_key_hint),
                isSecret = !showElevenKey,
                leadingIcon = { Icon(Icons.Default.RecordVoiceOver, contentDescription = null, tint = CyberCyan) },
                trailingIcon = {
                    IconButton(onClick = { showElevenKey = !showElevenKey }) {
                        Icon(
                            imageVector = if (showElevenKey) Icons.Default.VisibilityOff else Icons.Default.Visibility,
                            contentDescription = "Toggle visibility",
                            tint = CyberTextSecondary
                        )
                    }
                },
                testTag = "elevenlabs_key_input"
            )

            CyberTextField(
                value = voiceId,
                onValueChange = { voiceId = it },
                label = stringResource(R.string.settings_voice_id_label),
                placeholder = stringResource(R.string.settings_voice_id_hint),
                isSecret = false,
                testTag = "voice_id_input"
            )

            CyberTextField(
                value = wakeWords,
                onValueChange = { wakeWords = it },
                label = stringResource(R.string.settings_wake_word_label),
                placeholder = stringResource(R.string.settings_wake_word_hint),
                isSecret = false,
                testTag = "wake_word_input"
            )

            Button(
                onClick = { onSaveKeys(geminiKey, elevenKey, voiceId, wakeWords) },
                modifier = Modifier
                    .fillMaxWidth()
                    .height(50.dp)
                    .testTag("save_settings_button"),
                colors = ButtonDefaults.buttonColors(
                    containerColor = CyberCyan,
                    contentColor = CyberVoid
                ),
                shape = RoundedCornerShape(14.dp)
            ) {
                Icon(Icons.Default.Save, contentDescription = null, modifier = Modifier.size(18.dp))
                Spacer(Modifier.width(8.dp))
                Text(stringResource(R.string.settings_save), style = MaterialTheme.typography.labelLarge)
            }

            HorizontalDivider(color = CyberBorder)

            // Section 3: Saved Memories (Personal Memory Vault)
            SectionHeader(text = stringResource(R.string.settings_section_memories))

            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                OutlinedTextField(
                    value = newMemoryText,
                    onValueChange = { newMemoryText = it },
                    placeholder = {
                        Text(
                            stringResource(R.string.settings_add_memory_hint),
                            color = CyberTextSecondary.copy(alpha = 0.55f),
                            style = MaterialTheme.typography.bodyMedium
                        )
                    },
                    singleLine = true,
                    shape = RoundedCornerShape(12.dp),
                    colors = OutlinedTextFieldDefaults.colors(
                        focusedBorderColor = CyberEmerald,
                        unfocusedBorderColor = CyberBorder,
                        focusedTextColor = CyberTextPrimary,
                        unfocusedTextColor = CyberTextPrimary,
                        cursorColor = CyberEmerald,
                        focusedContainerColor = CyberVoid.copy(alpha = 0.85f),
                        unfocusedContainerColor = CyberVoid.copy(alpha = 0.65f)
                    ),
                    modifier = Modifier
                        .weight(1f)
                        .testTag("add_memory_input")
                )

                Button(
                    onClick = {
                        if (newMemoryText.isNotBlank()) {
                            onAddMemory(newMemoryText)
                            newMemoryText = ""
                        }
                    },
                    modifier = Modifier
                        .height(52.dp)
                        .testTag("add_memory_button"),
                    colors = ButtonDefaults.buttonColors(
                        containerColor = CyberEmerald.copy(alpha = 0.22f),
                        contentColor = CyberEmerald
                    ),
                    shape = RoundedCornerShape(12.dp)
                ) {
                    Icon(Icons.Default.Add, contentDescription = stringResource(R.string.settings_add_memory_btn))
                }
            }

            if (memories.isEmpty()) {
                Text(
                    text = stringResource(R.string.settings_no_memories),
                    style = MaterialTheme.typography.bodyMedium,
                    color = CyberTextSecondary
                )
            } else {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    memories.forEach { mem ->
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clip(RoundedCornerShape(12.dp))
                                .background(CyberSurfaceElevated)
                                .border(1.dp, CyberEmerald.copy(alpha = 0.3f), RoundedCornerShape(12.dp))
                                .padding(horizontal = 12.dp, vertical = 8.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            Icon(
                                imageVector = Icons.Default.Psychology,
                                contentDescription = null,
                                tint = CyberEmerald,
                                modifier = Modifier.size(18.dp)
                            )
                            Text(
                                text = mem.text,
                                style = MaterialTheme.typography.bodyMedium,
                                color = CyberTextPrimary,
                                modifier = Modifier.weight(1f)
                            )
                            IconButton(
                                onClick = { onDeleteMemory(mem.id) },
                                modifier = Modifier.size(36.dp)
                            ) {
                                Icon(
                                    imageVector = Icons.Default.DeleteOutline,
                                    contentDescription = "Delete memory",
                                    tint = CyberDanger.copy(alpha = 0.85f),
                                    modifier = Modifier.size(18.dp)
                                )
                            }
                        }
                    }
                }
            }

            HorizontalDivider(color = CyberBorder)

            // Section 4: Android System Permissions & GitHub Export
            SectionHeader(text = stringResource(R.string.settings_section_system))

            OutlinedButton(
                onClick = onOpenDefaultAssistantSettings,
                modifier = Modifier
                    .fillMaxWidth()
                    .height(52.dp)
                    .testTag("default_assistant_button"),
                border = androidx.compose.foundation.BorderStroke(1.dp, CyberCyan.copy(alpha = 0.55f)),
                shape = RoundedCornerShape(14.dp)
            ) {
                Icon(Icons.Default.Assistant, contentDescription = null, tint = CyberCyan, modifier = Modifier.size(20.dp))
                Spacer(Modifier.width(10.dp))
                Text(
                    text = stringResource(R.string.settings_default_assistant),
                    color = CyberTextPrimary,
                    style = MaterialTheme.typography.bodyMedium
                )
            }

            Button(
                onClick = onToggleFloatingOrb,
                modifier = Modifier
                    .fillMaxWidth()
                    .height(52.dp)
                    .testTag("floating_orb_button"),
                colors = ButtonDefaults.buttonColors(
                    containerColor = if (isOverlayRunning) CyberDanger.copy(alpha = 0.22f) else CyberEmerald.copy(alpha = 0.18f),
                    contentColor = if (isOverlayRunning) CyberDanger else CyberEmerald
                ),
                shape = RoundedCornerShape(14.dp)
            ) {
                Icon(Icons.Default.BubbleChart, contentDescription = null, modifier = Modifier.size(20.dp))
                Spacer(Modifier.width(10.dp))
                Text(
                    text = stringResource(
                        if (isOverlayRunning) R.string.settings_floating_orb_stop
                        else R.string.settings_floating_orb_enable
                    ),
                    style = MaterialTheme.typography.bodyMedium
                )
            }

            Button(
                onClick = onExportGitHubZip,
                enabled = !isExportingZip,
                modifier = Modifier
                    .fillMaxWidth()
                    .height(52.dp)
                    .testTag("export_zip_button"),
                colors = ButtonDefaults.buttonColors(
                    containerColor = CyberBlue.copy(alpha = 0.28f),
                    contentColor = CyberTextPrimary
                ),
                shape = RoundedCornerShape(14.dp)
            ) {
                if (isExportingZip) {
                    CircularProgressIndicator(
                        modifier = Modifier.size(18.dp),
                        color = CyberCyan,
                        strokeWidth = 2.dp
                    )
                } else {
                    Icon(Icons.Default.Download, contentDescription = null, tint = CyberCyan, modifier = Modifier.size(20.dp))
                }
                Spacer(Modifier.width(10.dp))
                Text(
                    text = stringResource(R.string.settings_export_zip),
                    style = MaterialTheme.typography.bodyMedium
                )
            }

            Text(
                text = "Package ID: com.akshay.maya.cyberorb • Zero Firebase • Local Offline-First",
                style = MaterialTheme.typography.labelSmall,
                color = CyberTextSecondary.copy(alpha = 0.7f),
                modifier = Modifier.align(Alignment.CenterHorizontally)
            )

            Spacer(Modifier.height(8.dp))
        }
    }
}

@Composable
private fun SectionHeader(text: String) {
    Text(
        text = text,
        style = MaterialTheme.typography.labelSmall,
        color = CyberCyan
    )
}

@Composable
private fun CyberTextField(
    value: String,
    onValueChange: (String) -> Unit,
    label: String,
    placeholder: String,
    isSecret: Boolean,
    testTag: String,
    leadingIcon: (@Composable () -> Unit)? = null,
    trailingIcon: (@Composable () -> Unit)? = null
) {
    OutlinedTextField(
        value = value,
        onValueChange = onValueChange,
        label = { Text(label, style = MaterialTheme.typography.bodyMedium) },
        placeholder = { Text(placeholder, color = CyberTextSecondary.copy(alpha = 0.55f), style = MaterialTheme.typography.bodyMedium) },
        singleLine = true,
        visualTransformation = if (isSecret) PasswordVisualTransformation() else VisualTransformation.None,
        leadingIcon = leadingIcon,
        trailingIcon = trailingIcon,
        shape = RoundedCornerShape(12.dp),
        colors = OutlinedTextFieldDefaults.colors(
            focusedBorderColor = CyberCyan,
            unfocusedBorderColor = CyberBorder,
            focusedLabelColor = CyberCyan,
            unfocusedLabelColor = CyberTextSecondary,
            focusedTextColor = CyberTextPrimary,
            unfocusedTextColor = CyberTextPrimary,
            cursorColor = CyberCyan,
            focusedContainerColor = CyberVoid.copy(alpha = 0.85f),
            unfocusedContainerColor = CyberVoid.copy(alpha = 0.65f)
        ),
        modifier = Modifier
            .fillMaxWidth()
            .testTag(testTag)
    )
}
