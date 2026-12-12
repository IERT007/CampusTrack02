package com.example.ui.screens.focus

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowForward
import androidx.compose.material.icons.rounded.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.audio.CaliperHapticManager
import com.example.audio.CaliperSoundManager
import com.example.data.local.entity.TimeBlockEntity
import com.example.data.local.entity.TimeCategoryEntity
import com.example.domain.FocusLogic
import com.example.domain.TimeImpactType
import com.example.ui.theme.CaliperTheme
import java.time.LocalTime

private val CustomCategoryColorPalette = listOf(
    "#22C55E", // Emerald
    "#14B8A6", // Teal
    "#3B82F6", // Blue
    "#6366F1", // Indigo
    "#8B5CF6", // Violet
    "#F59E0B", // Amber
    "#F97316", // Orange
    "#EC4899", // Pink
    "#06B6D4", // Cyan
    "#64748B", // Slate
    "#EF4444"  // Rose
)

fun parseHexColorSafe(hex: String?, fallback: Color): Color {
    if (hex.isNullOrBlank()) return fallback
    return runCatching {
        Color(android.graphics.Color.parseColor(hex.trim()))
    }.getOrElse { fallback }
}

/**
 * Upgraded 24-Hour Log / Edit Time Block Sheet (v2.4.2).
 * - Unlimited horizontal scrollable custom category tiles + "+ Add" creator + long-press edit/hide/delete
 * - Natural open activity input + optional 1-line note + up to 5 auto-learning recent chips
 * - Midnight-crossing Overnight Mode for Night Sleep / late-night blocks
 * - Quick duration pills (+15m, +30m, +1h, +1.5h, +2h) + sleep duration presets when overnight is active
 */
@OptIn(ExperimentalMaterial3Api::class, ExperimentalFoundationApi::class)
@Composable
fun TimeBlockAddEditSheet(
    dateLabel: String,
    categories: List<TimeCategoryEntity>,
    allTimeBlocks: List<TimeBlockEntity>,
    editingBlock: TimeBlockEntity? = null,
    prefillStartMinute: Int? = null,
    prefillEndMinute: Int? = null,
    prefillCategoryName: String? = null,
    prefillOvernight: Boolean = false,
    use24HourFormat: Boolean = false,
    onDismiss: () -> Unit,
    onSave: (
        startMinute: Int,
        endMinute: Int,
        title: String,
        categoryName: String,
        impactType: String,
        isOvernight: Boolean,
        note: String,
        existingId: Long
    ) -> Unit,
    onDelete: ((Long) -> Unit)? = null,
    onCreateCategory: (name: String, impactType: String, colorHex: String, onCreated: (TimeCategoryEntity) -> Unit) -> Unit = { _, _, _, _ -> },
    onUpdateCategory: (TimeCategoryEntity) -> Unit = {},
    onHideOrDeleteCategory: (TimeCategoryEntity) -> Unit = {}
) {
    val context = LocalContext.current
    val view = LocalView.current
    val colors = CaliperTheme.colors
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)

    val activeCategories = remember(categories) {
        val visible = categories.filter { !it.isHidden }
        visible.ifEmpty { FocusLogic.defaultTimeCategories() }
    }

    val initialCategory = remember(editingBlock, prefillCategoryName, activeCategories) {
        val targetName = when {
            editingBlock != null -> FocusLogic.resolveCategoryName(editingBlock)
            !prefillCategoryName.isNullOrBlank() -> prefillCategoryName
            else -> "Self-Study"
        }
        activeCategories.firstOrNull { it.name.equals(targetName, ignoreCase = true) }
            ?: activeCategories.first()
    }

    var selectedCategoryName by remember(initialCategory) { mutableStateOf(initialCategory.name) }
    val selectedCategory = remember(selectedCategoryName, activeCategories) {
        activeCategories.firstOrNull { it.name.equals(selectedCategoryName, ignoreCase = true) }
            ?: activeCategories.first()
    }
    val selectedImpact = remember(selectedCategory) {
        TimeImpactType.fromKey(selectedCategory.impactType) ?: TimeImpactType.PRODUCTIVE
    }

    // Context-aware intent toggle for RECHARGE tiles: Planned Break (RECHARGE) vs Wasted/Distracted (LEAK)
    var markRechargeAsDrift by remember(editingBlock, selectedCategory.name) {
        mutableStateOf(
            editingBlock != null &&
                selectedImpact == TimeImpactType.RECHARGE &&
                FocusLogic.resolveImpactType(editingBlock) == TimeImpactType.LEAK
        )
    }
    val effectiveImpact = if (selectedImpact == TimeImpactType.RECHARGE && markRechargeAsDrift) {
        TimeImpactType.LEAK
    } else {
        selectedImpact
    }

    var isOvernight by remember(editingBlock, prefillOvernight) {
        mutableStateOf(
            when {
                editingBlock != null -> editingBlock.isOvernight && editingBlock.startMinute > editingBlock.endMinute
                prefillOvernight -> true
                else -> false
            }
        )
    }

    val defaultStart = remember(editingBlock, prefillStartMinute, prefillOvernight) {
        when {
            editingBlock != null -> editingBlock.startMinute
            prefillStartMinute != null -> prefillStartMinute.coerceIn(0, 1439)
            prefillOvernight -> 23 * 60 + 30 // 11:30 PM
            else -> {
                val now = LocalTime.now()
                val roundedHourStart = ((now.hour * 60 + now.minute) / 30) * 30 - 60
                roundedHourStart.coerceIn(7 * 60, 22 * 60)
            }
        }
    }
    val defaultEnd = remember(editingBlock, prefillEndMinute, prefillOvernight, defaultStart) {
        when {
            editingBlock != null -> editingBlock.endMinute
            prefillEndMinute != null -> prefillEndMinute.coerceIn(0, 1440)
            prefillOvernight -> 6 * 60 + 30 // 06:30 AM
            else -> (defaultStart + 60).coerceAtMost(1440)
        }
    }

    var title by remember(editingBlock) { mutableStateOf(editingBlock?.title ?: "") }
    var note by remember(editingBlock) { mutableStateOf(editingBlock?.note ?: "") }
    var startMinute by remember(defaultStart) { mutableIntStateOf(defaultStart) }
    var endMinute by remember(defaultEnd) { mutableIntStateOf(defaultEnd) }

    var pickingStart by remember { mutableStateOf(false) }
    var pickingEnd by remember { mutableStateOf(false) }
    var showCreateCategoryDialog by remember { mutableStateOf(false) }
    var managingCategory by remember { mutableStateOf<TimeCategoryEntity?>(null) }

    val fallbackAccent = when (effectiveImpact) {
        TimeImpactType.PRODUCTIVE -> colors.safeGreen
        TimeImpactType.ESSENTIAL -> colors.warnAmber
        TimeImpactType.RECHARGE -> RechargeAccentColor
        TimeImpactType.SLEEP -> SleepAccentColor
        TimeImpactType.LEAK -> colors.dangerRed
    }
    val tileAccent = if (selectedImpact == TimeImpactType.RECHARGE && markRechargeAsDrift) {
        colors.dangerRed
    } else {
        parseHexColorSafe(selectedCategory.colorHex, fallbackAccent)
    }

    val effectiveOvernight = isOvernight && startMinute > endMinute
    val durationMinutes = FocusLogic.computeDurationMinutes(startMinute, endMinute, effectiveOvernight)
    val isValidRange = durationMinutes > 0 && startMinute in 0..1439 && endMinute in 0..1440

    val autoChips = remember(selectedCategory.name, selectedImpact, allTimeBlocks) {
        FocusLogic.autoLearningChipsForCategory(
            categoryName = selectedCategory.name,
            impactType = selectedImpact,
            allTimeBlocks = allTimeBlocks,
            limit = 5
        )
    }

    val quickDurations = remember {
        listOf(
            "+15m" to 15,
            "+30m" to 30,
            "+1h" to 60,
            "+1.5h" to 90,
            "+2h" to 120
        )
    }
    val sleepQuickDurations = remember {
        listOf(
            "6h" to 360,
            "7h" to 420,
            "7.5h" to 450,
            "8h" to 480
        )
    }

    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = sheetState,
        containerColor = colors.surface,
        scrimColor = Color.Black.copy(alpha = 0.55f),
        shape = RoundedCornerShape(topStart = 24.dp, topEnd = 24.dp),
        contentWindowInsets = { WindowInsets(0, 0, 0, 0) }
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .navigationBarsPadding()
                .imePadding()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 20.dp)
                .padding(bottom = 22.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp)
        ) {
            // Header
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column {
                    Text(
                        text = if (editingBlock != null) "Edit Time Block" else if (prefillOvernight) "Log Sleep" else "Log Time Block",
                        color = colors.textPrimary,
                        fontSize = 18.sp,
                        fontWeight = FontWeight.Bold
                    )
                    Text(
                        text = if (effectiveOvernight) "$dateLabel (Wake-up Date)" else dateLabel,
                        color = colors.textSecondary,
                        fontSize = 11.5.sp
                    )
                }

                IconButton(
                    onClick = onDismiss,
                    modifier = Modifier
                        .size(34.dp)
                        .clip(CircleShape)
                        .background(colors.surfaceVariant)
                ) {
                    Icon(
                        imageVector = Icons.Rounded.Close,
                        contentDescription = "Close",
                        tint = colors.textSecondary,
                        modifier = Modifier.size(18.dp)
                    )
                }
            }

            // 1. Unlimited Horizontal Scrollable Category Tiles + "+ Add" Pill
            Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        text = "Category Tile",
                        color = colors.textSecondary,
                        fontSize = 11.sp,
                        fontWeight = FontWeight.SemiBold
                    )
                    Text(
                        text = "${selectedImpact.label} • Hold tile to edit",
                        color = tileAccent,
                        fontSize = 10.sp,
                        fontWeight = FontWeight.Bold
                    )
                }

                LazyRow(
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("timeblock_category_row"),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    items(items = activeCategories, key = { "${it.id}_${it.name}" }) { cat ->
                        val isSelected = cat.name.equals(selectedCategory.name, ignoreCase = true)
                        val catImpact = TimeImpactType.fromKey(cat.impactType) ?: TimeImpactType.ESSENTIAL
                        val catColor = parseHexColorSafe(
                            cat.colorHex,
                            when (catImpact) {
                                TimeImpactType.PRODUCTIVE -> colors.safeGreen
                                TimeImpactType.ESSENTIAL -> colors.warnAmber
                                TimeImpactType.RECHARGE -> RechargeAccentColor
                                TimeImpactType.SLEEP -> SleepAccentColor
                                TimeImpactType.LEAK -> colors.dangerRed
                            }
                        )
                        Row(
                            modifier = Modifier
                                .clip(RoundedCornerShape(13.dp))
                                .background(
                                    if (isSelected) catColor.copy(alpha = if (colors.isDark) 0.24f else 0.16f)
                                    else colors.surfaceVariant
                                )
                                .border(
                                    width = if (isSelected) 1.dp else 0.5.dp,
                                    color = if (isSelected) catColor else colors.border,
                                    shape = RoundedCornerShape(13.dp)
                                )
                                .combinedClickable(
                                    onClick = {
                                        CaliperSoundManager.playSnap(view)
                                        CaliperHapticManager.tick(context)
                                        selectedCategoryName = cat.name
                                        if (catImpact == TimeImpactType.SLEEP && cat.name.equals("Night Sleep", ignoreCase = true) && editingBlock == null && prefillStartMinute == null) {
                                            isOvernight = true
                                            startMinute = 23 * 60 + 30
                                            endMinute = 6 * 60 + 30
                                        }
                                    },
                                    onLongClick = {
                                        CaliperHapticManager.tick(context)
                                        managingCategory = cat
                                    }
                                )
                                .padding(horizontal = 11.dp, vertical = 9.dp)
                                .testTag("timeblock_cat_${cat.name}"),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            Box(
                                modifier = Modifier
                                    .size(7.dp)
                                    .clip(CircleShape)
                                    .background(catColor)
                            )
                            Text(
                                text = cat.name,
                                color = if (isSelected) catColor else colors.textPrimary,
                                fontSize = 11.5.sp,
                                fontWeight = if (isSelected) FontWeight.Bold else FontWeight.Medium,
                                maxLines = 1
                            )
                        }
                    }

                    // "+ Add" Custom Tile Pill
                    item(key = "add_custom_category_tile") {
                        Row(
                            modifier = Modifier
                                .clip(RoundedCornerShape(13.dp))
                                .background(colors.primaryAccent.copy(alpha = 0.14f))
                                .border(0.8.dp, colors.primaryAccent.copy(alpha = 0.55f), RoundedCornerShape(13.dp))
                                .clickable {
                                    CaliperSoundManager.playSnap(view)
                                    CaliperHapticManager.tick(context)
                                    showCreateCategoryDialog = true
                                }
                                .padding(horizontal = 11.dp, vertical = 9.dp)
                                .testTag("timeblock_add_category_btn"),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(4.dp)
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.Add,
                                contentDescription = "Add Custom Category",
                                tint = colors.primaryAccent,
                                modifier = Modifier.size(14.dp)
                            )
                            Text(
                                text = "Add",
                                color = colors.primaryAccent,
                                fontSize = 11.5.sp,
                                fontWeight = FontWeight.Bold
                            )
                        }
                    }
                }

                // Context-Aware 2-Pill Inline Toggle for Recharge / Leisure Categories
                if (selectedImpact == TimeImpactType.RECHARGE) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(top = 4.dp)
                            .clip(RoundedCornerShape(12.dp))
                            .background(colors.surfaceVariant)
                            .border(0.5.dp, colors.border, RoundedCornerShape(12.dp))
                            .padding(3.dp)
                            .testTag("timeblock_recharge_intent_toggle"),
                        horizontalArrangement = Arrangement.spacedBy(4.dp)
                    ) {
                        val plannedSelected = !markRechargeAsDrift
                        Box(
                            modifier = Modifier
                                .weight(1f)
                                .clip(RoundedCornerShape(9.dp))
                                .background(
                                    if (plannedSelected) RechargeAccentColor.copy(alpha = if (colors.isDark) 0.24f else 0.16f)
                                    else Color.Transparent
                                )
                                .border(
                                    width = if (plannedSelected) 0.8.dp else 0.dp,
                                    color = if (plannedSelected) RechargeAccentColor else Color.Transparent,
                                    shape = RoundedCornerShape(9.dp)
                                )
                                .clickable {
                                    CaliperSoundManager.playSnap(view)
                                    CaliperHapticManager.tick(context)
                                    markRechargeAsDrift = false
                                }
                                .padding(vertical = 8.dp)
                                .testTag("timeblock_intent_planned_break"),
                            contentAlignment = Alignment.Center
                        ) {
                            Text(
                                text = "Planned Break",
                                color = if (plannedSelected) RechargeAccentColor else colors.textSecondary,
                                fontSize = 11.5.sp,
                                fontWeight = FontWeight.Bold
                            )
                        }

                        Box(
                            modifier = Modifier
                                .weight(1f)
                                .clip(RoundedCornerShape(9.dp))
                                .background(
                                    if (!plannedSelected) colors.dangerRed.copy(alpha = if (colors.isDark) 0.22f else 0.14f)
                                    else Color.Transparent
                                )
                                .border(
                                    width = if (!plannedSelected) 0.8.dp else 0.dp,
                                    color = if (!plannedSelected) colors.dangerRed else Color.Transparent,
                                    shape = RoundedCornerShape(9.dp)
                                )
                                .clickable {
                                    CaliperSoundManager.playSnap(view)
                                    CaliperHapticManager.tick(context)
                                    markRechargeAsDrift = true
                                }
                                .padding(vertical = 8.dp)
                                .testTag("timeblock_intent_wasted_drift"),
                            contentAlignment = Alignment.Center
                        ) {
                            Text(
                                text = "Wasted / Distracted",
                                color = if (!plannedSelected) colors.dangerRed else colors.textSecondary,
                                fontSize = 11.5.sp,
                                fontWeight = FontWeight.Bold
                            )
                        }
                    }
                }
            }

            // 2. Natural Open Activity Input + Auto-Learning Recent Chips + Optional 1-line Note
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedTextField(
                    value = title,
                    onValueChange = { title = it },
                    placeholder = {
                        Text(
                            text = "Kya kiya? (e.g., Cooking lunch, Market trip, Thermal revision...)",
                            color = colors.textMuted,
                            fontSize = 12.5.sp,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    },
                    singleLine = true,
                    shape = RoundedCornerShape(16.dp),
                    colors = OutlinedTextFieldDefaults.colors(
                        focusedBorderColor = tileAccent,
                        unfocusedBorderColor = colors.border,
                        focusedContainerColor = colors.surfaceVariant,
                        unfocusedContainerColor = colors.surfaceVariant,
                        focusedTextColor = colors.textPrimary,
                        unfocusedTextColor = colors.textPrimary
                    ),
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("timeblock_title_input")
                )

                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    autoChips.forEach { chipText ->
                        val isMatch = title.equals(chipText, ignoreCase = true)
                        Box(
                            modifier = Modifier
                                .clip(RoundedCornerShape(10.dp))
                                .background(
                                    if (isMatch) tileAccent.copy(alpha = 0.16f)
                                    else colors.surfaceVariant
                                )
                                .border(
                                    width = 0.5.dp,
                                    color = if (isMatch) tileAccent else colors.border,
                                    shape = RoundedCornerShape(10.dp)
                                )
                                .clickable {
                                    CaliperSoundManager.playSnap(view)
                                    title = chipText
                                }
                                .padding(horizontal = 10.dp, vertical = 6.dp)
                        ) {
                            Text(
                                text = chipText,
                                color = if (isMatch) tileAccent else colors.textSecondary,
                                fontSize = 11.sp,
                                fontWeight = FontWeight.SemiBold
                            )
                        }
                    }
                }

                OutlinedTextField(
                    value = note,
                    onValueChange = { note = it },
                    placeholder = {
                        Text(
                            text = "Optional note (e.g., with friends, Ch-4 numericals...)",
                            color = colors.textMuted,
                            fontSize = 11.5.sp
                        )
                    },
                    singleLine = true,
                    shape = RoundedCornerShape(14.dp),
                    colors = OutlinedTextFieldDefaults.colors(
                        focusedBorderColor = tileAccent.copy(alpha = 0.7f),
                        unfocusedBorderColor = colors.border.copy(alpha = 0.7f),
                        focusedContainerColor = colors.surfaceVariant.copy(alpha = 0.65f),
                        unfocusedContainerColor = colors.surfaceVariant.copy(alpha = 0.65f),
                        focusedTextColor = colors.textPrimary,
                        unfocusedTextColor = colors.textPrimary
                    ),
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("timeblock_note_input")
                )
            }

            // 3. Start & End Time Pickers + Overnight Toggle + Quick Duration Pills
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(18.dp))
                    .background(colors.surfaceVariant)
                    .border(0.5.dp, colors.border, RoundedCornerShape(18.dp))
                    .padding(14.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    TimeBlockPickerPill(
                        label = if (effectiveOvernight) "Start (Prev Night)" else "Start",
                        value = FocusLogic.formatMinuteOfDay(startMinute, use24HourFormat),
                        accent = tileAccent,
                        testTag = "timeblock_start_picker",
                        onClick = {
                            CaliperSoundManager.playSnap(view)
                            pickingStart = true
                        },
                        modifier = Modifier.weight(1f)
                    )

                    Icon(
                        imageVector = Icons.AutoMirrored.Rounded.ArrowForward,
                        contentDescription = null,
                        tint = colors.textMuted,
                        modifier = Modifier.size(16.dp)
                    )

                    TimeBlockPickerPill(
                        label = if (effectiveOvernight) "Wake / End" else "End",
                        value = FocusLogic.formatMinuteOfDay(endMinute, use24HourFormat),
                        accent = if (isValidRange) tileAccent else colors.dangerRed,
                        testTag = "timeblock_end_picker",
                        onClick = {
                            CaliperSoundManager.playSnap(view)
                            pickingEnd = true
                        },
                        modifier = Modifier.weight(1f)
                    )
                }

                // Quick Duration Pills (+15m, +30m, +1h, +1.5h, +2h)
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(5.dp)
                ) {
                    quickDurations.forEach { (label, mins) ->
                        val rawTarget = startMinute + mins
                        val fits = isOvernight || rawTarget <= 1440
                        val targetEnd = if (rawTarget > 1440) rawTarget % 1440 else rawTarget
                        val isActive = isValidRange && durationMinutes == mins
                        Box(
                            modifier = Modifier
                                .weight(1f)
                                .clip(RoundedCornerShape(10.dp))
                                .background(
                                    when {
                                        !fits -> colors.surface.copy(alpha = 0.5f)
                                        isActive -> tileAccent.copy(alpha = 0.2f)
                                        else -> colors.surface
                                    }
                                )
                                .border(
                                    width = 0.5.dp,
                                    color = if (isActive) tileAccent else colors.border,
                                    shape = RoundedCornerShape(10.dp)
                                )
                                .clickable(enabled = fits) {
                                    CaliperSoundManager.playSnap(view)
                                    CaliperHapticManager.tick(context)
                                    endMinute = targetEnd
                                }
                                .padding(vertical = 8.dp)
                                .testTag("timeblock_dur_$mins"),
                            contentAlignment = Alignment.Center
                        ) {
                            Text(
                                text = label,
                                color = when {
                                    !fits -> colors.textMuted
                                    isActive -> tileAccent
                                    else -> colors.textPrimary
                                },
                                fontSize = 11.sp,
                                fontWeight = FontWeight.Bold
                            )
                        }
                    }
                }

                // Sleep / Overnight quick duration presets when Overnight or Sleep category is active
                if (isOvernight || selectedImpact == TimeImpactType.SLEEP) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        sleepQuickDurations.forEach { (label, mins) ->
                            val targetEnd = (startMinute + mins) % 1440
                            val isActive = isValidRange && durationMinutes == mins
                            Box(
                                modifier = Modifier
                                    .weight(1f)
                                    .clip(RoundedCornerShape(10.dp))
                                    .background(if (isActive) tileAccent.copy(alpha = 0.2f) else colors.surface)
                                    .border(
                                        width = 0.5.dp,
                                        color = if (isActive) tileAccent else colors.border,
                                        shape = RoundedCornerShape(10.dp)
                                    )
                                    .clickable {
                                        CaliperSoundManager.playSnap(view)
                                        CaliperHapticManager.tick(context)
                                        isOvernight = (startMinute + mins) > 1440
                                        endMinute = targetEnd
                                    }
                                    .padding(vertical = 7.dp)
                                    .testTag("timeblock_sleep_dur_$mins"),
                                contentAlignment = Alignment.Center
                            ) {
                                Text(
                                    text = "$label sleep",
                                    color = if (isActive) tileAccent else colors.textSecondary,
                                    fontSize = 10.5.sp,
                                    fontWeight = FontWeight.Bold
                                )
                            }
                        }
                    }
                }

                // Overnight Toggle + Duration Summary
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        text = if (isValidRange) {
                            val suffix = if (effectiveOvernight) " overnight" else ""
                            "Duration: ${FocusLogic.formatMinutesCompact(durationMinutes)}$suffix"
                        } else {
                            if (isOvernight) "Pick distinct start & wake times"
                            else "End time must be after start (or toggle Overnight)"
                        },
                        color = if (isValidRange) colors.textSecondary else colors.dangerRed,
                        fontSize = 11.sp,
                        fontWeight = FontWeight.SemiBold,
                        modifier = Modifier.weight(1f)
                    )

                    Row(
                        modifier = Modifier
                            .clip(RoundedCornerShape(10.dp))
                            .background(if (isOvernight) tileAccent.copy(alpha = 0.16f) else colors.surface)
                            .border(
                                0.5.dp,
                                if (isOvernight) tileAccent else colors.border,
                                RoundedCornerShape(10.dp)
                            )
                            .clickable {
                                CaliperSoundManager.playSnap(view)
                                isOvernight = !isOvernight
                                if (isOvernight && startMinute <= endMinute) {
                                    startMinute = 23 * 60 + 30
                                    endMinute = 6 * 60 + 30
                                } else if (!isOvernight && endMinute <= startMinute) {
                                    endMinute = (startMinute + 60).coerceAtMost(1440)
                                }
                            }
                            .padding(horizontal = 8.dp, vertical = 5.dp)
                            .testTag("timeblock_overnight_toggle"),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(4.dp)
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.Bedtime,
                            contentDescription = "Overnight mode",
                            tint = if (isOvernight) tileAccent else colors.textMuted,
                            modifier = Modifier.size(13.dp)
                        )
                        Text(
                            text = "Overnight",
                            color = if (isOvernight) tileAccent else colors.textSecondary,
                            fontSize = 10.5.sp,
                            fontWeight = FontWeight.Bold
                        )
                    }
                }
            }

            // 4. Save / Delete Actions
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(10.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                if (editingBlock != null && onDelete != null) {
                    OutlinedButton(
                        onClick = {
                            onDelete(editingBlock.id)
                            onDismiss()
                        },
                        shape = RoundedCornerShape(14.dp),
                        border = BorderStroke(0.8.dp, colors.dangerRed.copy(alpha = 0.5f)),
                        colors = ButtonDefaults.outlinedButtonColors(contentColor = colors.dangerRed),
                        modifier = Modifier
                            .height(48.dp)
                            .testTag("timeblock_delete_btn")
                    ) {
                        Icon(Icons.Rounded.DeleteOutline, contentDescription = "Delete", modifier = Modifier.size(18.dp))
                    }
                }

                Button(
                    onClick = {
                        if (!isValidRange) return@Button
                        val finalTitle = title.trim().ifBlank { selectedCategory.name }
                        onSave(
                            startMinute,
                            endMinute,
                            finalTitle,
                            selectedCategory.name,
                            effectiveImpact.key,
                            effectiveOvernight,
                            note.trim(),
                            editingBlock?.id ?: 0L
                        )
                        onDismiss()
                    },
                    enabled = isValidRange,
                    colors = ButtonDefaults.buttonColors(
                        containerColor = tileAccent,
                        contentColor = Color.White
                    ),
                    shape = RoundedCornerShape(14.dp),
                    modifier = Modifier
                        .weight(1f)
                        .height(48.dp)
                        .testTag("timeblock_save_btn")
                ) {
                    Text(
                        text = if (editingBlock != null) "Update Block" else "Save Time Block",
                        fontSize = 14.sp,
                        fontWeight = FontWeight.Bold
                    )
                }
            }
        }
    }

    // Start Time Picker
    if (pickingStart) {
        val state = rememberTimePickerState(
            initialHour = (startMinute / 60).coerceIn(0, 23),
            initialMinute = (startMinute % 60).coerceIn(0, 59),
            is24Hour = use24HourFormat
        )
        AlertDialog(
            onDismissRequest = { pickingStart = false },
            containerColor = colors.surface,
            shape = RoundedCornerShape(22.dp),
            title = { Text("Start Time", color = colors.textPrimary, fontSize = 16.sp, fontWeight = FontWeight.Bold) },
            text = { Box(Modifier.fillMaxWidth(), contentAlignment = Alignment.Center) { TimePicker(state = state) } },
            confirmButton = {
                TextButton(
                    onClick = {
                        val newStart = (state.hour * 60 + state.minute).coerceIn(0, 1439)
                        val prevDuration = if (isValidRange) durationMinutes.coerceIn(15, 720) else 60
                        startMinute = newStart
                        if (!isOvernight && endMinute <= newStart) {
                            if (selectedImpact == TimeImpactType.SLEEP) {
                                isOvernight = true
                            } else {
                                endMinute = (newStart + prevDuration).coerceAtMost(1440)
                            }
                        }
                        pickingStart = false
                    }
                ) {
                    Text("Set", color = colors.primaryAccent, fontWeight = FontWeight.Bold)
                }
            },
            dismissButton = {
                TextButton(onClick = { pickingStart = false }) {
                    Text("Cancel", color = colors.textSecondary)
                }
            }
        )
    }

    // End Time Picker
    if (pickingEnd) {
        val safeEnd = if (endMinute >= 1440) 23 * 60 + 59 else endMinute
        val state = rememberTimePickerState(
            initialHour = (safeEnd / 60).coerceIn(0, 23),
            initialMinute = (safeEnd % 60).coerceIn(0, 59),
            is24Hour = use24HourFormat
        )
        AlertDialog(
            onDismissRequest = { pickingEnd = false },
            containerColor = colors.surface,
            shape = RoundedCornerShape(22.dp),
            title = { Text("End Time", color = colors.textPrimary, fontSize = 16.sp, fontWeight = FontWeight.Bold) },
            text = { Box(Modifier.fillMaxWidth(), contentAlignment = Alignment.Center) { TimePicker(state = state) } },
            confirmButton = {
                TextButton(
                    onClick = {
                        val picked = state.hour * 60 + state.minute
                        if (!isOvernight && picked == 0 && startMinute > 0) {
                            endMinute = 1440
                        } else {
                            endMinute = picked
                            if (selectedImpact == TimeImpactType.SLEEP && startMinute > picked) {
                                isOvernight = true
                            }
                        }
                        pickingEnd = false
                    }
                ) {
                    Text("Set", color = colors.primaryAccent, fontWeight = FontWeight.Bold)
                }
            },
            dismissButton = {
                TextButton(onClick = { pickingEnd = false }) {
                    Text("Cancel", color = colors.textSecondary)
                }
            }
        )
    }

    // Inline/Modal "+ Add" Custom Time Category Dialog
    if (showCreateCategoryDialog) {
        TimeCategoryEditorDialog(
            existingCategory = null,
            onDismiss = { showCreateCategoryDialog = false },
            onSave = { newName, impact, hex ->
                onCreateCategory(newName, impact.key, hex) { created ->
                    selectedCategoryName = created.name
                }
                showCreateCategoryDialog = false
            },
            onDeleteOrHide = null
        )
    }

    // Long-Press Edit / Hide / Delete Category Dialog
    managingCategory?.let { cat ->
        TimeCategoryEditorDialog(
            existingCategory = cat,
            onDismiss = { managingCategory = null },
            onSave = { updatedName, impact, hex ->
                val updated = cat.copy(
                    name = updatedName,
                    impactType = impact.key,
                    colorHex = hex
                )
                onUpdateCategory(updated)
                if (selectedCategoryName.equals(cat.name, ignoreCase = true)) {
                    selectedCategoryName = updated.name
                }
                managingCategory = null
            },
            onDeleteOrHide = {
                onHideOrDeleteCategory(cat)
                if (selectedCategoryName.equals(cat.name, ignoreCase = true)) {
                    selectedCategoryName = activeCategories.firstOrNull { it.id != cat.id }?.name ?: "Self-Study"
                }
                managingCategory = null
            }
        )
    }
}

@Composable
private fun TimeCategoryEditorDialog(
    existingCategory: TimeCategoryEntity?,
    onDismiss: () -> Unit,
    onSave: (name: String, impactType: TimeImpactType, colorHex: String) -> Unit,
    onDeleteOrHide: (() -> Unit)?
) {
    val colors = CaliperTheme.colors
    var name by remember(existingCategory) { mutableStateOf(existingCategory?.name ?: "") }
    var impact by remember(existingCategory) {
        mutableStateOf(TimeImpactType.fromKey(existingCategory?.impactType) ?: TimeImpactType.ESSENTIAL)
    }
    var selectedHex by remember(existingCategory) {
        mutableStateOf(existingCategory?.colorHex ?: FocusLogic.defaultColorHexForImpact(impact))
    }

    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = colors.surface,
        shape = RoundedCornerShape(22.dp),
        title = {
            Text(
                text = if (existingCategory == null) "New Time Tile" else "Edit Time Tile",
                color = colors.textPrimary,
                fontSize = 16.sp,
                fontWeight = FontWeight.Bold
            )
        },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                OutlinedTextField(
                    value = name,
                    onValueChange = { name = it },
                    placeholder = { Text("e.g., Library, Chai Break, Guitar", color = colors.textMuted, fontSize = 12.5.sp) },
                    singleLine = true,
                    shape = RoundedCornerShape(14.dp),
                    colors = OutlinedTextFieldDefaults.colors(
                        focusedBorderColor = colors.primaryAccent,
                        unfocusedBorderColor = colors.border,
                        focusedContainerColor = colors.surfaceVariant,
                        unfocusedContainerColor = colors.surfaceVariant,
                        focusedTextColor = colors.textPrimary,
                        unfocusedTextColor = colors.textPrimary
                    ),
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("custom_category_name_input")
                )

                Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    Text(
                        text = "Impact Group",
                        color = colors.textSecondary,
                        fontSize = 11.sp,
                        fontWeight = FontWeight.SemiBold
                    )
                    @OptIn(ExperimentalLayoutApi::class)
                    FlowRow(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                        verticalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        TimeImpactType.entries.forEach { group ->
                            val isChosen = impact == group
                            val groupColor = when (group) {
                                TimeImpactType.PRODUCTIVE -> colors.safeGreen
                                TimeImpactType.ESSENTIAL -> colors.warnAmber
                                TimeImpactType.RECHARGE -> RechargeAccentColor
                                TimeImpactType.SLEEP -> SleepAccentColor
                                TimeImpactType.LEAK -> colors.dangerRed
                            }
                            Box(
                                modifier = Modifier
                                    .clip(RoundedCornerShape(10.dp))
                                    .background(if (isChosen) groupColor.copy(alpha = 0.2f) else colors.surfaceVariant)
                                    .border(
                                        width = if (isChosen) 1.dp else 0.5.dp,
                                        color = if (isChosen) groupColor else colors.border,
                                        shape = RoundedCornerShape(10.dp)
                                    )
                                    .clickable {
                                        impact = group
                                        if (existingCategory == null) {
                                            selectedHex = FocusLogic.defaultColorHexForImpact(group)
                                        }
                                    }
                                    .padding(horizontal = 10.dp, vertical = 7.dp),
                                contentAlignment = Alignment.Center
                            ) {
                                Text(
                                    text = group.label,
                                    color = if (isChosen) groupColor else colors.textSecondary,
                                    fontSize = 10.5.sp,
                                    fontWeight = FontWeight.Bold
                                )
                            }
                        }
                    }
                }

                Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    Text(
                        text = "Accent Color",
                        color = colors.textSecondary,
                        fontSize = 11.sp,
                        fontWeight = FontWeight.SemiBold
                    )
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .horizontalScroll(rememberScrollState()),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        CustomCategoryColorPalette.forEach { hex ->
                            val c = parseHexColorSafe(hex, colors.primaryAccent)
                            val chosen = selectedHex.equals(hex, ignoreCase = true)
                            Box(
                                modifier = Modifier
                                    .size(28.dp)
                                    .clip(CircleShape)
                                    .background(c)
                                    .border(
                                        width = if (chosen) 2.5.dp else 0.dp,
                                        color = if (chosen) colors.textPrimary else Color.Transparent,
                                        shape = CircleShape
                                    )
                                    .clickable { selectedHex = hex },
                                contentAlignment = Alignment.Center
                            ) {
                                if (chosen) {
                                    Icon(
                                        imageVector = Icons.Rounded.Check,
                                        contentDescription = "Selected color",
                                        tint = Color.White,
                                        modifier = Modifier.size(14.dp)
                                    )
                                }
                            }
                        }
                    }
                }

                if (existingCategory != null && onDeleteOrHide != null) {
                    TextButton(
                        onClick = onDeleteOrHide,
                        colors = ButtonDefaults.textButtonColors(contentColor = colors.dangerRed),
                        contentPadding = PaddingValues(horizontal = 4.dp, vertical = 2.dp)
                    ) {
                        Icon(
                            imageVector = if (existingCategory.isDefault) Icons.Rounded.VisibilityOff else Icons.Rounded.DeleteOutline,
                            contentDescription = null,
                            modifier = Modifier.size(16.dp)
                        )
                        Spacer(modifier = Modifier.width(6.dp))
                        Text(
                            text = if (existingCategory.isDefault) "Hide Default Tile" else "Delete Custom Tile",
                            fontSize = 12.sp,
                            fontWeight = FontWeight.Bold
                        )
                    }
                }
            }
        },
        confirmButton = {
            Button(
                onClick = {
                    val clean = name.trim()
                    if (clean.isNotEmpty()) onSave(clean, impact, selectedHex)
                },
                enabled = name.trim().isNotEmpty(),
                colors = ButtonDefaults.buttonColors(
                    containerColor = colors.primaryAccent,
                    contentColor = colors.onPrimaryAccent
                ),
                shape = RoundedCornerShape(12.dp)
            ) {
                Text(if (existingCategory == null) "Create" else "Save", fontWeight = FontWeight.Bold)
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) {
                Text("Cancel", color = colors.textSecondary)
            }
        }
    )
}

@Composable
private fun TimeBlockPickerPill(
    label: String,
    value: String,
    accent: Color,
    testTag: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    val colors = CaliperTheme.colors
    Column(
        modifier = modifier
            .clip(RoundedCornerShape(12.dp))
            .background(colors.surface)
            .border(0.6.dp, accent.copy(alpha = 0.4f), RoundedCornerShape(12.dp))
            .clickable(onClick = onClick)
            .padding(horizontal = 12.dp, vertical = 9.dp)
            .testTag(testTag)
    ) {
        Text(
            text = label,
            color = colors.textMuted,
            fontSize = 9.5.sp,
            fontWeight = FontWeight.SemiBold,
            maxLines = 1
        )
        Text(
            text = value,
            color = colors.textPrimary,
            fontSize = 13.5.sp,
            fontWeight = FontWeight.Bold,
            maxLines = 1
        )
    }
}
