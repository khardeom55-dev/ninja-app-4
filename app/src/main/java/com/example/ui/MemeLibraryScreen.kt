package com.example.ui

import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.data.MemeAsset
import com.example.data.MemeCategory
import com.example.data.MemeMediaType
import com.example.ui.theme.*

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun MemeLibraryScreen(
    viewModel: EditorViewModel,
    onNavigateBack: () -> Unit
) {
    val memes by viewModel.memes.collectAsStateWithLifecycle()
    var selectedCategoryFilter by remember { mutableStateOf<MemeCategory?>(null) }
    var showAddDialog by remember { mutableStateOf(false) }
    var pendingImportUri by remember { mutableStateOf<Uri?>(null) }
    var memeToReplace by remember { mutableStateOf<MemeAsset?>(null) }

    val filePickerLauncher = rememberLauncherForActivityResult(ActivityResultContracts.GetContent()) { uri: Uri? ->
        if (uri != null) {
            if (memeToReplace != null) {
                viewModel.replaceMemeAsset(
                    oldMeme = memeToReplace!!,
                    newTitle = memeToReplace!!.title,
                    newFilePath = uri.toString(),
                    mediaType = memeToReplace!!.mediaType,
                    category = memeToReplace!!.category
                )
                memeToReplace = null
            } else {
                pendingImportUri = uri
                showAddDialog = true
            }
        }
    }

    val filteredMemes = if (selectedCategoryFilter == null) {
        memes
    } else {
        memes.filter { it.category == selectedCategoryFilter }
    }

    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text("MEME & SOUND LIBRARY", color = NinjaTextWhite, fontWeight = FontWeight.Bold) },
                navigationIcon = {
                    IconButton(onClick = onNavigateBack, modifier = Modifier.testTag("back_btn")) {
                        Icon(Icons.Default.ArrowBack, contentDescription = "Back", tint = NinjaTextWhite)
                    }
                },
                colors = TopAppBarDefaults.topAppBarColors(containerColor = NinjaDarkBackground)
            )
        },
        floatingActionButton = {
            FloatingActionButton(
                onClick = { filePickerLauncher.launch("*/*") },
                containerColor = NinjaRedPrimary,
                contentColor = NinjaTextWhite,
                modifier = Modifier.testTag("add_meme_fab")
            ) {
                Icon(Icons.Default.Add, contentDescription = "Import Meme / Sound")
            }
        },
        containerColor = NinjaDarkBackground
    ) { padding ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(padding)
                .padding(horizontal = 16.dp)
        ) {
            // Category Filter Scrollable Row
            ScrollableTabRow(
                selectedTabIndex = if (selectedCategoryFilter == null) 0 else selectedCategoryFilter!!.ordinal + 1,
                containerColor = NinjaDarkBackground,
                contentColor = NinjaRedGlow,
                edgePadding = 0.dp
            ) {
                Tab(
                    selected = selectedCategoryFilter == null,
                    onClick = { selectedCategoryFilter = null },
                    text = { Text("ALL", fontWeight = FontWeight.Bold) }
                )
                MemeCategory.entries.forEach { category ->
                    Tab(
                        selected = selectedCategoryFilter == category,
                        onClick = { selectedCategoryFilter = category },
                        text = { Text(category.name, fontWeight = FontWeight.Bold) }
                    )
                }
            }

            Spacer(modifier = Modifier.height(16.dp))

            if (filteredMemes.isEmpty()) {
                Box(
                    modifier = Modifier.fillMaxSize(),
                    contentAlignment = Alignment.Center
                ) {
                    Column(
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.spacedBy(12.dp)
                    ) {
                        Icon(
                            imageVector = Icons.Default.SentimentVerySatisfied,
                            contentDescription = null,
                            tint = NinjaRedPrimary,
                            modifier = Modifier.size(64.dp)
                        )
                        Text(
                            text = "NO ASSETS IN THIS CATEGORY",
                            style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Bold),
                            color = NinjaTextWhite
                        )
                        Text(
                            text = "Tap the + button to import custom PNG, JPG, WEBP, GIF, MP4, MP3, WAV, AAC, M4A files.",
                            style = MaterialTheme.typography.bodySmall,
                            color = NinjaTextMuted,
                            modifier = Modifier.padding(horizontal = 32.dp),
                            textAlign = androidx.compose.ui.text.style.TextAlign.Center
                        )
                    }
                }
            } else {
                LazyColumn(
                    verticalArrangement = Arrangement.spacedBy(10.dp),
                    contentPadding = PaddingValues(bottom = 80.dp)
                ) {
                    items(filteredMemes, key = { it.id }) { meme ->
                        MemeItemCard(
                            meme = meme,
                            onDelete = { viewModel.deleteMemeAsset(meme) },
                            onReplace = {
                                memeToReplace = meme
                                filePickerLauncher.launch("*/*")
                            },
                            onVolumeChange = { vol, muted ->
                                viewModel.updateMemeAssetVolume(meme, vol, muted)
                            }
                        )
                    }
                }
            }
        }
    }

    // Category Selector Dialog on File Import
    if (showAddDialog && pendingImportUri != null) {
        var memeTitle by remember { mutableStateOf("Custom Asset") }
        var chosenCategory by remember { mutableStateOf(MemeCategory.FUNNY) }
        var chosenType by remember { mutableStateOf(MemeMediaType.IMAGE) }

        AlertDialog(
            onDismissRequest = {
                showAddDialog = false
                pendingImportUri = null
            },
            title = { Text("Import Meme / Sound Asset", color = NinjaTextWhite, fontWeight = FontWeight.Bold) },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                    OutlinedTextField(
                        value = memeTitle,
                        onValueChange = { memeTitle = it },
                        label = { Text("Title / Name") },
                        colors = OutlinedTextFieldDefaults.colors(
                            focusedBorderColor = NinjaRedPrimary,
                            unfocusedBorderColor = NinjaCardOutline,
                            focusedTextColor = NinjaTextWhite,
                            unfocusedTextColor = NinjaTextWhite
                        )
                    )

                    Text("Select Category:", color = NinjaTextWhite, style = MaterialTheme.typography.labelLarge)
                    androidx.compose.foundation.lazy.LazyRow(
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        items(MemeCategory.entries.size) { idx ->
                            val cat = MemeCategory.entries[idx]
                            FilterChip(
                                selected = chosenCategory == cat,
                                onClick = { chosenCategory = cat },
                                label = { Text(cat.name, fontSize = 10.sp) }
                            )
                        }
                    }

                    Text("Media Type:", color = NinjaTextWhite, style = MaterialTheme.typography.labelLarge)
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        MemeMediaType.entries.forEach { type ->
                            FilterChip(
                                selected = chosenType == type,
                                onClick = { chosenType = type },
                                label = { Text(type.name) }
                            )
                        }
                    }
                }
            },
            confirmButton = {
                Button(
                    onClick = {
                        viewModel.addMemeAsset(
                            title = memeTitle,
                            filePath = pendingImportUri.toString(),
                            mediaType = chosenType,
                            category = chosenCategory
                        )
                        showAddDialog = false
                        pendingImportUri = null
                    },
                    colors = ButtonDefaults.buttonColors(containerColor = NinjaRedPrimary)
                ) {
                    Text("SAVE ASSET")
                }
            },
            dismissButton = {
                TextButton(
                    onClick = {
                        showAddDialog = false
                        pendingImportUri = null
                    }
                ) {
                    Text("CANCEL", color = NinjaTextMuted)
                }
            },
            containerColor = NinjaDarkSurface
        )
    }
}

@Composable
fun MemeItemCard(
    meme: MemeAsset,
    onDelete: () -> Unit,
    onReplace: () -> Unit = {},
    onVolumeChange: (Float, Boolean) -> Unit = { _, _ -> }
) {
    var isPreviewing by remember { mutableStateOf(false) }
    var volume by remember(meme.volume) { mutableFloatStateOf(meme.volume) }
    var isMuted by remember(meme.isMuted) { mutableStateOf(meme.isMuted) }

    Card(
        modifier = Modifier
            .fillMaxWidth()
            .testTag("meme_item_${meme.id}"),
        shape = RoundedCornerShape(16.dp),
        colors = CardDefaults.cardColors(containerColor = NinjaDarkSurface),
        border = androidx.compose.foundation.BorderStroke(1.dp, NinjaCardOutline)
    ) {
        Column(modifier = Modifier.padding(16.dp)) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Box(
                        modifier = Modifier
                            .size(40.dp)
                            .background(NinjaDarkSurfaceVariant, CircleShape),
                        contentAlignment = Alignment.Center
                    ) {
                        Icon(
                            imageVector = when (meme.mediaType) {
                                MemeMediaType.IMAGE -> Icons.Default.Image
                                MemeMediaType.AUDIO -> Icons.Default.Audiotrack
                                MemeMediaType.VIDEO -> Icons.Default.Videocam
                            },
                            contentDescription = null,
                            tint = NinjaRedGlow,
                            modifier = Modifier.size(20.dp)
                        )
                    }

                    Spacer(modifier = Modifier.width(12.dp))

                    Column {
                        Text(meme.title, color = NinjaTextWhite, fontWeight = FontWeight.Bold)
                        Text("${meme.category.name} | ${meme.mediaType.name}", style = MaterialTheme.typography.labelSmall, color = NinjaTextMuted)
                    }
                }

                Row {
                    IconButton(onClick = { isPreviewing = !isPreviewing }) {
                        Icon(
                            imageVector = if (isPreviewing) Icons.Default.VisibilityOff else Icons.Default.PlayArrow,
                            contentDescription = "Preview",
                            tint = NinjaRedGlow
                        )
                    }
                    IconButton(onClick = onReplace) {
                        Icon(Icons.Default.Refresh, contentDescription = "Replace", tint = NinjaTextWhite)
                    }
                    IconButton(onClick = onDelete) {
                        Icon(Icons.Default.Delete, contentDescription = "Delete", tint = NinjaRedGlow)
                    }
                }
            }

            if (isPreviewing) {
                Spacer(modifier = Modifier.height(8.dp))
                Surface(
                    color = NinjaDarkBackground,
                    shape = RoundedCornerShape(8.dp),
                    modifier = Modifier.fillMaxWidth().padding(vertical = 4.dp)
                ) {
                    Row(
                        modifier = Modifier.padding(8.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Text("▶️ Preview Active (${meme.mediaType.name})", style = MaterialTheme.typography.labelSmall, color = NinjaRedGlow)
                        TextButton(onClick = { isPreviewing = false }) {
                            Text("CLOSE PREVIEW", fontSize = 10.sp, color = NinjaTextMuted)
                        }
                    }
                }
            }

            if (meme.mediaType == MemeMediaType.AUDIO || meme.mediaType == MemeMediaType.VIDEO) {
                Spacer(modifier = Modifier.height(8.dp))
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    modifier = Modifier.fillMaxWidth()
                ) {
                    IconButton(
                        onClick = {
                            isMuted = !isMuted
                            onVolumeChange(volume, isMuted)
                        }
                    ) {
                        Icon(
                            imageVector = if (isMuted || volume == 0f) Icons.Default.VolumeOff else Icons.Default.VolumeUp,
                            contentDescription = "Mute",
                            tint = NinjaTextMuted,
                            modifier = Modifier.size(18.dp)
                        )
                    }
                    Slider(
                        value = volume,
                        onValueChange = {
                            volume = it
                            if (volume > 0f) isMuted = false
                            onVolumeChange(volume, isMuted)
                        },
                        valueRange = 0f..2f,
                        modifier = Modifier.weight(1f),
                        colors = SliderDefaults.colors(thumbColor = NinjaRedGlow, activeTrackColor = NinjaRedPrimary)
                    )
                    Text(
                        text = if (isMuted) "MUTED" else "${(volume * 100).toInt()}%",
                        style = MaterialTheme.typography.labelSmall,
                        color = NinjaTextMuted,
                        modifier = Modifier.width(48.dp)
                    )
                }
            }
        }
    }
}
