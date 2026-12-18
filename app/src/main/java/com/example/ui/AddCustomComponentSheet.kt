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
import androidx.compose.material3.Slider
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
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
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.StrokeCap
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
import com.example.model.CustomLinkPair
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
  onBlankManualSetup: (String) -> Unit,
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
        val isEditingExisting = (aiState as? AiAnalyzerUiState.Preview)?.editingDefId != null
        Column(modifier = Modifier.weight(1f)) {
          Text(
            text = if (isEditingExisting) "Edit Custom Component" else "Smart Component Photo Analyzer",
            fontSize = 16.5.sp,
            fontWeight = FontWeight.Bold,
            color = Color(0xFF1E2429),
          )
          Text(
            text = if (isEditingExisting) {
              "Customize terminal pins, NC/NO pole connections & behavior"
            } else {
              "Upload any electrical part photo — AI adds wire terminals automatically"
            },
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
              OutlinedButton(
                onClick = { onBlankManualSetup(hintText) },
                modifier = Modifier
                  .fillMaxWidth()
                  .height(48.dp)
                  .testTag("blank_manual_fallback_button"),
              ) {
                Icon(Icons.Rounded.Add, contentDescription = null, modifier = Modifier.size(18.dp))
                Spacer(Modifier.width(6.dp))
                Text("Create Blank Manual Part (No Photo)", fontWeight = FontWeight.SemiBold, fontSize = 13.sp)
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
              label = { Text("Optional note (leave blank — AI auto-detects from photo)") },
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
                      "AI Generates Clean Component Image + Auto NO/NC (On)"
                    } else {
                      "Keep Cropped Photo Only + Auto NO/NC (Redraw Off)"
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

            OutlinedButton(
              onClick = { onBlankManualSetup(hintText) },
              modifier = Modifier
                .fillMaxWidth()
                .height(48.dp)
                .testTag("blank_manual_custom_component_button"),
            ) {
              Icon(Icons.Rounded.Add, contentDescription = null, tint = SimulubEmeraldDark, modifier = Modifier.size(18.dp))
              Spacer(Modifier.width(6.dp))
              Text(
                text = "Create Blank / Manual Component (No Photo)",
                fontSize = 13.sp,
                fontWeight = FontWeight.SemiBold,
                color = SimulubEmeraldDark,
              )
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
            isEditingExisting = aiState.editingDefId != null,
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
  isEditingExisting: Boolean,
  onReAnalyze: () -> Unit,
  onSaveAndPlace: (AnalyzedComponentDraft) -> Unit,
  modifier: Modifier = Modifier,
) {
  var displayName by remember(initialDraft) { mutableStateOf(initialDraft.displayName) }
  var role by remember(initialDraft) { mutableStateOf(initialDraft.role) }
  var terminals by remember(initialDraft) { mutableStateOf(initialDraft.terminals) }
  var timerSec by remember(initialDraft) { mutableFloatStateOf(initialDraft.timerSecondsDefault) }
  var coilPinA by remember(initialDraft) { mutableStateOf(initialDraft.coilPinA) }
  var coilPinB by remember(initialDraft) { mutableStateOf(initialDraft.coilPinB) }
  var idleLinks by remember(initialDraft) { mutableStateOf(initialDraft.idleLinks) }
  var activeLinks by remember(initialDraft) { mutableStateOf(initialDraft.activeLinks) }
  var selectedIndex by remember(initialDraft) { mutableIntStateOf(if (initialDraft.terminals.isNotEmpty()) 0 else -1) }
  var addPinMode by remember { mutableStateOf(false) }
  var linkFromId by remember(initialDraft) {
    mutableStateOf(initialDraft.terminals.getOrNull(0)?.id)
  }
  var linkToId by remember(initialDraft) {
    mutableStateOf(initialDraft.terminals.getOrNull(1)?.id ?: initialDraft.terminals.getOrNull(0)?.id)
  }

  LaunchedEffect(terminals) {
    if (selectedIndex >= terminals.size) {
      selectedIndex = terminals.lastIndex
    }
    val ids = terminals.map { it.id }
    if (ids.isNotEmpty()) {
      if (linkFromId == null || linkFromId !in ids) {
        linkFromId = ids.first()
      }
      if (linkToId == null || linkToId !in ids || (linkToId == linkFromId && ids.size > 1)) {
        linkToId = ids.firstOrNull { it != linkFromId } ?: ids.first()
      }
    } else {
      linkFromId = null
      linkToId = null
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
                    val existingIds = terminals.map { it.id }.toSet()
                    var nextNum = terminals.size + 1
                    var newId = "P$nextNum"
                    while (newId in existingIds) {
                      nextNum++
                      newId = "P$nextNum"
                    }
                    val prevSelectedId = terminals.getOrNull(selectedIndex)?.id
                    terminals = terminals + TerminalSpec(
                      id = newId,
                      label = newId,
                      rx = rx,
                      ry = ry,
                      tone = TerminalTone.LINE,
                    )
                    selectedIndex = terminals.lastIndex
                    if (prevSelectedId != null) {
                      linkFromId = prevSelectedId
                      linkToId = newId
                    } else {
                      linkToId = newId
                    }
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
            val byId = terminals.associateBy { it.id }
            // Draw coil link (amber dashed)
            if (!coilPinA.isNullOrBlank() && !coilPinB.isNullOrBlank()) {
              val a = byId[coilPinA]
              val b = byId[coilPinB]
              if (a != null && b != null) {
                drawLine(
                  color = Color(0xFFF59E0B).copy(alpha = 0.8f),
                  start = Offset(a.rx * size.width, a.ry * size.height),
                  end = Offset(b.rx * size.width, b.ry * size.height),
                  strokeWidth = 2.4f * pxPerDp,
                  cap = StrokeCap.Round,
                  pathEffect = PathEffect.dashPathEffect(floatArrayOf(5f * pxPerDp, 4f * pxPerDp)),
                )
              }
            }
            // Draw NC / idleLinks (sky blue solid)
            idleLinks.forEach { link ->
              val a = byId[link.fromId]
              val b = byId[link.toId]
              if (a != null && b != null) {
                val p1 = Offset(a.rx * size.width, a.ry * size.height)
                val p2 = Offset(b.rx * size.width, b.ry * size.height)
                drawLine(
                  color = Color(0xFF0284C7).copy(alpha = 0.88f),
                  start = p1,
                  end = p2,
                  strokeWidth = 2.8f * pxPerDp,
                  cap = StrokeCap.Round,
                )
              }
            }
            // Draw NO / activeLinks (emerald dashed)
            activeLinks.forEach { link ->
              val a = byId[link.fromId]
              val b = byId[link.toId]
              if (a != null && b != null) {
                val p1 = Offset(a.rx * size.width, a.ry * size.height)
                val p2 = Offset(b.rx * size.width, b.ry * size.height)
                drawLine(
                  color = SimulubEmerald.copy(alpha = 0.92f),
                  start = p1,
                  end = p2,
                  strokeWidth = 2.8f * pxPerDp,
                  cap = StrokeCap.Round,
                  pathEffect = PathEffect.dashPathEffect(floatArrayOf(7f * pxPerDp, 4f * pxPerDp)),
                )
              }
            }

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
                    if (coilPinA == removed.id) coilPinA = null
                    if (coilPinB == removed.id) coilPinB = null
                    idleLinks = idleLinks.filter { it.fromId != removed.id && it.toId != removed.id }
                    activeLinks = activeLinks.filter { it.fromId != removed.id && it.toId != removed.id }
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
            onClick = {
              if (role != r) {
                role = r
                val synth = com.example.ai.ComponentPhotoAnalyzer.synthesizeCustomLogic(
                  role = r,
                  terminals = terminals,
                  existingCoilA = coilPinA,
                  existingCoilB = coilPinB,
                )
                coilPinA = synth.coilPinA
                coilPinB = synth.coilPinB
                idleLinks = synth.idleLinks
                activeLinks = synth.activeLinks
              }
            },
            label = { Text(r.title, fontSize = 11.sp, maxLines = 1, overflow = TextOverflow.Ellipsis) },
            colors = FilterChipDefaults.filterChipColors(
              selectedContainerColor = SimulubEmerald.copy(alpha = 0.18f),
              selectedLabelColor = SimulubEmeraldDark,
            ),
          )
        }
      }

      if (role == CustomComponentRole.TIMER) {
        Row(
          modifier = Modifier.fillMaxWidth(),
          verticalAlignment = Alignment.CenterVertically,
        ) {
          Text(
            text = "Timer Delay: ${String.format("%.1fs", timerSec)}",
            fontSize = 11.5.sp,
            fontWeight = FontWeight.SemiBold,
            color = Color(0xFF374151),
          )
          Spacer(Modifier.width(8.dp))
          Slider(
            value = timerSec,
            onValueChange = { timerSec = (Math.round(it * 2f) / 2f).coerceIn(0.5f, 30f) },
            valueRange = 0.5f..30f,
            modifier = Modifier.weight(1f),
          )
        }
      }

      // Interactive Pole Connections (NC / NO / Coil) Editor
      val terminalLabelById = remember(terminals) {
        terminals.associate { it.id to it.label.ifBlank { it.id } }
      }
      val hasCoil = role == CustomComponentRole.CONTACTOR ||
        role == CustomComponentRole.RELAY ||
        role == CustomComponentRole.TIMER
      val hasContacts = role != CustomComponentRole.INDICATOR_LAMP &&
        role != CustomComponentRole.MOTOR_LOAD

      Surface(
        color = Color(0xFFF8FAFC),
        shape = RoundedCornerShape(12.dp),
        modifier = Modifier
          .fillMaxWidth()
          .border(1.dp, Color(0xFFE2E8F0), RoundedCornerShape(12.dp)),
      ) {
        Column(
          modifier = Modifier.padding(10.dp),
          verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
          Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween,
          ) {
            Column(modifier = Modifier.weight(1f)) {
              Text(
                text = "Pole Connections (NC / NO / Coil)",
                fontSize = 12.sp,
                fontWeight = FontWeight.Bold,
                color = Color(0xFF1E293B),
              )
              Text(
                text = when (role) {
                  CustomComponentRole.INDICATOR_LAMP -> "Lamp lights up when powered across first 2 pins."
                  CustomComponentRole.MOTOR_LOAD -> "Motor runs when powered across main phase/line pins."
                  CustomComponentRole.PASS_THROUGH -> "All NC & NO pole links stay bridged continuously."
                  else -> "Blue = NC (connected at rest) · Green = NO (connects when ON)"
                },
                fontSize = 10.5.sp,
                color = Color(0xFF64748B),
              )
            }
            if (hasContacts) {
              OutlinedButton(
                onClick = {
                  val synth = com.example.ai.ComponentPhotoAnalyzer.synthesizeCustomLogic(
                    role = role,
                    terminals = terminals,
                    existingCoilA = coilPinA,
                    existingCoilB = coilPinB,
                  )
                  coilPinA = synth.coilPinA
                  coilPinB = synth.coilPinB
                  idleLinks = synth.idleLinks
                  activeLinks = synth.activeLinks
                },
                modifier = Modifier.height(48.dp),
              ) {
                Text("Auto", fontSize = 11.sp)
              }
            }
          }

          if (hasCoil && terminals.size >= 2) {
            Text(
              text = "Coil Power Pins (Orange Dashed)",
              fontSize = 11.sp,
              fontWeight = FontWeight.SemiBold,
              color = Color(0xFFB45309),
            )
            Row(
              modifier = Modifier
                .fillMaxWidth()
                .horizontalScroll(rememberScrollState()),
              verticalAlignment = Alignment.CenterVertically,
              horizontalArrangement = Arrangement.spacedBy(6.dp),
            ) {
              Text("Coil A:", fontSize = 11.sp, color = Color(0xFF475569))
              FilterChip(
                selected = coilPinA == null,
                onClick = { coilPinA = null },
                label = { Text("None", fontSize = 10.5.sp) },
              )
              terminals.forEach { t ->
                FilterChip(
                  selected = coilPinA == t.id,
                  onClick = {
                    coilPinA = t.id
                    if (coilPinB == t.id) coilPinB = null
                  },
                  label = { Text(t.label.ifBlank { t.id }, fontSize = 10.5.sp) },
                  colors = FilterChipDefaults.filterChipColors(
                    selectedContainerColor = Color(0xFFFEF3C7),
                    selectedLabelColor = Color(0xFF92400E),
                  ),
                )
              }
            }
            Row(
              modifier = Modifier
                .fillMaxWidth()
                .horizontalScroll(rememberScrollState()),
              verticalAlignment = Alignment.CenterVertically,
              horizontalArrangement = Arrangement.spacedBy(6.dp),
            ) {
              Text("Coil B:", fontSize = 11.sp, color = Color(0xFF475569))
              FilterChip(
                selected = coilPinB == null,
                onClick = { coilPinB = null },
                label = { Text("None", fontSize = 10.5.sp) },
              )
              terminals.forEach { t ->
                FilterChip(
                  selected = coilPinB == t.id,
                  onClick = {
                    coilPinB = t.id
                    if (coilPinA == t.id) coilPinA = null
                  },
                  label = { Text(t.label.ifBlank { t.id }, fontSize = 10.5.sp) },
                  colors = FilterChipDefaults.filterChipColors(
                    selectedContainerColor = Color(0xFFFEF3C7),
                    selectedLabelColor = Color(0xFF92400E),
                  ),
                )
              }
            }
          }

          if (hasContacts && terminals.size >= 2) {
            Text(
              text = "Connect Two Poles:",
              fontSize = 11.sp,
              fontWeight = FontWeight.SemiBold,
              color = Color(0xFF334155),
            )
            Row(
              modifier = Modifier
                .fillMaxWidth()
                .horizontalScroll(rememberScrollState()),
              verticalAlignment = Alignment.CenterVertically,
              horizontalArrangement = Arrangement.spacedBy(6.dp),
            ) {
              Text("From:", fontSize = 11.sp, color = Color(0xFF475569))
              terminals.forEach { t ->
                FilterChip(
                  selected = linkFromId == t.id,
                  onClick = {
                    linkFromId = t.id
                    if (linkToId == t.id) {
                      linkToId = terminals.firstOrNull { it.id != t.id }?.id
                    }
                  },
                  label = { Text(t.label.ifBlank { t.id }, fontSize = 10.5.sp) },
                  colors = FilterChipDefaults.filterChipColors(
                    selectedContainerColor = SimulubEmerald.copy(alpha = 0.16f),
                    selectedLabelColor = SimulubEmeraldDark,
                  ),
                )
              }
            }
            Row(
              modifier = Modifier
                .fillMaxWidth()
                .horizontalScroll(rememberScrollState()),
              verticalAlignment = Alignment.CenterVertically,
              horizontalArrangement = Arrangement.spacedBy(6.dp),
            ) {
              Text("To:", fontSize = 11.sp, color = Color(0xFF475569))
              terminals.filter { it.id != linkFromId }.forEach { t ->
                FilterChip(
                  selected = linkToId == t.id,
                  onClick = { linkToId = t.id },
                  label = { Text(t.label.ifBlank { t.id }, fontSize = 10.5.sp) },
                  colors = FilterChipDefaults.filterChipColors(
                    selectedContainerColor = SimulubEmerald.copy(alpha = 0.16f),
                    selectedLabelColor = SimulubEmeraldDark,
                  ),
                )
              }
            }

            val canAddPair = linkFromId != null && linkToId != null && linkFromId != linkToId
            Row(
              modifier = Modifier.fillMaxWidth(),
              horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
              OutlinedButton(
                enabled = canAddPair,
                onClick = {
                  val f = linkFromId ?: return@OutlinedButton
                  val t = linkToId ?: return@OutlinedButton
                  val pairKey = setOf(f, t)
                  if (idleLinks.none { setOf(it.fromId, it.toId) == pairKey }) {
                    idleLinks = idleLinks + CustomLinkPair(f, t)
                  }
                  activeLinks = activeLinks.filterNot { setOf(it.fromId, it.toId) == pairKey }
                },
                colors = ButtonDefaults.outlinedButtonColors(
                  containerColor = Color(0xFFE0F2FE),
                  contentColor = Color(0xFF0369A1),
                ),
                modifier = Modifier
                  .weight(1f)
                  .height(48.dp)
                  .testTag("add_nc_link_button"),
              ) {
                Icon(Icons.Rounded.Add, contentDescription = null, modifier = Modifier.size(16.dp))
                Spacer(Modifier.width(4.dp))
                Text("Add NC", fontSize = 12.sp, fontWeight = FontWeight.SemiBold)
              }
              OutlinedButton(
                enabled = canAddPair,
                onClick = {
                  val f = linkFromId ?: return@OutlinedButton
                  val t = linkToId ?: return@OutlinedButton
                  val pairKey = setOf(f, t)
                  if (activeLinks.none { setOf(it.fromId, it.toId) == pairKey }) {
                    activeLinks = activeLinks + CustomLinkPair(f, t)
                  }
                  idleLinks = idleLinks.filterNot { setOf(it.fromId, it.toId) == pairKey }
                },
                colors = ButtonDefaults.outlinedButtonColors(
                  containerColor = SimulubEmerald.copy(alpha = 0.14f),
                  contentColor = SimulubEmeraldDark,
                ),
                modifier = Modifier
                  .weight(1f)
                  .height(48.dp)
                  .testTag("add_no_link_button"),
              ) {
                Icon(Icons.Rounded.Add, contentDescription = null, modifier = Modifier.size(16.dp))
                Spacer(Modifier.width(4.dp))
                Text("Add NO", fontSize = 12.sp, fontWeight = FontWeight.SemiBold)
              }
            }

            if (idleLinks.isNotEmpty()) {
              Text(
                text = "NC Poles (Tap to remove):",
                fontSize = 11.sp,
                fontWeight = FontWeight.SemiBold,
                color = Color(0xFF0369A1),
              )
              Row(
                modifier = Modifier
                  .fillMaxWidth()
                  .horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(6.dp),
              ) {
                idleLinks.forEachIndexed { idx, link ->
                  val fromLbl = terminalLabelById[link.fromId] ?: link.fromId
                  val toLbl = terminalLabelById[link.toId] ?: link.toId
                  FilterChip(
                    selected = true,
                    onClick = { idleLinks = idleLinks.filterIndexed { i, _ -> i != idx } },
                    label = { Text("$fromLbl ↔ $toLbl (NC)", fontSize = 11.sp) },
                    trailingIcon = {
                      Icon(Icons.Rounded.Close, contentDescription = "Remove NC link", modifier = Modifier.size(14.dp))
                    },
                    colors = FilterChipDefaults.filterChipColors(
                      selectedContainerColor = Color(0xFFE0F2FE),
                      selectedLabelColor = Color(0xFF0369A1),
                    ),
                  )
                }
              }
            }

            if (activeLinks.isNotEmpty()) {
              Text(
                text = "NO Poles (Tap to remove):",
                fontSize = 11.sp,
                fontWeight = FontWeight.SemiBold,
                color = SimulubEmeraldDark,
              )
              Row(
                modifier = Modifier
                  .fillMaxWidth()
                  .horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(6.dp),
              ) {
                activeLinks.forEachIndexed { idx, link ->
                  val fromLbl = terminalLabelById[link.fromId] ?: link.fromId
                  val toLbl = terminalLabelById[link.toId] ?: link.toId
                  FilterChip(
                    selected = true,
                    onClick = { activeLinks = activeLinks.filterIndexed { i, _ -> i != idx } },
                    label = { Text("$fromLbl ↔ $toLbl (NO)", fontSize = 11.sp) },
                    trailingIcon = {
                      Icon(Icons.Rounded.Close, contentDescription = "Remove NO link", modifier = Modifier.size(14.dp))
                    },
                    colors = FilterChipDefaults.filterChipColors(
                      selectedContainerColor = SimulubEmerald.copy(alpha = 0.16f),
                      selectedLabelColor = SimulubEmeraldDark,
                    ),
                  )
                }
              }
            }

            if (idleLinks.isEmpty() && activeLinks.isEmpty()) {
              Text(
                text = "No pole connections yet. Select From & To pins above and tap + Add NC or + Add NO.",
                fontSize = 11.sp,
                color = Color(0xFFB45309),
              )
            }
          }
        }
      }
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
          val cleanTerminals = terminals.map {
            it.copy(label = it.label.ifBlank { it.id })
          }
          val validIdle = idleLinks.filter { it.fromId in cleanedIds && it.toId in cleanedIds && it.fromId != it.toId }
          val validActive = activeLinks.filter { it.fromId in cleanedIds && it.toId in cleanedIds && it.fromId != it.toId }
          val updatedDraft = initialDraft.copy(
            displayName = displayName.trim().ifBlank { initialDraft.displayName },
            role = role,
            terminals = cleanTerminals,
            coilPinA = coilPinA?.takeIf { it in cleanedIds },
            coilPinB = coilPinB?.takeIf { it in cleanedIds && it != coilPinA },
            idleLinks = validIdle,
            activeLinks = validActive,
            timerSecondsDefault = timerSec,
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
        Text(
          text = if (isEditingExisting) "Save Changes" else "Add to Workbench",
          color = Color.White,
          fontWeight = FontWeight.SemiBold,
        )
      }
    }
  }
}
