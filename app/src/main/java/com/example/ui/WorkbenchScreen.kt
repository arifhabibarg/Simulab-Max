package com.example.ui

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.calculateCentroid
import androidx.compose.foundation.gestures.calculatePan
import androidx.compose.foundation.gestures.calculateZoom
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.Redo
import androidx.compose.material.icons.automirrored.rounded.Undo
import androidx.compose.material.icons.automirrored.rounded.VolumeOff
import androidx.compose.material.icons.automirrored.rounded.VolumeUp
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.ArrowDropDown
import androidx.compose.material.icons.rounded.AutoAwesome
import androidx.compose.material.icons.rounded.AutoFixHigh
import androidx.compose.material.icons.rounded.Bolt
import androidx.compose.material.icons.rounded.CenterFocusStrong
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.CloudDone
import androidx.compose.material.icons.rounded.CloudSync
import androidx.compose.material.icons.rounded.Delete
import androidx.compose.material.icons.rounded.DeleteSweep
import androidx.compose.material.icons.rounded.Edit
import androidx.compose.material.icons.rounded.ExitToApp
import androidx.compose.material.icons.rounded.FolderOpen
import androidx.compose.material.icons.rounded.GridOff
import androidx.compose.material.icons.rounded.GridOn
import androidx.compose.material.icons.rounded.Palette
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Remove
import androidx.compose.material.icons.rounded.RotateRight
import androidx.compose.material.icons.rounded.Save
import androidx.compose.material.icons.rounded.Stop
import androidx.compose.material.icons.rounded.Tune
import androidx.compose.material.icons.rounded.Warning
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.TextMeasurer
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.drawText
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.zIndex
import android.graphics.Bitmap
import com.example.ai.AnalyzedComponentDraft
import com.example.model.ComponentType
import com.example.model.CustomComponentDef
import com.example.model.CustomComponentRole
import com.example.model.DraftWireStub
import com.example.model.POWER_BUS_ID
import com.example.model.PhaseSystem
import com.example.model.PlacedComponent
import com.example.model.PotentialSource
import com.example.model.TerminalSpec
import com.example.model.TerminalTone
import com.example.model.WORKBENCH_GRID_STEP_DP
import com.example.model.Wire
import com.example.model.WirePoint
import com.example.model.powerBusTerminals
import com.example.model.resolvedDef
import com.example.model.resolvedDisplayName
import com.example.model.resolvedHeightDp
import com.example.model.resolvedIsInteractive
import com.example.model.resolvedIsMomentary
import com.example.model.resolvedTerminals
import com.example.model.resolvedWidthDp
import com.example.model.snapToWorkbenchGrid
import com.example.simulation.CircuitSimulator
import com.example.ui.canvas.drawCenteredLabel
import com.example.ui.canvas.drawComponentGraphic
import com.example.ui.canvas.drawComponentTerminalLabels
import com.example.ui.canvas.drawCustomPhotoGraphic
import com.example.ui.canvas.drawCustomTerminalLabels
import com.example.ui.canvas.drawScrewTerminal
import com.example.ui.canvas.drawTerminalSilkscreenTag
import com.example.ui.theme.SimulubAlertRed
import com.example.ui.theme.SimulubCanvasBg
import com.example.ui.theme.SimulubEmerald
import com.example.ui.theme.SimulubEmeraldDark
import com.example.ui.theme.SimulubGridMajor
import com.example.ui.theme.SimulubGridMinor
import com.example.ui.theme.SimulubTopBarBg
import kotlinx.coroutines.Job
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlin.math.abs
import kotlin.math.hypot
import kotlin.math.round

private data class ResolvedTerminal(
  val componentId: String,
  val terminalId: String,
  val worldCenterDp: Offset,
  val spec: TerminalSpec,
)

private data class DraggingWireHandle(
  val wireId: String,
  val interiorIndex: Int,
  val interiorPoints: List<Offset>,
  val startTerminal: Offset,
  val endTerminal: Offset,
  val isSegmentSlide: Boolean = false,
  val slideHorizontal: Boolean = false,
)

private enum class WorkbenchBottomSheet {
  WIRE_PICKER,
  COMP_PICKER,
  ADD_CUSTOM,
}

@Composable
fun WorkbenchScreen(
  state: WorkbenchUiState,
  aiState: AiAnalyzerUiState,
  userEmail: String?,
  onBackToProjects: () -> Unit,
  onTogglePhaseSystem: () -> Unit,
  onSelectWireColor: (com.example.model.WireColorOption) -> Unit,
  onAddCustomWireColor: (Long) -> Unit,
  onAddComponent: (com.example.model.ComponentType, Float?, Float?) -> Unit,
  onAddCustomComponent: (CustomComponentDef, Float?, Float?) -> Unit,
  onAnalyzeComponentPhoto: (Bitmap, String, Boolean) -> Unit,
  onManualSetupCustomComponent: (Bitmap, String) -> Unit,
  onBlankManualCustomComponent: (String) -> Unit,
  onSaveCustomComponent: (Bitmap, AnalyzedComponentDraft, Float?, Float?) -> Unit,
  onEditCustomComponentDef: (CustomComponentDef) -> Unit,
  onDeleteCustomComponentDef: (String) -> Unit,
  onResetAiAnalyzer: () -> Unit,
  onMoveComponent: (String, Float, Float) -> Unit,
  onDragComponentEnd: () -> Unit,
  onSelectComponent: (String?) -> Unit,
  onSelectWire: (String?) -> Unit,
  onRotateComponent: (String) -> Unit,
  onUpdateComponentMeta: (String, String, Float) -> Unit,
  onDeleteComponent: (String) -> Unit,
  onAddWire: (String, String, String, String, List<WirePoint>) -> Unit,
  onCreateDraftStub: (String, String, WirePoint, List<WirePoint>) -> Unit,
  onExtendDraftStub: (String, WirePoint, List<WirePoint>) -> Unit,
  onCompleteDraftStubToTerminal: (String, String, String, List<WirePoint>) -> Unit,
  onMergeDraftStubs: (String, String, List<WirePoint>) -> Unit,
  onSelectDraftStub: (String?) -> Unit,
  onDeleteDraftStub: (String) -> Unit,
  onUpdateWireWaypoints: (String, List<WirePoint>, Boolean) -> Unit,
  onAutoArrangeWire: (String) -> Unit,
  onAutoArrangeAllWires: () -> Unit,
  onDeleteWire: (String) -> Unit,
  onRecolorWire: (String) -> Unit,
  onToggleRun: () -> Unit,
  onInteractComponent: (String) -> Unit,
  onSetMomentaryPressed: (String, Boolean, Int) -> Unit,
  onResetTrips: () -> Unit,
  onSaveCircuit: (String) -> Unit,
  onUndo: () -> Unit,
  onRedo: () -> Unit,
  onClearCanvas: () -> Unit,
  onToggleSound: () -> Unit,
  onDismissTutorial: () -> Unit,
  onConsumeStatusMessage: () -> Unit,
) {
  var activeSheet by remember { mutableStateOf<WorkbenchBottomSheet?>(null) }
  var showTutorialDialog by remember { mutableStateOf(false) }
  var showSaveDialog by remember { mutableStateOf(false) }
  var showClearConfirmDialog by remember { mutableStateOf(false) }
  var showGridLines by remember { mutableStateOf(true) }
  var inspectingComponentId by remember { mutableStateOf<String?>(null) }

  val zoomState = remember { mutableFloatStateOf(1f) }
  val panState = remember { mutableStateOf(Offset.Zero) }
  var viewportCenterWorld by remember { mutableStateOf<Offset?>(null) }

  val snackbarHostState = remember { SnackbarHostState() }
  LaunchedEffect(state.statusMessage) {
    val msg = state.statusMessage
    if (msg != null) {
      snackbarHostState.showSnackbar(msg)
      onConsumeStatusMessage()
    }
  }

  Box(
    modifier = Modifier
      .fillMaxSize()
      .background(SimulubCanvasBg),
  ) {
    Column(modifier = Modifier.fillMaxSize()) {
      // ── TOP ACTION BAR (matches Simulub screenshots) ────────────────────────
      Surface(
        color = SimulubTopBarBg,
        shadowElevation = 2.dp,
        modifier = Modifier.zIndex(10f),
      ) {
        Row(
          modifier = Modifier
            .fillMaxWidth()
            .statusBarsPadding()
            .padding(horizontal = 10.dp, vertical = 8.dp),
          verticalAlignment = Alignment.CenterVertically,
          horizontalArrangement = Arrangement.SpaceBetween,
        ) {
          // 1. Back
          TopBarToolButton(
            onClick = onBackToProjects,
            label = "Back",
            modifier = Modifier.testTag("top_back_button"),
            icon = {
              Icon(
                Icons.Rounded.ExitToApp,
                contentDescription = "Projects",
                tint = Color(0xFF1F2429),
                modifier = Modifier.size(22.dp),
              )
            },
          )

          // 2. Wires ▾
          TopBarToolButton(
            onClick = { activeSheet = WorkbenchBottomSheet.WIRE_PICKER },
            label = "Wires",
            showDropdown = true,
            modifier = Modifier.testTag("top_wires_button"),
            icon = {
              WireSwatchGraphic(
                colorHex = state.selectedWireColor.colorHex,
                isPeStripe = state.selectedWireColor.isPeStripe,
                modifier = Modifier
                  .width(46.dp)
                  .height(20.dp),
              )
            },
          )

          // 3. Comps ▾
          TopBarToolButton(
            onClick = { activeSheet = WorkbenchBottomSheet.COMP_PICKER },
            label = "Comps",
            showDropdown = true,
            modifier = Modifier.testTag("top_comps_button"),
            icon = {
              Icon(
                Icons.Rounded.Tune,
                contentDescription = "Components",
                tint = Color(0xFF1F2429),
                modifier = Modifier.size(22.dp),
              )
            },
          )

          // 4. Save
          TopBarToolButton(
            onClick = { showSaveDialog = true },
            label = "Save",
            modifier = Modifier.testTag("top_save_button"),
            icon = {
              Box {
                Icon(
                  Icons.Rounded.Save,
                  contentDescription = "Save circuit",
                  tint = Color(0xFF1F2429),
                  modifier = Modifier.size(22.dp),
                )
                if (state.syncStatus == SyncStatus.SYNCED || state.syncStatus == SyncStatus.SYNCING) {
                  Box(
                    modifier = Modifier
                      .size(7.dp)
                      .clip(CircleShape)
                      .background(if (state.syncStatus == SyncStatus.SYNCING) Color(0xFFF59E0B) else SimulubEmerald)
                      .align(Alignment.TopEnd),
                  )
                }
              }
            },
          )

          // 5. Run / Stop Pill
          Surface(
            onClick = onToggleRun,
            color = if (state.isRunning) SimulubAlertRed else SimulubEmerald,
            shape = RoundedCornerShape(24.dp),
            modifier = Modifier
              .height(44.dp)
              .testTag("top_run_button"),
          ) {
            Row(
              verticalAlignment = Alignment.CenterVertically,
              modifier = Modifier.padding(horizontal = 16.dp),
            ) {
              Box(
                modifier = Modifier
                  .size(22.dp)
                  .clip(CircleShape)
                  .background(Color.White.copy(alpha = 0.22f)),
                contentAlignment = Alignment.Center,
              ) {
                Icon(
                  imageVector = if (state.isRunning) Icons.Rounded.Stop else Icons.Rounded.PlayArrow,
                  contentDescription = if (state.isRunning) "Stop simulation" else "Run simulation",
                  tint = Color.White,
                  modifier = Modifier.size(16.dp),
                )
              }
              Spacer(Modifier.width(6.dp))
              Text(
                text = if (state.isRunning) "Stop" else "Run",
                color = Color.White,
                fontWeight = FontWeight.SemiBold,
                fontSize = 15.sp,
              )
            }
          }
        }
      }

      // ── DISMISSIBLE TUTORIAL HINT BANNER (matches screenshot!) ──────────────
      if (state.showTutorialBanner) {
        Surface(
          color = Color(0xFFF0F2F2),
          modifier = Modifier
            .fillMaxWidth()
            .zIndex(10f),
        ) {
          Row(
            modifier = Modifier
              .fillMaxWidth()
              .padding(start = 12.dp, end = 4.dp, top = 6.dp, bottom = 6.dp),
            verticalAlignment = Alignment.CenterVertically,
          ) {
            Text(
              text = buildAnnotatedString {
                withStyle(SpanStyle(color = Color(0xFF4B5563))) {
                  append("Drag a wire path or tap 2 terminals to auto-wire. ")
                }
                withStyle(SpanStyle(color = SimulubEmerald, fontWeight = FontWeight.Medium)) {
                  append("Beginner Tutorial >>")
                }
              },
              fontSize = 13.sp,
              lineHeight = 17.sp,
              modifier = Modifier
                .weight(1f)
                .clickable { showTutorialDialog = true },
            )
            IconButton(
              onClick = onDismissTutorial,
              modifier = Modifier.size(32.dp),
            ) {
              Icon(
                Icons.Rounded.Close,
                contentDescription = "Dismiss hint",
                tint = Color(0xFF5F6B72),
                modifier = Modifier.size(18.dp),
              )
            }
          }
        }
      }

      // ── SHORT CIRCUIT / FAULT / HINT BANNER ─────────────────────────────────
      val faultMsg = state.simulation.faultMessage
      val hintMsg = state.simulation.hintMessage
      if (state.isRunning && faultMsg != null) {
        Surface(
          color = Color(0xFFFEE2E2),
          modifier = Modifier
            .fillMaxWidth()
            .zIndex(10f),
        ) {
          Row(
            modifier = Modifier
              .fillMaxWidth()
              .padding(horizontal = 12.dp, vertical = 6.dp),
            verticalAlignment = Alignment.CenterVertically,
          ) {
            Icon(Icons.Rounded.Warning, contentDescription = null, tint = SimulubAlertRed, modifier = Modifier.size(18.dp))
            Spacer(Modifier.width(8.dp))
            Text(
              text = faultMsg,
              fontSize = 12.sp,
              color = Color(0xFF991B1B),
              fontWeight = FontWeight.SemiBold,
              modifier = Modifier.weight(1f),
            )
            TextButton(onClick = onResetTrips) {
              Text("Reset", color = SimulubAlertRed, fontWeight = FontWeight.Bold, fontSize = 12.sp)
            }
          }
        }
      } else if (state.isRunning && hintMsg != null) {
        Surface(
          color = Color(0xFFFEF3C7),
          modifier = Modifier
            .fillMaxWidth()
            .zIndex(10f),
        ) {
          Row(
            modifier = Modifier
              .fillMaxWidth()
              .padding(horizontal = 12.dp, vertical = 6.dp),
            verticalAlignment = Alignment.CenterVertically,
          ) {
            Icon(Icons.Rounded.Bolt, contentDescription = null, tint = Color(0xFFB45309), modifier = Modifier.size(18.dp))
            Spacer(Modifier.width(8.dp))
            Text(
              text = hintMsg,
              fontSize = 12.sp,
              color = Color(0xFF78350F),
              fontWeight = FontWeight.Medium,
              modifier = Modifier.weight(1f),
            )
          }
        }
      }

      // ── MAIN WIRING GRID CANVAS ─────────────────────────────────────────────
      BoxWithConstraints(
        modifier = Modifier
          .weight(1f)
          .fillMaxWidth()
          .clipToBounds()
          .background(SimulubCanvasBg),
      ) {
        val density = LocalDensity.current
        val measurer = rememberTextMeasurer(cacheSize = 512)
        val canvasWidthDp = maxWidth.value
        val canvasHeightDp = maxHeight.value
        val busWidthDp = canvasWidthDp.coerceAtLeast(360f)
        val busOriginDp = Offset(0f, 16f)
        val busHeightDp = 52f

        LaunchedEffect(canvasWidthDp, canvasHeightDp, panState.value, zoomState.floatValue) {
          val z = zoomState.floatValue.coerceAtLeast(0.1f)
          val p = panState.value
          viewportCenterWorld = Offset(
            (canvasWidthDp / 2f - p.x) / z,
            (canvasHeightDp / 2f - p.y) / z,
          )
        }

        // Latest circuit state reference for gesture handlers
        val currentState by rememberUpdatedState(state)

        fun clampPan(p: Offset, z: Float = zoomState.floatValue): Offset {
          val minX = -2400f * z - 400f
          val maxX = 1200f * z + 600f
          val minY = -2400f * z - 400f
          val maxY = 1000f * z + 500f
          return Offset(
            p.x.coerceIn(minX, maxX),
            p.y.coerceIn(minY, maxY),
          )
        }

        fun applyZoomAround(targetZoom: Float, anchorScreenDp: Offset, panDeltaDp: Offset = Offset.Zero) {
          val oldZoom = zoomState.floatValue
          val oldPan = panState.value
          val newZoom = targetZoom.coerceIn(0.22f, 3.0f)
          val worldFocus = (anchorScreenDp - oldPan) / oldZoom
          val nextPan = Offset(
            anchorScreenDp.x - worldFocus.x * newZoom + panDeltaDp.x,
            anchorScreenDp.y - worldFocus.y * newZoom + panDeltaDp.y,
          )
          zoomState.floatValue = newZoom
          panState.value = clampPan(nextPan, newZoom)
        }

        fun fitCircuitToScreen() {
          val comps = state.components
          if (comps.isEmpty()) {
            zoomState.floatValue = 1f
            panState.value = Offset.Zero
            return
          }
          var minX = 24f
          var minY = 8f
          var maxX = busWidthDp * 0.96f
          var maxY = 74f
          for (c in comps) {
            val (w, h) = rotatedSize(c, state.customComponents)
            if (c.x < minX) minX = c.x
            if (c.y < minY) minY = c.y
            if (c.x + w > maxX) maxX = c.x + w
            if (c.y + h + 34f > maxY) maxY = c.y + h + 34f
          }
          val contentW = (maxX - minX).coerceAtLeast(180f)
          val contentH = (maxY - minY).coerceAtLeast(180f)
          val padX = 20f
          val padY = 20f
          val fitZoom = minOf(
            (canvasWidthDp - padX * 2f) / contentW,
            (canvasHeightDp - padY * 2f) / contentH,
          ).coerceIn(0.22f, 1.15f)
          val cx = (minX + maxX) / 2f
          val cy = (minY + maxY) / 2f
          zoomState.floatValue = fitZoom
          panState.value = clampPan(Offset(canvasWidthDp / 2f - cx * fitZoom, canvasHeightDp / 2f - cy * fitZoom), fitZoom)
        }

        var activeWireStart by remember { mutableStateOf<ResolvedTerminal?>(null) }
        var activeStubStart by remember { mutableStateOf<DraftWireStub?>(null) }
        var activeWireDragDp by remember { mutableStateOf<Offset?>(null) }
        var activeWireTraceDp by remember { mutableStateOf<List<Offset>>(emptyList()) }
        var pendingTapTerminal by remember { mutableStateOf<ResolvedTerminal?>(null) }
        var pendingTapStub by remember { mutableStateOf<DraftWireStub?>(null) }
        var draggingCompId by remember { mutableStateOf<String?>(null) }
        var draggingWireHandle by remember { mutableStateOf<DraggingWireHandle?>(null) }
        var pressedMomentaryId by remember { mutableStateOf<String?>(null) }

        LaunchedEffect(state.isRunning) {
          if (state.isRunning) {
            pendingTapTerminal = null
            pendingTapStub = null
            activeWireStart = null
            activeStubStart = null
            activeWireDragDp = null
            activeWireTraceDp = emptyList()
            draggingWireHandle = null
          }
        }

        fun resolveAllTerminals(st: WorkbenchUiState): List<ResolvedTerminal> {
          val list = mutableListOf<ResolvedTerminal>()
          for (spec in powerBusTerminals(st.phaseSystem)) {
            list += ResolvedTerminal(
              componentId = POWER_BUS_ID,
              terminalId = spec.id,
              worldCenterDp = Offset(
                busOriginDp.x + spec.rx * busWidthDp,
                busOriginDp.y + spec.ry * busHeightDp,
              ),
              spec = spec,
            )
          }
          for (comp in st.components) {
            for (spec in comp.resolvedTerminals(st.customComponents)) {
              val pt = rotatedTerminalOffset(comp, spec, st.customComponents)
              list += ResolvedTerminal(
                componentId = comp.id,
                terminalId = spec.id,
                worldCenterDp = Offset(comp.x + pt.x, comp.y + pt.y),
                spec = spec,
              )
            }
          }
          return list
        }

        // Precompute and cache all wire routes & lookups (only recomputes when circuit geometry actually changes!)
        val cachedTerminals = remember(state.phaseSystem, state.components, state.customComponents, busWidthDp) {
          resolveAllTerminals(state)
        }
        val cachedTermMap = remember(cachedTerminals) {
          cachedTerminals.associateBy { CircuitSimulator.nodeKey(it.componentId, it.terminalId) }
        }
        val cachedCompMap = remember(state.components) {
          state.components.associateBy { it.id }
        }
        val cachedWirePaths = remember(state.wires, state.components, state.customComponents, cachedTermMap) {
          buildWirePathsMap(state.wires, state.components, cachedTermMap, state.customComponents)
        }
        val cachedDraftStubPaths = remember(state.draftStubs, cachedTermMap) {
          state.draftStubs.associate { stub ->
            stub.id to buildDraftStubPoints(stub, cachedTermMap)
          }
        }
        val currentTerminals by rememberUpdatedState(cachedTerminals)
        val currentTermMap by rememberUpdatedState(cachedTermMap)
        val currentWirePaths by rememberUpdatedState(cachedWirePaths)
        val currentDraftStubPaths by rememberUpdatedState(cachedDraftStubPaths)

        fun screenPxToWorldDp(px: Offset): Offset {
          val dpX = with(density) { px.x.toDp().value }
          val dpY = with(density) { px.y.toDp().value }
          val z = zoomState.floatValue
          val p = panState.value
          return Offset((dpX - p.x) / z, (dpY - p.y) / z)
        }

        fun hitTestTerminal(
          worldDp: Offset,
          terms: List<ResolvedTerminal>,
          excludeComp: String? = null,
          excludeTerm: String? = null,
          radiusScale: Float = 1f,
        ): ResolvedTerminal? {
          var best: ResolvedTerminal? = null
          var bestDist = (24f * radiusScale) / zoomState.floatValue.coerceAtLeast(0.6f)
          for (t in terms) {
            if (t.componentId == excludeComp && t.terminalId == excludeTerm) continue
            val d = hypot(worldDp.x - t.worldCenterDp.x, worldDp.y - t.worldCenterDp.y)
            if (d < bestDist) {
              bestDist = d
              best = t
            }
          }
          return best
        }

        fun hitTestDraftStubEnd(
          worldDp: Offset,
          stubs: List<DraftWireStub>,
          excludeStubId: String? = null,
          radiusScale: Float = 1f,
        ): DraftWireStub? {
          var best: DraftWireStub? = null
          var bestDist = (22f * radiusScale) / zoomState.floatValue.coerceAtLeast(0.6f)
          for (stub in stubs.asReversed()) {
            if (stub.id == excludeStubId) continue
            val d = hypot(worldDp.x - stub.openEnd.x, worldDp.y - stub.openEnd.y)
            if (d < bestDist) {
              bestDist = d
              best = stub
            }
          }
          return best
        }

        fun hitTestDraftStubBody(
          worldDp: Offset,
          stubs: List<DraftWireStub>,
          stubPaths: Map<String, List<Offset>>,
          thresholdDp: Float = 13f,
        ): DraftWireStub? {
          val threshold = thresholdDp / zoomState.floatValue.coerceAtLeast(0.6f)
          for (stub in stubs.asReversed()) {
            val pts = stubPaths[stub.id] ?: continue
            for (i in 0 until pts.lastIndex) {
              if (distPointToSegment(worldDp, pts[i], pts[i + 1]) < threshold) {
                return stub
              }
            }
          }
          return null
        }

        fun hitTestComponent(worldDp: Offset, comps: List<PlacedComponent>): PlacedComponent? {
          for (c in comps.asReversed()) {
            val (bw, bh) = rotatedSize(c, currentState.customComponents)
            if (worldDp.x in (c.x - 8f)..(c.x + bw + 8f) && worldDp.y in (c.y - 8f)..(c.y + bh + 8f)) {
              return c
            }
          }
          return null
        }

        fun hitTestWireCached(
          worldDp: Offset,
          st: WorkbenchUiState,
          wirePaths: Map<String, List<Offset>>,
          thresholdDp: Float = 16f,
        ): Pair<Wire, Int>? {
          val threshold = thresholdDp / zoomState.floatValue.coerceAtLeast(0.6f)
          for (w in st.wires.asReversed()) {
            val pts = wirePaths[w.id] ?: continue
            var bestSeg = -1
            var bestDist = Float.MAX_VALUE
            for (i in 0 until pts.lastIndex) {
              val d = distPointToSegment(worldDp, pts[i], pts[i + 1])
              if (d < bestDist) {
                bestDist = d
                bestSeg = i
              }
            }
            if (bestDist < threshold && bestSeg >= 0) {
              return w to bestSeg
            }
          }
          return null
        }

        Canvas(
          modifier = Modifier
            .fillMaxSize()
            .clipToBounds()
            .testTag("wiring_canvas")
            .pointerInput(Unit) {
              coroutineScope {
                awaitEachGesture {
                  val down = awaitFirstDown(requireUnconsumed = false)
                  var activePointerId = down.id
                  val downPos = down.position
                  var lastPos = downPos
                  var totalMovedPx = 0f
                  var isDragging = false
                  var longPressTriggered = false
                  var panActive = false

                  val stAtDown = currentState
                  val downWorldDp = screenPxToWorldDp(downPos)
                  val termsAtDown = currentTerminals

                  if (stAtDown.isRunning) {
                    val comp = hitTestComponent(downWorldDp, stAtDown.components)
                    if (comp != null && comp.resolvedIsMomentary(stAtDown.customComponents)) {
                      pressedMomentaryId = comp.id
                      val zone = detectPushbuttonZone(downWorldDp, comp, stAtDown.customComponents)
                      onSetMomentaryPressed(comp.id, true, zone)
                    }
                  }

                  var longPressJob: Job? = null
                  if (!stAtDown.isRunning) {
                    val hitCompDown = hitTestComponent(downWorldDp, stAtDown.components)
                    val hitTermDown = hitTestTerminal(downWorldDp, termsAtDown, radiusScale = 0.85f)
                    if (hitCompDown != null && hitTermDown == null) {
                      longPressJob = launch {
                        delay(420L)
                        if (!isDragging && !panActive && !currentState.isRunning) {
                          longPressTriggered = true
                          pendingTapTerminal = null
                          inspectingComponentId = hitCompDown.id
                        }
                      }
                    }
                  }

                  val dragSlopPx = with(density) { 5.dp.toPx() }
                  val longPressCancelSlopPx = with(density) { 8.dp.toPx() }

                  while (true) {
                    val event = awaitPointerEvent()
                    val pressedChanges = event.changes.filter { it.pressed }
                    val pressedCount = pressedChanges.size

                    if (pressedCount >= 2) {
                      longPressJob?.cancel()
                      activeWireStart = null
                      activeStubStart = null
                      activeWireDragDp = null
                      activeWireTraceDp = emptyList()
                      draggingCompId = null
                      draggingWireHandle = null
                      isDragging = true
                      panActive = true
                      lastPos = Offset.Unspecified

                      val zoomChange = event.calculateZoom()
                      val panChange = event.calculatePan()
                      if (zoomChange != 1f || panChange != Offset.Zero) {
                        val centroidPx = event.calculateCentroid(useCurrent = true)
                        val centroidDp = if (centroidPx == Offset.Unspecified) {
                          Offset(canvasWidthDp / 2f, canvasHeightDp / 2f)
                        } else {
                          Offset(with(density) { centroidPx.x.toDp().value }, with(density) { centroidPx.y.toDp().value })
                        }
                        val panDxDp = with(density) { panChange.x.toDp().value }
                        val panDyDp = with(density) { panChange.y.toDp().value }
                        applyZoomAround(
                          targetZoom = zoomState.floatValue * zoomChange,
                          anchorScreenDp = centroidDp,
                          panDeltaDp = Offset(panDxDp, panDyDp),
                        )
                      }
                      event.changes.forEach { it.consume() }
                      continue
                    }

                    val change = pressedChanges.firstOrNull { it.id == activePointerId }
                      ?: pressedChanges.firstOrNull()
                      ?: event.changes.firstOrNull { it.id == activePointerId }
                      ?: event.changes.firstOrNull()
                    if (change == null || !change.pressed) {
                      longPressJob?.cancel()
                      val st = currentState
                      if (st.isRunning) {
                        if (pressedMomentaryId != null) {
                          onSetMomentaryPressed(pressedMomentaryId!!, false, 0)
                          pressedMomentaryId = null
                        } else if (!isDragging && totalMovedPx < dragSlopPx * 2.5f) {
                          val upWorld = screenPxToWorldDp(if (lastPos != Offset.Unspecified) lastPos else downPos)
                          val comp = hitTestComponent(upWorld, st.components)
                          if (comp != null && comp.resolvedIsInteractive(st.customComponents)) {
                            onInteractComponent(comp.id)
                          }
                        }
                      } else if (isDragging && !panActive) {
                        val startTerm = activeWireStart
                        val startStub = activeStubStart
                        val endWorld = activeWireDragDp
                        val terms = currentTerminals
                        val termMap = currentTermMap
                        if (startTerm != null && endWorld != null) {
                          val targetTerm = hitTestTerminal(
                            endWorld,
                            terms,
                            excludeComp = startTerm.componentId,
                            excludeTerm = startTerm.terminalId,
                          )
                          if (targetTerm != null) {
                            val customWaypoints = traceToExactOrthogonalWaypoints(
                              start = startTerm.worldCenterDp,
                              end = targetTerm.worldCenterDp,
                              trace = activeWireTraceDp,
                            )
                            onAddWire(
                              startTerm.componentId,
                              startTerm.terminalId,
                              targetTerm.componentId,
                              targetTerm.terminalId,
                              customWaypoints,
                            )
                          } else {
                            val targetStub = hitTestDraftStubEnd(endWorld, st.draftStubs)
                            if (targetStub != null) {
                              val stubAnchor = Offset(targetStub.openEnd.x, targetStub.openEnd.y)
                              val stubStartPos = termMap[CircuitSimulator.nodeKey(targetStub.fromComponentId, targetStub.fromTerminalId)]?.worldCenterDp
                                ?: stubAnchor
                              val extWaypoints = traceToExactOrthogonalWaypoints(
                                start = startTerm.worldCenterDp,
                                end = stubAnchor,
                                trace = activeWireTraceDp,
                                forStub = true,
                              )
                              val rawCombined = targetStub.waypoints.map { Offset(it.x, it.y) } +
                                listOf(stubAnchor) +
                                extWaypoints.reversed().map { Offset(it.x, it.y) }
                              val finalOrth = orthogonalizeWaypoints(
                                start = stubStartPos,
                                end = startTerm.worldCenterDp,
                                rawInterior = rawCombined,
                              ).map { WirePoint(it.x, it.y) }
                              onCompleteDraftStubToTerminal(
                                targetStub.id,
                                startTerm.componentId,
                                startTerm.terminalId,
                                finalOrth,
                              )
                            } else if (hypot(endWorld.x - startTerm.worldCenterDp.x, endWorld.y - startTerm.worldCenterDp.y) >= 18f) {
                              val snappedEnd = Offset(
                                snapToWorkbenchGrid(endWorld.x).coerceIn(-1000f, 2400f),
                                snapToWorkbenchGrid(endWorld.y).coerceIn(15f, 2450f),
                              )
                              val stubWaypoints = traceToExactOrthogonalWaypoints(
                                start = startTerm.worldCenterDp,
                                end = snappedEnd,
                                trace = activeWireTraceDp,
                                forStub = true,
                              )
                              onCreateDraftStub(
                                startTerm.componentId,
                                startTerm.terminalId,
                                WirePoint(snappedEnd.x, snappedEnd.y),
                                stubWaypoints,
                              )
                            }
                          }
                        } else if (startStub != null && endWorld != null) {
                          val stubAnchor = Offset(startStub.openEnd.x, startStub.openEnd.y)
                          val stubStartPos = termMap[CircuitSimulator.nodeKey(startStub.fromComponentId, startStub.fromTerminalId)]?.worldCenterDp
                            ?: stubAnchor
                          val targetTerm = hitTestTerminal(
                            endWorld,
                            terms,
                            excludeComp = startStub.fromComponentId,
                            excludeTerm = startStub.fromTerminalId,
                          )
                          if (targetTerm != null) {
                            val ext = traceToExactOrthogonalWaypoints(
                              start = stubAnchor,
                              end = targetTerm.worldCenterDp,
                              trace = activeWireTraceDp,
                              forStub = true,
                            )
                            val rawCombined = startStub.waypoints.map { Offset(it.x, it.y) } +
                              listOf(stubAnchor) +
                              ext.map { Offset(it.x, it.y) }
                            val finalOrth = orthogonalizeWaypoints(
                              start = stubStartPos,
                              end = targetTerm.worldCenterDp,
                              rawInterior = rawCombined,
                            ).map { WirePoint(it.x, it.y) }
                            onCompleteDraftStubToTerminal(
                              startStub.id,
                              targetTerm.componentId,
                              targetTerm.terminalId,
                              finalOrth,
                            )
                          } else {
                            val otherStub = hitTestDraftStubEnd(
                              endWorld,
                              st.draftStubs,
                              excludeStubId = startStub.id,
                            )
                            if (otherStub != null) {
                              val otherAnchor = Offset(otherStub.openEnd.x, otherStub.openEnd.y)
                              val otherStartPos = termMap[CircuitSimulator.nodeKey(otherStub.fromComponentId, otherStub.fromTerminalId)]?.worldCenterDp
                                ?: otherAnchor
                              val bridge = traceToExactOrthogonalWaypoints(
                                start = stubAnchor,
                                end = otherAnchor,
                                trace = activeWireTraceDp,
                                forStub = true,
                              )
                              val rawCombined = startStub.waypoints.map { Offset(it.x, it.y) } +
                                listOf(stubAnchor) +
                                bridge.map { Offset(it.x, it.y) } +
                                listOf(otherAnchor) +
                                otherStub.waypoints.reversed().map { Offset(it.x, it.y) }
                              val finalOrth = orthogonalizeWaypoints(
                                start = stubStartPos,
                                end = otherStartPos,
                                rawInterior = rawCombined,
                              ).map { WirePoint(it.x, it.y) }
                              onMergeDraftStubs(startStub.id, otherStub.id, finalOrth)
                            } else if (hypot(endWorld.x - stubAnchor.x, endWorld.y - stubAnchor.y) >= 12f) {
                              val snappedEnd = Offset(
                                snapToWorkbenchGrid(endWorld.x).coerceIn(-1000f, 2400f),
                                snapToWorkbenchGrid(endWorld.y).coerceIn(15f, 2450f),
                              )
                              val ext = traceToExactOrthogonalWaypoints(
                                start = stubAnchor,
                                end = snappedEnd,
                                trace = activeWireTraceDp,
                                forStub = true,
                              )
                              val rawExtended = startStub.waypoints.map { Offset(it.x, it.y) } +
                                listOf(stubAnchor) +
                                ext.map { Offset(it.x, it.y) }
                              val newInterior = orthogonalizeWaypoints(
                                start = stubStartPos,
                                end = snappedEnd,
                                rawInterior = rawExtended,
                              ).map { WirePoint(it.x, it.y) }
                              onExtendDraftStub(
                                startStub.id,
                                WirePoint(snappedEnd.x, snappedEnd.y),
                                newInterior,
                              )
                            }
                          }
                        }

                        val handle = draggingWireHandle
                        if (handle != null) {
                          val preOrth = orthogonalizeWaypoints(
                            start = handle.startTerminal,
                            end = handle.endTerminal,
                            rawInterior = handle.interiorPoints,
                          )
                          val snapped = preOrth.map { pt ->
                            Offset(
                              snapToWorkbenchGrid(pt.x).coerceIn(-1000f, 2400f),
                              snapToWorkbenchGrid(pt.y).coerceIn(15f, 2450f),
                            )
                          }
                          val finalOrth = orthogonalizeWaypoints(
                            start = handle.startTerminal,
                            end = handle.endTerminal,
                            rawInterior = snapped,
                          ).map { WirePoint(it.x, it.y) }
                          onUpdateWireWaypoints(handle.wireId, finalOrth, true)
                        }
                        if (draggingCompId != null) {
                          onDragComponentEnd()
                        }
                      } else if (!isDragging && !longPressTriggered && !panActive) {
                        // Instant 0ms TAP
                        val worldDp = screenPxToWorldDp(downPos)
                        val badgeLeft = busWidthDp * 0.64f
                        if (worldDp.x >= badgeLeft && worldDp.y in 10f..68f) {
                          pendingTapTerminal = null
                          pendingTapStub = null
                          onTogglePhaseSystem()
                        } else {
                          val terms = currentTerminals
                          val termMap = currentTermMap
                          val tappedTerm = hitTestTerminal(worldDp, terms, radiusScale = 0.85f)
                          val tappedStubEnd = if (tappedTerm == null) {
                            hitTestDraftStubEnd(worldDp, st.draftStubs)
                          } else null

                          if (tappedTerm != null) {
                            val firstStub = pendingTapStub
                            val firstTerm = pendingTapTerminal
                            if (firstStub != null) {
                              val stubAnchor = Offset(firstStub.openEnd.x, firstStub.openEnd.y)
                              val stubStartPos = termMap[CircuitSimulator.nodeKey(firstStub.fromComponentId, firstStub.fromTerminalId)]?.worldCenterDp
                                ?: stubAnchor
                              val bridge = computeAutoRouteInterior(
                                start = stubAnchor,
                                end = tappedTerm.worldCenterDp,
                                components = st.components,
                                fromCompId = firstStub.fromComponentId,
                                toCompId = tappedTerm.componentId,
                                customDefs = st.customComponents,
                              )
                              val rawCombined = firstStub.waypoints.map { Offset(it.x, it.y) } +
                                listOf(stubAnchor) +
                                bridge
                              val finalOrth = orthogonalizeWaypoints(
                                start = stubStartPos,
                                end = tappedTerm.worldCenterDp,
                                rawInterior = rawCombined,
                              ).map { WirePoint(it.x, it.y) }
                              onCompleteDraftStubToTerminal(
                                firstStub.id,
                                tappedTerm.componentId,
                                tappedTerm.terminalId,
                                finalOrth,
                              )
                              pendingTapStub = null
                              pendingTapTerminal = null
                            } else if (firstTerm == null) {
                              pendingTapTerminal = tappedTerm
                              pendingTapStub = null
                              onSelectComponent(null)
                            } else if (firstTerm.componentId == tappedTerm.componentId && firstTerm.terminalId == tappedTerm.terminalId) {
                              pendingTapTerminal = null
                            } else {
                              onAddWire(
                                firstTerm.componentId,
                                firstTerm.terminalId,
                                tappedTerm.componentId,
                                tappedTerm.terminalId,
                                emptyList(),
                              )
                              pendingTapTerminal = null
                            }
                          } else if (tappedStubEnd != null) {
                            val firstTerm = pendingTapTerminal
                            val firstStub = pendingTapStub
                            if (firstTerm != null) {
                              val stubAnchor = Offset(tappedStubEnd.openEnd.x, tappedStubEnd.openEnd.y)
                              val stubStartPos = termMap[CircuitSimulator.nodeKey(tappedStubEnd.fromComponentId, tappedStubEnd.fromTerminalId)]?.worldCenterDp
                                ?: stubAnchor
                              val bridge = computeAutoRouteInterior(
                                start = firstTerm.worldCenterDp,
                                end = stubAnchor,
                                components = st.components,
                                fromCompId = firstTerm.componentId,
                                toCompId = tappedStubEnd.fromComponentId,
                                customDefs = st.customComponents,
                              )
                              val rawCombined = tappedStubEnd.waypoints.map { Offset(it.x, it.y) } +
                                listOf(stubAnchor) +
                                bridge.reversed()
                              val finalOrth = orthogonalizeWaypoints(
                                start = stubStartPos,
                                end = firstTerm.worldCenterDp,
                                rawInterior = rawCombined,
                              ).map { WirePoint(it.x, it.y) }
                              onCompleteDraftStubToTerminal(
                                tappedStubEnd.id,
                                firstTerm.componentId,
                                firstTerm.terminalId,
                                finalOrth,
                              )
                              pendingTapTerminal = null
                              pendingTapStub = null
                            } else if (firstStub != null) {
                              if (firstStub.id == tappedStubEnd.id) {
                                pendingTapStub = null
                              } else {
                                val aAnchor = Offset(firstStub.openEnd.x, firstStub.openEnd.y)
                                val bAnchor = Offset(tappedStubEnd.openEnd.x, tappedStubEnd.openEnd.y)
                                val aStart = termMap[CircuitSimulator.nodeKey(firstStub.fromComponentId, firstStub.fromTerminalId)]?.worldCenterDp ?: aAnchor
                                val bStart = termMap[CircuitSimulator.nodeKey(tappedStubEnd.fromComponentId, tappedStubEnd.fromTerminalId)]?.worldCenterDp ?: bAnchor
                                val rawCombined = firstStub.waypoints.map { Offset(it.x, it.y) } +
                                  listOf(aAnchor, bAnchor) +
                                  tappedStubEnd.waypoints.reversed().map { Offset(it.x, it.y) }
                                val finalOrth = orthogonalizeWaypoints(
                                  start = aStart,
                                  end = bStart,
                                  rawInterior = rawCombined,
                                ).map { WirePoint(it.x, it.y) }
                                onMergeDraftStubs(firstStub.id, tappedStubEnd.id, finalOrth)
                                pendingTapStub = null
                              }
                            } else {
                              pendingTapStub = tappedStubEnd
                              onSelectDraftStub(tappedStubEnd.id)
                            }
                          } else {
                            pendingTapTerminal = null
                            pendingTapStub = null
                            val selWire = st.wires.firstOrNull { it.id == st.selectedWireId }
                            var keptWire = false
                            if (selWire != null) {
                              val pts = currentWirePaths[selWire.id]
                              if (pts != null) {
                                val handleHitR = 20f / zoomState.floatValue.coerceAtLeast(0.6f)
                                if ((1 until pts.lastIndex).any { idx ->
                                  hypot(worldDp.x - pts[idx].x, worldDp.y - pts[idx].y) < handleHitR
                                }) {
                                  onSelectWire(selWire.id)
                                  keptWire = true
                                }
                              }
                            }
                            if (!keptWire) {
                              // Check Wires FIRST so wires crossing over or spanning poles on a component can ALWAYS be selected & deleted!
                              val wireHit = hitTestWireCached(worldDp, st, currentWirePaths, thresholdDp = 13f)
                              if (wireHit != null) {
                                onSelectWire(wireHit.first.id)
                              } else {
                                val stubBodyHit = hitTestDraftStubBody(worldDp, st.draftStubs, currentDraftStubPaths, thresholdDp = 13f)
                                if (stubBodyHit != null) {
                                  onSelectDraftStub(stubBodyHit.id)
                                } else {
                                  val comp = hitTestComponent(worldDp, st.components)
                                  if (comp != null) {
                                    onSelectComponent(comp.id)
                                  } else {
                                    onSelectComponent(null)
                                  }
                                }
                              }
                            }
                          }
                        }
                      }
                      activeWireStart = null
                      activeStubStart = null
                      activeWireDragDp = null
                      activeWireTraceDp = emptyList()
                      draggingCompId = null
                      draggingWireHandle = null
                      break
                    }

                    val pos = change.position
                    if (change.id != activePointerId || lastPos == Offset.Unspecified) {
                      activePointerId = change.id
                      lastPos = pos
                      if (panActive) {
                        change.consume()
                      }
                      continue
                    }
                    val deltaPx = pos - lastPos
                    lastPos = pos
                    totalMovedPx += hypot(deltaPx.x, deltaPx.y)

                    if (totalMovedPx > longPressCancelSlopPx) {
                      longPressJob?.cancel()
                    }

                    if (panActive) {
                      change.consume()
                      val panDxDp = with(density) { deltaPx.x.toDp().value }
                      val panDyDp = with(density) { deltaPx.y.toDp().value }
                      val curPan = panState.value
                      panState.value = clampPan(Offset(curPan.x + panDxDp, curPan.y + panDyDp))
                      continue
                    }

                    val st = currentState
                    if (!st.isRunning && !longPressTriggered) {
                      if (!isDragging && totalMovedPx >= dragSlopPx) {
                        isDragging = true
                        val startWorldDp = screenPxToWorldDp(downPos)
                        val terms = currentTerminals
                        val wirePaths = currentWirePaths

                        val hitTerm = hitTestTerminal(startWorldDp, terms)
                        val hitStubEnd = if (hitTerm == null) {
                          hitTestDraftStubEnd(startWorldDp, st.draftStubs)
                        } else null

                        if (hitTerm != null) {
                          pendingTapTerminal = null
                          pendingTapStub = null
                          activeWireStart = hitTerm
                          activeWireDragDp = screenPxToWorldDp(pos)
                          activeWireTraceDp = listOf(hitTerm.worldCenterDp, screenPxToWorldDp(pos))
                        } else if (hitStubEnd != null) {
                          pendingTapTerminal = null
                          pendingTapStub = null
                          activeStubStart = hitStubEnd
                          activeWireDragDp = screenPxToWorldDp(pos)
                          activeWireTraceDp = listOf(
                            Offset(hitStubEnd.openEnd.x, hitStubEnd.openEnd.y),
                            screenPxToWorldDp(pos),
                          )
                        } else {
                          val selWire = st.wires.firstOrNull { it.id == st.selectedWireId }
                          var grabbedHandle = false
                          if (selWire != null) {
                            val pts = wirePaths[selWire.id]
                            if (pts != null && pts.size >= 2) {
                              val startTermPos = pts.first()
                              val endTermPos = pts.last()
                              val interior = pts.subList(1, pts.lastIndex).toMutableList()
                              val vertexHitR = 24f / zoomState.floatValue.coerceAtLeast(0.6f)
                              var bestVertexIdx = -1
                              var bestVertexDist = vertexHitR
                              for (i in 1 until pts.lastIndex) {
                                val d = hypot(startWorldDp.x - pts[i].x, startWorldDp.y - pts[i].y)
                                if (d < bestVertexDist) {
                                  bestVertexDist = d
                                  bestVertexIdx = i - 1
                                }
                              }
                              if (bestVertexIdx >= 0) {
                                pendingTapTerminal = null
                                pendingTapStub = null
                                draggingWireHandle = DraggingWireHandle(
                                  wireId = selWire.id,
                                  interiorIndex = bestVertexIdx,
                                  interiorPoints = interior,
                                  startTerminal = startTermPos,
                                  endTerminal = endTermPos,
                                )
                                grabbedHandle = true
                              } else {
                                // Grab ANY point along any segment of the selected wire (not just dead-center midpoint!)
                                val segHitR = 20f / zoomState.floatValue.coerceAtLeast(0.6f)
                                var bestSegIdx = -1
                                var bestSegDist = segHitR
                                for (seg in 0 until pts.lastIndex) {
                                  val d = distPointToSegment(startWorldDp, pts[seg], pts[seg + 1])
                                  if (d < bestSegDist) {
                                    bestSegDist = d
                                    bestSegIdx = seg
                                  }
                                }
                                if (bestSegIdx >= 0) {
                                  pendingTapTerminal = null
                                  pendingTapStub = null
                                  val p1 = pts[bestSegIdx]
                                  val p2 = pts[bestSegIdx + 1]
                                  val isHorizSeg = abs(p1.y - p2.y) <= abs(p1.x - p2.x)
                                  if (bestSegIdx > 0 && bestSegIdx < pts.lastIndex - 1) {
                                    // Slide an existing interior horizontal/vertical segment freely
                                    draggingWireHandle = DraggingWireHandle(
                                      wireId = selWire.id,
                                      interiorIndex = bestSegIdx - 1,
                                      interiorPoints = interior,
                                      startTerminal = startTermPos,
                                      endTerminal = endTermPos,
                                      isSegmentSlide = true,
                                      slideHorizontal = isHorizSeg,
                                    )
                                  } else {
                                    // Split outer or direct 2-point segment into a sliding orthogonal U-detour
                                    val syInit = snapToWorkbenchGrid((p1.y + p2.y) / 2f).coerceAtLeast(15f)
                                    val sxInit = snapToWorkbenchGrid((p1.x + p2.x) / 2f)
                                    val updatedInterior = interior.toMutableList()
                                    val insertIdx = bestSegIdx
                                    if (isHorizSeg) {
                                      updatedInterior.add(insertIdx, Offset(p1.x, syInit))
                                      updatedInterior.add(insertIdx + 1, Offset(p2.x, syInit))
                                    } else {
                                      updatedInterior.add(insertIdx, Offset(sxInit, p1.y))
                                      updatedInterior.add(insertIdx + 1, Offset(sxInit, p2.y))
                                    }
                                    draggingWireHandle = DraggingWireHandle(
                                      wireId = selWire.id,
                                      interiorIndex = insertIdx,
                                      interiorPoints = updatedInterior,
                                      startTerminal = startTermPos,
                                      endTerminal = endTermPos,
                                      isSegmentSlide = true,
                                      slideHorizontal = isHorizSeg,
                                    )
                                    val initOrth = orthogonalizeWaypoints(startTermPos, endTermPos, updatedInterior)
                                    onUpdateWireWaypoints(selWire.id, initOrth.map { WirePoint(it.x, it.y) }, false)
                                  }
                                  grabbedHandle = true
                                }
                              }
                            }
                          }

                          if (!grabbedHandle) {
                            val hitComp = hitTestComponent(startWorldDp, st.components)
                            if (hitComp != null) {
                              pendingTapTerminal = null
                              pendingTapStub = null
                              draggingCompId = hitComp.id
                              onSelectComponent(hitComp.id)
                            }
                          }
                        }
                      }

                      if (isDragging) {
                        change.consume()
                        val curZoom = zoomState.floatValue
                        val dxDp = with(density) { deltaPx.x.toDp().value } / curZoom
                        val dyDp = with(density) { deltaPx.y.toDp().value } / curZoom
                        when {
                          activeWireStart != null || activeStubStart != null -> {
                            val worldPos = screenPxToWorldDp(pos)
                            activeWireDragDp = worldPos
                            val last = activeWireTraceDp.lastOrNull()
                            if (last == null || hypot(worldPos.x - last.x, worldPos.y - last.y) >= 8f) {
                              activeWireTraceDp = activeWireTraceDp + worldPos
                            }
                          }
                          draggingWireHandle != null -> {
                            val handle = draggingWireHandle!!
                            val worldPos = screenPxToWorldDp(pos)
                            val sx = snapToWorkbenchGrid(worldPos.x.coerceIn(-1000f, 2400f))
                            val sy = snapToWorkbenchGrid(worldPos.y.coerceIn(15f, 2450f))
                            val updated = handle.interiorPoints.toMutableList()
                            if (handle.isSegmentSlide) {
                              val i1 = handle.interiorIndex
                              val i2 = handle.interiorIndex + 1
                              if (i1 in updated.indices && i2 in updated.indices) {
                                if (handle.slideHorizontal) {
                                  updated[i1] = updated[i1].copy(y = sy)
                                  updated[i2] = updated[i2].copy(y = sy)
                                } else {
                                  updated[i1] = updated[i1].copy(x = sx)
                                  updated[i2] = updated[i2].copy(x = sx)
                                }
                              }
                            } else if (handle.interiorIndex in updated.indices) {
                              val idx = handle.interiorIndex
                              val prevPt = if (idx == 0) handle.startTerminal else updated[idx - 1]
                              val nextPt = if (idx == updated.lastIndex) handle.endTerminal else updated[idx + 1]
                              val oldPt = updated[idx]
                              val prevWasHoriz = abs(prevPt.y - oldPt.y) <= abs(prevPt.x - oldPt.x)
                              val nextWasHoriz = abs(oldPt.y - nextPt.y) <= abs(oldPt.x - nextPt.x)
                              updated[idx] = Offset(sx, sy)
                              if (idx > 0) {
                                updated[idx - 1] = if (prevWasHoriz) {
                                  updated[idx - 1].copy(y = sy)
                                } else {
                                  updated[idx - 1].copy(x = sx)
                                }
                              }
                              if (idx < updated.lastIndex) {
                                updated[idx + 1] = if (nextWasHoriz) {
                                  updated[idx + 1].copy(y = sy)
                                } else {
                                  updated[idx + 1].copy(x = sx)
                                }
                              }
                            }
                            val orthogonal = orthogonalizeWaypoints(
                              start = handle.startTerminal,
                              end = handle.endTerminal,
                              rawInterior = updated,
                            )
                            draggingWireHandle = handle.copy(interiorPoints = updated)
                            onUpdateWireWaypoints(handle.wireId, orthogonal.map { WirePoint(it.x, it.y) }, false)
                          }
                          draggingCompId != null -> {
                            onMoveComponent(draggingCompId!!, dxDp, dyDp)
                          }
                          else -> {
                            val curPan = panState.value
                            panState.value = clampPan(
                              Offset(
                                curPan.x + dxDp * curZoom,
                                curPan.y + dyDp * curZoom,
                              ),
                            )
                          }
                        }
                      }
                    }
                  }
                }
              }
            },
        ) {
          val pxPerDp = density.density
          val drawZoom = zoomState.floatValue
          val drawPanDp = panState.value
          val terms = cachedTerminals
          val wirePaths = cachedWirePaths

          // Draw Engineering Grid Background (hidden during simulation or when toggled off)
          if (!state.isRunning && showGridLines) {
            var gridStepDp = WORKBENCH_GRID_STEP_DP
            while (gridStepDp * drawZoom < 8f) {
              gridStepDp *= 2f
            }
            val gridStepPx = gridStepDp * pxPerDp * drawZoom
            val originXPx = drawPanDp.x * pxPerDp
            val originYPx = drawPanDp.y * pxPerDp
            val minorStroke = (0.65f * pxPerDp).coerceAtLeast(1.0f)
            val majorStroke = (1.25f * pxPerDp).coerceAtLeast(1.7f)
            val minorGridColor = SimulubGridMinor.copy(alpha = 0.72f)

            var colIdx = kotlin.math.floor(-originXPx / gridStepPx).toInt()
            var gx = originXPx + colIdx * gridStepPx
            while (gx <= size.width) {
              if (gx >= -majorStroke) {
                val isMajor = ((colIdx % 4) + 4) % 4 == 0
                drawLine(
                  color = if (isMajor) SimulubGridMajor else minorGridColor,
                  start = Offset(gx, 0f),
                  end = Offset(gx, size.height),
                  strokeWidth = if (isMajor) majorStroke else minorStroke,
                )
              }
              colIdx++
              gx = originXPx + colIdx * gridStepPx
            }

            var rowIdx = kotlin.math.floor(-originYPx / gridStepPx).toInt()
            var gy = originYPx + rowIdx * gridStepPx
            while (gy <= size.height) {
              if (gy >= -majorStroke) {
                val isMajor = ((rowIdx % 4) + 4) % 4 == 0
                drawLine(
                  color = if (isMajor) SimulubGridMajor else minorGridColor,
                  start = Offset(0f, gy),
                  end = Offset(size.width, gy),
                  strokeWidth = if (isMajor) majorStroke else minorStroke,
                )
              }
              rowIdx++
              gy = originYPx + rowIdx * gridStepPx
            }
          }

          // Transform into World Space
          drawContext.canvas.save()
          drawContext.canvas.translate(drawPanDp.x * pxPerDp, drawPanDp.y * pxPerDp)
          drawContext.canvas.scale(drawZoom, drawZoom)

          val activeTerm = activeWireStart ?: pendingTapTerminal

          // ── LAYER 1: Power Bus Labels & Placed Component Bodies (NO screw terminals yet!) ──
          drawPowerBusHeaderLabelsAndBadge(
            measurer = measurer,
            phaseSystem = state.phaseSystem,
            busWidthPx = busWidthDp * pxPerDp,
            busOriginPx = Offset(busOriginDp.x * pxPerDp, busOriginDp.y * pxPerDp),
            busHeightPx = busHeightDp * pxPerDp,
            pxPerDp = pxPerDp,
            isRunning = state.isRunning,
          )

          for (comp in state.components) {
            val customDef = comp.resolvedDef(state.customComponents)
            val compW = comp.resolvedWidthDp(state.customComponents) * pxPerDp
            val compH = comp.resolvedHeightDp(state.customComponents) * pxPerDp
            val leftPx = comp.x * pxPerDp
            val topPx = comp.y * pxPerDp
            val centerPx = Offset(leftPx + compW / 2f, topPx + compH / 2f)

            if (!state.isRunning && comp.id == draggingCompId) {
              val snapX = snapToWorkbenchGrid(comp.x).coerceIn(-1000f, 2400f) * pxPerDp
              val snapY = snapToWorkbenchGrid(comp.y).coerceIn(75f, 2400f) * pxPerDp
              val (bwDp, bhDp) = rotatedSize(comp, state.customComponents)
              drawRoundRect(
                color = SimulubEmerald.copy(alpha = 0.08f),
                topLeft = Offset(snapX, snapY),
                size = Size(bwDp * pxPerDp, bhDp * pxPerDp),
                cornerRadius = androidx.compose.ui.geometry.CornerRadius(6f, 6f),
              )
              drawRoundRect(
                color = SimulubEmerald.copy(alpha = 0.65f),
                topLeft = Offset(snapX, snapY),
                size = Size(bwDp * pxPerDp, bhDp * pxPerDp),
                cornerRadius = androidx.compose.ui.geometry.CornerRadius(6f, 6f),
                style = Stroke(
                  width = 1.6f * pxPerDp,
                  pathEffect = PathEffect.dashPathEffect(floatArrayOf(8f * pxPerDp, 5f * pxPerDp)),
                ),
              )
            }

            val isSelected = comp.id == state.selectedComponentId
            val isEnergized = comp.id in state.simulation.energizedComponents
            val isTripped = comp.id in state.simulation.trippedComponents
            val isTimerTriggered = comp.id in state.simulation.timerTriggered
            val motorDir = state.simulation.motorStates[comp.id] ?: 0
            val meter = state.simulation.meterReadings[comp.id]
            val tProg = state.simulation.timerProgress[comp.id] ?: 0f

            drawContext.canvas.save()
            drawContext.canvas.translate(leftPx, topPx)
            rotate(comp.rotation.toFloat(), pivot = Offset(compW / 2f, compH / 2f)) {
              if (isSelected) {
                drawRoundRect(
                  color = SimulubEmerald.copy(alpha = 0.14f),
                  topLeft = Offset(-6f, -6f),
                  size = Size(compW + 12f, compH + 12f),
                  cornerRadius = androidx.compose.ui.geometry.CornerRadius(10f, 10f),
                )
                drawRoundRect(
                  color = SimulubEmerald,
                  topLeft = Offset(-6f, -6f),
                  size = Size(compW + 12f, compH + 12f),
                  cornerRadius = androidx.compose.ui.geometry.CornerRadius(10f, 10f),
                  style = Stroke(width = 2.5f, pathEffect = PathEffect.dashPathEffect(floatArrayOf(10f, 6f))),
                )
              }
              if (customDef != null) {
                drawCustomPhotoGraphic(
                  def = customDef,
                  size = Size(compW, compH),
                  measurer = measurer,
                  isOn = comp.isOn,
                  isPressed = comp.isPressed || comp.id == pressedMomentaryId,
                  isEnergized = isEnergized,
                  isTripped = isTripped,
                  timerProgress = tProg,
                  drawTerminals = false,
                )
              } else {
                drawComponentGraphic(
                  type = comp.type,
                  size = Size(compW, compH),
                  measurer = measurer,
                  isOn = comp.isOn,
                  isPressed = comp.isPressed || comp.id == pressedMomentaryId,
                  selectorPosition = comp.selectorPosition,
                  isEnergized = isEnergized,
                  isTripped = isTripped,
                  motorState = motorDir,
                  motorAngleDeg = state.motorAngleDeg,
                  meterReading = meter,
                  timerProgress = tProg,
                  timerSeconds = comp.timerSeconds,
                  drawTerminals = false, // Drawn in Layer 3 on top of wire ends!
                  isTimerTriggered = isTimerTriggered,
                )
              }
            }
            drawContext.canvas.restore()

            val englishName = comp.resolvedDisplayName(state.customComponents)
            val canvasCaption = if (comp.label.isNotBlank()) "${comp.label} • $englishName" else englishName
            val captionCenterY = topPx + compH + 11.5f * pxPerDp
            val captionStyle = TextStyle(
              color = if (isEnergized) SimulubEmeraldDark else Color(0xFF1E293B),
              fontSize = 9.0f.sp,
              fontWeight = FontWeight.Bold,
            )
            val captionLayout = measurer.measure(canvasCaption, style = captionStyle)
            val pillW = captionLayout.size.width + 10f * pxPerDp
            val pillH = captionLayout.size.height + 4f * pxPerDp
            drawRoundRect(
              color = if (isEnergized) Color(0xFFE8F7F0) else Color(0xE8FFFFFF),
              topLeft = Offset(centerPx.x - pillW / 2f, captionCenterY - pillH / 2f),
              size = Size(pillW, pillH),
              cornerRadius = androidx.compose.ui.geometry.CornerRadius(4f * pxPerDp, 4f * pxPerDp),
            )
            drawRoundRect(
              color = if (isEnergized) SimulubEmerald.copy(alpha = 0.55f) else Color(0xFFCBD5E1),
              topLeft = Offset(centerPx.x - pillW / 2f, captionCenterY - pillH / 2f),
              size = Size(pillW, pillH),
              cornerRadius = androidx.compose.ui.geometry.CornerRadius(4f * pxPerDp, 4f * pxPerDp),
              style = Stroke(width = 0.9f * pxPerDp),
            )
            drawText(
              textLayoutResult = captionLayout,
              topLeft = Offset(
                centerPx.x - captionLayout.size.width / 2f,
                captionCenterY - captionLayout.size.height / 2f,
              ),
            )
          }

          // ── LAYER 2: All Circuit Wires + Live Drag Preview (Power=Thick, Control=Thin!) ──
          val compById = cachedCompMap
          for (wire in state.wires) {
            val pointsDp = wirePaths[wire.id] ?: continue
            val pointsPx = pointsDp.map { Offset(it.x * pxPerDp, it.y * pxPerDp) }
            val isEnergized = wire.id in state.simulation.energizedWires
            val isSelected = wire.id == state.selectedWireId
            val fromTerm = cachedTermMap[CircuitSimulator.nodeKey(wire.fromComponentId, wire.fromTerminalId)]
            val toTerm = cachedTermMap[CircuitSimulator.nodeKey(wire.toComponentId, wire.toTerminalId)]
            val isControl = isControlWire(fromTerm, toTerm, compById, state.customComponents)
            val wireStrokePx = if (isControl) 2.6f * pxPerDp else 5.6f * pxPerDp
            drawCircuitWire(
              pointsPx = pointsPx,
              color = Color(wire.colorHex),
              isPeStripe = wire.isPeStripe,
              isEnergized = isEnergized,
              isSelected = isSelected,
              strokePx = wireStrokePx,
            )
          }

          // Draw paused open-ended draft wire stubs
          for (stub in state.draftStubs) {
            val ptsDp = cachedDraftStubPaths[stub.id] ?: continue
            val ptsPx = ptsDp.map { Offset(it.x * pxPerDp, it.y * pxPerDp) }
            val isStubSel = stub.id == state.selectedDraftStubId || stub.id == pendingTapStub?.id || stub.id == activeStubStart?.id
            val fromTerm = cachedTermMap[CircuitSimulator.nodeKey(stub.fromComponentId, stub.fromTerminalId)]
            val stubIsControl = isControlWire(fromTerm, null, compById, state.customComponents)
            val stubStrokePx = if (stubIsControl) 2.6f * pxPerDp else 5.2f * pxPerDp
            drawCircuitWire(
              pointsPx = ptsPx,
              color = Color(stub.colorHex),
              isPeStripe = stub.isPeStripe,
              isEnergized = false,
              isSelected = isStubSel,
              strokePx = stubStrokePx,
            )
            // Connectable open brass/emerald splice tip
            val tipPx = Offset(stub.openEnd.x * pxPerDp, stub.openEnd.y * pxPerDp)
            drawCircle(
              color = if (isStubSel) SimulubEmerald else Color(0xFFB45309),
              radius = (if (isStubSel) 8.5f else 7.0f) * pxPerDp,
              center = tipPx,
            )
            drawCircle(
              color = Color(0xFFFDE68A),
              radius = 3.8f * pxPerDp,
              center = tipPx,
            )
          }

          val startT = activeWireStart
          val startS = activeStubStart
          val dragAnchorDp = startT?.worldCenterDp ?: startS?.let { Offset(it.openEnd.x, it.openEnd.y) }
          val dragEndDp = activeWireDragDp
          if (dragAnchorDp != null && dragEndDp != null) {
            val excludeComp = startT?.componentId ?: startS?.fromComponentId
            val excludeTerm = startT?.terminalId ?: startS?.fromTerminalId
            val hoverTarget = hitTestTerminal(dragEndDp, terms, excludeComp, excludeTerm)
            val hoverStub = if (hoverTarget == null) {
              hitTestDraftStubEnd(dragEndDp, state.draftStubs, excludeStubId = startS?.id)
            } else null
            val snappedEndDp = hoverTarget?.worldCenterDp
              ?: hoverStub?.let { Offset(it.openEnd.x, it.openEnd.y) }
              ?: Offset(
                snapToWorkbenchGrid(dragEndDp.x).coerceIn(-1000f, 2400f),
                snapToWorkbenchGrid(dragEndDp.y).coerceIn(15f, 2450f),
              )
            val previewWaypointsDp = traceToExactOrthogonalWaypoints(
              start = dragAnchorDp,
              end = snappedEndDp,
              trace = activeWireTraceDp,
              forStub = true,
            )
            val previewPtsDp = listOf(dragAnchorDp) + previewWaypointsDp.map { Offset(it.x, it.y) } + listOf(snappedEndDp)
            val previewControl = isControlWire(startT, hoverTarget, compById, state.customComponents)
            val previewStrokePx = if (previewControl) 2.6f * pxPerDp else 5.6f * pxPerDp
            val previewPtsPx = previewPtsDp.map { Offset(it.x * pxPerDp, it.y * pxPerDp) }
            val activeHex = startS?.colorHex ?: state.selectedWireColor.colorHex
            val activePe = startS?.isPeStripe ?: state.selectedWireColor.isPeStripe
            drawCircuitWire(
              pointsPx = previewPtsPx,
              color = Color(activeHex),
              isPeStripe = activePe,
              isEnergized = false,
              isSelected = true,
              strokePx = previewStrokePx,
            )
            if (hoverTarget == null && hoverStub == null) {
              // Show open splice tip preview where wire will pause if dropped here
              val endPx = Offset(snappedEndDp.x * pxPerDp, snappedEndDp.y * pxPerDp)
              drawCircle(
                color = SimulubEmerald,
                radius = 6.5f * pxPerDp,
                center = endPx,
              )
              drawCircle(
                color = Color.White,
                radius = 2.8f * pxPerDp,
                center = endPx,
              )
            }
          }

          // ── LAYER 3: Screw Terminals & Crisp Silkscreen Terminal Labels ON TOP ───────────
          for (t in terms) {
            val centerPx = Offset(t.worldCenterDp.x * pxPerDp, t.worldCenterDp.y * pxPerDp)
            val isHighlighted = activeTerm?.componentId == t.componentId && activeTerm.terminalId == t.terminalId
            if (t.componentId == POWER_BUS_ID) {
              val energized = state.isRunning && (t.terminalId == "L1" || t.terminalId == "L2" || t.terminalId == "L3")
              drawScrewTerminal(
                center = centerPx,
                radius = 9.5f * pxPerDp,
                tone = t.spec.tone,
                isHighlighted = isHighlighted,
                isEnergized = energized,
              )
            } else {
              val owner = compById[t.componentId]
              val tRadius = if (owner != null) {
                val ow = owner.resolvedWidthDp(state.customComponents)
                val oh = owner.resolvedHeightDp(state.customComponents)
                (minOf(ow, oh) * 0.068f * pxPerDp)
                  .coerceIn(4.8f * pxPerDp, 6.8f * pxPerDp)
              } else {
                5.8f * pxPerDp
              }
              val isHot = state.simulation.nodePotentials[CircuitSimulator.nodeKey(t.componentId, t.terminalId)]?.isHot == true
              drawScrewTerminal(
                center = centerPx,
                radius = tRadius,
                tone = t.spec.tone,
                isHighlighted = isHighlighted,
                isEnergized = isHot,
              )
            }
          }

          // Draw every component's terminal labels (1/L1, 3/L2, 5/L3, A1, A2, 95..98, 2/T1..) cleanly upright!
          for (comp in state.components) {
            val (bwDp, bhDp) = rotatedSize(comp, state.customComponents)
            val uw = comp.resolvedWidthDp(state.customComponents)
            val uh = comp.resolvedHeightDp(state.customComponents)
            val tRadiusPx = (minOf(uw, uh) * 0.068f * pxPerDp)
              .coerceIn(4.8f * pxPerDp, 6.8f * pxPerDp)
            val customDef = comp.resolvedDef(state.customComponents)
            if (customDef != null) {
              drawCustomTerminalLabels(
                def = customDef,
                compTopLeftPx = Offset(comp.x * pxPerDp, comp.y * pxPerDp),
                compWidthPx = bwDp * pxPerDp,
                compHeightPx = bhDp * pxPerDp,
                rotationDeg = comp.rotation,
                termRadiusPx = tRadiusPx,
                measurer = measurer,
                pxPerDp = pxPerDp,
              )
            } else {
              drawComponentTerminalLabels(
                type = comp.type,
                compTopLeftPx = Offset(comp.x * pxPerDp, comp.y * pxPerDp),
                compWidthPx = bwDp * pxPerDp,
                compHeightPx = bhDp * pxPerDp,
                rotationDeg = comp.rotation,
                termRadiusPx = tRadiusPx,
                measurer = measurer,
                pxPerDp = pxPerDp,
              )
            }
          }

          // ── LAYER 4: Snap Ring, Live Terminal Pair Callout, Tap Ring & Wire Handles ───
          if (dragAnchorDp != null && dragEndDp != null) {
            val excludeComp = startT?.componentId ?: startS?.fromComponentId
            val excludeTerm = startT?.terminalId ?: startS?.fromTerminalId
            val hoverTarget = hitTestTerminal(dragEndDp, terms, excludeComp, excludeTerm)
            if (hoverTarget != null) {
              val targetPx = Offset(hoverTarget.worldCenterDp.x * pxPerDp, hoverTarget.worldCenterDp.y * pxPerDp)
              drawCircle(
                color = SimulubEmerald.copy(alpha = 0.45f),
                radius = 16f * pxPerDp,
                center = targetPx,
              )
              val fromLabel = startT?.spec?.label ?: "Open Wire"
              drawTerminalSilkscreenTag(
                measurer = measurer,
                label = "$fromLabel → ${hoverTarget.spec.label}",
                center = Offset(targetPx.x, targetPx.y - 18f * pxPerDp),
                tone = TerminalTone.NO,
                fontSizeSp = 8.5f,
                pxPerDp = pxPerDp,
              )
            } else {
              val hoverStub = hitTestDraftStubEnd(dragEndDp, state.draftStubs, excludeStubId = startS?.id)
              if (hoverStub != null) {
                val targetPx = Offset(hoverStub.openEnd.x * pxPerDp, hoverStub.openEnd.y * pxPerDp)
                drawCircle(
                  color = SimulubEmerald.copy(alpha = 0.45f),
                  radius = 16f * pxPerDp,
                  center = targetPx,
                )
                drawTerminalSilkscreenTag(
                  measurer = measurer,
                  label = "Join Wire",
                  center = Offset(targetPx.x, targetPx.y - 18f * pxPerDp),
                  tone = TerminalTone.NO,
                  fontSizeSp = 8.5f,
                  pxPerDp = pxPerDp,
                )
              }
            }
          }

          val tapStart = pendingTapTerminal
          if (tapStart != null && !state.isRunning) {
            drawCircle(
              color = SimulubEmerald.copy(alpha = 0.32f),
              radius = 17f * pxPerDp,
              center = Offset(tapStart.worldCenterDp.x * pxPerDp, tapStart.worldCenterDp.y * pxPerDp),
            )
            drawCircle(
              color = SimulubEmerald,
              radius = 12f * pxPerDp,
              center = Offset(tapStart.worldCenterDp.x * pxPerDp, tapStart.worldCenterDp.y * pxPerDp),
              style = Stroke(width = 2.5f * pxPerDp),
            )
          }

          val tapStub = pendingTapStub
          if (tapStub != null && !state.isRunning) {
            val stubPx = Offset(tapStub.openEnd.x * pxPerDp, tapStub.openEnd.y * pxPerDp)
            drawCircle(
              color = SimulubEmerald.copy(alpha = 0.32f),
              radius = 17f * pxPerDp,
              center = stubPx,
            )
            drawCircle(
              color = SimulubEmerald,
              radius = 12f * pxPerDp,
              center = stubPx,
              style = Stroke(width = 2.5f * pxPerDp),
            )
          }

          val activeSelWire = if (!state.isRunning) state.wires.firstOrNull { it.id == state.selectedWireId } else null
          if (activeSelWire != null) {
            val ptsDp = wirePaths[activeSelWire.id]
            if (ptsDp != null) {
              val ptsPx = ptsDp.map { Offset(it.x * pxPerDp, it.y * pxPerDp) }
              drawWireAdjustmentHandles(pointsPx = ptsPx, pxPerDp = pxPerDp)
            }
          }

          drawContext.canvas.restore()
        }

        // Top-left instant "+ Add AI" button & Top-right Undo / Redo / Grid pill in Edit mode
        if (!state.isRunning) {
          Surface(
            onClick = { activeSheet = WorkbenchBottomSheet.ADD_CUSTOM },
            color = SimulubEmerald,
            shadowElevation = 3.dp,
            shape = RoundedCornerShape(18.dp),
            modifier = Modifier
              .align(Alignment.TopStart)
              .padding(top = 56.dp, start = 10.dp)
              .height(36.dp)
              .testTag("canvas_add_ai_component_button"),
          ) {
            Row(
              verticalAlignment = Alignment.CenterVertically,
              modifier = Modifier.padding(horizontal = 11.dp),
            ) {
              Icon(
                imageVector = Icons.Rounded.Add,
                contentDescription = "Add component from photo with AI",
                tint = Color.White,
                modifier = Modifier.size(16.dp),
              )
              Spacer(Modifier.width(4.dp))
              Icon(
                imageVector = Icons.Rounded.AutoAwesome,
                contentDescription = null,
                tint = Color.White,
                modifier = Modifier.size(14.dp),
              )
              Spacer(Modifier.width(4.dp))
              Text(
                text = "Add Part",
                color = Color.White,
                fontSize = 11.5.sp,
                fontWeight = FontWeight.SemiBold,
              )
            }
          }

          Surface(
            color = Color.White.copy(alpha = 0.94f),
            shadowElevation = 2.dp,
            shape = RoundedCornerShape(18.dp),
            modifier = Modifier
              .align(Alignment.TopEnd)
              .padding(top = 56.dp, end = 10.dp),
          ) {
            Row(
              verticalAlignment = Alignment.CenterVertically,
              modifier = Modifier.padding(horizontal = 4.dp, vertical = 2.dp),
            ) {
              Box(
                contentAlignment = Alignment.Center,
                modifier = Modifier
                  .size(36.dp)
                  .clip(CircleShape)
                  .clickable(enabled = state.canUndo) { onUndo() }
                  .testTag("undo_button"),
              ) {
                Icon(
                  imageVector = Icons.AutoMirrored.Rounded.Undo,
                  contentDescription = "Undo",
                  tint = if (state.canUndo) Color(0xFF1F2429) else Color(0xFFB0B8C0),
                  modifier = Modifier.size(19.dp),
                )
              }
              Box(
                modifier = Modifier
                  .width(1.dp)
                  .height(16.dp)
                  .background(Color(0xFFE5E7EB)),
              )
              Box(
                contentAlignment = Alignment.Center,
                modifier = Modifier
                  .size(36.dp)
                  .clip(CircleShape)
                  .clickable(enabled = state.canRedo) { onRedo() }
                  .testTag("redo_button"),
              ) {
                Icon(
                  imageVector = Icons.AutoMirrored.Rounded.Redo,
                  contentDescription = "Redo",
                  tint = if (state.canRedo) Color(0xFF1F2429) else Color(0xFFB0B8C0),
                  modifier = Modifier.size(19.dp),
                )
              }
              Box(
                modifier = Modifier
                  .width(1.dp)
                  .height(16.dp)
                  .background(Color(0xFFE5E7EB)),
              )
              Box(
                contentAlignment = Alignment.Center,
                modifier = Modifier
                  .minimumInteractiveComponentSize()
                  .size(36.dp)
                  .clip(CircleShape)
                  .clickable { showGridLines = !showGridLines }
                  .testTag("toggle_grid_button"),
              ) {
                Icon(
                  imageVector = if (showGridLines) Icons.Rounded.GridOn else Icons.Rounded.GridOff,
                  contentDescription = if (showGridLines) "Hide grid lines" else "Show grid lines",
                  tint = if (showGridLines) SimulubEmeraldDark else Color(0xFF6B7280),
                  modifier = Modifier.size(18.dp),
                )
              }
              Box(
                modifier = Modifier
                  .width(1.dp)
                  .height(16.dp)
                  .background(Color(0xFFE5E7EB)),
              )
              Box(
                contentAlignment = Alignment.Center,
                modifier = Modifier
                  .minimumInteractiveComponentSize()
                  .size(36.dp)
                  .clip(CircleShape)
                  .clickable { onToggleSound() }
                  .testTag("toggle_sound_button"),
              ) {
                Icon(
                  imageVector = if (state.soundEnabled) Icons.AutoMirrored.Rounded.VolumeUp else Icons.AutoMirrored.Rounded.VolumeOff,
                  contentDescription = if (state.soundEnabled) "Mute simulation sound" else "Unmute simulation sound",
                  tint = if (state.soundEnabled) SimulubEmeraldDark else Color(0xFF6B7280),
                  modifier = Modifier.size(18.dp),
                )
              }
            }
          }
        } else {
          // Run mode quick Sound mute/unmute pill at top-right
          Surface(
            color = Color.White.copy(alpha = 0.94f),
            shadowElevation = 2.dp,
            shape = RoundedCornerShape(18.dp),
            modifier = Modifier
              .align(Alignment.TopEnd)
              .padding(top = 56.dp, end = 10.dp),
          ) {
            Box(
              contentAlignment = Alignment.Center,
              modifier = Modifier
                .minimumInteractiveComponentSize()
                .size(36.dp)
                .clip(CircleShape)
                .clickable { onToggleSound() }
                .testTag("toggle_sound_button"),
            ) {
              Icon(
                imageVector = if (state.soundEnabled) Icons.AutoMirrored.Rounded.VolumeUp else Icons.AutoMirrored.Rounded.VolumeOff,
                contentDescription = if (state.soundEnabled) "Mute simulation sound" else "Unmute simulation sound",
                tint = if (state.soundEnabled) SimulubEmeraldDark else Color(0xFF6B7280),
                modifier = Modifier.size(18.dp),
              )
            }
          }
        }

        // Top-center floating badge when tap-to-wire first terminal or paused stub is picked
        if (!state.isRunning && (pendingTapTerminal != null || pendingTapStub != null)) {
          Surface(
            color = SimulubEmeraldDark,
            shape = RoundedCornerShape(20.dp),
            shadowElevation = 4.dp,
            modifier = Modifier
              .align(Alignment.TopCenter)
              .padding(top = 8.dp)
              .clickable {
                pendingTapTerminal = null
                pendingTapStub = null
              },
          ) {
            Row(
              modifier = Modifier.padding(horizontal = 12.dp, vertical = 6.dp),
              verticalAlignment = Alignment.CenterVertically,
            ) {
              Text(
                text = if (pendingTapStub != null) {
                  "Tap a terminal or wire tip to join this open wire"
                } else {
                  "Tap 2nd terminal or wire tip to join (${pendingTapTerminal!!.spec.label})"
                },
                color = Color.White,
                fontSize = 11.5.sp,
                fontWeight = FontWeight.Medium,
              )
              Spacer(Modifier.width(6.dp))
              Icon(
                Icons.Rounded.Close,
                contentDescription = "Cancel tap-to-wire",
                tint = Color.White.copy(alpha = 0.85f),
                modifier = Modifier.size(14.dp),
              )
            }
          }
        }

        // ── FLOATING CONTEXTUAL SELECTION TOOLBAR (Edit mode) ─────────────────
        val selectedComp = state.components.firstOrNull { it.id == state.selectedComponentId }
        val selectedWire = state.wires.firstOrNull { it.id == state.selectedWireId }
        val selectedStub = state.draftStubs.firstOrNull { it.id == state.selectedDraftStubId }

        if (!state.isRunning && (selectedComp != null || selectedWire != null || selectedStub != null)) {
          Surface(
            color = Color.White,
            shadowElevation = 6.dp,
            shape = RoundedCornerShape(24.dp),
            modifier = Modifier
              .align(Alignment.BottomCenter)
              .navigationBarsPadding()
              .padding(bottom = 14.dp),
          ) {
            Row(
              modifier = Modifier.padding(horizontal = 12.dp, vertical = 4.dp),
              verticalAlignment = Alignment.CenterVertically,
              horizontalArrangement = Arrangement.spacedBy(4.dp),
            ) {
              if (selectedComp != null) {
                Text(
                  text = "${selectedComp.resolvedDisplayName(state.customComponents)} (${selectedComp.label})",
                  fontSize = 12.5.sp,
                  fontWeight = FontWeight.SemiBold,
                  modifier = Modifier.padding(horizontal = 6.dp),
                )
                val customDef = selectedComp.resolvedDef(state.customComponents)
                IconButton(onClick = { onRotateComponent(selectedComp.id) }, modifier = Modifier.size(48.dp)) {
                  Icon(Icons.Rounded.RotateRight, contentDescription = "Rotate", tint = SimulubEmeraldDark, modifier = Modifier.size(20.dp))
                }
                if (customDef != null) {
                  IconButton(
                    onClick = {
                      onEditCustomComponentDef(customDef)
                      activeSheet = WorkbenchBottomSheet.ADD_CUSTOM
                    },
                    modifier = Modifier
                      .size(48.dp)
                      .testTag("toolbar_edit_custom_pins_button"),
                  ) {
                    Icon(Icons.Rounded.Edit, contentDescription = "Edit pins & NC/NO", tint = SimulubEmeraldDark, modifier = Modifier.size(20.dp))
                  }
                }
                IconButton(onClick = { inspectingComponentId = selectedComp.id }, modifier = Modifier.size(48.dp)) {
                  Icon(Icons.Rounded.Tune, contentDescription = "Edit component", tint = SimulubEmeraldDark, modifier = Modifier.size(20.dp))
                }
                IconButton(onClick = { onDeleteComponent(selectedComp.id) }, modifier = Modifier.size(48.dp)) {
                  Icon(Icons.Rounded.Delete, contentDescription = "Delete component", tint = SimulubAlertRed, modifier = Modifier.size(20.dp))
                }
              } else if (selectedWire != null) {
                Text(
                  text = if (selectedWire.waypoints.isNotEmpty()) "Manual Wire (Drag any section)" else "Auto Wire (Drag any section)",
                  fontSize = 12.sp,
                  fontWeight = FontWeight.SemiBold,
                  modifier = Modifier.padding(horizontal = 6.dp),
                )
                IconButton(
                  onClick = { onAutoArrangeWire(selectedWire.id) },
                  modifier = Modifier
                    .size(48.dp)
                    .testTag("auto_arrange_wire_button"),
                ) {
                  Icon(Icons.Rounded.AutoFixHigh, contentDescription = "Auto-arrange wire", tint = SimulubEmeraldDark, modifier = Modifier.size(20.dp))
                }
                IconButton(onClick = { onRecolorWire(selectedWire.id) }, modifier = Modifier.size(48.dp)) {
                  Icon(Icons.Rounded.Palette, contentDescription = "Apply active wire color", tint = SimulubEmeraldDark, modifier = Modifier.size(20.dp))
                }
                IconButton(
                  onClick = { onDeleteWire(selectedWire.id) },
                  modifier = Modifier
                    .size(48.dp)
                    .testTag("delete_selected_wire_button"),
                ) {
                  Icon(Icons.Rounded.Delete, contentDescription = "Delete wire", tint = SimulubAlertRed, modifier = Modifier.size(20.dp))
                }
              } else if (selectedStub != null) {
                Text(
                  text = "Open Wire Tip (Drag tip to join)",
                  fontSize = 12.sp,
                  fontWeight = FontWeight.SemiBold,
                  modifier = Modifier.padding(horizontal = 6.dp),
                )
                IconButton(
                  onClick = {
                    pendingTapStub = null
                    onDeleteDraftStub(selectedStub.id)
                  },
                  modifier = Modifier
                    .size(48.dp)
                    .testTag("delete_draft_stub_button"),
                ) {
                  Icon(Icons.Rounded.Delete, contentDescription = "Delete open wire stub", tint = SimulubAlertRed, modifier = Modifier.size(20.dp))
                }
              }
            }
          }
        } else {
          // Balanced non-overlapping bottom row: Zoom (- | Fit% | +) on left, Quick Utilities on right
          Row(
            modifier = Modifier
              .fillMaxWidth()
              .align(Alignment.BottomCenter)
              .navigationBarsPadding()
              .padding(horizontal = 8.dp, vertical = 10.dp),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically,
          ) {
            // Always-accessible smooth Zoom Out (-) / Fit (%) / Zoom In (+) control bar
            Surface(
              color = Color.White.copy(alpha = 0.94f),
              shadowElevation = 2.dp,
              shape = RoundedCornerShape(16.dp),
            ) {
              Row(
                verticalAlignment = Alignment.CenterVertically,
                modifier = Modifier.padding(horizontal = 3.dp, vertical = 2.dp),
              ) {
                Box(
                  contentAlignment = Alignment.Center,
                  modifier = Modifier
                    .size(34.dp)
                    .clip(CircleShape)
                    .clickable {
                      applyZoomAround(
                        targetZoom = zoomState.floatValue * 0.8f,
                        anchorScreenDp = Offset(canvasWidthDp / 2f, canvasHeightDp / 2f),
                      )
                    }
                    .testTag("zoom_out_button"),
                ) {
                  Icon(
                    Icons.Rounded.Remove,
                    contentDescription = "Zoom out",
                    tint = Color(0xFF374151),
                    modifier = Modifier.size(16.dp),
                  )
                }
                Row(
                  verticalAlignment = Alignment.CenterVertically,
                  modifier = Modifier
                    .clip(RoundedCornerShape(10.dp))
                    .clickable { fitCircuitToScreen() }
                    .padding(horizontal = 5.dp, vertical = 6.dp)
                    .testTag("zoom_fit_button"),
                ) {
                  Icon(
                    Icons.Rounded.CenterFocusStrong,
                    contentDescription = "Fit circuit to screen",
                    tint = SimulubEmeraldDark,
                    modifier = Modifier.size(13.dp),
                  )
                  Spacer(Modifier.width(3.dp))
                  ZoomPercentText(zoomProvider = { zoomState.floatValue })
                }
                Box(
                  contentAlignment = Alignment.Center,
                  modifier = Modifier
                    .size(34.dp)
                    .clip(CircleShape)
                    .clickable {
                      applyZoomAround(
                        targetZoom = zoomState.floatValue * 1.25f,
                        anchorScreenDp = Offset(canvasWidthDp / 2f, canvasHeightDp / 2f),
                      )
                    }
                    .testTag("zoom_in_button"),
                ) {
                  Icon(
                    Icons.Rounded.Add,
                    contentDescription = "Zoom in",
                    tint = Color(0xFF374151),
                    modifier = Modifier.size(16.dp),
                  )
                }
              }
            }

            // Right utility group: Auto-Arrange All, Clear & Projects/Templates
            Row(
              horizontalArrangement = Arrangement.spacedBy(5.dp),
              verticalAlignment = Alignment.CenterVertically,
            ) {
              if (state.wires.isNotEmpty() && !state.isRunning) {
                Surface(
                  color = Color.White.copy(alpha = 0.94f),
                  shadowElevation = 2.dp,
                  shape = RoundedCornerShape(16.dp),
                  modifier = Modifier
                    .clickable { onAutoArrangeAllWires() }
                    .testTag("auto_arrange_all_button"),
                ) {
                  Row(
                    modifier = Modifier.padding(horizontal = 9.dp, vertical = 6.dp),
                    verticalAlignment = Alignment.CenterVertically,
                  ) {
                    Icon(
                      Icons.Rounded.AutoFixHigh,
                      contentDescription = "Auto-arrange all wires",
                      tint = SimulubEmeraldDark,
                      modifier = Modifier.size(14.dp),
                    )
                    Spacer(Modifier.width(3.dp))
                    Text("Auto", fontSize = 11.5.sp, fontWeight = FontWeight.Medium, color = SimulubEmeraldDark)
                  }
                }
              }
              if (state.components.isNotEmpty() && !state.isRunning) {
                Surface(
                  color = Color.White.copy(alpha = 0.92f),
                  shadowElevation = 2.dp,
                  shape = CircleShape,
                  modifier = Modifier
                    .clickable { showClearConfirmDialog = true }
                    .testTag("clear_canvas_button"),
                ) {
                  Icon(
                    Icons.Rounded.DeleteSweep,
                    contentDescription = "Clear canvas",
                    tint = Color(0xFF5F6B72),
                    modifier = Modifier.padding(7.dp).size(17.dp),
                  )
                }
              }
              Surface(
                color = Color.White.copy(alpha = 0.92f),
                shadowElevation = 2.dp,
                shape = RoundedCornerShape(16.dp),
                modifier = Modifier.clickable { onBackToProjects() },
              ) {
                Row(
                  modifier = Modifier.padding(horizontal = 9.dp, vertical = 6.dp),
                  verticalAlignment = Alignment.CenterVertically,
                ) {
                  Icon(
                    imageVector = when (state.syncStatus) {
                      SyncStatus.SYNCING -> Icons.Rounded.CloudSync
                      SyncStatus.LOCAL_ONLY -> Icons.Rounded.FolderOpen
                      else -> Icons.Rounded.CloudDone
                    },
                    contentDescription = "Projects & Templates",
                    tint = SimulubEmeraldDark,
                    modifier = Modifier.size(14.dp),
                  )
                  Spacer(Modifier.width(4.dp))
                  Text(
                    text = "Projects",
                    fontSize = 11.5.sp,
                    fontWeight = FontWeight.Medium,
                    color = SimulubEmeraldDark,
                    maxLines = 1,
                    softWrap = false,
                  )
                }
              }
            }
          }
        }
      }
    }

    SnackbarHost(
      hostState = snackbarHostState,
      modifier = Modifier
        .align(Alignment.BottomCenter)
        .navigationBarsPadding()
        .padding(bottom = 52.dp),
    )
  }

  when (activeSheet) {
    WorkbenchBottomSheet.WIRE_PICKER -> {
      WireColorPickerSheet(
        selectedOption = state.selectedWireColor,
        customOptions = state.customWireColors,
        onSelect = onSelectWireColor,
        onAddCustom = onAddCustomWireColor,
        onDismiss = {
          if (activeSheet == WorkbenchBottomSheet.WIRE_PICKER) activeSheet = null
        },
      )
    }

    WorkbenchBottomSheet.COMP_PICKER -> {
      ComponentPickerSheet(
        customComponents = state.customComponents.values.sortedByDescending { it.createdAtMillis },
        onSelectComponent = { type ->
          onAddComponent(type, viewportCenterWorld?.x, viewportCenterWorld?.y)
        },
        onSelectCustomComponent = { def ->
          onAddCustomComponent(def, viewportCenterWorld?.x, viewportCenterWorld?.y)
        },
        onEditCustomComponentDef = { def ->
          onEditCustomComponentDef(def)
          activeSheet = WorkbenchBottomSheet.ADD_CUSTOM
        },
        onDeleteCustomComponentDef = onDeleteCustomComponentDef,
        onOpenAddPhotoAi = { activeSheet = WorkbenchBottomSheet.ADD_CUSTOM },
        onDismiss = {
          if (activeSheet == WorkbenchBottomSheet.COMP_PICKER) activeSheet = null
        },
      )
    }

    WorkbenchBottomSheet.ADD_CUSTOM -> {
      AddCustomComponentSheet(
        aiState = aiState,
        onAnalyzePhoto = onAnalyzeComponentPhoto,
        onManualSetup = onManualSetupCustomComponent,
        onBlankManualSetup = onBlankManualCustomComponent,
        onSaveAndPlace = { bmp, draft ->
          onSaveCustomComponent(bmp, draft, viewportCenterWorld?.x, viewportCenterWorld?.y)
        },
        onReset = onResetAiAnalyzer,
        onDismiss = {
          if (activeSheet == WorkbenchBottomSheet.ADD_CUSTOM) activeSheet = null
        },
      )
    }

    null -> Unit
  }

  if (showTutorialDialog) {
    BeginnerTutorialDialog(onDismiss = { showTutorialDialog = false })
  }

  if (showSaveDialog) {
    SaveCircuitDialog(
      initialTitle = state.circuitTitle,
      userEmail = userEmail,
      onDismiss = { showSaveDialog = false },
      onSave = { newTitle ->
        onSaveCircuit(newTitle)
        showSaveDialog = false
      },
    )
  }

  if (showClearConfirmDialog) {
    AlertDialog(
      onDismissRequest = { showClearConfirmDialog = false },
      title = { Text("Clear entire circuit?", fontWeight = FontWeight.Bold) },
      text = {
        Text(
          "This removes all placed components and wires from the workbench. You can still restore everything anytime with Undo.",
          fontSize = 13.5.sp,
          color = Color(0xFF4B5563),
        )
      },
      confirmButton = {
        Button(
          onClick = {
            showClearConfirmDialog = false
            onClearCanvas()
          },
          colors = ButtonDefaults.buttonColors(containerColor = SimulubAlertRed),
        ) {
          Text("Clear All", color = Color.White)
        }
      },
      dismissButton = {
        TextButton(onClick = { showClearConfirmDialog = false }) {
          Text("Cancel")
        }
      },
    )
  }

  val inspectComp = state.components.firstOrNull { it.id == inspectingComponentId }
  if (inspectComp != null) {
    val customDef = inspectComp.resolvedDef(state.customComponents)
    ComponentInspectorDialog(
      component = inspectComp,
      customDefs = state.customComponents,
      onDismiss = { inspectingComponentId = null },
      onRotate = { onRotateComponent(inspectComp.id) },
      onEditCustomSpec = customDef?.let { def ->
        {
          onEditCustomComponentDef(def)
          activeSheet = WorkbenchBottomSheet.ADD_CUSTOM
        }
      },
      onUpdate = { lbl, sec -> onUpdateComponentMeta(inspectComp.id, lbl, sec) },
      onDelete = {
        onDeleteComponent(inspectComp.id)
        inspectingComponentId = null
      },
    )
  }
}

@Composable
private fun TopBarToolButton(
  onClick: () -> Unit,
  label: String,
  showDropdown: Boolean = false,
  modifier: Modifier = Modifier,
  icon: @Composable () -> Unit,
) {
  Column(
    horizontalAlignment = Alignment.CenterHorizontally,
    verticalArrangement = Arrangement.Center,
    modifier = modifier
      .clip(RoundedCornerShape(10.dp))
      .clickable(onClick = onClick)
      .padding(horizontal = 8.dp, vertical = 4.dp),
  ) {
    Box(
      modifier = Modifier.height(26.dp),
      contentAlignment = Alignment.Center,
    ) {
      icon()
    }
    Spacer(Modifier.height(2.dp))
    Row(verticalAlignment = Alignment.CenterVertically) {
      Text(
        text = label,
        fontSize = 12.sp,
        fontWeight = FontWeight.Medium,
        color = Color(0xFF262D33),
      )
      if (showDropdown) {
        Icon(
          Icons.Rounded.ArrowDropDown,
          contentDescription = null,
          tint = Color(0xFF262D33),
          modifier = Modifier.size(16.dp),
        )
      }
    }
  }
}

private fun DrawScope.drawPowerBusHeaderLabelsAndBadge(
  measurer: TextMeasurer,
  phaseSystem: PhaseSystem,
  busWidthPx: Float,
  busOriginPx: Offset,
  busHeightPx: Float,
  pxPerDp: Float,
  isRunning: Boolean,
) {
  val terms = powerBusTerminals(phaseSystem)
  for (spec in terms) {
    val cx = busOriginPx.x + spec.rx * busWidthPx
    val cy = busOriginPx.y + spec.ry * busHeightPx
    val labelColor = if (spec.tone == TerminalTone.PE) Color(0xFF2E7D32) else Color(0xFF8B1E1E)
    drawCenteredLabel(
      measurer = measurer,
      text = spec.label,
      center = Offset(cx, cy - 17f * pxPerDp),
      color = labelColor,
      fontSizeSp = 11.5f,
      bold = true,
    )
  }

  // Right Pill Badge: "Phase System:380V" or "Phase System:220V"
  val badgeLeft = busWidthPx * 0.65f
  val badgeTop = busOriginPx.y + 8f * pxPerDp
  val badgeW = busWidthPx * 0.31f
  val badgeH = 26f * pxPerDp
  drawRoundRect(
    color = if (isRunning) Color(0xFF138457).copy(alpha = 0.18f) else Color(0xFFD5D9DB),
    topLeft = Offset(badgeLeft, badgeTop),
    size = Size(badgeW, badgeH),
    cornerRadius = androidx.compose.ui.geometry.CornerRadius(6f * pxPerDp, 6f * pxPerDp),
  )
  drawCenteredLabel(
    measurer = measurer,
    text = phaseSystem.badgeLabel,
    center = Offset(badgeLeft + badgeW / 2f, badgeTop + badgeH / 2f),
    color = if (isRunning) SimulubEmeraldDark else Color(0xFF6B7280),
    fontSizeSp = 10.5f,
    bold = true,
  )
}

private fun DrawScope.drawCircuitWire(
  pointsPx: List<Offset>,
  color: Color,
  isPeStripe: Boolean,
  isEnergized: Boolean,
  isSelected: Boolean,
  strokePx: Float,
) {
  if (pointsPx.size < 2) return
  val path = Path().apply {
    moveTo(pointsPx.first().x, pointsPx.first().y)
    for (i in 1 until pointsPx.size) {
      lineTo(pointsPx[i].x, pointsPx[i].y)
    }
  }

  if (isEnergized) {
    drawPath(
      path = path,
      color = Color(0xFFFFCA28).copy(alpha = 0.55f),
      style = Stroke(width = strokePx * 2.1f, cap = StrokeCap.Round, join = StrokeJoin.Round),
    )
  } else if (isSelected) {
    drawPath(
      path = path,
      color = SimulubEmerald.copy(alpha = 0.40f),
      style = Stroke(width = strokePx * 2.0f, cap = StrokeCap.Round, join = StrokeJoin.Round),
    )
  } else {
    // Crisp canvas-colored halo so crossing wires stand out clearly without visually blending
    drawPath(
      path = path,
      color = SimulubCanvasBg.copy(alpha = 0.88f),
      style = Stroke(width = strokePx + 2.6f, cap = StrokeCap.Round, join = StrokeJoin.Round),
    )
  }

  // Outer subtle border for white/light wires
  if (color == Color(0xFFF4F5F6)) {
    drawPath(
      path = path,
      color = Color(0xFF9CA3AF),
      style = Stroke(width = strokePx + 2f, cap = StrokeCap.Round, join = StrokeJoin.Round),
    )
  }

  drawPath(
    path = path,
    color = color,
    style = Stroke(width = strokePx, cap = StrokeCap.Round, join = StrokeJoin.Round),
  )

  if (isPeStripe) {
    drawPath(
      path = path,
      color = Color(0xFFF4D03F),
      style = Stroke(
        width = strokePx * 0.7f,
        cap = StrokeCap.Butt,
        join = StrokeJoin.Round,
        pathEffect = PathEffect.dashPathEffect(floatArrayOf(14f, 14f)),
      ),
    )
  }
}

private fun DrawScope.drawWireAdjustmentHandles(
  pointsPx: List<Offset>,
  pxPerDp: Float,
) {
  if (pointsPx.size < 2) return
  // Draw segment midpoint "+" handles to insert new manual bends
  val minSegPx = 28f * pxPerDp
  for (i in 0 until pointsPx.lastIndex) {
    val p1 = pointsPx[i]
    val p2 = pointsPx[i + 1]
    if (hypot(p2.x - p1.x, p2.y - p1.y) >= minSegPx) {
      val mid = Offset((p1.x + p2.x) / 2f, (p1.y + p2.y) / 2f)
      drawCircle(
        color = Color.White,
        radius = 5.5f * pxPerDp,
        center = mid,
      )
      drawCircle(
        color = SimulubEmerald,
        radius = 5.5f * pxPerDp,
        center = mid,
        style = Stroke(width = 1.6f * pxPerDp),
      )
      val cross = 2.6f * pxPerDp
      drawLine(
        color = SimulubEmeraldDark,
        start = Offset(mid.x - cross, mid.y),
        end = Offset(mid.x + cross, mid.y),
        strokeWidth = 1.4f * pxPerDp,
      )
      drawLine(
        color = SimulubEmeraldDark,
        start = Offset(mid.x, mid.y - cross),
        end = Offset(mid.x, mid.y + cross),
        strokeWidth = 1.4f * pxPerDp,
      )
    }
  }

  // Draw existing bend vertex handles (larger, draggable anywhere)
  for (i in 1 until pointsPx.lastIndex) {
    val pt = pointsPx[i]
    drawCircle(
      color = Color.White,
      radius = 7.2f * pxPerDp,
      center = pt,
    )
    drawCircle(
      color = SimulubEmeraldDark,
      radius = 7.2f * pxPerDp,
      center = pt,
      style = Stroke(width = 2.2f * pxPerDp),
    )
    drawCircle(
      color = SimulubEmerald,
      radius = 2.6f * pxPerDp,
      center = pt,
    )
  }
}

private fun buildWirePathsMap(
  wires: List<Wire>,
  components: List<PlacedComponent>,
  termMap: Map<String, ResolvedTerminal>,
  customDefs: Map<String, CustomComponentDef> = emptyMap(),
): Map<String, List<Offset>> {
  val result = LinkedHashMap<String, List<Offset>>(wires.size)
  val occupiedSegments = mutableListOf<Pair<Offset, Offset>>()

  // Pass 1: register manually routed wires first (ensuring 90-degree orthogonality)
  for (wire in wires) {
    if (wire.waypoints.isEmpty()) continue
    val a = termMap[CircuitSimulator.nodeKey(wire.fromComponentId, wire.fromTerminalId)]?.worldCenterDp ?: continue
    val b = termMap[CircuitSimulator.nodeKey(wire.toComponentId, wire.toTerminalId)]?.worldCenterDp ?: continue
    val rawPts = wire.waypoints.map { Offset(it.x, it.y) }
    val rawFull = listOf(a) + rawPts + listOf(b)
    val diagonalCount = (0 until rawFull.lastIndex).count { i ->
      abs(rawFull[i].x - rawFull[i + 1].x) > 4f && abs(rawFull[i].y - rawFull[i + 1].y) > 4f
    }
    val cleanInterior = if (diagonalCount >= 2 && rawPts.size >= 3) {
      // Straighten legacy crooked freehand zig-zag wires into clean auto-routed orthogonal paths
      computeAutoRouteInterior(
        start = a,
        end = b,
        components = components,
        fromCompId = wire.fromComponentId,
        toCompId = wire.toComponentId,
        occupiedSegments = occupiedSegments,
        customDefs = customDefs,
      )
    } else {
      orthogonalizeWaypoints(a, b, rawPts)
    }
    val full = listOf(a) + cleanInterior + listOf(b)
    result[wire.id] = full
    for (i in 0 until full.lastIndex) {
      occupiedSegments += full[i] to full[i + 1]
    }
  }

  // Pass 2: auto-route remaining wires into separated, non-merging lanes
  for (wire in wires) {
    if (wire.waypoints.isNotEmpty()) continue
    val a = termMap[CircuitSimulator.nodeKey(wire.fromComponentId, wire.fromTerminalId)]?.worldCenterDp ?: continue
    val b = termMap[CircuitSimulator.nodeKey(wire.toComponentId, wire.toTerminalId)]?.worldCenterDp ?: continue
    val interior = computeAutoRouteInterior(
      start = a,
      end = b,
      components = components,
      fromCompId = wire.fromComponentId,
      toCompId = wire.toComponentId,
      occupiedSegments = occupiedSegments,
      customDefs = customDefs,
    )
    val full = listOf(a) + interior + listOf(b)
    result[wire.id] = full
    for (i in 0 until full.lastIndex) {
      occupiedSegments += full[i] to full[i + 1]
    }
  }
  return result
}

private fun buildDraftStubPoints(
  stub: DraftWireStub,
  termMap: Map<String, ResolvedTerminal>,
): List<Offset> {
  val start = termMap[CircuitSimulator.nodeKey(stub.fromComponentId, stub.fromTerminalId)]?.worldCenterDp
    ?: return emptyList()
  val end = Offset(stub.openEnd.x, stub.openEnd.y)
  val interior = orthogonalizeWaypoints(start, end, stub.waypoints.map { Offset(it.x, it.y) })
  return listOf(start) + interior + listOf(end)
}

private fun computeAutoRouteInterior(
  start: Offset,
  end: Offset,
  components: List<PlacedComponent>,
  fromCompId: String,
  toCompId: String,
  occupiedSegments: List<Pair<Offset, Offset>> = emptyList(),
  customDefs: Map<String, CustomComponentDef> = emptyMap(),
): List<Offset> {
  if (hypot(end.x - start.x, end.y - start.y) < 14f) return emptyList()

  // Obstacle boxes: full other components + core inner faceplate of own components
  val obstacles = mutableListOf<FloatArray>()
  for (c in components) {
    val (w, h) = rotatedSize(c, customDefs)
    if (c.id != fromCompId && c.id != toCompId) {
      obstacles += floatArrayOf(c.x + 2f, c.y + 2f, c.x + w - 2f, c.y + h - 2f)
    } else if (w >= 50f && h >= 64f) {
      // Prevent top/bottom wires from slicing across the black front panel of contactors/breakers
      val core = floatArrayOf(c.x + 12f, c.y + h * 0.28f, c.x + w - 12f, c.y + h * 0.76f)
      val sInside = start.x in core[0]..core[2] && start.y in core[1]..core[3]
      val eInside = end.x in core[0]..core[2] && end.y in core[1]..core[3]
      if (!sInside && !eInside) {
        obstacles += core
      }
    }
  }

  val candidates = mutableListOf<List<Offset>>()
  if (abs(start.x - end.x) < 4f || abs(start.y - end.y) < 4f) {
    candidates.add(emptyList())
  }

  val baseMidY = snapToWorkbenchGrid((start.y + end.y) / 2f)
  val baseMidX = snapToWorkbenchGrid((start.x + end.x) / 2f)
  val laneOffsets = listOf(0f, -12.5f, 12.5f, -25f, 25f, -37.5f, 37.5f, -50f, 50f)

  // Staggered horizontal-split Z-routes (enter top/bottom screw terminals vertically!)
  for (off in laneOffsets) {
    val ly = (baseMidY + off).coerceAtLeast(18f)
    candidates += listOf(Offset(start.x, ly), Offset(end.x, ly))
  }
  // Staggered vertical-split Z-routes
  for (off in listOf(0f, -12.5f, 12.5f, -25f, 25f, -37.5f, 37.5f)) {
    val lx = baseMidX + off
    candidates += listOf(Offset(lx, start.y), Offset(lx, end.y))
  }
  // L-route fallbacks
  candidates += listOf(Offset(start.x, end.y))
  candidates += listOf(Offset(end.x, start.y))

  // Staggered obstacle detours (including clean vertical-exit side detours from top power bus)
  for (box in obstacles) {
    for (shift in listOf(0f, -12.5f, -25f)) {
      val topY = snapToWorkbenchGrid(box[1] - 16f + shift).coerceAtLeast(18f)
      val botY = snapToWorkbenchGrid(box[3] + 22f - shift)
      val leftX = snapToWorkbenchGrid(box[0] - 16f + shift)
      val rightX = snapToWorkbenchGrid(box[2] + 16f - shift)
      candidates += listOf(Offset(start.x, topY), Offset(end.x, topY))
      candidates += listOf(Offset(start.x, botY), Offset(end.x, botY))
      candidates += listOf(Offset(leftX, start.y), Offset(leftX, end.y))
      candidates += listOf(Offset(rightX, start.y), Offset(rightX, end.y))
      if (start.y < 70f) {
        val busLeadY = snapToWorkbenchGrid(start.y + 18f - shift * 0.5f)
        candidates += listOf(Offset(start.x, busLeadY), Offset(leftX, busLeadY), Offset(leftX, end.y))
        candidates += listOf(Offset(start.x, busLeadY), Offset(rightX, busLeadY), Offset(rightX, end.y))
      }
      if (end.y < 70f) {
        val busLeadY = snapToWorkbenchGrid(end.y + 18f - shift * 0.5f)
        candidates += listOf(Offset(leftX, start.y), Offset(leftX, busLeadY), Offset(end.x, busLeadY))
        candidates += listOf(Offset(rightX, start.y), Offset(rightX, busLeadY), Offset(end.x, busLeadY))
      }
    }
  }

  var bestInterior: List<Offset> = listOf(Offset(start.x, baseMidY), Offset(end.x, baseMidY))
  var bestScore = Float.MAX_VALUE
  val preferVerticalEntry = abs(end.y - start.y) >= 24f && abs(end.x - start.x) >= 12f

  for (cand in candidates) {
    val full = listOf(start) + cand + listOf(end)
    var hits = 0
    var collinearOverlaps = 0
    var len = 0f
    for (i in 0 until full.lastIndex) {
      val p1 = full[i]
      val p2 = full[i + 1]
      len += hypot(p2.x - p1.x, p2.y - p1.y)
      for (box in obstacles) {
        if (segmentIntersectsRect(p1, p2, box[0], box[1], box[2], box[3])) {
          hits++
        }
      }
      for (occ in occupiedSegments) {
        if (segmentsOverlapCollinearly(p1, p2, occ.first, occ.second, tolerance = 9f)) {
          collinearOverlaps++
        }
      }
    }
    // Slight preference for entering top/bottom terminal rows vertically instead of sliding across adjacent screws
    val lRouteRowPenalty = if (preferVerticalEntry && cand.size == 1) 24f else 0f
    val score = hits * 10000f + collinearOverlaps * 5000f + len + cand.size * 4f + lRouteRowPenalty
    if (score < bestScore) {
      bestScore = score
      bestInterior = cand
    }
  }
  return bestInterior
}

private fun segmentsOverlapCollinearly(
  a1: Offset,
  a2: Offset,
  b1: Offset,
  b2: Offset,
  tolerance: Float,
): Boolean {
  val aHoriz = abs(a1.y - a2.y) < 4f && abs(a1.x - a2.x) >= 6f
  val bHoriz = abs(b1.y - b2.y) < 4f && abs(b1.x - b2.x) >= 6f
  if (aHoriz && bHoriz) {
    if (abs(a1.y - b1.y) >= tolerance) return false
    val overlap = minOf(maxOf(a1.x, a2.x), maxOf(b1.x, b2.x)) - maxOf(minOf(a1.x, a2.x), minOf(b1.x, b2.x))
    return overlap > 6f
  }
  val aVert = abs(a1.x - a2.x) < 4f && abs(a1.y - a2.y) >= 6f
  val bVert = abs(b1.x - b2.x) < 4f && abs(b1.y - b2.y) >= 6f
  if (aVert && bVert) {
    if (abs(a1.x - b1.x) >= tolerance) return false
    val overlap = minOf(maxOf(a1.y, a2.y), maxOf(b1.y, b2.y)) - maxOf(minOf(a1.y, a2.y), minOf(b1.y, b2.y))
    return overlap > 6f
  }
  return false
}

private fun segmentIntersectsRect(
  a: Offset,
  b: Offset,
  left: Float,
  top: Float,
  right: Float,
  bottom: Float,
): Boolean {
  val minX = minOf(a.x, b.x)
  val maxX = maxOf(a.x, b.x)
  val minY = minOf(a.y, b.y)
  val maxY = maxOf(a.y, b.y)
  if (maxX < left || minX > right || maxY < top || minY > bottom) return false
  for (step in 1..5) {
    val t = step / 6f
    val px = a.x + (b.x - a.x) * t
    val py = a.y + (b.y - a.y) * t
    if (px in left..right && py in top..bottom) return true
  }
  return false
}

private fun orthogonalizeWaypoints(
  start: Offset,
  end: Offset,
  rawInterior: List<Offset>,
): List<Offset> {
  if (rawInterior.isEmpty()) return emptyList()
  val full = listOf(start) + rawInterior + listOf(end)
  val expanded = mutableListOf(start)
  for (i in 0 until full.lastIndex) {
    val p1 = expanded.last()
    val p2 = full[i + 1]
    val dx = abs(p2.x - p1.x)
    val dy = abs(p2.y - p1.y)
    if (dx > 4f && dy > 4f) {
      // Insert an orthogonal corner (prefer vertical exit from top/bottom terminals)
      val prev = if (expanded.size >= 2) expanded[expanded.size - 2] else null
      val incomingHoriz = prev != null && abs(prev.y - p1.y) <= 4f && abs(prev.x - p1.x) > 4f
      val corner = if (incomingHoriz) Offset(p1.x, p2.y) else Offset(p2.x, p1.y)
      if (hypot(corner.x - p1.x, corner.y - p1.y) > 3f && hypot(p2.x - corner.x, p2.y - corner.y) > 3f) {
        expanded += corner
      }
    }
    if (hypot(p2.x - expanded.last().x, p2.y - expanded.last().y) > 2f || i == full.lastIndex - 1) {
      expanded += p2
    }
  }
  return collapseCollinearAndTiny(start, end, expanded.drop(1).dropLast(1))
}

private fun collapseCollinearAndTiny(
  start: Offset,
  end: Offset,
  interior: List<Offset>,
): List<Offset> {
  val full = mutableListOf(start)
  for (pt in interior) {
    if (hypot(pt.x - full.last().x, pt.y - full.last().y) >= 4f) {
      full += pt
    }
  }
  if (hypot(end.x - full.last().x, end.y - full.last().y) < 4f && full.size > 1) {
    full.removeAt(full.lastIndex)
  }
  full += end

  var changed = true
  while (changed && full.size > 2) {
    changed = false
    var i = 1
    while (i < full.lastIndex) {
      val a = full[i - 1]
      val b = full[i]
      val c = full[i + 1]
      val collinearH = abs(a.y - b.y) <= 2.5f && abs(b.y - c.y) <= 2.5f
      val collinearV = abs(a.x - b.x) <= 2.5f && abs(b.x - c.x) <= 2.5f
      if (collinearH || collinearV) {
        full.removeAt(i)
        changed = true
      } else {
        i++
      }
    }
  }
  return if (full.size <= 2) emptyList() else full.subList(1, full.lastIndex).toList()
}

private fun rdpSimplify(points: List<Offset>, epsilon: Float): List<Offset> {
  if (points.size <= 2) return points
  var maxDist = 0f
  var index = 0
  val first = points.first()
  val last = points.last()
  for (i in 1 until points.lastIndex) {
    val d = distPointToSegment(points[i], first, last)
    if (d > maxDist) {
      maxDist = d
      index = i
    }
  }
  return if (maxDist > epsilon) {
    val left = rdpSimplify(points.subList(0, index + 1), epsilon)
    val right = rdpSimplify(points.subList(index, points.size), epsilon)
    left.dropLast(1) + right
  } else {
    listOf(first, last)
  }
}

private fun traceToExactOrthogonalWaypoints(
  start: Offset,
  end: Offset,
  trace: List<Offset>,
  forStub: Boolean = false,
): List<WirePoint> {
  if (trace.size < 2) {
    return if (forStub && abs(end.x - start.x) > 8f && abs(end.y - start.y) > 8f) {
      listOf(WirePoint(snapToWorkbenchGrid(start.x), snapToWorkbenchGrid(end.y).coerceAtLeast(15f)))
    } else {
      emptyList()
    }
  }
  var maxDeviation = 0f
  for (pt in trace) {
    val d = distPointToSegment(pt, start, end)
    if (d > maxDeviation) maxDeviation = d
  }
  // Quick straight terminal-to-terminal swipes auto-route cleanly unless user guided a detour (>= 22dp)
  if (!forStub && maxDeviation < 22f) return emptyList()

  val fullTrace = listOf(start) + trace + listOf(end)
  val simplified = rdpSimplify(fullTrace, epsilon = 18f)
  val rawInterior = simplified.drop(1).dropLast(1).map { pt ->
    Offset(
      snapToWorkbenchGrid(pt.x).coerceIn(-1000f, 2400f),
      snapToWorkbenchGrid(pt.y).coerceIn(15f, 2450f),
    )
  }
  val seed = if (rawInterior.isEmpty() && forStub && abs(end.x - start.x) > 8f && abs(end.y - start.y) > 8f) {
    val probe = trace.getOrNull(trace.size / 2) ?: end
    if (abs(probe.y - start.y) >= abs(probe.x - start.x)) {
      listOf(Offset(start.x, snapToWorkbenchGrid(end.y).coerceAtLeast(15f)))
    } else {
      listOf(Offset(snapToWorkbenchGrid(end.x), start.y))
    }
  } else {
    rawInterior
  }
  val clean = orthogonalizeWaypoints(start, end, seed)
  return clean.take(10).map { WirePoint(it.x, it.y) }
}

private fun isControlWire(
  fromTerm: ResolvedTerminal?,
  toTerm: ResolvedTerminal?,
  compById: Map<String, PlacedComponent>,
  customDefs: Map<String, CustomComponentDef> = emptyMap(),
): Boolean {
  val controlTones = setOf(
    TerminalTone.COIL,
    TerminalTone.NO,
    TerminalTone.NC,
    TerminalTone.COMMON,
  )
  if (fromTerm?.spec?.tone in controlTones || toTerm?.spec?.tone in controlTones) {
    return true
  }
  val fromComp = fromTerm?.componentId?.let { compById[it] }
  val toComp = toTerm?.componentId?.let { compById[it] }
  return isControlComponent(fromComp, customDefs) || isControlComponent(toComp, customDefs)
}

private fun isControlComponent(
  comp: PlacedComponent?,
  customDefs: Map<String, CustomComponentDef>,
): Boolean {
  if (comp == null) return false
  if (comp.type == ComponentType.CUSTOM_PHOTO) {
    val role = comp.resolvedDef(customDefs)?.role ?: return true
    return when (role) {
      CustomComponentRole.RELAY,
      CustomComponentRole.TIMER,
      CustomComponentRole.SWITCH_TOGGLE,
      CustomComponentRole.PUSHBUTTON_MOMENTARY,
      CustomComponentRole.INDICATOR_LAMP -> true
      CustomComponentRole.BREAKER,
      CustomComponentRole.CONTACTOR,
      CustomComponentRole.OVERLOAD_RELAY,
      CustomComponentRole.MOTOR_LOAD,
      CustomComponentRole.PASS_THROUGH -> false
    }
  }
  return isControlComponentType(comp.type)
}

private fun isControlComponentType(type: ComponentType?): Boolean {
  if (type == null) return false
  return when (type.category) {
    com.example.model.ComponentCategory.SENSOR_DEVICES -> true
    com.example.model.ComponentCategory.SWITCHES_PUSH_BUTTONS ->
      type != ComponentType.SWITCHED_SOCKET &&
        type != ComponentType.SOCKET &&
        type != ComponentType.GFCI_OUTLET &&
        type != ComponentType.OUTLET &&
        type != ComponentType.FWD_REV_SWITCH
    com.example.model.ComponentCategory.CONTROL_DEVICES ->
      type != ComponentType.AC_CONTACTOR &&
        type != ComponentType.AC_CONTACTOR_AUX &&
        type != ComponentType.CHINT_NXC_65 &&
        type != ComponentType.CHINT_NXC_100 &&
        type != ComponentType.CHINT_NC2_150 &&
        type != ComponentType.MODULAR_AC_CONTACTOR &&
        type != ComponentType.SSR_AC &&
        type != ComponentType.SSR_DC &&
        type != ComponentType.THREE_PHASE_SSR
    com.example.model.ComponentCategory.POWER_METERING ->
      type == ComponentType.VOLTMETER_AC ||
        type == ComponentType.AMMETER_AC ||
        type == ComponentType.CHINT_DIGITAL_VOLTMETER ||
        type == ComponentType.CHINT_DIGITAL_AMMETER
    else ->
      type == ComponentType.PILOT_LIGHT_GREEN ||
        type == ComponentType.PILOT_LIGHT_RED ||
        type == ComponentType.PILOT_LIGHT_YELLOW ||
        type == ComponentType.BUZZER
  }
}

private fun rotatedSize(
  comp: PlacedComponent,
  customDefs: Map<String, CustomComponentDef> = emptyMap(),
): Pair<Float, Float> {
  val w = comp.resolvedWidthDp(customDefs)
  val h = comp.resolvedHeightDp(customDefs)
  return if (comp.rotation % 180 == 90) h to w else w to h
}

private fun detectPushbuttonZone(
  worldDp: Offset,
  comp: PlacedComponent,
  customDefs: Map<String, CustomComponentDef> = emptyMap(),
): Int {
  if (comp.type != ComponentType.PUSHBUTTON_STATION_2 && comp.type != ComponentType.PUSHBUTTON_STATION_3) {
    return 0
  }
  val uw = comp.resolvedWidthDp(customDefs).coerceAtLeast(1f)
  val uh = comp.resolvedHeightDp(customDefs).coerceAtLeast(1f)
  val (bw, bh) = rotatedSize(comp, customDefs)
  val px = worldDp.x - (comp.x + bw / 2f)
  val py = worldDp.y - (comp.y + bh / 2f)
  val (ux, uy) = when ((comp.rotation % 360 + 360) % 360) {
    90 -> (py + uw / 2f) to (-px + uh / 2f)
    180 -> (-px + uw / 2f) to (-py + uh / 2f)
    270 -> (-py + uw / 2f) to (px + uh / 2f)
    else -> (px + uw / 2f) to (py + uh / 2f)
  }
  val ny = (uy / uh).coerceIn(0f, 1f)
  return if (comp.type == ComponentType.PUSHBUTTON_STATION_2) {
    if (ny < 0.50f) 1 else 2
  } else {
    when {
      ny < 0.38f -> 1
      ny < 0.67f -> 2
      else -> 3
    }
  }
}

private fun rotatedTerminalOffset(
  comp: PlacedComponent,
  spec: TerminalSpec,
  customDefs: Map<String, CustomComponentDef> = emptyMap(),
): Offset {
  val w = comp.resolvedWidthDp(customDefs)
  val h = comp.resolvedHeightDp(customDefs)
  val cx = w / 2f
  val cy = h / 2f
  val px = spec.rx * w - cx
  val py = spec.ry * h - cy
  val (bw, bh) = rotatedSize(comp, customDefs)
  val bcx = bw / 2f
  val bcy = bh / 2f
  return when ((comp.rotation % 360 + 360) % 360) {
    90 -> Offset(bcx - py, bcy + px)
    180 -> Offset(bcx - px, bcy - py)
    270 -> Offset(bcx + py, bcy - px)
    else -> Offset(spec.rx * w, spec.ry * h)
  }
}

private fun distPointToSegment(p: Offset, a: Offset, b: Offset): Float {
  val dx = b.x - a.x
  val dy = b.y - a.y
  val lenSq = dx * dx + dy * dy
  if (lenSq == 0f) return hypot(p.x - a.x, p.y - a.y)
  val t = (((p.x - a.x) * dx + (p.y - a.y) * dy) / lenSq).coerceIn(0f, 1f)
  val projX = a.x + t * dx
  val projY = a.y + t * dy
  return hypot(p.x - projX, p.y - projY)
}

@Composable
private fun ZoomPercentText(zoomProvider: () -> Float) {
  Text(
    text = "${(zoomProvider() * 100).toInt()}%",
    fontSize = 11.sp,
    fontWeight = FontWeight.SemiBold,
    color = Color(0xFF374151),
    maxLines = 1,
    softWrap = false,
  )
}
