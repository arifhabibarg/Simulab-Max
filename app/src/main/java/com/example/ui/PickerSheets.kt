package com.example.ui

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.GridItemSpan
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.lazy.grid.rememberLazyGridState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.AutoAwesome
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.Delete
import androidx.compose.material.icons.rounded.Edit
import androidx.compose.material.icons.rounded.RotateRight
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.model.ComponentCategory
import com.example.model.ComponentType
import com.example.model.CustomComponentDef
import com.example.model.DEFAULT_WIRE_COLORS
import com.example.model.PlacedComponent
import com.example.model.WireColorOption
import com.example.model.resolvedDescription
import com.example.model.resolvedDisplayName
import com.example.model.resolvedHasTimer
import com.example.model.resolvedModelName
import com.example.ui.canvas.drawComponentGraphic
import com.example.ui.canvas.drawCustomPhotoGraphic
import com.example.ui.theme.SimulubEmerald
import com.example.ui.theme.SimulubEmeraldDark
import com.example.ui.theme.SimulubSidebarBg
import kotlinx.coroutines.launch
import kotlin.math.roundToInt

@Composable
fun WireSwatchGraphic(
  colorHex: Long,
  isPeStripe: Boolean,
  modifier: Modifier = Modifier,
) {
  Canvas(modifier = modifier) {
    val w = size.width
    val h = size.height
    val jacketW = w * 0.72f
    val jacketH = h * 0.56f
    val top = (h - jacketH) / 2f

    // Exposed copper strands on right
    val copperTop = h * 0.30f
    val copperH = h * 0.40f
    drawRect(
      color = Color(0xFFD6B792),
      topLeft = Offset(jacketW - 2f, copperTop),
      size = Size(w - jacketW, copperH),
    )
    val strandCount = 6
    val step = copperH / strandCount
    for (i in 0 until strandCount) {
      val sy = copperTop + i * step + step * 0.4f
      drawLine(
        color = Color(0xFF9E7B56),
        start = Offset(jacketW, sy),
        end = Offset(w, sy),
        strokeWidth = 1f,
      )
    }

    // Wire insulation jacket
    val mainColor = Color(colorHex)
    drawRoundRect(
      color = mainColor,
      topLeft = Offset(0f, top),
      size = Size(jacketW, jacketH),
      cornerRadius = CornerRadius(3f, 3f),
    )
    if (isPeStripe) {
      drawRect(
        color = Color(0xFFF4D03F),
        topLeft = Offset(0f, top + jacketH * 0.48f),
        size = Size(jacketW, jacketH * 0.52f),
      )
    }
    // Subtle 3D specular highlight along top of wire jacket
    drawRect(
      color = Color.White.copy(alpha = 0.25f),
      topLeft = Offset(2f, top + 2f),
      size = Size(jacketW - 4f, jacketH * 0.22f),
    )
    if (colorHex == 0xFFF4F5F6L) {
      drawRoundRect(
        color = Color(0xFFD0D5D8),
        topLeft = Offset(0f, top),
        size = Size(jacketW, jacketH),
        cornerRadius = CornerRadius(3f, 3f),
        style = androidx.compose.ui.graphics.drawscope.Stroke(1.2f),
      )
    }
  }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun WireColorPickerSheet(
  selectedOption: WireColorOption,
  customOptions: List<WireColorOption>,
  onSelect: (WireColorOption) -> Unit,
  onAddCustom: (Long) -> Unit,
  onDismiss: () -> Unit,
) {
  val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
  var showCustomDialog by remember { mutableStateOf(false) }

  ModalBottomSheet(
    onDismissRequest = onDismiss,
    sheetState = sheetState,
    containerColor = Color.White,
    dragHandle = null,
    shape = RoundedCornerShape(topStart = 20.dp, topEnd = 20.dp),
  ) {
    Column(
      modifier = Modifier
        .fillMaxWidth()
        .navigationBarsPadding()
        .padding(horizontal = 20.dp, vertical = 18.dp),
    ) {
      Box(modifier = Modifier.fillMaxWidth()) {
        Text(
          text = "Select a wire color",
          fontSize = 17.sp,
          fontWeight = FontWeight.Medium,
          color = Color(0xFF1E2429),
          modifier = Modifier.align(Alignment.Center),
        )
        IconButton(
          onClick = onDismiss,
          modifier = Modifier
            .align(Alignment.CenterEnd)
            .size(36.dp),
        ) {
          Icon(Icons.Rounded.Close, contentDescription = "Close wire picker", tint = Color(0xFF5F6B72))
        }
      }

      Spacer(Modifier.height(14.dp))

      val allColors = DEFAULT_WIRE_COLORS + customOptions
      val rows = allColors.chunked(2)
      Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
        rows.forEach { pair ->
          Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(14.dp),
          ) {
            pair.forEach { option ->
              val isSelected = option.colorHex == selectedOption.colorHex &&
                option.isPeStripe == selectedOption.isPeStripe
              Surface(
                shape = RoundedCornerShape(10.dp),
                color = Color(0xFFF6F7F8),
                modifier = Modifier
                  .weight(1f)
                  .height(52.dp)
                  .border(
                    width = if (isSelected) 2.dp else 0.dp,
                    color = if (isSelected) SimulubEmerald else Color.Transparent,
                    shape = RoundedCornerShape(10.dp),
                  )
                  .clip(RoundedCornerShape(10.dp))
                  .clickable {
                    onSelect(option)
                    onDismiss()
                  }
                  .testTag("wire_color_${option.id}"),
              ) {
                Box(
                  contentAlignment = Alignment.Center,
                  modifier = Modifier
                    .fillMaxSize()
                    .padding(horizontal = 18.dp, vertical = 12.dp),
                ) {
                  WireSwatchGraphic(
                    colorHex = option.colorHex,
                    isPeStripe = option.isPeStripe,
                    modifier = Modifier
                      .fillMaxWidth()
                      .height(22.dp),
                  )
                }
              }
            }
            if (pair.size == 1) {
              Spacer(Modifier.weight(1f))
            }
          }
        }
      }

      Spacer(Modifier.height(18.dp))

      OutlinedButton(
        onClick = { showCustomDialog = true },
        shape = RoundedCornerShape(12.dp),
        border = androidx.compose.foundation.BorderStroke(1.2.dp, SimulubEmerald),
        colors = ButtonDefaults.outlinedButtonColors(contentColor = SimulubEmerald),
        modifier = Modifier
          .fillMaxWidth()
          .height(50.dp)
          .testTag("custom_wire_color_button"),
      ) {
        Text(
          text = "Custom Wire Color",
          fontSize = 15.sp,
          fontWeight = FontWeight.Medium,
        )
        Spacer(Modifier.width(6.dp))
        Icon(Icons.Rounded.Add, contentDescription = null, modifier = Modifier.size(18.dp))
      }
    }
  }

  if (showCustomDialog) {
    CustomWireColorDialog(
      onDismiss = { showCustomDialog = false },
      onConfirm = { hex ->
        onAddCustom(hex)
        showCustomDialog = false
        onDismiss()
      },
    )
  }
}

@Composable
private fun CustomWireColorDialog(
  onDismiss: () -> Unit,
  onConfirm: (Long) -> Unit,
) {
  var r by remember { mutableFloatStateOf(0.15f) }
  var g by remember { mutableFloatStateOf(0.65f) }
  var b by remember { mutableFloatStateOf(0.45f) }
  val previewColor = Color(r, g, b)
  val argbLong = (0xFFL shl 24) or
    (((r * 255).roundToInt().toLong() and 0xFFL) shl 16) or
    (((g * 255).roundToInt().toLong() and 0xFFL) shl 8) or
    ((b * 255).roundToInt().toLong() and 0xFFL)

  AlertDialog(
    onDismissRequest = onDismiss,
    title = { Text("Custom Wire Color", fontWeight = FontWeight.SemiBold) },
    text = {
      Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
        Box(
          modifier = Modifier
            .fillMaxWidth()
            .height(48.dp)
            .clip(RoundedCornerShape(10.dp))
            .background(Color(0xFFF4F6F7))
            .padding(horizontal = 24.dp, vertical = 12.dp),
          contentAlignment = Alignment.Center,
        ) {
          WireSwatchGraphic(
            colorHex = argbLong,
            isPeStripe = false,
            modifier = Modifier
              .fillMaxWidth()
              .height(22.dp),
          )
        }
        Text("Red: ${(r * 255).roundToInt()}", fontSize = 12.sp)
        Slider(
          value = r,
          onValueChange = { r = it },
          colors = SliderDefaults.colors(thumbColor = Color.Red, activeTrackColor = Color.Red),
        )
        Text("Green: ${(g * 255).roundToInt()}", fontSize = 12.sp)
        Slider(
          value = g,
          onValueChange = { g = it },
          colors = SliderDefaults.colors(thumbColor = SimulubEmerald, activeTrackColor = SimulubEmerald),
        )
        Text("Blue: ${(b * 255).roundToInt()}", fontSize = 12.sp)
        Slider(
          value = b,
          onValueChange = { b = it },
          colors = SliderDefaults.colors(thumbColor = Color(0xFF2176FF), activeTrackColor = Color(0xFF2176FF)),
        )
      }
    },
    confirmButton = {
      Button(
        onClick = { onConfirm(argbLong) },
        colors = ButtonDefaults.buttonColors(containerColor = SimulubEmerald),
      ) {
        Text("Apply Color", color = Color.White)
      }
    },
    dismissButton = {
      TextButton(onClick = onDismiss) { Text("Cancel") }
    },
  )
}

private sealed interface PickerGridEntry {
  data class Header(val category: ComponentCategory) : PickerGridEntry
  data class Item(val type: ComponentType) : PickerGridEntry
  data class CustomItem(val def: CustomComponentDef) : PickerGridEntry
  data object AddCustomPhotoCard : PickerGridEntry
}

@OptIn(ExperimentalMaterial3Api::class, ExperimentalFoundationApi::class)
@Composable
fun ComponentPickerSheet(
  customComponents: List<CustomComponentDef>,
  onSelectComponent: (ComponentType) -> Unit,
  onSelectCustomComponent: (CustomComponentDef) -> Unit,
  onEditCustomComponentDef: (CustomComponentDef) -> Unit = {},
  onDeleteCustomComponentDef: (String) -> Unit,
  onOpenAddPhotoAi: () -> Unit,
  onDismiss: () -> Unit,
) {
  val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
  var searchQuery by remember { mutableStateOf("") }
  var multiSelect by remember { mutableStateOf(false) }
  var selectedCategory by remember { mutableStateOf(ComponentCategory.SWITCHES_PUSH_BUTTONS) }
  var detailComponent by remember { mutableStateOf<ComponentType?>(null) }
  var detailCustomComponent by remember { mutableStateOf<CustomComponentDef?>(null) }
  val gridState = rememberLazyGridState()
  val coroutineScope = rememberCoroutineScope()
  val measurer = rememberTextMeasurer()

  val categories = remember { ComponentCategory.entries }
  val gridEntries = remember(searchQuery, customComponents) {
    val q = searchQuery.trim().lowercase()
    val list = mutableListOf<PickerGridEntry>()
    val categoryHeaderIndices = mutableMapOf<ComponentCategory, Int>()
    for (cat in categories) {
      if (cat == ComponentCategory.CUSTOM_AI) {
        val matchingCustom = customComponents.filter {
          q.isEmpty() ||
            it.displayName.lowercase().contains(q) ||
            it.modelLabel.lowercase().contains(q) ||
            it.description.lowercase().contains(q)
        }
        categoryHeaderIndices[cat] = list.size
        list += PickerGridEntry.Header(cat)
        list += PickerGridEntry.AddCustomPhotoCard
        matchingCustom.forEach { list += PickerGridEntry.CustomItem(it) }
      } else {
        val items = ComponentType.entries.filter {
          it != ComponentType.CUSTOM_PHOTO &&
            it.showInPicker &&
            it.category == cat && (
              q.isEmpty() ||
                it.displayName.lowercase().contains(q) ||
                it.chintModel.lowercase().contains(q) ||
                it.description.lowercase().contains(q)
              )
        }
        if (items.isNotEmpty()) {
          categoryHeaderIndices[cat] = list.size
          list += PickerGridEntry.Header(cat)
          items.forEach { list += PickerGridEntry.Item(it) }
        }
      }
    }
    list to categoryHeaderIndices
  }

  val entriesList = gridEntries.first
  val headerIndices = gridEntries.second

  // Sync active sidebar category as user scrolls
  LaunchedEffect(gridState.firstVisibleItemIndex, entriesList) {
    val idx = gridState.firstVisibleItemIndex.coerceIn(0, (entriesList.size - 1).coerceAtLeast(0))
    val current = entriesList.getOrNull(idx)
    when (current) {
      is PickerGridEntry.Header -> selectedCategory = current.category
      is PickerGridEntry.Item -> selectedCategory = current.type.category
      is PickerGridEntry.CustomItem,
      PickerGridEntry.AddCustomPhotoCard -> selectedCategory = ComponentCategory.CUSTOM_AI
      null -> Unit
    }
  }

  ModalBottomSheet(
    onDismissRequest = onDismiss,
    sheetState = sheetState,
    containerColor = Color.White,
    dragHandle = null,
    shape = RoundedCornerShape(topStart = 18.dp, topEnd = 18.dp),
  ) {
    Column(
      modifier = Modifier
        .fillMaxWidth()
        .fillMaxHeight(0.84f)
        .navigationBarsPadding(),
    ) {
      // Top search + Multi-select + Close row (matches screenshot!)
      Row(
        modifier = Modifier
          .fillMaxWidth()
          .padding(horizontal = 14.dp, vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
      ) {
        Column(horizontalAlignment = Alignment.CenterHorizontally) {
          Switch(
            checked = multiSelect,
            onCheckedChange = { multiSelect = it },
            colors = SwitchDefaults.colors(
              checkedThumbColor = Color.White,
              checkedTrackColor = SimulubEmerald,
              uncheckedThumbColor = Color.White,
              uncheckedTrackColor = Color(0xFFD5D8DC),
            ),
            modifier = Modifier
              .height(28.dp)
              .testTag("multi_select_switch"),
          )
          Spacer(Modifier.height(2.dp))
          Text("Multi-select", fontSize = 10.sp, color = Color(0xFF6B7280))
        }

        Spacer(Modifier.width(10.dp))

        // Rounded Search Bar
        Row(
          modifier = Modifier
            .weight(1f)
            .height(42.dp)
            .clip(RoundedCornerShape(12.dp))
            .background(Color(0xFFF3F4F6))
            .padding(horizontal = 12.dp),
          verticalAlignment = Alignment.CenterVertically,
        ) {
          Icon(Icons.Rounded.Search, contentDescription = null, tint = Color(0xFF4B5563), modifier = Modifier.size(20.dp))
          Spacer(Modifier.width(8.dp))
          Box(modifier = Modifier.weight(1f), contentAlignment = Alignment.CenterStart) {
            if (searchQuery.isEmpty()) {
              Text("Search", color = Color(0xFF9CA3AF), fontSize = 14.sp)
            }
            BasicTextField(
              value = searchQuery,
              onValueChange = { searchQuery = it },
              singleLine = true,
              textStyle = TextStyle(color = Color(0xFF1F2937), fontSize = 14.sp),
              cursorBrush = SolidColor(SimulubEmerald),
              modifier = Modifier
                .fillMaxWidth()
                .testTag("component_search_input"),
            )
          }
          if (searchQuery.isNotEmpty()) {
            IconButton(onClick = { searchQuery = "" }, modifier = Modifier.size(24.dp)) {
              Icon(Icons.Rounded.Close, contentDescription = "Clear search", modifier = Modifier.size(16.dp))
            }
          }
        }

        Spacer(Modifier.width(6.dp))

        Surface(
          onClick = {
            onDismiss()
            onOpenAddPhotoAi()
          },
          color = SimulubEmerald,
          shape = RoundedCornerShape(12.dp),
          modifier = Modifier
            .height(42.dp)
            .testTag("picker_add_ai_photo_button"),
        ) {
          Row(
            modifier = Modifier.padding(horizontal = 10.dp),
            verticalAlignment = Alignment.CenterVertically,
          ) {
            Icon(Icons.Rounded.AutoAwesome, contentDescription = "Add component from photo", tint = Color.White, modifier = Modifier.size(16.dp))
            Spacer(Modifier.width(4.dp))
            Text("Add", color = Color.White, fontSize = 12.sp, fontWeight = FontWeight.SemiBold)
          }
        }

        Spacer(Modifier.width(4.dp))

        IconButton(onClick = onDismiss, modifier = Modifier.size(40.dp)) {
          Icon(Icons.Rounded.Close, contentDescription = "Close components", tint = Color(0xFF4B5563))
        }
      }

      // Main Split Content: Left 4-Column Grid + Right Vertical Category Sidebar
      Row(modifier = Modifier.weight(1f).fillMaxWidth()) {
        // Left scrollable grid
        LazyVerticalGrid(
          columns = GridCells.Fixed(4),
          state = gridState,
          contentPadding = PaddingValues(start = 10.dp, end = 6.dp, bottom = 24.dp),
          horizontalArrangement = Arrangement.spacedBy(4.dp),
          verticalArrangement = Arrangement.spacedBy(10.dp),
          modifier = Modifier
            .weight(0.77f)
            .fillMaxHeight(),
        ) {
          items(
            items = entriesList,
            span = { entry ->
              when (entry) {
                is PickerGridEntry.Header -> GridItemSpan(4)
                is PickerGridEntry.Item,
                is PickerGridEntry.CustomItem,
                PickerGridEntry.AddCustomPhotoCard -> GridItemSpan(1)
              }
            },
          ) { entry ->
            when (entry) {
              is PickerGridEntry.Header -> {
                Column(
                  modifier = Modifier
                    .fillMaxWidth()
                    .padding(top = 6.dp, bottom = 2.dp),
                  horizontalAlignment = Alignment.End,
                ) {
                  Text(
                    text = entry.category.title,
                    fontSize = 15.sp,
                    fontWeight = FontWeight.Medium,
                    color = Color(0xFF1E2429),
                  )
                  Text(
                    text = "(Long-press an icon to view details)",
                    fontSize = 11.sp,
                    color = Color(0xFF7A838B),
                  )
                }
              }

              is PickerGridEntry.Item -> {
                val type = entry.type
                Column(
                  horizontalAlignment = Alignment.CenterHorizontally,
                  modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(8.dp))
                    .combinedClickable(
                      onClick = {
                        onSelectComponent(type)
                        if (!multiSelect) onDismiss()
                      },
                      onLongClick = { detailComponent = type },
                    )
                    .padding(vertical = 4.dp, horizontal = 2.dp)
                    .testTag("comp_item_${type.name}"),
                ) {
                  Box(
                    modifier = Modifier.size(56.dp),
                    contentAlignment = Alignment.Center,
                  ) {
                    Canvas(modifier = Modifier.size(50.dp)) {
                      val scale = minOf(size.width / type.widthDp, size.height / type.heightDp)
                      val drawW = type.widthDp * scale
                      val drawH = type.heightDp * scale
                      val left = (size.width - drawW) / 2f
                      val top = (size.height - drawH) / 2f
                      drawContext.canvas.save()
                      drawContext.canvas.translate(left, top)
                      drawComponentGraphic(
                        type = type,
                        size = Size(drawW, drawH),
                        measurer = measurer,
                        isOn = true,
                        isPressed = false,
                        selectorPosition = 0,
                        isEnergized = false,
                        isTripped = false,
                        motorState = 0,
                        motorAngleDeg = 0f,
                        meterReading = null,
                        timerProgress = 0f,
                        timerSeconds = 3f,
                        drawTerminals = true,
                      )
                      drawContext.canvas.restore()
                    }
                  }
                  Spacer(Modifier.height(4.dp))
                  Text(
                    text = type.displayName,
                    fontSize = 10.5.sp,
                    lineHeight = 12.sp,
                    color = Color(0xFF4B5563),
                    textAlign = TextAlign.Center,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                  )
                  Text(
                    text = type.chintModel,
                    fontSize = 8.2.sp,
                    lineHeight = 10.sp,
                    fontWeight = FontWeight.SemiBold,
                    color = Color(0xFF005BAC),
                    textAlign = TextAlign.Center,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                  )
                }
              }

              PickerGridEntry.AddCustomPhotoCard -> {
                Column(
                  horizontalAlignment = Alignment.CenterHorizontally,
                  modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(10.dp))
                    .background(SimulubEmerald.copy(alpha = 0.08f))
                    .border(1.2.dp, SimulubEmerald.copy(alpha = 0.45f), RoundedCornerShape(10.dp))
                    .clickable {
                      onDismiss()
                      onOpenAddPhotoAi()
                    }
                    .padding(vertical = 8.dp, horizontal = 4.dp)
                    .testTag("comp_item_add_ai_photo"),
                ) {
                  Box(
                    modifier = Modifier.size(48.dp),
                    contentAlignment = Alignment.Center,
                  ) {
                    Surface(color = SimulubEmerald, shape = CircleShape) {
                      Icon(
                        Icons.Rounded.Add,
                        contentDescription = "Scan component photo",
                        tint = Color.White,
                        modifier = Modifier.padding(10.dp).size(24.dp),
                      )
                    }
                  }
                  Spacer(Modifier.height(4.dp))
                  Text(
                    text = "Add Photo",
                    fontSize = 10.5.sp,
                    fontWeight = FontWeight.SemiBold,
                    color = SimulubEmeraldDark,
                    textAlign = TextAlign.Center,
                  )
                  Text(
                    text = "AI Auto-Pins",
                    fontSize = 8.5.sp,
                    color = SimulubEmeraldDark,
                    textAlign = TextAlign.Center,
                  )
                }
              }

              is PickerGridEntry.CustomItem -> {
                val def = entry.def
                Column(
                  horizontalAlignment = Alignment.CenterHorizontally,
                  modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(8.dp))
                    .combinedClickable(
                      onClick = {
                        onSelectCustomComponent(def)
                        if (!multiSelect) onDismiss()
                      },
                      onLongClick = { detailCustomComponent = def },
                    )
                    .padding(vertical = 4.dp, horizontal = 2.dp)
                    .testTag("custom_comp_item_${def.id}"),
                ) {
                  Box(
                    modifier = Modifier.size(56.dp),
                    contentAlignment = Alignment.Center,
                  ) {
                    Canvas(modifier = Modifier.size(50.dp)) {
                      val scale = minOf(size.width / def.widthDp, size.height / def.heightDp)
                      val drawW = def.widthDp * scale
                      val drawH = def.heightDp * scale
                      val left = (size.width - drawW) / 2f
                      val top = (size.height - drawH) / 2f
                      drawContext.canvas.save()
                      drawContext.canvas.translate(left, top)
                      drawCustomPhotoGraphic(
                        def = def,
                        size = Size(drawW, drawH),
                        measurer = measurer,
                        isOn = true,
                        isPressed = false,
                        isEnergized = false,
                        isTripped = false,
                        timerProgress = 0f,
                        drawTerminals = true,
                      )
                      drawContext.canvas.restore()
                    }
                  }
                  Spacer(Modifier.height(4.dp))
                  Text(
                    text = def.displayName,
                    fontSize = 10.5.sp,
                    lineHeight = 12.sp,
                    color = Color(0xFF4B5563),
                    textAlign = TextAlign.Center,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                  )
                  Text(
                    text = "${def.terminals.size} pins · ${def.idleLinks.size}NC/${def.activeLinks.size}NO",
                    fontSize = 8.2.sp,
                    lineHeight = 10.sp,
                    fontWeight = FontWeight.SemiBold,
                    color = SimulubEmeraldDark,
                    textAlign = TextAlign.Center,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                  )
                  Surface(
                    onClick = {
                      onDismiss()
                      onEditCustomComponentDef(def)
                    },
                    color = SimulubEmerald.copy(alpha = 0.12f),
                    shape = RoundedCornerShape(6.dp),
                    modifier = Modifier
                      .padding(top = 3.dp)
                      .testTag("edit_custom_comp_${def.id}"),
                  ) {
                    Row(
                      modifier = Modifier.padding(horizontal = 8.dp, vertical = 3.dp),
                      verticalAlignment = Alignment.CenterVertically,
                      horizontalArrangement = Arrangement.spacedBy(3.dp),
                    ) {
                      Icon(
                        Icons.Rounded.Edit,
                        contentDescription = "Edit ${def.displayName}",
                        tint = SimulubEmeraldDark,
                        modifier = Modifier.size(11.dp),
                      )
                      Text(
                        text = "Edit",
                        fontSize = 9.5.sp,
                        fontWeight = FontWeight.SemiBold,
                        color = SimulubEmeraldDark,
                      )
                    }
                  }
                }
              }
            }
          }
        }

        // Right Sticky Category Sidebar (matches screenshots!)
        Column(
          modifier = Modifier
            .weight(0.23f)
            .fillMaxHeight()
            .background(SimulubSidebarBg)
            .verticalScroll(rememberScrollState()),
        ) {
          categories.forEach { cat ->
            val isActive = cat == selectedCategory
            Box(
              modifier = Modifier
                .fillMaxWidth()
                .background(if (isActive) Color.White else SimulubSidebarBg)
                .clickable {
                  selectedCategory = cat
                  val targetIdx = headerIndices[cat]
                  if (targetIdx != null) {
                    coroutineScope.launch { gridState.animateScrollToItem(targetIdx) }
                  }
                }
                .padding(horizontal = 6.dp, vertical = 18.dp),
              contentAlignment = Alignment.Center,
            ) {
              Text(
                text = cat.sidebarLabel,
                fontSize = 11.5.sp,
                lineHeight = 14.sp,
                fontWeight = if (isActive) FontWeight.SemiBold else FontWeight.Normal,
                color = if (isActive) SimulubEmerald else Color(0xFF4B5563),
                textAlign = TextAlign.Center,
              )
            }
          }
        }
      }
    }
  }

  detailComponent?.let { comp ->
    AlertDialog(
      onDismissRequest = { detailComponent = null },
      title = {
        Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
          Text(comp.displayName, fontWeight = FontWeight.Bold)
          Text(
            text = comp.chintModel,
            fontSize = 12.sp,
            fontWeight = FontWeight.SemiBold,
            color = Color(0xFF005BAC),
          )
        }
      },
      text = {
        Column(
          verticalArrangement = Arrangement.spacedBy(10.dp),
          horizontalAlignment = Alignment.CenterHorizontally,
          modifier = Modifier.fillMaxWidth(),
        ) {
          Box(
            contentAlignment = Alignment.Center,
            modifier = Modifier
              .fillMaxWidth()
              .height(146.dp)
              .clip(RoundedCornerShape(12.dp))
              .background(Color(0xFFF6F7F8)),
          ) {
            Canvas(modifier = Modifier.size(132.dp)) {
              val scale = minOf(size.width / comp.widthDp, size.height / comp.heightDp)
              val drawW = comp.widthDp * scale
              val drawH = comp.heightDp * scale
              val left = (size.width - drawW) / 2f
              val top = (size.height - drawH) / 2f
              drawContext.canvas.save()
              drawContext.canvas.translate(left, top)
              drawComponentGraphic(
                type = comp,
                size = Size(drawW, drawH),
                measurer = measurer,
                isOn = true,
                isPressed = false,
                selectorPosition = 0,
                isEnergized = false,
                isTripped = false,
                motorState = 0,
                motorAngleDeg = 0f,
                meterReading = null,
                timerProgress = 0f,
                timerSeconds = 3f,
                drawTerminals = true,
                drawTerminalLabels = true,
              )
              drawContext.canvas.restore()
            }
          }
          Text(comp.description, fontSize = 13.5.sp, color = Color(0xFF374151))
          Text(
            text = "Terminals (${comp.terminals.size}): ${comp.terminals.joinToString(", ") { it.label }}",
            fontSize = 12.sp,
            fontWeight = FontWeight.Medium,
            color = SimulubEmeraldDark,
            modifier = Modifier.fillMaxWidth(),
          )
        }
      },
      confirmButton = {
        Button(
          onClick = {
            onSelectComponent(comp)
            detailComponent = null
            if (!multiSelect) onDismiss()
          },
          colors = ButtonDefaults.buttonColors(containerColor = SimulubEmerald),
        ) {
          Text("Add to Canvas", color = Color.White)
        }
      },
      dismissButton = {
        TextButton(onClick = { detailComponent = null }) { Text("Close") }
      },
    )
  }

  detailCustomComponent?.let { def ->
    AlertDialog(
      onDismissRequest = { detailCustomComponent = null },
      title = {
        Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
          Text(def.displayName, fontWeight = FontWeight.Bold)
          Text(
            text = "${def.modelLabel} · ${def.role.title}",
            fontSize = 12.sp,
            fontWeight = FontWeight.SemiBold,
            color = SimulubEmeraldDark,
          )
        }
      },
      text = {
        Column(
          verticalArrangement = Arrangement.spacedBy(10.dp),
          horizontalAlignment = Alignment.CenterHorizontally,
          modifier = Modifier.fillMaxWidth(),
        ) {
          Box(
            contentAlignment = Alignment.Center,
            modifier = Modifier
              .fillMaxWidth()
              .height(150.dp)
              .clip(RoundedCornerShape(12.dp))
              .background(Color(0xFFF6F7F8)),
          ) {
            Canvas(modifier = Modifier.size(134.dp)) {
              val scale = minOf(size.width / def.widthDp, size.height / def.heightDp)
              val drawW = def.widthDp * scale
              val drawH = def.heightDp * scale
              val left = (size.width - drawW) / 2f
              val top = (size.height - drawH) / 2f
              drawContext.canvas.save()
              drawContext.canvas.translate(left, top)
              drawCustomPhotoGraphic(
                def = def,
                size = Size(drawW, drawH),
                measurer = measurer,
                isOn = true,
                isPressed = false,
                isEnergized = false,
                isTripped = false,
                timerProgress = 0f,
                drawTerminals = true,
                drawTerminalLabels = true,
              )
              drawContext.canvas.restore()
            }
          }
          Text(def.description, fontSize = 13.sp, color = Color(0xFF374151))
          Text(
            text = "Terminals (${def.terminals.size}): ${def.terminals.joinToString(", ") { it.label }}",
            fontSize = 12.sp,
            fontWeight = FontWeight.Medium,
            color = SimulubEmeraldDark,
            modifier = Modifier.fillMaxWidth(),
          )
          if (def.idleLinks.isNotEmpty() || def.activeLinks.isNotEmpty()) {
            Text(
              text = buildString {
                if (def.idleLinks.isNotEmpty()) {
                  append("NC: ${def.idleLinks.joinToString(", ") { "${it.fromId}↔${it.toId}" }}")
                }
                if (def.activeLinks.isNotEmpty()) {
                  if (isNotEmpty()) append(" · ")
                  append("NO: ${def.activeLinks.joinToString(", ") { "${it.fromId}↔${it.toId}" }}")
                }
              },
              fontSize = 11.5.sp,
              color = Color(0xFF0369A1),
              modifier = Modifier.fillMaxWidth(),
            )
          }
        }
      },
      confirmButton = {
        Button(
          onClick = {
            onSelectCustomComponent(def)
            detailCustomComponent = null
            if (!multiSelect) onDismiss()
          },
          colors = ButtonDefaults.buttonColors(containerColor = SimulubEmerald),
        ) {
          Text("Add to Canvas", color = Color.White)
        }
      },
      dismissButton = {
        Row {
          TextButton(
            onClick = {
              detailCustomComponent = null
              onDismiss()
              onEditCustomComponentDef(def)
            },
          ) {
            Text("Edit Pins", color = SimulubEmeraldDark, fontWeight = FontWeight.SemiBold)
          }
          TextButton(
            onClick = {
              onDeleteCustomComponentDef(def.id)
              detailCustomComponent = null
            },
          ) {
            Text("Delete", color = Color(0xFFD92424))
          }
          TextButton(onClick = { detailCustomComponent = null }) { Text("Close") }
        }
      },
    )
  }
}

@Composable
fun BeginnerTutorialDialog(onDismiss: () -> Unit) {
  AlertDialog(
    onDismissRequest = onDismiss,
    title = { Text("Beginner Wiring Tutorial", fontWeight = FontWeight.Bold) },
    text = {
      Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
        Text("1. Tap Comps in the top bar to place CHINT Electric switches, breakers, contactors, relays, meters, or motors on the grid.", fontSize = 13.sp)
        Text("2. Drag any component body to position it on the grid. Long-press a component to rotate, rename, or delete it.", fontSize = 13.sp)
        Text("3. Drag from one terminal to another along your preferred route and the wire follows your path—or simply tap Terminal A then Terminal B to auto-arrange cleanly.", fontSize = 13.sp)
        Text("4. Tap or drag any wire segment or bend handle anytime to manually reshape wires, or tap the Auto button to re-arrange automatically.", fontSize = 13.sp)
        Text("5. Press the green Run button to energize the L1/L2/L3 bus! Tap MCBs, switches, and pushbuttons to test your circuit live.", fontSize = 13.sp)
      }
    },
    confirmButton = {
      Button(
        onClick = onDismiss,
        colors = ButtonDefaults.buttonColors(containerColor = SimulubEmerald),
      ) {
        Text("Got It", color = Color.White)
      }
    },
  )
}

@Composable
fun SaveCircuitDialog(
  initialTitle: String,
  userEmail: String?,
  onDismiss: () -> Unit,
  onSave: (String) -> Unit,
) {
  var title by remember { mutableStateOf(initialTitle) }
  AlertDialog(
    onDismissRequest = onDismiss,
    title = {
      Text(
        text = if (userEmail != null) "Save & Sync Circuit" else "Save Circuit Locally",
        fontWeight = FontWeight.Bold,
      )
    },
    text = {
      Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
        OutlinedTextField(
          value = title,
          onValueChange = { if (it.length <= 80) title = it },
          label = { Text("Circuit Name") },
          singleLine = true,
          modifier = Modifier.fillMaxWidth(),
        )
        Text(
          text = if (userEmail != null) {
            "Auto-syncs to $userEmail"
          } else {
            "Saves directly on your device (no sign-in needed). You can connect Google Email anytime in Projects."
          },
          fontSize = 12.sp,
          color = SimulubEmeraldDark,
        )
      }
    },
    confirmButton = {
      Button(
        onClick = { onSave(title) },
        colors = ButtonDefaults.buttonColors(containerColor = SimulubEmerald),
      ) {
        Text(if (userEmail != null) "Save & Sync" else "Save Locally", color = Color.White)
      }
    },
    dismissButton = {
      TextButton(onClick = onDismiss) { Text("Cancel") }
    },
  )
}

@Composable
fun ComponentInspectorDialog(
  component: PlacedComponent,
  customDefs: Map<String, CustomComponentDef> = emptyMap(),
  onDismiss: () -> Unit,
  onRotate: () -> Unit,
  onEditCustomSpec: (() -> Unit)? = null,
  onUpdate: (String, Float) -> Unit,
  onDelete: () -> Unit,
) {
  var label by remember { mutableStateOf(component.label) }
  var timerSec by remember { mutableFloatStateOf(component.timerSeconds) }

  AlertDialog(
    onDismissRequest = onDismiss,
    title = {
      Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
        Text(component.resolvedDisplayName(customDefs), fontWeight = FontWeight.Bold)
        Text(
          text = component.resolvedModelName(customDefs),
          fontSize = 12.sp,
          fontWeight = FontWeight.SemiBold,
          color = Color(0xFF005BAC),
        )
      }
    },
    text = {
      Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
        Text(component.resolvedDescription(customDefs), fontSize = 12.5.sp, color = Color(0xFF4B5563))
        OutlinedTextField(
          value = label,
          onValueChange = { if (it.length <= 16) label = it },
          label = { Text("Component Tag / Label") },
          singleLine = true,
          modifier = Modifier.fillMaxWidth(),
        )
        if (component.resolvedHasTimer(customDefs)) {
          Text("Timer Delay: ${String.format("%.1f", timerSec)} sec", fontSize = 13.sp, fontWeight = FontWeight.Medium)
          Slider(
            value = timerSec,
            onValueChange = { timerSec = it },
            valueRange = 0.5f..15f,
            colors = SliderDefaults.colors(thumbColor = SimulubEmerald, activeTrackColor = SimulubEmerald),
          )
        }
        if (onEditCustomSpec != null) {
          OutlinedButton(
            onClick = {
              onDismiss()
              onEditCustomSpec()
            },
            modifier = Modifier
              .fillMaxWidth()
              .height(48.dp)
              .testTag("inspector_edit_custom_pins_button"),
          ) {
            Icon(Icons.Rounded.Edit, contentDescription = null, modifier = Modifier.size(18.dp))
            Spacer(Modifier.width(6.dp))
            Text("Edit Pins & NC/NO Poles")
          }
        }
        Row(
          modifier = Modifier.fillMaxWidth(),
          horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
          OutlinedButton(
            onClick = onRotate,
            modifier = Modifier.weight(1f),
          ) {
            Icon(Icons.Rounded.RotateRight, contentDescription = null, modifier = Modifier.size(18.dp))
            Spacer(Modifier.width(4.dp))
            Text("Rotate 90°")
          }
          OutlinedButton(
            onClick = onDelete,
            colors = ButtonDefaults.outlinedButtonColors(contentColor = Color(0xFFD92424)),
            modifier = Modifier.weight(1f),
          ) {
            Icon(Icons.Rounded.Delete, contentDescription = null, modifier = Modifier.size(18.dp))
            Spacer(Modifier.width(4.dp))
            Text("Delete")
          }
        }
      }
    },
    confirmButton = {
      Button(
        onClick = {
          onUpdate(label, timerSec)
          onDismiss()
        },
        colors = ButtonDefaults.buttonColors(containerColor = SimulubEmerald),
      ) {
        Text("Done", color = Color.White)
      }
    },
  )
}
