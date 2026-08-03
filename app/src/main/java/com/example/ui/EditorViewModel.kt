package com.example.ui

import android.app.Application
import android.net.Uri
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import androidx.work.Data
import androidx.work.OneTimeWorkRequestBuilder
import androidx.work.WorkManager
import com.example.data.*
import com.example.editor.VideoAnalyzer
import com.example.editor.VideoMetadata
import com.example.worker.VideoExportWorker
import kotlinx.coroutines.flow.*
import kotlinx.coroutines.launch

class EditorViewModel(application: Application) : AndroidViewModel(application) {

    private val db = AppDatabase.getInstance(application)
    private val workManager by lazy {
        try {
            WorkManager.getInstance(application)
        } catch (e: IllegalStateException) {
            androidx.work.WorkManager.initialize(
                application,
                androidx.work.Configuration.Builder().build()
            )
            WorkManager.getInstance(application)
        }
    }
    private val analyzer = VideoAnalyzer(application)

    val settings: StateFlow<EditorSettings> = db.settingsDao().getSettingsFlow()
        .map { it ?: EditorSettings() }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), EditorSettings())

    val memes: StateFlow<List<MemeAsset>> = db.memeDao().getAllMemesFlow()
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    val projects: StateFlow<List<ExportProject>> = db.exportDao().getAllProjectsFlow()
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    val activeProject: StateFlow<ExportProject?> = db.exportDao().getActiveProjectFlow()
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), null)

    private val _selectedVideoUri = MutableStateFlow<Uri?>(null)
    val selectedVideoUri: StateFlow<Uri?> = _selectedVideoUri.asStateFlow()

    private val _selectedVideoMetadata = MutableStateFlow<VideoMetadata?>(null)
    val selectedVideoMetadata: StateFlow<VideoMetadata?> = _selectedVideoMetadata.asStateFlow()

    private val _selectedOutputMode = MutableStateFlow(OutputMode.SHORTS)
    val selectedOutputMode: StateFlow<OutputMode> = _selectedOutputMode.asStateFlow()

    private val _selectedQuality = MutableStateFlow(ExportQuality.P1080)
    val selectedQuality: StateFlow<ExportQuality> = _selectedQuality.asStateFlow()

    private val _isAnalyzing = MutableStateFlow(false)
    val isAnalyzing: StateFlow<Boolean> = _isAnalyzing.asStateFlow()

    private val _analysisResult = MutableStateFlow<com.example.editor.AiVideoAnalysisResult?>(null)
    val analysisResult: StateFlow<com.example.editor.AiVideoAnalysisResult?> = _analysisResult.asStateFlow()

    fun selectVideo(uri: Uri) {
        _isAnalyzing.value = true
        viewModelScope.launch(kotlinx.coroutines.Dispatchers.IO) {
            try {
                val app = getApplication<Application>()
                val sourceDir = java.io.File(app.filesDir, "source_videos")
                if (!sourceDir.exists()) sourceDir.mkdirs()

                var fileName = "gameplay_${System.currentTimeMillis()}.mp4"
                if (uri.scheme == "content") {
                    app.contentResolver.query(uri, null, null, null, null)?.use { cursor ->
                        val nameIndex = cursor.getColumnIndex(android.provider.OpenableColumns.DISPLAY_NAME)
                        if (nameIndex != -1 && cursor.moveToFirst()) {
                            fileName = cursor.getString(nameIndex)
                        }
                    }
                } else if (uri.scheme == "file") {
                    uri.lastPathSegment?.let { fileName = it }
                }

                val localFile = java.io.File(sourceDir, fileName)

                if (uri.scheme == "content") {
                    app.contentResolver.openInputStream(uri)?.use { input ->
                        localFile.outputStream().use { output ->
                            input.copyTo(output)
                        }
                    }
                } else if (uri.scheme == "file") {
                    val srcFile = java.io.File(uri.path ?: "")
                    if (srcFile.exists() && srcFile.absolutePath != localFile.absolutePath) {
                        srcFile.copyTo(localFile, overwrite = true)
                    }
                }

                val targetUri = if (localFile.exists() && localFile.length() > 0) Uri.fromFile(localFile) else uri
                _selectedVideoUri.value = targetUri

                val metadata = analyzer.extractMetadata(targetUri)
                _selectedVideoMetadata.value = metadata

                val peaks = analyzer.analyzeAudioPeaks(targetUri, metadata.durationMs)
                val frameSamples = analyzer.analyzeFrameSamples(targetUri, metadata.durationMs)
                val currentSettings = settings.value

                val aiResult = if (currentSettings.editMode == EditMode.ONLINE_AI) {
                    com.example.editor.AiBackendService(app).analyzeVideoOnline(metadata, peaks, currentSettings.selectedGameType)
                } else {
                    com.example.editor.AiBackendService(app).fallbackOfflineAnalysis(metadata, peaks, currentSettings.selectedGameType, "Offline Basic Mode", frameSamples)
                }
                _analysisResult.value = aiResult
            } catch (e: Exception) {
                android.util.Log.e("EditorViewModel", "Error copying or analyzing video", e)
                _selectedVideoUri.value = uri
                val metadata = analyzer.extractMetadata(uri)
                _selectedVideoMetadata.value = metadata
            } finally {
                _isAnalyzing.value = false
            }
        }
    }

    fun setOutputMode(mode: OutputMode) {
        _selectedOutputMode.value = mode
    }

    fun setQuality(quality: ExportQuality) {
        _selectedQuality.value = quality
    }

    fun setEditMode(editMode: EditMode) {
        viewModelScope.launch {
            val current = settings.value
            db.settingsDao().insertOrUpdateSettings(current.copy(editMode = editMode))
        }
    }

    fun setEditIntensity(intensity: EditIntensity) {
        viewModelScope.launch {
            val current = settings.value
            db.settingsDao().insertOrUpdateSettings(current.copy(editIntensity = intensity))
        }
    }

    fun setSelectedGameType(gameType: GameType) {
        viewModelScope.launch {
            val current = settings.value
            db.settingsDao().insertOrUpdateSettings(current.copy(selectedGameType = gameType))
        }
    }

    fun updateMemeFrequency(frequency: MemeFrequency) {
        viewModelScope.launch {
            val current = settings.value
            db.settingsDao().insertOrUpdateSettings(current.copy(memeFrequency = frequency))
        }
    }

    fun toggleMasterMemes(enabled: Boolean) {
        viewModelScope.launch {
            val current = settings.value
            db.settingsDao().insertOrUpdateSettings(current.copy(masterMemesEnabled = enabled))
        }
    }

    fun updateSettings(newSettings: EditorSettings) {
        viewModelScope.launch {
            db.settingsDao().insertOrUpdateSettings(newSettings)
        }
    }

    fun startAutoEdit() {
        val uri = selectedVideoUri.value ?: return
        val metadata = selectedVideoMetadata.value ?: return

        viewModelScope.launch {
            val currentSettings = settings.value
            val project = ExportProject(
                title = metadata.fileName.replace(".mp4", "", ignoreCase = true),
                sourceVideoUri = uri.toString(),
                outputType = selectedOutputMode.value,
                quality = selectedQuality.value,
                editMode = currentSettings.editMode,
                gameType = currentSettings.selectedGameType,
                durationMs = metadata.durationMs,
                status = ExportStatus.QUEUED
            )

            val projectId = db.exportDao().insertProject(project)

            val inputData = Data.Builder()
                .putLong(VideoExportWorker.KEY_PROJECT_ID, projectId)
                .build()

            val workRequest = OneTimeWorkRequestBuilder<VideoExportWorker>()
                .setInputData(inputData)
                .addTag("export_project_$projectId")
                .build()

            workManager.enqueue(workRequest)
        }
    }

    fun cancelExport(projectId: Long) {
        viewModelScope.launch {
            workManager.cancelAllWorkByTag("export_project_$projectId")
            db.exportDao().updateProgress(projectId, 0, ExportStatus.CANCELLED, errorMsg = "Cancelled by user")
        }
    }

    fun retryExport(project: ExportProject) {
        viewModelScope.launch {
            db.exportDao().updateProgress(project.id, 0, ExportStatus.QUEUED, errorMsg = null)

            val inputData = Data.Builder()
                .putLong(VideoExportWorker.KEY_PROJECT_ID, project.id)
                .build()

            val workRequest = OneTimeWorkRequestBuilder<VideoExportWorker>()
                .setInputData(inputData)
                .addTag("export_project_${project.id}")
                .build()

            workManager.enqueue(workRequest)
        }
    }

    fun addMemeAsset(title: String, filePath: String, mediaType: MemeMediaType, category: MemeCategory, volume: Float = 1.0f, isMuted: Boolean = false) {
        viewModelScope.launch {
            val meme = MemeAsset(
                title = title,
                filePath = filePath,
                mediaType = mediaType,
                category = category,
                volume = volume,
                isMuted = isMuted
            )
            db.memeDao().insertMeme(meme)
        }
    }

    fun replaceMemeAsset(oldMeme: MemeAsset, newTitle: String, newFilePath: String, mediaType: MemeMediaType, category: MemeCategory) {
        viewModelScope.launch {
            db.memeDao().deleteMeme(oldMeme)
            val newMeme = MemeAsset(
                title = newTitle,
                filePath = newFilePath,
                mediaType = mediaType,
                category = category
            )
            db.memeDao().insertMeme(newMeme)
        }
    }

    fun updateMemeAssetVolume(meme: MemeAsset, newVolume: Float, newIsMuted: Boolean) {
        viewModelScope.launch {
            val updated = meme.copy(volume = newVolume, isMuted = newIsMuted)
            db.memeDao().insertMeme(updated)
        }
    }

    fun deleteMemeAsset(meme: MemeAsset) {
        viewModelScope.launch {
            db.memeDao().deleteMeme(meme)
        }
    }

    fun importCaptionsFromSrtOrVtt(fileContent: String, isVtt: Boolean) {
        val parsed = if (isVtt) com.example.editor.CaptionEngine.parseVtt(fileContent) else com.example.editor.CaptionEngine.parseSrt(fileContent)
        val current = _analysisResult.value
        if (current != null) {
            _analysisResult.value = current.copy(captions = parsed)
        } else {
            _analysisResult.value = com.example.editor.AiVideoAnalysisResult(captions = parsed)
        }
    }

    fun updateCaptions(newCaptions: List<com.example.editor.AiCaptionItem>) {
        val current = _analysisResult.value
        if (current != null) {
            _analysisResult.value = current.copy(captions = newCaptions)
        } else {
            _analysisResult.value = com.example.editor.AiVideoAnalysisResult(captions = newCaptions)
        }
    }

    fun applyCaptionPresetStyle(presetStyle: com.example.data.CaptionPresetStyle) {
        val updated = com.example.editor.CaptionEngine.applyPresetStyle(presetStyle, settings.value)
        updateSettings(updated)
    }

    fun generateThumbnail(mode: String = "GAMING"): java.io.File? {
        val uri = selectedVideoUri.value ?: return null
        val result = analysisResult.value
        val ts = result?.thumbnailTimestampMs ?: 5000L
        val gType = settings.value.selectedGameType
        return com.example.editor.AiContentGenerator.generateThumbnailFile(getApplication(), uri, ts, gType, mode)
    }

    fun resetSettings() {
        viewModelScope.launch {
            db.settingsDao().insertOrUpdateSettings(EditorSettings())
        }
    }

    fun importCustomAsset(uri: Uri, type: String, title: String) {
        viewModelScope.launch(kotlinx.coroutines.Dispatchers.IO) {
            try {
                val app = getApplication<Application>()
                val targetDir = java.io.File(app.filesDir, type)
                if (!targetDir.exists()) targetDir.mkdirs()

                val ext = if (type == "logos" || type == "watermarks") ".png" else ".mp4"
                val fileName = "${type}_${System.currentTimeMillis()}$ext"
                val destFile = java.io.File(targetDir, fileName)

                if (uri.scheme == "content") {
                    app.contentResolver.openInputStream(uri)?.use { input ->
                        destFile.outputStream().use { output ->
                            input.copyTo(output)
                        }
                    }
                } else if (uri.scheme == "file") {
                    val srcFile = java.io.File(uri.path ?: "")
                    if (srcFile.exists()) srcFile.copyTo(destFile, overwrite = true)
                }

                if (destFile.exists() && destFile.length() > 0) {
                    val current = settings.value
                    when (type) {
                        "logos" -> updateSettings(current.copy(channelLogoPath = destFile.absolutePath))
                        "watermarks" -> updateSettings(current.copy(watermarkImagePath = destFile.absolutePath, isWatermarkEnabled = true))
                        "intros" -> updateSettings(current.copy(introVideoPath = destFile.absolutePath, isIntroEnabled = true))
                        "outros" -> updateSettings(current.copy(outroVideoPath = destFile.absolutePath, isOutroEnabled = true))
                        "music" -> updateSettings(current.copy(bgMusicPath = destFile.absolutePath, isBgMusicEnabled = true))
                        "memes" -> addMemeAsset(title, destFile.absolutePath, MemeMediaType.VIDEO, MemeCategory.FUNNY)
                        "sounds" -> addMemeAsset(title, destFile.absolutePath, MemeMediaType.AUDIO, MemeCategory.HEADSHOT)
                    }
                }
            } catch (e: Exception) {
                android.util.Log.e("EditorViewModel", "Failed to import asset $type", e)
            }
        }
    }

    fun deleteProject(project: ExportProject) {
        viewModelScope.launch {
            db.exportDao().deleteProject(project)
        }
    }
}
