package com.example.ui

import android.content.Context
import android.graphics.Bitmap
import android.util.Log
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.example.ai.AnalyzedComponentDraft
import com.example.ai.ComponentPhotoAnalyzer
import com.example.audio.SimulationAudioEngine
import com.example.data.CircuitDocument
import com.example.data.CircuitRepository
import com.example.data.LocalCircuitEntity
import com.example.data.LocalCircuitRepository
import com.example.data.SampleCircuitTemplate
import com.example.model.ComponentType
import com.example.model.CustomComponentDef
import com.example.model.CustomComponentRole
import com.example.model.DEFAULT_WIRE_COLORS
import com.example.model.DraftWireStub
import com.example.model.PhaseSystem
import com.example.model.PlacedComponent
import com.example.model.SimulationSnapshot
import com.example.model.Wire
import com.example.model.WireColorOption
import com.example.model.WirePoint
import com.example.model.resolvedDef
import com.example.model.resolvedHeightDp
import com.example.model.resolvedIsInteractive
import com.example.model.resolvedIsMomentary
import com.example.model.resolvedShortPrefix
import com.example.model.resolvedWidthDp
import com.example.model.snapToWorkbenchGrid
import com.example.simulation.CircuitSimulator
import com.example.ui.canvas.CustomComponentImageStore
import com.google.firebase.firestore.FirebaseFirestoreException
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import java.util.UUID

enum class ScreenRoute {
  WORKBENCH,
  PROJECTS,
}

sealed interface CloudCircuitsState {
  data object SignedOut : CloudCircuitsState
  data object Loading : CloudCircuitsState
  data class Success(val circuits: List<CircuitDocument>) : CloudCircuitsState
  data class Error(val message: String) : CloudCircuitsState
}

enum class SyncStatus {
  LOCAL_ONLY,
  IDLE,
  SYNCING,
  SYNCED,
  ERROR,
}

sealed interface AiAnalyzerUiState {
  data object Idle : AiAnalyzerUiState
  data class Analyzing(
    val bitmap: Bitmap,
    val stepMessage: String = "Analyzing Terminals...",
  ) : AiAnalyzerUiState
  data class Preview(
    val bitmap: Bitmap,
    val draft: AnalyzedComponentDraft,
    val editingDefId: String? = null,
  ) : AiAnalyzerUiState
  data class Error(
    val bitmap: Bitmap?,
    val message: String,
    val failedDuringBlockRender: Boolean = false,
  ) : AiAnalyzerUiState
}

data class WorkbenchUiState(
  val currentScreen: ScreenRoute = ScreenRoute.WORKBENCH,
  val activeCircuitId: String? = null,
  val activeLocalId: String? = null,
  val circuitTitle: String = "Untitled Circuit",
  val phaseSystem: PhaseSystem = PhaseSystem.THREE_PHASE_380V,
  val components: List<PlacedComponent> = emptyList(),
  val customComponents: Map<String, CustomComponentDef> = emptyMap(),
  val wires: List<Wire> = emptyList(),
  val draftStubs: List<DraftWireStub> = emptyList(),
  val selectedWireColor: WireColorOption = DEFAULT_WIRE_COLORS[5], // Red default
  val customWireColors: List<WireColorOption> = emptyList(),
  val showTutorialBanner: Boolean = true,
  val isRunning: Boolean = false,
  val simulation: SimulationSnapshot = SimulationSnapshot(),
  val motorAngleDeg: Float = 0f,
  val selectedComponentId: String? = null,
  val selectedWireId: String? = null,
  val selectedDraftStubId: String? = null,
  val canUndo: Boolean = false,
  val canRedo: Boolean = false,
  val autoSyncEnabled: Boolean = true,
  val syncStatus: SyncStatus = SyncStatus.LOCAL_ONLY,
  val statusMessage: String? = null,
  val soundEnabled: Boolean = true,
)

class WorkbenchViewModel(
  private val cloudRepository: CircuitRepository,
  private val localRepository: LocalCircuitRepository,
  private val currentUserId: String?, // null when user chooses to use app without email sync
  val userEmail: String?,
  val displayName: String?,
  private val soundEngine: SimulationAudioEngine = SimulationAudioEngine(),
) : ViewModel() {

  private data class CircuitSnapshot(
    val phaseSystem: PhaseSystem,
    val components: List<PlacedComponent>,
    val wires: List<Wire>,
  )

  private val simulator = CircuitSimulator()
  private val photoAnalyzer = ComponentPhotoAnalyzer()
  private var simJob: Job? = null
  private var autoSaveJob: Job? = null
  private val momentaryPressUntilMs = mutableMapOf<String, Long>()
  private val momentaryReleaseJobs = mutableMapOf<String, Job>()
  private val undoStack = ArrayDeque<CircuitSnapshot>()
  private val redoStack = ArrayDeque<CircuitSnapshot>()
  private var compDragStartSnapshot: CircuitSnapshot? = null
  private var wireDragStartSnapshot: CircuitSnapshot? = null

  private val isSignedIn: Boolean = !currentUserId.isNullOrBlank()

  private val _uiState = MutableStateFlow(
    WorkbenchUiState(
      syncStatus = if (isSignedIn) SyncStatus.IDLE else SyncStatus.LOCAL_ONLY,
    ),
  )
  val uiState: StateFlow<WorkbenchUiState> = _uiState.asStateFlow()

  private val _aiState = MutableStateFlow<AiAnalyzerUiState>(AiAnalyzerUiState.Idle)
  val aiState: StateFlow<AiAnalyzerUiState> = _aiState.asStateFlow()

  private fun WorkbenchUiState.toSnapshot(): CircuitSnapshot = CircuitSnapshot(
    phaseSystem = phaseSystem,
    components = components,
    wires = wires,
  )

  private fun pushUndoSnapshot(snapshot: CircuitSnapshot) {
    if (undoStack.lastOrNull() == snapshot) return
    undoStack.addLast(snapshot)
    while (undoStack.size > MAX_HISTORY_STEPS) {
      undoStack.removeFirst()
    }
    redoStack.clear()
  }

  private fun clearHistory() {
    undoStack.clear()
    redoStack.clear()
    compDragStartSnapshot = null
    wireDragStartSnapshot = null
  }

  val localCircuitsState: StateFlow<List<LocalCircuitEntity>> = localRepository.localCircuits
    .stateIn(
      scope = viewModelScope,
      started = SharingStarted.WhileSubscribed(5000L),
      initialValue = emptyList(),
    )

  // Strictly gate Firestore observation behind authenticated non-blank UID
  val cloudCircuitsState: StateFlow<CloudCircuitsState> = if (currentUserId.isNullOrBlank()) {
    flowOf<CloudCircuitsState>(CloudCircuitsState.SignedOut)
      .stateIn(
        scope = viewModelScope,
        started = SharingStarted.WhileSubscribed(5000L),
        initialValue = CloudCircuitsState.SignedOut,
      )
  } else {
    cloudRepository.observeCircuits(currentUserId)
      .map<List<CircuitDocument>, CloudCircuitsState> { CloudCircuitsState.Success(it) }
      .catch { error ->
        val firestoreError = generateSequence(error) { it.cause }
          .filterIsInstance<FirebaseFirestoreException>()
          .firstOrNull()
        if (firestoreError == null && error is CancellationException) throw error
        val rootError = firestoreError ?: error
        Log.w(TAG, "Error observing cloud circuits", rootError)
        emit(CloudCircuitsState.Error(rootError.message ?: "Failed to sync circuits"))
      }
      .stateIn(
        scope = viewModelScope,
        started = SharingStarted.WhileSubscribed(5000L),
        initialValue = CloudCircuitsState.Loading,
      )
  }

  init {
    localRepository.customComponents?.let { flow ->
      viewModelScope.launch {
        flow.collect { list ->
          _uiState.update { st -> st.copy(customComponents = list.associateBy { it.id }) }
        }
      }
    }
    if (!currentUserId.isNullOrBlank()) {
      viewModelScope.launch {
        cloudRepository.ensureUserProfile(
          userId = currentUserId,
          email = userEmail ?: "user@simulub.app",
          displayName = displayName ?: "User",
        )
        syncUnsyncedLocalCircuits(currentUserId)
      }
    }
  }

  private suspend fun syncUnsyncedLocalCircuits(uid: String) {
    val unsynced = localRepository.getUnsyncedCircuits()
    if (unsynced.isEmpty()) return
    _uiState.update { it.copy(syncStatus = SyncStatus.SYNCING) }
    var anyFailure = false
    for (local in unsynced) {
      val result = cloudRepository.saveCircuit(
        userId = uid,
        circuitId = null,
        title = local.title,
        phaseSystem = local.toPhaseSystem(),
        components = local.toPlacedComponents(),
        wires = local.toWires(),
      )
      result.onSuccess { cloudId ->
        localRepository.linkCloudId(local.id, cloudId)
      }.onFailure {
        anyFailure = true
      }
    }
    _uiState.update {
      it.copy(syncStatus = if (anyFailure) SyncStatus.ERROR else SyncStatus.SYNCED)
    }
  }

  fun navigateTo(screen: ScreenRoute) {
    if (screen == ScreenRoute.PROJECTS) {
      if (_uiState.value.isRunning) {
        stopSimulation()
      }
      val st = _uiState.value
      if (st.components.isNotEmpty() || st.wires.isNotEmpty()) {
        autoSaveJob?.cancel()
        viewModelScope.launch {
          performSave(titleOverride = null, showToast = false)
        }
      }
    }
    _uiState.update { it.copy(currentScreen = screen) }
  }

  fun dismissTutorialBanner() {
    _uiState.update { it.copy(showTutorialBanner = false) }
  }

  fun toggleSound() {
    val next = !_uiState.value.soundEnabled
    soundEngine.setSoundEnabled(next)
    _uiState.update { it.copy(soundEnabled = next) }
    if (next) soundEngine.playSwitchClick(true)
  }

  fun togglePhaseSystem() {
    _uiState.update { state ->
      pushUndoSnapshot(state.toSnapshot())
      val next = if (state.phaseSystem == PhaseSystem.THREE_PHASE_380V) {
        PhaseSystem.SINGLE_PHASE_220V
      } else {
        PhaseSystem.THREE_PHASE_380V
      }
      state.copy(
        phaseSystem = next,
        canUndo = undoStack.isNotEmpty(),
        canRedo = redoStack.isNotEmpty(),
      )
    }
    scheduleAutoSave()
  }

  fun selectWireColor(option: WireColorOption) {
    _uiState.update { it.copy(selectedWireColor = option) }
  }

  fun addCustomWireColor(colorHex: Long) {
    val option = WireColorOption(
      id = "custom_${colorHex.toString(16)}",
      name = "Custom",
      colorHex = colorHex,
      isPeStripe = false,
    )
    _uiState.update {
      it.copy(
        customWireColors = (it.customWireColors + option).distinctBy { c -> c.colorHex }.takeLast(4),
        selectedWireColor = option,
      )
    }
  }

  fun addComponent(
    type: ComponentType,
    preferredX: Float? = null,
    preferredY: Float? = null,
  ) {
    if (_uiState.value.isRunning) stopSimulation()
    _uiState.update { state ->
      pushUndoSnapshot(state.toSnapshot())
      val count = state.components.count { it.resolvedShortPrefix(state.customComponents) == type.shortPrefix } + 1
      val (startX, startY) = findFreeGridSlot(
        targetW = type.widthDp,
        targetH = type.heightDp,
        existing = state.components,
        customDefs = state.customComponents,
        preferredX = preferredX,
        preferredY = preferredY,
      )
      val defaultOn = type.name.startsWith("MCB_") ||
        type.name.startsWith("RCD_") ||
        type.name.startsWith("FUSE_") ||
        type == ComponentType.CHINT_RCBO_1PN ||
        type == ComponentType.GFCI_OUTLET ||
        type == ComponentType.SWITCHED_SOCKET ||
        type == ComponentType.MCCB ||
        type == ComponentType.MPCB ||
        type == ComponentType.MAIN_ELECTRICAL_PANEL ||
        type.name.startsWith("DISCONNECTOR")
      val newComp = PlacedComponent(
        id = "c_${UUID.randomUUID().toString().take(8)}",
        type = type,
        x = startX,
        y = startY,
        label = "${type.shortPrefix}$count",
        isOn = defaultOn,
      )
      state.copy(
        components = state.components + newComp,
        selectedComponentId = newComp.id,
        selectedWireId = null,
        selectedDraftStubId = null,
        statusMessage = "${type.displayName} (${newComp.label}) added",
        canUndo = undoStack.isNotEmpty(),
        canRedo = redoStack.isNotEmpty(),
      )
    }
    soundEngine.playUiTap()
    scheduleAutoSave()
  }

  fun addCustomComponent(
    def: CustomComponentDef,
    preferredX: Float? = null,
    preferredY: Float? = null,
  ) {
    if (_uiState.value.isRunning) stopSimulation()
    _uiState.update { state ->
      pushUndoSnapshot(state.toSnapshot())
      val count = state.components.count { it.resolvedShortPrefix(state.customComponents) == def.shortPrefix } + 1
      val (startX, startY) = findFreeGridSlot(
        targetW = def.widthDp,
        targetH = def.heightDp,
        existing = state.components,
        customDefs = state.customComponents + (def.id to def),
        preferredX = preferredX,
        preferredY = preferredY,
      )
      val defaultOn = def.role == CustomComponentRole.BREAKER
      val newComp = PlacedComponent(
        id = "c_${UUID.randomUUID().toString().take(8)}",
        type = ComponentType.CUSTOM_PHOTO,
        x = startX,
        y = startY,
        label = "${def.shortPrefix}$count",
        isOn = defaultOn,
        timerSeconds = def.timerSecondsDefault,
        customDefId = def.id,
      )
      state.copy(
        components = state.components + newComp,
        customComponents = state.customComponents + (def.id to def),
        selectedComponentId = newComp.id,
        selectedWireId = null,
        selectedDraftStubId = null,
        statusMessage = "${def.displayName} (${newComp.label}) added",
        canUndo = undoStack.isNotEmpty(),
        canRedo = redoStack.isNotEmpty(),
      )
    }
    soundEngine.playUiTap()
    scheduleAutoSave()
  }

  fun analyzeComponentPhoto(
    bitmap: Bitmap,
    hint: String,
    generateBlockGraphic: Boolean = true,
  ) {
    val scaled = CustomComponentImageStore.scaleBitmapDown(bitmap, maxDimPx = 960)
    _aiState.value = AiAnalyzerUiState.Analyzing(
      bitmap = scaled,
      stepMessage = if (generateBlockGraphic) {
        "AI generating clean studio component..."
      } else {
        "Cropping & straightening photo..."
      },
    )
    viewModelScope.launch {
      val preparedOriginal = CustomComponentImageStore.cleanBackgroundAndCrop(scaled, allowDeskew = true)
      val workingBitmap: Bitmap
      val referenceOriginal: Bitmap?

      if (generateBlockGraphic) {
        val genResult = photoAnalyzer.generateCleanComponentBlock(preparedOriginal, hint)
        if (genResult.isFailure) {
          val reason = genResult.exceptionOrNull()?.localizedMessage ?: "Image generation failed."
          _aiState.value = AiAnalyzerUiState.Error(
            bitmap = preparedOriginal,
            message = "AI could not redraw a new component image: $reason",
            failedDuringBlockRender = true,
          )
          return@launch
        }
        workingBitmap = CustomComponentImageStore.cleanBackgroundAndCrop(
          bitmap = genResult.getOrThrow(),
          allowDeskew = false,
        )
        referenceOriginal = preparedOriginal
      } else {
        workingBitmap = preparedOriginal
        referenceOriginal = null
      }

      _aiState.value = AiAnalyzerUiState.Analyzing(
        bitmap = workingBitmap,
        stepMessage = "Analyzing function, NO/NC links & poles...",
      )
      val result = photoAnalyzer.analyzePhoto(
        bitmap = workingBitmap,
        userHint = hint,
        referenceOriginalBitmap = referenceOriginal,
      )
      result.onSuccess { draft ->
        _aiState.value = AiAnalyzerUiState.Preview(workingBitmap, draft)
      }.onFailure { err ->
        _aiState.value = AiAnalyzerUiState.Error(
          bitmap = workingBitmap,
          message = err.localizedMessage ?: "Failed to analyze component photo.",
          failedDuringBlockRender = false,
        )
      }
    }
  }

  fun startBlankManualCustomComponent(hint: String) {
    val cleanTitle = hint.trim().ifBlank { "Custom Module" }.take(40)
    val cardBitmap = ComponentPhotoAnalyzer.createBlankComponentBitmap(cleanTitle, terminalsCount = 4)
    startManualCustomComponent(cardBitmap, cleanTitle)
  }

  fun startManualCustomComponent(bitmap: Bitmap, hint: String) {
    val scaled = CustomComponentImageStore.scaleBitmapDown(bitmap, maxDimPx = 960)
    viewModelScope.launch {
      val prepared = CustomComponentImageStore.cleanBackgroundAndCrop(scaled)
      val cleanTitle = hint.trim().ifBlank { "Custom Component" }.take(40)
      val prefix = cleanTitle
        .split(' ')
        .mapNotNull { it.firstOrNull()?.uppercaseChar() }
        .filter { it.isLetterOrDigit() }
        .joinToString("")
        .ifBlank { "K" }
        .take(3)
      val starterTerminals = listOf(
        com.example.model.TerminalSpec("1L1", "1/L1", 0.28f, 0.14f, com.example.model.TerminalTone.LINE),
        com.example.model.TerminalSpec("3L2", "3/L2", 0.72f, 0.14f, com.example.model.TerminalTone.LINE),
        com.example.model.TerminalSpec("2T1", "2/T1", 0.28f, 0.86f, com.example.model.TerminalTone.LINE),
        com.example.model.TerminalSpec("4T2", "4/T2", 0.72f, 0.86f, com.example.model.TerminalTone.LINE),
      )
      val draft = AnalyzedComponentDraft(
        displayName = cleanTitle,
        modelLabel = "Manual Custom Part",
        shortPrefix = prefix,
        role = CustomComponentRole.SWITCH_TOGGLE,
        description = "Custom component configured manually. Drag or add pins to match terminals.",
        terminals = starterTerminals,
        coilPinA = null,
        coilPinB = null,
        idleLinks = emptyList(),
        activeLinks = listOf(
          com.example.model.CustomLinkPair("1L1", "2T1"),
          com.example.model.CustomLinkPair("3L2", "4T2"),
        ),
        timerSecondsDefault = 3.0f,
      )
      _aiState.value = AiAnalyzerUiState.Preview(prepared, draft)
    }
  }

  fun startEditCustomComponent(def: CustomComponentDef) {
    if (_uiState.value.isRunning) stopSimulation()
    viewModelScope.launch {
      val loaded = CustomComponentImageStore.loadRawBitmap(def.imagePath)
        ?: ComponentPhotoAnalyzer.createBlankComponentBitmap(def.displayName, def.terminals.size)
      val draft = AnalyzedComponentDraft(
        displayName = def.displayName,
        modelLabel = def.modelLabel,
        shortPrefix = def.shortPrefix,
        role = def.role,
        description = def.description,
        terminals = def.terminals,
        coilPinA = def.coilPinA,
        coilPinB = def.coilPinB,
        idleLinks = def.idleLinks,
        activeLinks = def.activeLinks,
        timerSecondsDefault = def.timerSecondsDefault,
      )
      _aiState.value = AiAnalyzerUiState.Preview(
        bitmap = loaded,
        draft = draft,
        editingDefId = def.id,
      )
    }
  }

  fun saveAndPlaceCustomComponent(
    context: Context,
    bitmap: Bitmap,
    draft: AnalyzedComponentDraft,
    preferredX: Float? = null,
    preferredY: Float? = null,
  ) {
    val existingEditId = (_aiState.value as? AiAnalyzerUiState.Preview)?.editingDefId
    viewModelScope.launch {
      val defId = existingEditId ?: "custom_${UUID.randomUUID().toString().take(8)}"
      // Bitmap from Preview is already cropped & deskewed; keep exact pixel bounds so (rx, ry) pins stay 1:1
      val prepared = bitmap
      val imagePath = CustomComponentImageStore.saveComponentBitmap(context, defId, prepared)
      val aspectRatio = (prepared.height.toFloat() / prepared.width.coerceAtLeast(1)).coerceIn(0.45f, 2.3f)
      val baseWidthDp = when {
        draft.terminals.size >= 10 -> 140f
        draft.terminals.size >= 6 -> 115f
        aspectRatio > 1.35f -> 75f
        aspectRatio < 0.72f -> 125f
        else -> 95f
      }
      val targetHeightDp = (baseWidthDp * aspectRatio).coerceIn(55f, 210f)
      val finalWidthDp = (targetHeightDp / aspectRatio).coerceIn(50f, 175f)
      val existingDef = existingEditId?.let { _uiState.value.customComponents[it] }
      val def = CustomComponentDef(
        id = defId,
        displayName = draft.displayName,
        modelLabel = draft.modelLabel,
        shortPrefix = draft.shortPrefix,
        role = draft.role,
        description = draft.description,
        widthDp = finalWidthDp,
        heightDp = targetHeightDp,
        imagePath = imagePath,
        terminals = draft.terminals,
        coilPinA = draft.coilPinA,
        coilPinB = draft.coilPinB,
        idleLinks = draft.idleLinks,
        activeLinks = draft.activeLinks,
        timerSecondsDefault = draft.timerSecondsDefault,
        createdAtMillis = existingDef?.createdAtMillis ?: System.currentTimeMillis(),
      )
      localRepository.saveCustomComponent(def)
      if (existingEditId != null) {
        val validTermIds = def.terminals.map { it.id }.toSet()
        _uiState.update { st ->
          val editedCompIds = st.components.filter { it.customDefId == existingEditId }.map { it.id }.toSet()
          val cleanedWires = st.wires.filter { w ->
            val fromOk = w.fromComponentId !in editedCompIds || w.fromTerminalId in validTermIds
            val toOk = w.toComponentId !in editedCompIds || w.toTerminalId in validTermIds
            fromOk && toOk
          }
          val updatedComps = st.components.map { comp ->
            if (comp.customDefId == existingEditId && def.role == CustomComponentRole.TIMER) {
              comp.copy(timerSeconds = def.timerSecondsDefault)
            } else comp
          }
          st.copy(
            components = updatedComps,
            wires = cleanedWires,
            customComponents = st.customComponents + (def.id to def),
            statusMessage = "${def.displayName} updated (${def.terminals.size} pins)",
          )
        }
        soundEngine.playUiTap()
        scheduleAutoSave()
      } else {
        addCustomComponent(def, preferredX = preferredX, preferredY = preferredY)
      }
      _aiState.value = AiAnalyzerUiState.Idle
    }
  }

  fun deleteCustomComponentDef(defId: String) {
    viewModelScope.launch {
      val existing = _uiState.value.customComponents[defId]
      localRepository.deleteCustomComponent(defId)
      if (existing != null) {
        CustomComponentImageStore.deleteComponentImage(existing.imagePath)
      }
      _uiState.update { st ->
        val removedCompIds = st.components.filter { it.customDefId == defId }.map { it.id }.toSet()
        st.copy(
          components = st.components.filterNot { it.customDefId == defId },
          wires = st.wires.filterNot { it.fromComponentId in removedCompIds || it.toComponentId in removedCompIds },
          customComponents = st.customComponents - defId,
        )
      }
    }
  }

  fun resetAiAnalyzer() {
    _aiState.value = AiAnalyzerUiState.Idle
  }

  private fun findFreeGridSlot(
    targetW: Float,
    targetH: Float,
    existing: List<PlacedComponent>,
    customDefs: Map<String, CustomComponentDef>,
    preferredX: Float? = null,
    preferredY: Float? = null,
  ): Pair<Float, Float> {
    fun overlapsAny(candX: Float, candY: Float): Boolean = existing.any { c ->
      val w = c.resolvedWidthDp(customDefs)
      val h = c.resolvedHeightDp(customDefs)
      val cw = if (c.rotation % 180 == 0) w else h
      val ch = if (c.rotation % 180 == 0) h else w
      candX < c.x + cw + 12f && candX + targetW + 12f > c.x &&
        candY < c.y + ch + 24f && candY + targetH + 24f > c.y
    }

    if (preferredX != null && preferredY != null) {
      val anchorX = snapToWorkbenchGrid(preferredX - targetW / 2f).coerceIn(-600f, 1800f)
      val anchorY = snapToWorkbenchGrid(preferredY - targetH / 2f).coerceIn(90f, 1800f)
      val stepX = (snapToWorkbenchGrid(targetW + 25f)).coerceAtLeast(100f)
      val stepY = (snapToWorkbenchGrid(targetH + 35f)).coerceAtLeast(125f)
      for (ring in 0..8) {
        for (dyIdx in -ring..ring) {
          for (dxIdx in -ring..ring) {
            val candX = snapToWorkbenchGrid(anchorX + dxIdx * stepX).coerceIn(-600f, 2000f)
            val candY = snapToWorkbenchGrid(anchorY + dyIdx * stepY).coerceIn(90f, 2200f)
            if (!overlapsAny(candX, candY)) return candX to candY
          }
        }
      }
    }

    val colXs = listOf(25f, 175f, 325f, 475f, 625f)
    for (row in 0..24) {
      val candY = 100f + row * 175f
      for (candX in colXs) {
        if (!overlapsAny(candX, candY)) return candX to candY
      }
    }
    val bottomY = (existing.maxOfOrNull { it.y + it.resolvedHeightDp(customDefs) } ?: 100f) + 50f
    return 25f to snapToWorkbenchGrid(bottomY)
  }

  fun moveComponent(componentId: String, dxDp: Float, dyDp: Float) {
    _uiState.update { state ->
      if (compDragStartSnapshot == null) {
        compDragStartSnapshot = state.toSnapshot()
      }
      val updated = state.components.map { c ->
        if (c.id == componentId) {
          c.copy(
            x = (c.x + dxDp).coerceIn(-1000f, 2400f),
            y = (c.y + dyDp).coerceIn(70f, 2400f),
          )
        } else c
      }
      state.copy(components = updated)
    }
  }

  fun onComponentDragEnd() {
    _uiState.update { state ->
      val snapped = state.components.map { c ->
        c.copy(
          x = snapToWorkbenchGrid(c.x).coerceIn(-1000f, 2400f),
          y = snapToWorkbenchGrid(c.y).coerceIn(75f, 2400f),
        )
      }
      val startSnap = compDragStartSnapshot
      compDragStartSnapshot = null
      if (startSnap != null && startSnap.components != snapped) {
        pushUndoSnapshot(startSnap)
      }
      state.copy(
        components = snapped,
        canUndo = undoStack.isNotEmpty(),
        canRedo = redoStack.isNotEmpty(),
      )
    }
    scheduleAutoSave()
  }

  fun selectComponent(componentId: String?) {
    _uiState.update {
      it.copy(
        selectedComponentId = componentId,
        selectedWireId = null,
        selectedDraftStubId = null,
      )
    }
  }

  fun selectWire(wireId: String?) {
    _uiState.update {
      it.copy(
        selectedWireId = wireId,
        selectedComponentId = null,
        selectedDraftStubId = null,
      )
    }
  }

  fun selectDraftStub(stubId: String?) {
    _uiState.update {
      it.copy(
        selectedDraftStubId = stubId,
        selectedComponentId = null,
        selectedWireId = null,
      )
    }
  }

  fun createDraftStub(
    fromCompId: String,
    fromTermId: String,
    openEnd: WirePoint,
    waypoints: List<WirePoint> = emptyList(),
  ) {
    val stub = DraftWireStub(
      id = "ds_${UUID.randomUUID().toString().take(8)}",
      fromComponentId = fromCompId,
      fromTerminalId = fromTermId,
      colorHex = _uiState.value.selectedWireColor.colorHex,
      isPeStripe = _uiState.value.selectedWireColor.isPeStripe,
      waypoints = waypoints,
      openEnd = openEnd,
    )
    _uiState.update {
      it.copy(
        draftStubs = it.draftStubs + stub,
        selectedDraftStubId = null,
        selectedComponentId = null,
        selectedWireId = null,
      )
    }
    soundEngine.playWireSnap()
  }

  fun extendDraftStub(
    stubId: String,
    newOpenEnd: WirePoint,
    newWaypoints: List<WirePoint>,
  ) {
    _uiState.update { state ->
      state.copy(
        draftStubs = state.draftStubs.map { stub ->
          if (stub.id == stubId) {
            stub.copy(waypoints = newWaypoints, openEnd = newOpenEnd)
          } else stub
        },
        selectedDraftStubId = null,
      )
    }
    soundEngine.playWireSnap()
  }

  fun completeDraftStubToTerminal(
    stubId: String,
    toCompId: String,
    toTermId: String,
    finalWaypoints: List<WirePoint>,
  ) {
    val stub = _uiState.value.draftStubs.firstOrNull { it.id == stubId } ?: return
    if (stub.fromComponentId == toCompId && stub.fromTerminalId == toTermId) {
      soundEngine.playInvalidAction()
      return
    }
    _uiState.update { state ->
      state.copy(
        draftStubs = state.draftStubs.filterNot { it.id == stubId },
        selectedDraftStubId = if (state.selectedDraftStubId == stubId) null else state.selectedDraftStubId,
      )
    }
    addWire(
      fromCompId = stub.fromComponentId,
      fromTermId = stub.fromTerminalId,
      toCompId = toCompId,
      toTermId = toTermId,
      waypoints = finalWaypoints,
      colorHexOverride = stub.colorHex,
      isPeOverride = stub.isPeStripe,
    )
  }

  fun mergeDraftStubs(
    stubAId: String,
    stubBId: String,
    combinedWaypoints: List<WirePoint>,
  ) {
    val stubA = _uiState.value.draftStubs.firstOrNull { it.id == stubAId } ?: return
    val stubB = _uiState.value.draftStubs.firstOrNull { it.id == stubBId } ?: return
    if (stubA.fromComponentId == stubB.fromComponentId && stubA.fromTerminalId == stubB.fromTerminalId) {
      soundEngine.playInvalidAction()
      return
    }
    _uiState.update { state ->
      state.copy(
        draftStubs = state.draftStubs.filterNot { it.id == stubAId || it.id == stubBId },
        selectedDraftStubId = null,
      )
    }
    addWire(
      fromCompId = stubA.fromComponentId,
      fromTermId = stubA.fromTerminalId,
      toCompId = stubB.fromComponentId,
      toTermId = stubB.fromTerminalId,
      waypoints = combinedWaypoints,
      colorHexOverride = stubA.colorHex,
      isPeOverride = stubA.isPeStripe,
    )
  }

  fun deleteDraftStub(stubId: String) {
    _uiState.update { state ->
      state.copy(
        draftStubs = state.draftStubs.filterNot { it.id == stubId },
        selectedDraftStubId = if (state.selectedDraftStubId == stubId) null else state.selectedDraftStubId,
      )
    }
    soundEngine.playUiTap()
  }

  fun rotateComponent(componentId: String) {
    _uiState.update { state ->
      pushUndoSnapshot(state.toSnapshot())
      state.copy(
        components = state.components.map {
          if (it.id == componentId) {
            it.copy(
              x = snapToWorkbenchGrid(it.x).coerceIn(-1000f, 2400f),
              y = snapToWorkbenchGrid(it.y).coerceIn(75f, 2400f),
              rotation = (it.rotation + 90) % 360,
            )
          } else it
        },
        canUndo = undoStack.isNotEmpty(),
        canRedo = redoStack.isNotEmpty(),
      )
    }
    soundEngine.playUiTap()
    scheduleAutoSave()
  }

  fun updateComponentMeta(componentId: String, label: String, timerSeconds: Float) {
    _uiState.update { state ->
      pushUndoSnapshot(state.toSnapshot())
      state.copy(
        components = state.components.map {
          if (it.id == componentId) {
            val fallbackPrefix = it.resolvedShortPrefix(state.customComponents)
            it.copy(
              label = label.trim().ifBlank { fallbackPrefix }.take(16),
              timerSeconds = timerSeconds.coerceIn(0.5f, 60f),
            )
          } else it
        },
        canUndo = undoStack.isNotEmpty(),
        canRedo = redoStack.isNotEmpty(),
      )
    }
    scheduleAutoSave()
  }

  fun deleteComponent(componentId: String) {
    _uiState.update { state ->
      pushUndoSnapshot(state.toSnapshot())
      state.copy(
        components = state.components.filterNot { it.id == componentId },
        wires = state.wires.filterNot { it.fromComponentId == componentId || it.toComponentId == componentId },
        draftStubs = state.draftStubs.filterNot { it.fromComponentId == componentId },
        selectedComponentId = null,
        selectedDraftStubId = null,
        canUndo = undoStack.isNotEmpty(),
        canRedo = redoStack.isNotEmpty(),
      )
    }
    soundEngine.playUiTap()
    scheduleAutoSave()
  }

  fun addWire(
    fromCompId: String,
    fromTermId: String,
    toCompId: String,
    toTermId: String,
    waypoints: List<WirePoint> = emptyList(),
    colorHexOverride: Long? = null,
    isPeOverride: Boolean? = null,
  ) {
    if (fromCompId == toCompId && fromTermId == toTermId) {
      soundEngine.playInvalidAction()
      return
    }
    var added = false
    var wasDuplicate = false
    _uiState.update { state ->
      val duplicate = state.wires.any {
        (it.fromComponentId == fromCompId && it.fromTerminalId == fromTermId &&
          it.toComponentId == toCompId && it.toTerminalId == toTermId) ||
          (it.fromComponentId == toCompId && it.fromTerminalId == toTermId &&
            it.toComponentId == fromCompId && it.toTerminalId == fromTermId)
      }
      if (duplicate) {
        wasDuplicate = true
        return@update state
      }
      pushUndoSnapshot(state.toSnapshot())
      val wire = Wire(
        id = "w_${UUID.randomUUID().toString().take(8)}",
        fromComponentId = fromCompId,
        fromTerminalId = fromTermId,
        toComponentId = toCompId,
        toTerminalId = toTermId,
        colorHex = colorHexOverride ?: state.selectedWireColor.colorHex,
        isPeStripe = isPeOverride ?: state.selectedWireColor.isPeStripe,
        waypoints = waypoints,
      )
      added = true
      state.copy(
        wires = state.wires + wire,
        selectedWireId = null,
        selectedComponentId = null,
        selectedDraftStubId = null,
        canUndo = undoStack.isNotEmpty(),
        canRedo = redoStack.isNotEmpty(),
      )
    }
    if (added) {
      soundEngine.playWireSnap()
      scheduleAutoSave()
    } else if (wasDuplicate) {
      soundEngine.playInvalidAction()
    }
  }

  fun updateWireWaypoints(
    wireId: String,
    waypoints: List<WirePoint>,
    commitToSave: Boolean = false,
  ) {
    _uiState.update { state ->
      if (wireDragStartSnapshot == null) {
        wireDragStartSnapshot = state.toSnapshot()
      }
      val nextWires = state.wires.map { w ->
        if (w.id == wireId) w.copy(waypoints = waypoints) else w
      }
      if (commitToSave) {
        val startSnap = wireDragStartSnapshot
        wireDragStartSnapshot = null
        if (startSnap != null && startSnap.wires != nextWires) {
          pushUndoSnapshot(startSnap)
        }
      }
      state.copy(
        wires = nextWires,
        canUndo = undoStack.isNotEmpty(),
        canRedo = redoStack.isNotEmpty(),
      )
    }
    if (commitToSave) {
      scheduleAutoSave()
    }
  }

  fun autoArrangeWire(wireId: String) {
    _uiState.update { state ->
      val target = state.wires.firstOrNull { it.id == wireId }
      if (target != null && target.waypoints.isNotEmpty()) {
        pushUndoSnapshot(state.toSnapshot())
      }
      state.copy(
        wires = state.wires.map { w ->
          if (w.id == wireId) w.copy(waypoints = emptyList()) else w
        },
        canUndo = undoStack.isNotEmpty(),
        canRedo = redoStack.isNotEmpty(),
      )
    }
    scheduleAutoSave()
  }

  fun autoArrangeAllWires() {
    _uiState.update { state ->
      val snappedComps = state.components.map { c ->
        c.copy(
          x = snapToWorkbenchGrid(c.x).coerceIn(-1000f, 2400f),
          y = snapToWorkbenchGrid(c.y).coerceIn(75f, 2400f),
        )
      }
      val changed = snappedComps != state.components || state.wires.any { it.waypoints.isNotEmpty() }
      if (changed) {
        pushUndoSnapshot(state.toSnapshot())
      }
      state.copy(
        components = snappedComps,
        wires = state.wires.map { it.copy(waypoints = emptyList()) },
        selectedWireId = null,
        canUndo = undoStack.isNotEmpty(),
        canRedo = redoStack.isNotEmpty(),
        statusMessage = "Components & wires aligned to grid",
      )
    }
    scheduleAutoSave()
  }

  fun deleteWire(wireId: String) {
    _uiState.update { state ->
      pushUndoSnapshot(state.toSnapshot())
      state.copy(
        wires = state.wires.filterNot { it.id == wireId },
        selectedWireId = if (state.selectedWireId == wireId) null else state.selectedWireId,
        canUndo = undoStack.isNotEmpty(),
        canRedo = redoStack.isNotEmpty(),
      )
    }
    soundEngine.playUiTap()
    scheduleAutoSave()
  }

  fun recolorWire(wireId: String) {
    val activeColor = _uiState.value.selectedWireColor
    _uiState.update { state ->
      pushUndoSnapshot(state.toSnapshot())
      state.copy(
        wires = state.wires.map {
          if (it.id == wireId) it.copy(colorHex = activeColor.colorHex, isPeStripe = activeColor.isPeStripe)
          else it
        },
        canUndo = undoStack.isNotEmpty(),
        canRedo = redoStack.isNotEmpty(),
      )
    }
    scheduleAutoSave()
  }

  fun undo() {
    if (undoStack.isEmpty()) return
    if (_uiState.value.isRunning) stopSimulation()
    _uiState.update { state ->
      val prev = undoStack.removeLast()
      redoStack.addLast(state.toSnapshot())
      compDragStartSnapshot = null
      wireDragStartSnapshot = null
      state.copy(
        phaseSystem = prev.phaseSystem,
        components = prev.components,
        wires = prev.wires,
        selectedComponentId = null,
        selectedWireId = null,
        canUndo = undoStack.isNotEmpty(),
        canRedo = redoStack.isNotEmpty(),
      )
    }
    soundEngine.playUiTap()
    scheduleAutoSave()
  }

  fun redo() {
    if (redoStack.isEmpty()) return
    if (_uiState.value.isRunning) stopSimulation()
    _uiState.update { state ->
      val next = redoStack.removeLast()
      undoStack.addLast(state.toSnapshot())
      compDragStartSnapshot = null
      wireDragStartSnapshot = null
      state.copy(
        phaseSystem = next.phaseSystem,
        components = next.components,
        wires = next.wires,
        selectedComponentId = null,
        selectedWireId = null,
        canUndo = undoStack.isNotEmpty(),
        canRedo = redoStack.isNotEmpty(),
      )
    }
    soundEngine.playUiTap()
    scheduleAutoSave()
  }

  fun toggleRunSimulation() {
    if (_uiState.value.isRunning) {
      stopSimulation()
    } else {
      startSimulation()
    }
  }

  private fun isMagneticCoilComponent(
    comp: PlacedComponent,
    customDefs: Map<String, CustomComponentDef>,
  ): Boolean {
    if (comp.type == ComponentType.CUSTOM_PHOTO) {
      val role = comp.resolvedDef(customDefs)?.role
      return role == CustomComponentRole.CONTACTOR ||
        role == CustomComponentRole.RELAY ||
        role == CustomComponentRole.TIMER
    }
    return when (comp.type) {
      ComponentType.AC_CONTACTOR,
      ComponentType.AC_CONTACTOR_AUX,
      ComponentType.CHINT_NXC_65,
      ComponentType.CHINT_NXC_100,
      ComponentType.CHINT_NC2_150,
      ComponentType.MODULAR_AC_CONTACTOR,
      ComponentType.AUXILIARY_RELAY_AC,
      ComponentType.AUXILIARY_RELAY_DC,
      ComponentType.RELAY_8PIN,
      ComponentType.ON_DELAY_TIMER,
      ComponentType.OFF_DELAY_TIMER,
      ComponentType.TWIN_TIMER_RELAY,
      ComponentType.TIMER_AH3_3,
      ComponentType.CHINT_STAR_DELTA_TIMER,
      ComponentType.CHINT_PHASE_RELAY,
      ComponentType.LEVEL_CTRL_RELAY -> true
      else -> false
    }
  }

  private fun startSimulation() {
    simulator.reset()
    _uiState.update { it.copy(isRunning = true, selectedComponentId = null, selectedWireId = null) }
    soundEngine.playRunToggle(started = true)
    simJob?.cancel()
    simJob = viewModelScope.launch {
      val dt = 0.06f
      var prevEnergizedCoils = emptySet<String>()
      var prevTripped = emptySet<String>()
      var firstTick = true
      while (isActive) {
        val st = _uiState.value
        val snap = simulator.step(st.components, st.wires, st.phaseSystem, dt, st.customComponents)

        // 1. Motor continuous running sound
        val hasSpinning = snap.motorStates.values.any { it != 0 }
        val highSpeed = snap.motorStates.values.any { kotlin.math.abs(it) >= 2 }
        soundEngine.setMotorRunning(running = hasSpinning, highSpeed = highSpeed)

        // 2. Contactor / Relay magnetic pull-in & drop-out clack
        val nowCoils = st.components
          .filter { isMagneticCoilComponent(it, st.customComponents) && it.id in snap.energizedComponents }
          .map { it.id }
          .toSet()
        if (!firstTick) {
          val pulledIn = (nowCoils - prevEnergizedCoils).isNotEmpty()
          val droppedOut = (prevEnergizedCoils - nowCoils).isNotEmpty()
          if (pulledIn) soundEngine.playContactorClack(true)
          else if (droppedOut) soundEngine.playContactorClack(false)
        } else if (nowCoils.isNotEmpty()) {
          soundEngine.playContactorClack(true)
        }
        prevEnergizedCoils = nowCoils

        // 3. Buzzer component sound
        val buzzerActive = st.components.any {
          it.type == ComponentType.BUZZER && it.id in snap.energizedComponents
        }
        soundEngine.setBuzzerActive(buzzerActive)

        // 4. Short-circuit / wrong-wiring warning alarm & auto-trip sound
        val newlyTripped = (snap.trippedComponents - prevTripped).isNotEmpty()
        if (newlyTripped) {
          soundEngine.playContactorClack(false)
          soundEngine.playFaultWarningBurst()
        }
        prevTripped = snap.trippedComponents
        // Continuous warning alarm if fault persists un-cleared (e.g. unprotected short circuit)
        val persistentFault = !firstTick && snap.faultMessage != null
        soundEngine.setWarningAlarm(persistentFault)
        if (firstTick && snap.faultMessage != null && !newlyTripped) {
          soundEngine.playFaultWarningBurst()
        }
        firstTick = false

        val deltaAngle = if (hasSpinning) 18f else 0f
        _uiState.update { cur ->
          cur.copy(
            simulation = snap,
            motorAngleDeg = (cur.motorAngleDeg + deltaAngle) % 360f,
          )
        }
        delay(60L)
      }
    }
  }

  private fun stopSimulation() {
    val wasRunning = _uiState.value.isRunning
    simJob?.cancel()
    simJob = null
    momentaryReleaseJobs.values.forEach { it.cancel() }
    momentaryReleaseJobs.clear()
    momentaryPressUntilMs.clear()
    simulator.reset()
    soundEngine.stopAllLoops()
    if (wasRunning) {
      soundEngine.playRunToggle(started = false)
    }
    _uiState.update { state ->
      state.copy(
        isRunning = false,
        simulation = SimulationSnapshot(),
        components = state.components.map { it.copy(isPressed = false) },
      )
    }
  }

  fun interactWithComponent(componentId: String) {
    simulator.clearTrip(componentId)
    var playedOnState: Boolean? = null
    _uiState.update { state ->
      state.copy(
        components = state.components.map { c ->
          if (c.id != componentId) c
          else when {
            c.type == ComponentType.FWD_REV_SWITCH -> {
              val nextPos = (c.selectorPosition + 1) % 3
              playedOnState = nextPos != 0
              c.copy(selectorPosition = nextPos)
            }
            c.resolvedIsMomentary(state.customComponents) -> {
              // Momentary switches use press/release rather than latching toggle on release
              c
            }
            c.resolvedIsInteractive(state.customComponents) -> {
              val next = !c.isOn
              playedOnState = next
              c.copy(isOn = next)
            }
            else -> c
          }
        },
      )
    }
    playedOnState?.let { soundEngine.playSwitchClick(it) }
  }

  fun setMomentaryPressed(componentId: String, pressed: Boolean, selectorZone: Int = 0) {
    fun applyPressed(value: Boolean, zone: Int) {
      var changed = false
      _uiState.update { state ->
        state.copy(
          components = state.components.map {
            if (it.id == componentId && it.resolvedIsMomentary(state.customComponents)) {
              val nextZone = if (value) zone else 0
              if (it.isPressed != value || it.selectorPosition != nextZone) {
                changed = true
                it.copy(isPressed = value, selectorPosition = nextZone)
              } else it
            } else it
          },
        )
      }
      if (changed) {
        soundEngine.playSwitchClick(value)
      }
    }

    if (pressed) {
      momentaryReleaseJobs.remove(componentId)?.cancel()
      momentaryPressUntilMs[componentId] = System.currentTimeMillis() + 140L
      applyPressed(true, selectorZone)
    } else {
      val remainingMs = (momentaryPressUntilMs[componentId] ?: 0L) - System.currentTimeMillis()
      if (remainingMs > 0L) {
        momentaryReleaseJobs.remove(componentId)?.cancel()
        momentaryReleaseJobs[componentId] = viewModelScope.launch {
          delay(remainingMs)
          momentaryReleaseJobs.remove(componentId)
          applyPressed(false, 0)
        }
      } else {
        momentaryReleaseJobs.remove(componentId)?.cancel()
        applyPressed(false, 0)
      }
    }
  }

  fun resetAllTrips() {
    val hadTrips = _uiState.value.simulation.trippedComponents.isNotEmpty() ||
      _uiState.value.simulation.faultMessage != null
    _uiState.value.simulation.trippedComponents.forEach { simulator.clearTrip(it) }
    soundEngine.setWarningAlarm(false)
    if (hadTrips) {
      soundEngine.playSwitchClick(true)
    }
  }

  fun loadTemplate(template: SampleCircuitTemplate) {
    stopSimulation()
    clearHistory()
    _uiState.update {
      it.copy(
        currentScreen = ScreenRoute.WORKBENCH,
        activeCircuitId = null,
        activeLocalId = null,
        circuitTitle = template.title,
        phaseSystem = template.phaseSystem,
        components = template.components,
        wires = template.wires,
        draftStubs = emptyList(),
        selectedComponentId = null,
        selectedWireId = null,
        selectedDraftStubId = null,
        canUndo = false,
        canRedo = false,
        syncStatus = if (isSignedIn) SyncStatus.IDLE else SyncStatus.LOCAL_ONLY,
      )
    }
  }

  fun openCloudCircuit(doc: CircuitDocument) {
    stopSimulation()
    clearHistory()
    _uiState.update {
      it.copy(
        currentScreen = ScreenRoute.WORKBENCH,
        activeCircuitId = doc.id,
        activeLocalId = null,
        circuitTitle = doc.title.ifBlank { "Untitled Circuit" },
        phaseSystem = doc.toPhaseSystem(),
        components = doc.toPlacedComponents(),
        wires = doc.toWires(),
        draftStubs = emptyList(),
        selectedComponentId = null,
        selectedWireId = null,
        selectedDraftStubId = null,
        canUndo = false,
        canRedo = false,
        syncStatus = SyncStatus.SYNCED,
      )
    }
  }

  fun openLocalCircuit(entity: LocalCircuitEntity) {
    stopSimulation()
    clearHistory()
    _uiState.update {
      it.copy(
        currentScreen = ScreenRoute.WORKBENCH,
        activeCircuitId = entity.cloudCircuitId,
        activeLocalId = entity.id,
        circuitTitle = entity.title.ifBlank { "Untitled Circuit" },
        phaseSystem = entity.toPhaseSystem(),
        components = entity.toPlacedComponents(),
        wires = entity.toWires(),
        draftStubs = emptyList(),
        selectedComponentId = null,
        selectedWireId = null,
        selectedDraftStubId = null,
        canUndo = false,
        canRedo = false,
        syncStatus = when {
          !isSignedIn -> SyncStatus.LOCAL_ONLY
          entity.cloudCircuitId != null -> SyncStatus.SYNCED
          else -> SyncStatus.IDLE
        },
      )
    }
  }

  fun clearCanvas() {
    stopSimulation()
    _uiState.update { state ->
      if (state.components.isNotEmpty() || state.wires.isNotEmpty()) {
        pushUndoSnapshot(state.toSnapshot())
      }
      state.copy(
        components = emptyList(),
        wires = emptyList(),
        draftStubs = emptyList(),
        selectedComponentId = null,
        selectedWireId = null,
        selectedDraftStubId = null,
        canUndo = undoStack.isNotEmpty(),
        canRedo = redoStack.isNotEmpty(),
        statusMessage = "Canvas cleared — tap Undo to restore",
      )
    }
    scheduleAutoSave()
  }

  fun toggleAutoSync(enabled: Boolean) {
    _uiState.update { it.copy(autoSyncEnabled = enabled) }
    if (enabled) scheduleAutoSave()
  }

  private fun scheduleAutoSave() {
    val state = _uiState.value
    if (state.activeCircuitId == null && state.activeLocalId == null &&
      state.components.isEmpty() && state.wires.isEmpty()
    ) return

    autoSaveJob?.cancel()
    autoSaveJob = viewModelScope.launch {
      delay(1600L)
      performSave(titleOverride = null, showToast = false)
    }
  }

  fun saveCircuitNow(title: String) {
    autoSaveJob?.cancel()
    viewModelScope.launch {
      performSave(titleOverride = title, showToast = true)
    }
  }

  private suspend fun performSave(titleOverride: String?, showToast: Boolean) {
    val st = _uiState.value
    val finalTitle = (titleOverride ?: st.circuitTitle).trim().ifBlank { "Untitled Circuit" }

    // Always save locally to Room so offline/non-signed-in users never lose work
    val localId = st.activeLocalId ?: "local_${UUID.randomUUID().toString().take(8)}"
    localRepository.saveLocalCircuit(
      id = localId,
      title = finalTitle,
      phaseSystem = st.phaseSystem,
      components = st.components,
      wires = st.wires,
      cloudCircuitId = st.activeCircuitId,
    )
    _uiState.update { it.copy(circuitTitle = finalTitle, activeLocalId = localId) }

    // If user is signed in with Email AND auto-sync (or explicit save) is active, sync to Firestore too
    if (!currentUserId.isNullOrBlank() && (st.autoSyncEnabled || showToast)) {
      _uiState.update { it.copy(syncStatus = SyncStatus.SYNCING) }
      val result = cloudRepository.saveCircuit(
        userId = currentUserId,
        circuitId = st.activeCircuitId,
        title = finalTitle,
        phaseSystem = st.phaseSystem,
        components = st.components,
        wires = st.wires,
      )
      result.onSuccess { newId ->
        localRepository.linkCloudId(localId, newId)
        _uiState.update {
          it.copy(
            activeCircuitId = newId,
            syncStatus = SyncStatus.SYNCED,
            statusMessage = if (showToast) "Saved & synced to $userEmail" else null,
          )
        }
      }.onFailure { err ->
        _uiState.update {
          it.copy(
            syncStatus = SyncStatus.ERROR,
            statusMessage = if (showToast) "Saved locally (cloud error: ${err.localizedMessage})" else null,
          )
        }
      }
    } else {
      _uiState.update {
        it.copy(
          syncStatus = if (isSignedIn) SyncStatus.IDLE else SyncStatus.LOCAL_ONLY,
          statusMessage = if (showToast) "Saved locally on device" else null,
        )
      }
    }
  }

  fun deleteCloudCircuit(circuitId: String) {
    val uid = currentUserId ?: return
    viewModelScope.launch {
      cloudRepository.deleteCircuit(uid, circuitId).onSuccess {
        if (_uiState.value.activeCircuitId == circuitId) {
          _uiState.update { it.copy(activeCircuitId = null, syncStatus = SyncStatus.IDLE) }
        }
      }
    }
  }

  fun deleteLocalCircuit(localId: String) {
    viewModelScope.launch {
      localRepository.deleteLocalCircuit(localId)
      if (_uiState.value.activeLocalId == localId) {
        _uiState.update { it.copy(activeLocalId = null) }
      }
    }
  }

  fun consumeStatusMessage() {
    _uiState.update { it.copy(statusMessage = null) }
  }

  override fun onCleared() {
    super.onCleared()
    simJob?.cancel()
    autoSaveJob?.cancel()
    soundEngine.release()
  }

  private companion object {
    const val TAG = "WorkbenchVM"
    const val MAX_HISTORY_STEPS = 50
  }
}
