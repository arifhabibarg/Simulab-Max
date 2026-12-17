package com.example.ui

import android.graphics.Bitmap
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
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
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.AutoAwesome
import androidx.compose.material.icons.rounded.CameraAlt
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.Delete
import androidx.compose.material.icons.rounded.PhotoLibrary
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.Warning
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.ai.AnalyzedComponentDraft
import com.example.model.CustomComponentRole
import com.example.model.TerminalSpec
import com.example.model.TerminalTone
import com.example.ui.canvas.CustomComponentImageStore
import com.example.ui.canvas.drawScrewTerminal
import com.example.ui.canvas.drawTerminalSilkscreenTag
import com.example.ui.canvas.terminalRingColor
import com.example.ui.theme.SimulubAlertRed
import com.example.ui.theme.SimulubEmerald
import com.example.ui.theme.SimulubEmeraldDark
import kotlinx.coroutines.launch
import kotlin.math.hypot

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun AddCustomComponentSheet(
  aiState: AiAnalyzerUiState,
  onAnalyzePhoto: (Bitmap, String, Boolean) -> Unit,
  onManualSetup: (Bitmap, String) -> Unit,
  onSaveAndPlace: (Bitmap, AnalyzedComponentDraft) -> Unit,
  onReset: () -> Unit,
  onDismiss: () -> Unit,
) {
  val context = LocalContext.current
  val scope = rememberCoroutineScope()
  val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
  var hintText by remember { mutableStateOf("") }
  var manualModeOnly by remember { mutableStateOf(false) }
  var useAiBlockStyle by remember { mutableStateOf(true) }
  var decodeError by remember { mutableStateOf<String?>(null) }

  val photoPickerLauncher = rememberLauncherForActivityResult(
    contract = ActivityResultContracts.PickVisualMedia(),
  ) { uri ->
    if (uri != null) {
      decodeError = null
      scope.launch {
        val bmp = CustomComponentImageStore.decodeAndScaleFromUri(context, uri)
        if (bmp != null) {
          if (manualModeOnly) {
            onManualSetup(bmp, hintText)
          } else {
            onAnalyzePhoto(bmp, hintText, useAiBlockStyle)
          }
        } else {
          decodeError = "Could not read the selected photo. Please choose another image."
        }
      }
    }
  }

  val cameraLauncher = rememberLauncherForActivityResult(
    contract = ActivityResultContracts.TakePicturePreview(),
  ) { bitmap ->
    if (bitmap != null) {
      decodeError = null
      if (manualModeOnly) {
        onManualSetup(bitmap, hintText)
      } else {
        onAnalyzePhoto(bitmap, hintText, useAiBlockStyle)
      }
    }
  }

  ModalBottomSheet(
    onDismissRequest = {
      onReset()
      onDismiss()
    },
    sheetState = sheetState,
    containerColor = Color.White,
    dragHandle = null,
    shape = RoundedCornerShape(topStart = 20.dp, topEnd = 20.dp),
  ) {
    Column(
      modifier = Modifier
        .fillMaxWidth()
        .fillMaxHeight(0.92f)
        .navigationBarsPadding()
        .padding(horizontal = 16.dp, vertical = 14.dp),
    ) {
      // Header
      Row(
        modifier = Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
      ) {
        Surface(
          color = SimulubEmerald.copy(alpha = 0.12f),
          shape = CircleShape,
        ) {
          Icon(
            Icons.Rounded.AutoAwesome,
            contentDescription = null,
            tint = SimulubEmeraldDark,
            modifier = Modifier.padding(8.dp).size(20.dp),
          )
        }
        Spacer(Modifier.width(10.dp))
        Column(modifier = Modifier.weight(1f)) {
          Text(
            text = "Smart Component Photo Analyzer",
            fontSize = 16.5.sp,
            fontWeight = FontWeight.Bold,
            color = Color(0xFF1E2429),
          )
          Text(
            text = "Upload any electrical part photo — AI adds wire terminals automatically",
            fontSize = 11.5.sp,
            color = Color(0xFF5F6B72),
          )
        }
        IconButton(
          onClick = {
            onReset()
            onDismiss()
          },
          modifier = Modifier.size(48.dp),
        ) {
          Icon(Icons.Rounded.Close, contentDescription = "Close analyzer", tint = Color(0xFF5F6B72))
        }
      }

      Spacer(Modifier.height(10.dp))

      when (aiState) {
        AiAnalyzerUiState.Idle,
        is AiAnalyzerUiState.Error,
        -> {
          Column(
            modifier = Modifier
              .fillMaxWidth()
              .weight(1f)
              .verticalScroll(rememberScrollState()),
            verticalArrangement = Arrangement.spacedBy(12.dp),
          ) {
            if (aiState is AiAnalyzerUiState.Error) {
              Surface(
                color = Color(0xFFFEE2E2),
                shape = RoundedCornerShape(12.dp),
                modifier = Modifier.fillMaxWidth(),
              ) {
                Row(
                  modifier = Modifier.padding(12.dp),
                  verticalAlignment = Alignment.CenterVertically,
                ) {
                  Icon(Icons.Rounded.Warning, contentDescription = null, tint = SimulubAlertRed)
                  Spacer(Modifier.width(8.dp))
                  Text(
                    text = aiState.message,
                    fontSize = 12.5.sp,
                    color = Color(0xFF991B1B),
                    modifier = Modifier.weight(1f),
                  )
                }
              }
              if (aiState.bitmap != null) {
                Box(
                  modifier = Modifier
                    .fillMaxWidth()
                    .height(160.dp)
                    .clip(RoundedCornerShape(12.dp))
                    .background(Color.White)
                    .border(1.dp, Color(0xFFE2E8F0), RoundedCornerShape(12.dp)),
                  contentAlignment = Alignment.Center,
                ) {
                  Image(
                    bitmap = aiState.bitmap.asImageBitmap(),
                    contentDescription = "Selected electrical component photo",
                    contentScale = ContentScale.Fit,
                    modifier = Modifier.fillMaxSize().padding(8.dp),
                  )
                }
                Row(
                  modifier = Modifier.fillMaxWidth(),
                  horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                  OutlinedButton(
                    onClick = { onAnalyzePhoto(aiState.bitmap, hintText, useAiBlockStyle) },
                    modifier = Modifier.weight(1f).height(48.dp),
                  ) {
                    Icon(Icons.Rounded.Refresh, contentDescription = null, modifier = Modifier.size(17.dp))
                    Spacer(Modifier.width(4.dp))
                    Text("Retry AI", fontWeight = FontWeight.SemiBold, fontSize = 13.sp)
                  }
                  Button(
                    onClick = { onManualSetup(aiState.bitmap, hintText) },
                    colors = ButtonDefaults.buttonColors(containerColor = SimulubEmerald),
                    modifier = Modifier
                      .weight(1f)
                      .height(48.dp)
                      .testTag("manual_pin_setup_fallback_button"),
                  ) {
                    Icon(Icons.Rounded.Add, contentDescription = null, tint = Color.White, modifier = Modifier.size(17.dp))
                    Spacer(Modifier.width(4.dp))
                    Text("Set Pins Manually", color = Color.White, fontWeight = FontWeight.SemiBold, fontSize = 12.5.sp)
                  }
                }
                if (aiState.failedDuringBlockRender) {
                  OutlinedButton(
                    onClick = { onAnalyzePhoto(aiState.bitmap, hintText, false) },
                    modifier = Modifier
                      .fillMaxWidth()
                      .height(48.dp)
                      .testTag("skip_redraw_detect_pins_button"),
                  ) {
                    Icon(Icons.Rounded.AutoAwesome, contentDescription = null, modifier = Modifier.size(17.dp))
                    Spacer(Modifier.width(6.dp))
                    Text("Skip Redraw & Detect Pins on Cropped Photo", fontWeight = FontWeight.SemiBold, fontSize = 12.5.sp)
                  }
                }
              }
            }

            if (decodeError != null) {
              Text(
                text = decodeError!!,
                color = SimulubAlertRed,
                fontSize = 12.5.sp,
                fontWeight = FontWeight.Medium,
              )
            }

            OutlinedTextField(
              value = hintText,
              onValueChange = { if (it.length <= 60) hintText = it },
              label = { Text("Optional component note (e.g. 3P Contactor, 8-Pin Timer)") },
              singleLine = true,
              modifier = Modifier
                .fillMaxWidth()
                .testTag("ai_component_hint_input"),
            )

            Row(
              modifier = Modifier.fillMaxWidth(),
              horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
              FilterChip(
                selected = !manualModeOnly,
                onClick = { manualModeOnly = false },
                label = { Text("AI Auto-Pins", fontSize = 12.sp) },
                leadingIcon = {
                  Icon(Icons.Rounded.AutoAwesome, contentDescription = null, modifier = Modifier.size(16.dp))
                },
                colors = FilterChipDefaults.filterChipColors(
                  selectedContainerColor = SimulubEmerald.copy(alpha = 0.16f),
                  selectedLabelColor = SimulubEmeraldDark,
                ),
                modifier = Modifier.weight(1f),
              )
              FilterChip(
                selected = manualModeOnly,
                onClick = { manualModeOnly = true },
                label = { Text("Manual Pins (Offline)", fontSize = 12.sp) },
                leadingIcon = {
                  Icon(Icons.Rounded.Add, contentDescription = null, modifier = Modifier.size(16.dp))
                },
                colors = FilterChipDefaults.filterChipColors(
                  selectedContainerColor = SimulubEmerald.copy(alpha = 0.16f),
                  selectedLabelColor = SimulubEmeraldDark,
                ),
                modifier = Modifier.weight(1f).testTag("manual_mode_chip"),
              )
            }

            if (!manualModeOnly) {
              FilterChip(
                selected = useAiBlockStyle,
                onClick = { useAiBlockStyle = !useAiBlockStyle },
                label = {
                  Text(
                    text = if (useAiBlockStyle) {
                      "AI Upright Block Filter + Pure White Crop (On)"
                    } else {
                      "AI Upright Block Filter Off (Use Original Photo)"
                    },
                    fontSize = 11.5.sp,
                  )
                },
                leadingIcon = {
                  Icon(
                    imageVector = if (useAiBlockStyle) Icons.Rounded.Check else Icons.Rounded.AutoAwesome,
                    contentDescription = null,
                    modifier = Modifier.size(16.dp),
                  )
                },
                colors = FilterChipDefaults.filterChipColors(
                  selectedContainerColor = SimulubEmerald.copy(alpha = 0.16f),
                  selectedLabelColor = SimulubEmeraldDark,
                ),
                modifier = Modifier
                  .fillMaxWidth()
                  .testTag("ai_block_style_chip"),
              )
            }

            Row(
              modifier = Modifier.fillMaxWidth(),
              horizontalArrangement = Arrangement.spacedBy(12.dp),
            ) {
              Surface(
                shape = RoundedCornerShape(14.dp),
                color = SimulubEmerald.copy(alpha = 0.08f),
                modifier = Modifier
                  .weight(1f)
                  .height(132.dp)
                  .border(1.5.dp, SimulubEmerald.copy(alpha = 0.45f), RoundedCornerShape(14.dp))
                  .clip(RoundedCornerShape(14.dp))
                  .clickable {
                    photoPickerLauncher.launch(
                      PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly),
                    )
                  }
                  .testTag("pick_component_photo_button"),
              ) {
                Column(
                  modifier = Modifier.fillMaxSize().padding(12.dp),
                  horizontalAlignment = Alignment.CenterHorizontally,
                  verticalArrangement = Arrangement.Center,
                ) {
                  Surface(color = SimulubEmerald, shape = CircleShape) {
                    Icon(
                      Icons.Rounded.PhotoLibrary,
                      contentDescription = "Choose component photo from gallery",
                      tint = Color.White,
                      modifier = Modifier.padding(10.dp).size(24.dp),
                    )
                  }
                  Spacer(Modifier.height(8.dp))
                  Text(
                    text = "Pick Photo",
                    fontSize = 14.sp,
                    fontWeight = FontWeight.SemiBold,
                    color = SimulubEmeraldDark,
                  )
                  Text(
                    text = "Gallery / Image",
                    fontSize = 11.sp,
                    color = Color(0xFF5F6B72),
                  )
                }
              }

              Surface(
                shape = RoundedCornerShape(14.dp),
                color = Color(0xFFF3F6F9),
                modifier = Modifier
                  .weight(1f)
                  .height(132.dp)
                  .border(1.2.dp, Color(0xFFD0D8E0), RoundedCornerShape(14.dp))
                  .clip(RoundedCornerShape(14.dp))
                  .clickable { cameraLauncher.launch(null) }
                  .testTag("capture_component_photo_button"),
              ) {
                Column(
                  modifier = Modifier.fillMaxSize().padding(12.dp),
                  horizontalAlignment = Alignment.CenterHorizontally,
                  verticalArrangement = Arrangement.Center,
                ) {
                  Surface(color = Color(0xFF1F2937), shape = CircleShape) {
                    Icon(
                      Icons.Rounded.CameraAlt,
                      contentDescription = "Take component photo with camera",
                      tint = Color.White,
                      modifier = Modifier.padding(10.dp).size(24.dp),
                    )
                  }
                  Spacer(Modifier.height(8.dp))
                  Text(
                    text = "Camera",
                    fontSize = 14.sp,
                    fontWeight = FontWeight.SemiBold,
                    color = Color(0xFF1E2429),
                  )
                  Text(
                    text = "Snap Real Hardware",
                    fontSize = 11.sp,
                    color = Color(0xFF5F6B72),
                  )
                }
              }
            }

            Surface(
              color = Color(0xFFF8FAFC),
              shape = RoundedCornerShape(12.dp),
              modifier = Modifier
                .fillMaxWidth()
                .border(1.dp, Color(0xFFE2E8F0), RoundedCornerShape(12.dp)),
            ) {
              Column(
                modifier = Modifier.padding(12.dp),
                verticalArrangement = Arrangement.spacedBy(4.dp),
              ) {
                Text(
                  text = "How AI Auto-Wiring Works",
                  fontSize = 13.sp,
                  fontWeight = FontWeight.SemiBold,
                  color = Color(0xFF1E2429),
                )
                Text(
                  text = "1. Upload any MCB, Contactor, Relay, Timer, Switch, or Motor photo.\n" +
                    "2. Gemini Vision automatically locates every screw terminal & labels it (1/L1, A1, 95, etc.).\n" +
                    "3. You can drag or add pins on the preview if needed, then place it directly on your grid and wire it!",
                  fontSize = 11.5.sp,
                  lineHeight = 16.sp,
                  color = Color(0xFF4B5563),
                )
              }
            }
          }
        }

        is AiAnalyzerUiState.Analyzing -> {
          Column(
            modifier = Modifier
              .fillMaxWidth()
              .weight(1f),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.Center,
          ) {
            Box(
              modifier = Modifier
                .fillMaxWidth()
                .height(220.dp)
                .clip(RoundedCornerShape(14.dp))
                .background(Color(0xFFF3F4F6)),
              contentAlignment = Alignment.Center,
            ) {
              Image(
                bitmap = aiState.bitmap.asImageBitmap(),
                contentDescription = "Analyzing electrical component photo",
                contentScale = ContentScale.Fit,
                modifier = Modifier.fillMaxSize().padding(10.dp),
              )
              Box(
                modifier = Modifier
                  .fillMaxSize()
                  .background(Color.Black.copy(alpha = 0.28f)),
                contentAlignment = Alignment.Center,
              ) {
                Surface(
                  color = Color.White.copy(alpha = 0.94f),
                  shape = RoundedCornerShape(16.dp),
                  shadowElevation = 4.dp,
                ) {
                  Row(
                    modifier = Modifier.padding(horizontal = 16.dp, vertical = 12.dp),
                    verticalAlignment = Alignment.CenterVertically,
                  ) {
                    CircularProgressIndicator(
                      color = SimulubEmerald,
                      strokeWidth = 3.dp,
                      modifier = Modifier.size(24.dp),
                    )
                    Spacer(Modifier.width(12.dp))
                    Column {
                      Text(
                        text = aiState.stepMessage,
                        fontWeight = FontWeight.Bold,
                        fontSize = 13.5.sp,
                        color = Color(0xFF1E2429),
                      )
                      Text(
                        text = "Cropping, straightening & detecting poles",
                        fontSize = 11.5.sp,
                        color = Color(0xFF5F6B72),
                      )
                    }
                  }
                }
              }
            }
          }
        }

        is AiAnalyzerUiState.Preview -> {
          PreviewAndEditDraftContent(
            bitmap = aiState.bitmap,
            initialDraft = aiState.draft,
            onReAnalyze = { onAnalyzePhoto(aiState.bitmap, hintText, false) },
            onSaveAndPlace = { edited ->
              onSaveAndPlace(aiState.bitmap, edited)
              onDismiss()
            },
            modifier = Modifier.weight(1f),
          )
        }
      }
    }
  }
}

@Composable
private fun PreviewAndEditDraftContent(
  bitmap: Bitmap,
  initialDraft: AnalyzedComponentDraft,
  onReAnalyze: () -> Unit,
  onSaveAndPlace: (AnalyzedComponentDraft) -> Unit,
  modifier: Modifier = Modifier,
) {
  var displayName by remember(initialDraft) { mutableStateOf(initialDraft.displayName) }
  var role by remember(initialDraft) { mutableStateOf(initialDraft.role) }
  var terminals by remember(initialDraft) { mutableStateOf(initialDraft.terminals) }
  var selectedIndex by remember(initialDraft) { mutableIntStateOf(if (initialDraft.terminals.isNotEmpty()) 0 else -1) }
  var addPinMode by remember { mutableStateOf(false) }

  LaunchedEffect(terminals.size) {
    if (selectedIndex >= terminals.size) {
      selectedIndex = terminals.lastIndex
    }
  }

  val imgBitmap = remember(bitmap) { bitmap.asImageBitmap() }
  val imgRatio = remember(bitmap) {
    bitmap.width.toFloat() / bitmap.height.coerceAtLeast(1)
  }
  val measurer = rememberTextMeasurer(cacheSize = 256)
  val density = LocalDensity.current

  Column(
    modifier = modifier.fillMaxWidth(),
    verticalArrangement = Arrangement.spacedBy(8.dp),
  ) {
    Column(
      modifier = Modifier
        .weight(1f)
        .verticalScroll(rememberScrollState()),
      verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
      // Top Name + Re-analyze + Add Pin Toggle Row
      Row(
        modifier = Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(8.dp),
      ) {
        OutlinedTextField(
          value = displayName,
          onValueChange = { if (it.length <= 40) displayName = it },
          label = { Text("Component Name") },
          singleLine = true,
          modifier = Modifier.weight(1f),
        )
        OutlinedButton(
          onClick = { addPinMode = !addPinMode },
          colors = ButtonDefaults.outlinedButtonColors(
            containerColor = if (addPinMode) SimulubEmerald else Color.Transparent,
            contentColor = if (addPinMode) Color.White else SimulubEmeraldDark,
          ),
          modifier = Modifier.height(48.dp),
        ) {
          Icon(Icons.Rounded.Add, contentDescription = null, modifier = Modifier.size(16.dp))
          Spacer(Modifier.width(4.dp))
          Text(if (addPinMode) "Tap Photo" else "+ Pin", fontSize = 12.sp)
        }
      }

      // Interactive Photo with Auto-Detected Terminal Pins Overlay
      Text(
        text = if (addPinMode) {
          "Tap anywhere on the photo to add a wire terminal button"
        } else {
          "Auto-detected ${terminals.size} terminals — drag any screw pin to fine-tune"
        },
        fontSize = 11.5.sp,
        fontWeight = FontWeight.Medium,
        color = if (addPinMode) SimulubEmeraldDark else Color(0xFF4B5563),
      )

      BoxWithConstraints(
        modifier = Modifier
          .fillMaxWidth()
          .height(260.dp)
          .clip(RoundedCornerShape(14.dp))
          .background(Color.White)
          .border(1.dp, Color(0xFFD0D8E0), RoundedCornerShape(14.dp))
          .padding(8.dp),
        contentAlignment = Alignment.Center,
      ) {
        val boxRatio = maxWidth.value / maxHeight.value.coerceAtLeast(1f)
        val fitWidth = if (imgRatio > boxRatio) maxWidth else maxHeight * imgRatio
        val fitHeight = if (imgRatio > boxRatio) maxWidth / imgRatio else maxHeight
        Box(
          modifier = Modifier.size(fitWidth, fitHeight),
        ) {
          val wPx = with(density) { fitWidth.toPx() }.coerceAtLeast(1f)
          val hPx = with(density) { fitHeight.toPx() }.coerceAtLeast(1f)
          val pxPerDp = density.density

          Image(
            bitmap = imgBitmap,
            contentDescription = displayName,
            contentScale = ContentScale.FillBounds,
            modifier = Modifier.fillMaxSize(),
          )

          Canvas(
            modifier = Modifier
              .fillMaxSize()
              .pointerInput(addPinMode, terminals.size, wPx, hPx) {
                detectTapGestures { offset ->
                  val rx = (offset.x / wPx).coerceIn(0.03f, 0.97f)
                  val ry = (offset.y / hPx).coerceIn(0.03f, 0.97f)
                  if (addPinMode) {
                    val idx = terminals.size + 1
                    val newId = "P$idx"
                    terminals = terminals + TerminalSpec(
                      id = newId,
                      label = newId,
                      rx = rx,
                      ry = ry,
                      tone = TerminalTone.LINE,
                    )
                    selectedIndex = terminals.lastIndex
                    addPinMode = false
                  } else {
                    var best = -1
                    var bestDist = 28f * pxPerDp
                    terminals.forEachIndexed { idx, spec ->
                      val dx = spec.rx * wPx - offset.x
                      val dy = spec.ry * hPx - offset.y
                      val d = hypot(dx, dy)
                      if (d < bestDist) {
                        bestDist = d
                        best = idx
                      }
                    }
                    if (best >= 0) selectedIndex = best
                  }
                }
              }
              .pointerInput(terminals.size, wPx, hPx) {
                var draggingIdx = -1
                detectDragGestures(
                  onDragStart = { start ->
                    var best = -1
                    var bestDist = 30f * pxPerDp
                    terminals.forEachIndexed { idx, spec ->
                      val d = hypot(spec.rx * wPx - start.x, spec.ry * hPx - start.y)
                      if (d < bestDist) {
                        bestDist = d
                        best = idx
                      }
                    }
                    draggingIdx = best
                    if (best >= 0) selectedIndex = best
                  },
                  onDragEnd = { draggingIdx = -1 },
                  onDragCancel = { draggingIdx = -1 },
                  onDrag = { change, dragAmount ->
                    if (draggingIdx in terminals.indices) {
                      change.consume()
                      val cur = terminals[draggingIdx]
                      val nextRx = ((cur.rx * wPx + dragAmount.x) / wPx).coerceIn(0.03f, 0.97f)
                      val nextRy = ((cur.ry * hPx + dragAmount.y) / hPx).coerceIn(0.03f, 0.97f)
                      terminals = terminals.toMutableList().apply {
                        this[draggingIdx] = cur.copy(rx = nextRx, ry = nextRy)
                      }
                    }
                  },
                )
              },
          ) {
            terminals.forEachIndexed { idx, spec ->
              val center = Offset(spec.rx * size.width, spec.ry * size.height)
              val isSelected = idx == selectedIndex
              val r = if (isSelected) 9.5f * pxPerDp else 7.5f * pxPerDp
              drawScrewTerminal(
                center = center,
                radius = r,
                tone = spec.tone,
                isHighlighted = isSelected,
                isEnergized = false,
              )
              val labelOffsetY = if (spec.ry < 0.24f) r + 7f * pxPerDp else -(r + 7f * pxPerDp)
              drawTerminalSilkscreenTag(
                measurer = measurer,
                label = spec.label,
                center = Offset(center.x, center.y + labelOffsetY),
                tone = spec.tone,
                fontSizeSp = 7.0f,
                pxPerDp = pxPerDp,
              )
            }
          }
        }
      }

      // Selected Terminal Pin Inline Editor
      val selPin = terminals.getOrNull(selectedIndex)
      if (selPin != null) {
        Surface(
          color = Color(0xFFF8FAFC),
          shape = RoundedCornerShape(12.dp),
          modifier = Modifier
            .fillMaxWidth()
            .border(1.dp, Color(0xFFE2E8F0), RoundedCornerShape(12.dp)),
        ) {
          Column(
            modifier = Modifier.padding(10.dp),
            verticalArrangement = Arrangement.spacedBy(6.dp),
          ) {
            Row(
              verticalAlignment = Alignment.CenterVertically,
              horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
              OutlinedTextField(
                value = selPin.label,
                onValueChange = { txt ->
                  val clean = txt.take(10)
                  terminals = terminals.toMutableList().apply {
                    this[selectedIndex] = selPin.copy(label = clean)
                  }
                },
                label = { Text("Pin Label") },
                singleLine = true,
                modifier = Modifier.weight(1f),
              )
              if (terminals.size > 1) {
                IconButton(
                  onClick = {
                    val removed = terminals[selectedIndex]
                    terminals = terminals.filterIndexed { i, _ -> i != selectedIndex }
                    if (selectedIndex >= terminals.size) selectedIndex = terminals.lastIndex
                    val _unused = removed.id
                  },
                  modifier = Modifier.size(48.dp),
                ) {
                  Icon(Icons.Rounded.Delete, contentDescription = "Delete terminal pin", tint = SimulubAlertRed)
                }
              }
            }
            Row(
              modifier = Modifier
                .fillMaxWidth()
                .horizontalScroll(rememberScrollState()),
              horizontalArrangement = Arrangement.spacedBy(6.dp),
            ) {
              TerminalTone.entries.forEach { tTone ->
                val active = selPin.tone == tTone
                FilterChip(
                  selected = active,
                  onClick = {
                    terminals = terminals.toMutableList().apply {
                      this[selectedIndex] = selPin.copy(tone = tTone)
                    }
                  },
                  label = { Text(tTone.name, fontSize = 10.5.sp) },
                  leadingIcon = {
                    Box(
                      modifier = Modifier
                        .size(8.dp)
                        .clip(CircleShape)
                        .background(terminalRingColor(tTone)),
                    )
                  },
                  colors = FilterChipDefaults.filterChipColors(
                    selectedContainerColor = SimulubEmerald.copy(alpha = 0.16f),
                  ),
                )
              }
            }
          }
        }
      }

      // Component Functional Role Selector
      Text(
        text = "Electrical Behavior Type",
        fontSize = 12.sp,
        fontWeight = FontWeight.SemiBold,
        color = Color(0xFF374151),
      )
      Row(
        modifier = Modifier
          .fillMaxWidth()
          .horizontalScroll(rememberScrollState()),
        horizontalArrangement = Arrangement.spacedBy(6.dp),
      ) {
        CustomComponentRole.entries.forEach { r ->
          FilterChip(
            selected = role == r,
            onClick = { role = r },
            label = { Text(r.title, fontSize = 11.sp, maxLines = 1, overflow = TextOverflow.Ellipsis) },
            colors = FilterChipDefaults.filterChipColors(
              selectedContainerColor = SimulubEmerald.copy(alpha = 0.18f),
              selectedLabelColor = SimulubEmeraldDark,
            ),
          )
        }
      }

      Text(
        text = buildString {
          append("Logic: ")
          if (!initialDraft.coilPinA.isNullOrBlank() && !initialDraft.coilPinB.isNullOrBlank()) {
            append("Coil ${initialDraft.coilPinA}-${initialDraft.coilPinB} · ")
          }
          append("${initialDraft.activeLinks.size} active link(s), ${initialDraft.idleLinks.size} idle link(s)")
        },
        fontSize = 11.5.sp,
        color = SimulubEmeraldDark,
      )
    }

    // Bottom Action Row
    Row(
      modifier = Modifier.fillMaxWidth(),
      horizontalArrangement = Arrangement.spacedBy(10.dp),
    ) {
      OutlinedButton(
        onClick = onReAnalyze,
        modifier = Modifier.height(48.dp),
      ) {
        Icon(Icons.Rounded.Refresh, contentDescription = null, modifier = Modifier.size(18.dp))
        Spacer(Modifier.width(4.dp))
        Text("Re-Scan")
      }
      Button(
        onClick = {
          val cleanedIds = terminals.map { it.id }.toSet()
          val updatedDraft = initialDraft.copy(
            displayName = displayName.trim().ifBlank { initialDraft.displayName },
            role = role,
            terminals = terminals.map {
              it.copy(label = it.label.ifBlank { it.id })
            },
            coilPinA = initialDraft.coilPinA?.takeIf { it in cleanedIds },
            coilPinB = initialDraft.coilPinB?.takeIf { it in cleanedIds },
            idleLinks = initialDraft.idleLinks.filter { it.fromId in cleanedIds && it.toId in cleanedIds },
            activeLinks = initialDraft.activeLinks.filter { it.fromId in cleanedIds && it.toId in cleanedIds },
          )
          onSaveAndPlace(updatedDraft)
        },
        colors = ButtonDefaults.buttonColors(containerColor = SimulubEmerald),
        modifier = Modifier
          .weight(1f)
          .height(48.dp)
          .testTag("confirm_save_custom_component_button"),
      ) {
        Icon(Icons.Rounded.Check, contentDescription = null, tint = Color.White, modifier = Modifier.size(18.dp))
        Spacer(Modifier.width(6.dp))
        Text("Add to Workbench", color = Color.White, fontWeight = FontWeight.SemiBold)
      }
    }
  }
}
