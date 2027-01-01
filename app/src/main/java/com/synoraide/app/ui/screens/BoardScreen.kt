package com.synoraide.app.ui.screens

import androidx.compose.animation.*
import androidx.compose.animation.core.*
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import androidx.compose.material.icons.outlined.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.input.nestedscroll.NestedScrollConnection
import androidx.compose.ui.input.nestedscroll.NestedScrollSource
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.layout.layout
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Velocity
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.synoraide.app.ui.viewmodel.ArduinoBoard
import com.synoraide.app.ui.viewmodel.IdeViewModel
import kotlin.math.roundToInt

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun BoardScreen(
    viewModel: IdeViewModel,
    modifier: Modifier = Modifier
) {
    val allBoards by viewModel.allBoards.collectAsStateWithLifecycle()
    val activeFqbn by viewModel.boardFqbn.collectAsStateWithLifecycle()
    val isProcessing by viewModel.isProcessing.collectAsStateWithLifecycle()
    
    // Interactive progress states
    val installingBoardFqbn by viewModel.installingBoardFqbn.collectAsStateWithLifecycle()
    val updatingBoardFqbn by viewModel.updatingBoardFqbn.collectAsStateWithLifecycle()
    val installingProgress by viewModel.installingProgress.collectAsStateWithLifecycle()
    val installingStatusText by viewModel.installingStatusText.collectAsStateWithLifecycle()

    var searchQuery by remember { mutableStateOf("") }
    var selectedCategory by remember { mutableStateOf("All") }
    var selectedStatus by remember { mutableStateOf("All") }
    
    // Confirmation Dialog State
    var boardToUninstall by remember { mutableStateOf<ArduinoBoard?>(null) }
    var showUrlDialog by remember { mutableStateOf(false) }
    val boardManagerUrls by viewModel.boardManagerUrls.collectAsStateWithLifecycle()

    val listState = rememberLazyListState()
    val categories = listOf(
        "All",
        "Arduino",
        "ESP8266",
        "ESP32 / Espressif",
        "STM32",
        "Raspberry Pi",
        "Teensy",
        "BBC micro:bit",
        "Seeed Studio",
        "Other Boards"
    )

    val statuses = listOf("All", "Installed", "Not Installed")

    val filteredBoards = remember(allBoards, searchQuery, selectedCategory, selectedStatus) {
        allBoards.filter { board ->
            val matchesSearch = searchQuery.isBlank() || 
                    board.name.contains(searchQuery, ignoreCase = true) || 
                    board.fqbn.contains(searchQuery, ignoreCase = true) ||
                    board.description.contains(searchQuery, ignoreCase = true)
            
            val matchesCategory = selectedCategory == "All" || board.category == selectedCategory
            
            val matchesStatus = when (selectedStatus) {
                "All" -> true
                "Installed" -> board.isInstalled
                "Not Installed" -> !board.isInstalled
                else -> true
            }
            
            matchesSearch && matchesCategory && matchesStatus
        }.sortedWith(
            compareByDescending<ArduinoBoard> { it.isInstalled }
                .thenBy { it.name }
        )
    }

    val isOnline by viewModel.isOnline.collectAsStateWithLifecycle()

    val boardsByCategory = remember(filteredBoards) {
        filteredBoards.groupBy { it.category }
    }

    // Category Brand Colors
    fun getCategoryColor(category: String): Color {
        return when (category) {
            "Arduino" -> Color(0xFF00979D) // Official Arduino Teal
            "ESP8266" -> Color(0xFFE77C24) // ESP Orange
            "ESP32 / Espressif" -> Color(0xFFE7353F) // Espressif Red
            "STM32" -> Color(0xFF03234B) // STMicroelectronics Dark Blue
            "Raspberry Pi" -> Color(0xFFC51A4A) // Raspberry Red
            "Teensy" -> Color(0xFF5A189A) // Teensy Purple
            "BBC micro:bit" -> Color(0xFF2EC4B6) // Microbit Mint
            "Seeed Studio" -> Color(0xFF40916C) // Seeed Green
            else -> Color(0xFF6C757D) // Other Slate
        }
    }

    Column(
        modifier = modifier
            .fillMaxSize()
            .background(MaterialTheme.colorScheme.background)
            .padding(horizontal = 16.dp, vertical = 12.dp)
    ) {
        Text(
            text = "BOARD MANAGER",
            fontSize = 14.sp,
            fontWeight = FontWeight.Medium,
            color = MaterialTheme.colorScheme.onBackground,
            letterSpacing = 1.sp,
            modifier = Modifier.padding(bottom = 12.dp)
        )

        // Search Bar Container
        Box(
            modifier = Modifier.fillMaxWidth()
        ) {
            // Compact Search Bar with Scan/Auto-Detect Button
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(bottom = 8.dp),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                var isFocused by remember { mutableStateOf(false) }
                BasicTextField(
                    value = searchQuery,
                    onValueChange = { searchQuery = it },
                    textStyle = MaterialTheme.typography.bodyMedium.copy(color = MaterialTheme.colorScheme.onBackground),
                    cursorBrush = SolidColor(MaterialTheme.colorScheme.primary),
                    singleLine = true,
                    modifier = Modifier
                        .weight(1f)
                        .height(38.dp)
                        .border(
                            width = 1.dp,
                            color = if (isFocused) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.outline.copy(alpha = 0.4f),
                            shape = RoundedCornerShape(8.dp)
                        )
                        .background(MaterialTheme.colorScheme.surface, shape = RoundedCornerShape(8.dp)),
                    decorationBox = { innerTextField ->
                        Row(
                            modifier = Modifier
                                .fillMaxSize()
                                .padding(horizontal = 10.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Icon(
                                imageVector = Icons.Default.Search,
                                contentDescription = "Search",
                                tint = Color(0xFF938F99),
                                modifier = Modifier.size(16.dp)
                            )
                            Spacer(modifier = Modifier.width(6.dp))
                            Box(
                                modifier = Modifier.weight(1f),
                                contentAlignment = Alignment.CenterStart
                            ) {
                                if (searchQuery.isEmpty()) {
                                    Text(
                                        text = "Search boards (Uno, Pico, ESP32...)",
                                        color = Color(0xFF938F99),
                                        fontSize = 13.sp,
                                        maxLines = 1
                                    )
                                }
                                innerTextField()
                            }
                        }
                    }
                )

                Button(
                    onClick = { viewModel.autoDetectBoard() },
                    colors = ButtonDefaults.buttonColors(
                        containerColor = MaterialTheme.colorScheme.primaryContainer,
                        contentColor = MaterialTheme.colorScheme.onPrimaryContainer
                    ),
                    contentPadding = PaddingValues(horizontal = 10.dp, vertical = 0.dp),
                    modifier = Modifier.height(38.dp).testTag("scan_board_button")
                ) {
                    Icon(
                        imageVector = Icons.Default.Refresh,
                        contentDescription = "Auto-detect board via USB OTG",
                        modifier = Modifier.size(14.dp)
                    )
                    Spacer(modifier = Modifier.width(4.dp))
                    Text("SCAN", fontSize = 11.sp, fontWeight = FontWeight.Bold)
                }
            }
        }

        // Horizontal Category Filter Row
        Text(
            text = "CATEGORIES",
            fontSize = 10.sp,
            fontWeight = FontWeight.Bold,
            color = MaterialTheme.colorScheme.primary,
            letterSpacing = 0.5.sp,
            modifier = Modifier.padding(top = 4.dp, bottom = 4.dp)
        )
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .horizontalScroll(rememberScrollState())
                .padding(bottom = 6.dp),
            horizontalArrangement = Arrangement.spacedBy(6.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            categories.forEach { category ->
                val isSelected = selectedCategory == category
                FilterChip(
                    selected = isSelected,
                    onClick = { selectedCategory = category },
                    label = { Text(category, fontSize = 11.sp) },
                    colors = FilterChipDefaults.filterChipColors(
                        selectedContainerColor = getCategoryColor(category).copy(alpha = 0.15f),
                        selectedLabelColor = if (category == "All") MaterialTheme.colorScheme.primary else getCategoryColor(category),
                        selectedLeadingIconColor = getCategoryColor(category)
                    ),
                    modifier = Modifier.height(28.dp)
                )
            }

            FilterChip(
                selected = false,
                onClick = { showUrlDialog = true },
                label = { Text("+ URL", fontSize = 11.sp, fontWeight = FontWeight.Bold) },
                leadingIcon = {
                    Icon(
                        imageVector = Icons.Default.Add,
                        contentDescription = "Add Board URL",
                        modifier = Modifier.size(14.dp)
                    )
                },
                colors = FilterChipDefaults.filterChipColors(
                    containerColor = MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.5f),
                    labelColor = MaterialTheme.colorScheme.onPrimaryContainer
                ),
                modifier = Modifier.height(28.dp).testTag("add_board_url_chip")
            )
        }

        // Horizontal Status Filter Row
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(bottom = 8.dp),
            horizontalArrangement = Arrangement.spacedBy(6.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text(
                text = "STATUS:",
                fontSize = 10.sp,
                fontWeight = FontWeight.Bold,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.padding(end = 4.dp)
            )
            statuses.forEach { status ->
                val isSelected = selectedStatus == status
                ElevatedFilterChip(
                    selected = isSelected,
                    onClick = { selectedStatus = status },
                    label = { Text(status, fontSize = 11.sp) },
                    modifier = Modifier.height(28.dp).testTag("filter_${status.lowercase().replace(" ", "_")}")
                )
            }
        }

        if (isProcessing) {
            Card(
                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.3f)),
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(bottom = 12.dp)
            ) {
                Row(
                    modifier = Modifier.padding(12.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    CircularProgressIndicator(modifier = Modifier.size(16.dp), strokeWidth = 1.5.dp, color = MaterialTheme.colorScheme.primary)
                    Spacer(modifier = Modifier.width(12.dp))
                    Text("Auto-detecting board signature...", color = MaterialTheme.colorScheme.onSurfaceVariant, fontSize = 12.sp)
                }
            }
        }

        // Sticky Headers & Dynamic Board Lists Grouped by Category
        LazyColumn(
            state = listState,
            verticalArrangement = Arrangement.spacedBy(8.dp),
            modifier = Modifier.weight(1f)
        ) {
            if (filteredBoards.isEmpty()) {
                item {
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(top = 40.dp),
                        contentAlignment = Alignment.Center
                    ) {
                        Column(horizontalAlignment = Alignment.CenterHorizontally) {
                            Icon(
                                imageVector = Icons.Default.Build,
                                contentDescription = null,
                                tint = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.2f),
                                modifier = Modifier.size(48.dp)
                            )
                            Spacer(modifier = Modifier.height(8.dp))
                            Text("No matching boards found.", color = MaterialTheme.colorScheme.onSurfaceVariant, fontSize = 13.sp)
                        }
                    }
                }
            } else {
                // Group by Category and display headers
                categories.filter { it != "All" }.forEach { categoryName ->
                    val boardsInGroup = boardsByCategory[categoryName]
                    if (!boardsInGroup.isNullOrEmpty()) {
                        item {
                            Surface(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(vertical = 4.dp),
                                color = MaterialTheme.colorScheme.background
                            ) {
                                Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                    modifier = Modifier.padding(vertical = 4.dp)
                                ) {
                                    Box(
                                        modifier = Modifier
                                            .size(width = 4.dp, height = 14.dp)
                                            .clip(RoundedCornerShape(2.dp))
                                            .background(getCategoryColor(categoryName))
                                    )
                                    Spacer(modifier = Modifier.width(8.dp))
                                    Text(
                                        text = categoryName.uppercase(),
                                        fontSize = 11.sp,
                                        fontWeight = FontWeight.Bold,
                                        color = getCategoryColor(categoryName),
                                        letterSpacing = 0.5.sp
                                    )
                                    Spacer(modifier = Modifier.width(6.dp))
                                    Badge(
                                        containerColor = getCategoryColor(categoryName).copy(alpha = 0.1f),
                                        contentColor = getCategoryColor(categoryName),
                                        modifier = Modifier.padding(bottom = 2.dp)
                                    ) {
                                        Text("${boardsInGroup.size}")
                                    }
                                }
                            }
                        }

                        items(boardsInGroup, key = { it.fqbn }) { board ->
                            BoardCardItem(
                                board = board,
                                activeFqbn = activeFqbn,
                                installingBoardFqbn = installingBoardFqbn,
                                updatingBoardFqbn = updatingBoardFqbn,
                                installingProgress = installingProgress,
                                installingStatusText = installingStatusText,
                                categoryColor = getCategoryColor(board.category),
                                onOpen = { viewModel.selectBoard(board) },
                                onInstall = { viewModel.installBoardSimulated(board) },
                                onUninstall = { boardToUninstall = board },
                                onUpdate = { viewModel.updateBoardSimulated(board) }
                            )
                        }
                    }
                }
            }
        }
    }

    // Confirmation Dialog for Uninstall
    if (boardToUninstall != null) {
        val board = boardToUninstall!!
        AlertDialog(
            onDismissRequest = { boardToUninstall = null },
            title = { Text("Uninstall Board Package?") },
            text = { Text("Are you sure you want to uninstall the board package for '${board.name}'? This will remove all simulated core toolchains and definitions.") },
            confirmButton = {
                TextButton(
                    onClick = {
                        viewModel.uninstallBoardSimulated(board)
                        boardToUninstall = null
                    },
                    colors = ButtonDefaults.textButtonColors(contentColor = MaterialTheme.colorScheme.error)
                ) {
                    Text("UNINSTALL", fontWeight = FontWeight.Bold)
                }
            },
            dismissButton = {
                TextButton(onClick = { boardToUninstall = null }) {
                    Text("CANCEL")
                }
            }
        )
    }

    if (showUrlDialog) {
        AlertDialog(
            onDismissRequest = { showUrlDialog = false },
            title = {
                Text(
                    text = "Additional Board Manager URLs",
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.Bold
                )
            },
            text = {
                Column(
                    modifier = Modifier.fillMaxWidth(),
                    verticalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    Text(
                        text = "Add third-party board manager URLs (e.g. for ESP32, ESP8266, Adafruit) to install custom board cores dynamically.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    
                    var newUrl by remember { mutableStateOf("") }
                    
                    OutlinedTextField(
                        value = newUrl,
                        onValueChange = { newUrl = it },
                        label = { Text("Enter Index URL (.json)") },
                        placeholder = { Text("https://example.com/package_index.json") },
                        singleLine = true,
                        trailingIcon = {
                            if (newUrl.isNotBlank()) {
                                IconButton(onClick = { newUrl = "" }) {
                                    Icon(Icons.Default.Clear, contentDescription = "Clear")
                                }
                            }
                        },
                        modifier = Modifier.fillMaxWidth().testTag("board_url_input_field")
                    )

                    Text(
                        text = "SUGGESTED CORES:",
                        fontSize = 10.sp,
                        fontWeight = FontWeight.Bold,
                        color = MaterialTheme.colorScheme.primary,
                        letterSpacing = 0.5.sp
                    )
                    Row(
                        modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        val suggestions = listOf(
                            "ESP32 Core" to "https://raw.githubusercontent.com/espressif/arduino-esp32/gh-pages/package_esp32_index.json",
                            "ESP8266 Core" to "https://arduino.esp8266.com/stable/package_esp8266com_index.json",
                            "Adafruit Boards" to "https://adafruit.github.io/arduino-board-index/package_adafruit_index.json"
                        )
                        suggestions.forEach { (name, url) ->
                            val alreadyAdded = boardManagerUrls.contains(url)
                            ElevatedFilterChip(
                                selected = alreadyAdded,
                                onClick = {
                                    if (!alreadyAdded) {
                                        newUrl = url
                                    }
                                },
                                label = { Text(name, fontSize = 10.sp) },
                                leadingIcon = {
                                    if (alreadyAdded) {
                                        Icon(Icons.Default.Check, contentDescription = "Added", modifier = Modifier.size(12.dp))
                                    }
                                },
                                modifier = Modifier.height(26.dp)
                            )
                        }
                    }

                    Button(
                        onClick = {
                            if (newUrl.isNotBlank()) {
                                viewModel.addBoardManagerUrl(newUrl.trim())
                                newUrl = ""
                            }
                        },
                        enabled = newUrl.isNotBlank(),
                        modifier = Modifier.align(Alignment.End).testTag("add_board_url_button")
                    ) {
                        Icon(Icons.Default.Add, contentDescription = null, modifier = Modifier.size(16.dp))
                        Spacer(modifier = Modifier.width(4.dp))
                        Text("Add URL", fontSize = 12.sp)
                    }

                    if (boardManagerUrls.isNotEmpty()) {
                        Divider(modifier = Modifier.padding(vertical = 4.dp))
                        Text(
                            text = "CONFIGURED URLS (${boardManagerUrls.size}):",
                            fontSize = 10.sp,
                            fontWeight = FontWeight.Bold,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                        LazyColumn(
                            modifier = Modifier.heightIn(max = 140.dp).fillMaxWidth(),
                            verticalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            items(boardManagerUrls.toList()) { url: String ->
                                Card(
                                    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.5f)),
                                    shape = RoundedCornerShape(6.dp),
                                    modifier = Modifier.fillMaxWidth()
                                ) {
                                    Row(
                                        modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp),
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.SpaceBetween
                                    ) {
                                        Text(
                                            text = url,
                                            fontSize = 11.sp,
                                            maxLines = 1,
                                            modifier = Modifier.weight(1f).padding(end = 8.dp)
                                        )
                                        IconButton(
                                            onClick = { viewModel.removeBoardManagerUrl(url) },
                                            modifier = Modifier.size(24.dp).testTag("remove_url_button")
                                        ) {
                                            Icon(
                                                imageVector = Icons.Default.Delete,
                                                contentDescription = "Delete",
                                                tint = MaterialTheme.colorScheme.error,
                                                modifier = Modifier.size(14.dp)
                                            )
                                        }
                                    }
                                }
                            }
                        }
                    }
                }
            },
            confirmButton = {
                TextButton(onClick = { showUrlDialog = false }) {
                    Text("Close")
                }
            }
        )
    }
}

@Composable
fun BoardCardItem(
    board: ArduinoBoard,
    activeFqbn: String,
    installingBoardFqbn: String?,
    updatingBoardFqbn: String?,
    installingProgress: Float,
    installingStatusText: String,
    categoryColor: Color,
    onOpen: () -> Unit,
    onInstall: () -> Unit,
    onUninstall: () -> Unit,
    onUpdate: () -> Unit
) {
    val isActive = board.fqbn == activeFqbn
    val isInstalling = installingBoardFqbn == board.fqbn
    val isUpdating = updatingBoardFqbn == board.fqbn
    val isAnyActionBusy = installingBoardFqbn != null || updatingBoardFqbn != null

    Card(
        modifier = Modifier
            .fillMaxWidth()
            .border(
                width = if (isActive) 1.5.dp else 1.dp,
                color = if (isActive) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.outline.copy(alpha = 0.2f),
                shape = RoundedCornerShape(10.dp)
            )
            .testTag("board_card_${board.fqbn.replace(":", "_")}"),
        shape = RoundedCornerShape(10.dp),
        colors = CardDefaults.cardColors(
            containerColor = if (isActive) MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.1f) else MaterialTheme.colorScheme.surface
        )
    ) {
        Row(modifier = Modifier.fillMaxWidth().height(IntrinsicSize.Min)) {
            // Left color-coded strip representing Category
            Box(
                modifier = Modifier
                    .fillMaxHeight()
                    .width(5.dp)
                    .background(categoryColor)
            )

            Column(
                modifier = Modifier
                    .weight(1f)
                    .padding(12.dp)
            ) {
                // Header Row (Name + Brand Chip + Active/Status Indicator)
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Row(
                        modifier = Modifier.weight(1f),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        // Category Icon with Color Tint
                        Box(
                            modifier = Modifier
                                .size(24.dp)
                                .clip(RoundedCornerShape(6.dp))
                                .background(categoryColor.copy(alpha = 0.1f)),
                            contentAlignment = Alignment.Center
                        ) {
                            Icon(
                                imageVector = if (board.category == "Arduino") Icons.Default.Build else Icons.Default.Settings,
                                contentDescription = null,
                                tint = categoryColor,
                                modifier = Modifier.size(14.dp)
                            )
                        }
                        Spacer(modifier = Modifier.width(8.dp))
                        Text(
                            text = board.name,
                            fontSize = 14.sp,
                            fontWeight = FontWeight.SemiBold,
                            color = MaterialTheme.colorScheme.onBackground,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }

                    // Status Badge
                    if (isActive) {
                        Card(
                            colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.primary),
                            shape = RoundedCornerShape(4.dp),
                            modifier = Modifier.testTag("active_badge_${board.fqbn.replace(":", "_")}")
                        ) {
                            Row(
                                modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Icon(
                                    imageVector = Icons.Default.Check,
                                    contentDescription = "Active",
                                    tint = MaterialTheme.colorScheme.onPrimary,
                                    modifier = Modifier.size(10.dp)
                                )
                                Spacer(modifier = Modifier.width(3.dp))
                                Text(
                                    "ACTIVE",
                                    fontSize = 9.sp,
                                    fontWeight = FontWeight.Bold,
                                    color = MaterialTheme.colorScheme.onPrimary
                                )
                            }
                        }
                    } else if (board.isInstalled) {
                        Card(
                            colors = CardDefaults.cardColors(containerColor = Color(0xFF2E7D32).copy(alpha = 0.1f)),
                            shape = RoundedCornerShape(4.dp)
                        ) {
                            Text(
                                text = "INSTALLED",
                                fontSize = 9.sp,
                                fontWeight = FontWeight.Bold,
                                color = Color(0xFF2E7D32),
                                modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp)
                            )
                        }
                    } else {
                        Card(
                            colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.outline.copy(alpha = 0.1f)),
                            shape = RoundedCornerShape(4.dp)
                        ) {
                            Text(
                                "NOT INSTALLED",
                                fontSize = 9.sp,
                                fontWeight = FontWeight.Medium,
                                color = MaterialTheme.colorScheme.outline,
                                modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp)
                            )
                        }
                    }
                }

                Spacer(modifier = Modifier.height(4.dp))

                // FQBN
                Text(
                    text = "FQBN: ${board.fqbn}",
                    color = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.7f),
                    fontSize = 11.sp,
                    fontFamily = FontFamily.Monospace,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )

                // Description
                Text(
                    text = board.description,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    fontSize = 11.2.sp,
                    lineHeight = 15.sp,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.padding(vertical = 4.dp)
                )

                // Interactive Progress State (Downloading/Installing/Updating)
                if (isInstalling || isUpdating) {
                    val label = if (isInstalling) "Installing..." else "Updating..."
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(vertical = 6.dp)
                            .animateContentSize()
                    ) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                CircularProgressIndicator(
                                    modifier = Modifier.size(12.dp),
                                    strokeWidth = 1.5.dp,
                                    color = MaterialTheme.colorScheme.primary
                                )
                                Spacer(modifier = Modifier.width(6.dp))
                                Text(
                                    text = installingStatusText,
                                    fontSize = 11.sp,
                                    fontWeight = FontWeight.Medium,
                                    color = MaterialTheme.colorScheme.primary
                                )
                            }
                            Text(
                                text = "${(installingProgress * 100).toInt()}%",
                                fontSize = 11.sp,
                                fontWeight = FontWeight.Bold,
                                color = MaterialTheme.colorScheme.primary
                            )
                        }
                        Spacer(modifier = Modifier.height(4.dp))
                        LinearProgressIndicator(
                            progress = { installingProgress },
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(4.dp)
                                .clip(RoundedCornerShape(2.dp)),
                            color = MaterialTheme.colorScheme.primary,
                            trackColor = MaterialTheme.colorScheme.outline.copy(alpha = 0.15f)
                        )
                    }
                } else {
                    // Actions Bar (Version info + Buttons)
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(top = 4.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        // Left: Version Number
                        if (board.isInstalled) {
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                Icon(
                                    imageVector = Icons.Default.Info,
                                    contentDescription = null,
                                    tint = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.6f),
                                    modifier = Modifier.size(12.dp)
                                )
                                Spacer(modifier = Modifier.width(4.dp))
                                Text(
                                    text = "v${board.version}",
                                    fontSize = 11.sp,
                                    fontWeight = FontWeight.Medium,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                                if (board.version < board.latestVersion) {
                                    Spacer(modifier = Modifier.width(6.dp))
                                    Card(
                                        colors = CardDefaults.cardColors(containerColor = Color(0xFFFF9800).copy(alpha = 0.12f)),
                                        shape = RoundedCornerShape(4.dp)
                                    ) {
                                        Text(
                                            "Update available (v${board.latestVersion})",
                                            fontSize = 9.sp,
                                            fontWeight = FontWeight.Bold,
                                            color = Color(0xFFE65100),
                                            modifier = Modifier.padding(horizontal = 4.dp, vertical = 2.dp)
                                        )
                                    }
                                }
                            }
                        } else {
                            Text(
                                text = "Latest: v${board.latestVersion}",
                                fontSize = 11.sp,
                                color = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.6f)
                            )
                        }

                        // Right: Responsive Action Buttons
                        Row(
                            horizontalArrangement = Arrangement.spacedBy(6.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            if (!board.isInstalled) {
                                Button(
                                    onClick = onInstall,
                                    enabled = !isAnyActionBusy,
                                    colors = ButtonDefaults.buttonColors(
                                        containerColor = categoryColor,
                                        contentColor = Color.White
                                    ),
                                    contentPadding = PaddingValues(horizontal = 10.dp, vertical = 4.dp),
                                    modifier = Modifier.height(28.dp).testTag("install_${board.fqbn.replace(":", "_")}")
                                ) {
                                    Icon(
                                        imageVector = Icons.Default.Add,
                                        contentDescription = null,
                                        modifier = Modifier.size(11.dp),
                                        tint = Color.White
                                    )
                                    Spacer(modifier = Modifier.width(4.dp))
                                    Text("INSTALL", fontSize = 10.sp, fontWeight = FontWeight.Bold)
                                }
                            } else {
                                // Update Button (shows up when a newer version is available)
                                if (board.version < board.latestVersion) {
                                    Button(
                                        onClick = onUpdate,
                                        enabled = !isAnyActionBusy,
                                        colors = ButtonDefaults.buttonColors(
                                            containerColor = Color(0xFFFF9800),
                                            contentColor = Color.White
                                        ),
                                        contentPadding = PaddingValues(horizontal = 10.dp, vertical = 4.dp),
                                        modifier = Modifier.height(28.dp).testTag("update_${board.fqbn.replace(":", "_")}")
                                    ) {
                                        Icon(
                                            imageVector = Icons.Default.Refresh,
                                            contentDescription = null,
                                            modifier = Modifier.size(11.dp),
                                            tint = Color.White
                                        )
                                        Spacer(modifier = Modifier.width(4.dp))
                                        Text("UPDATE", fontSize = 10.sp, fontWeight = FontWeight.Bold)
                                    }
                                }

                                // Uninstall Button
                                OutlinedButton(
                                    onClick = onUninstall,
                                    enabled = !isAnyActionBusy,
                                    colors = ButtonDefaults.outlinedButtonColors(
                                        contentColor = MaterialTheme.colorScheme.error
                                    ),
                                    border = ButtonDefaults.outlinedButtonBorder().copy(
                                        brush = SolidColor(MaterialTheme.colorScheme.error.copy(alpha = 0.4f))
                                    ),
                                    contentPadding = PaddingValues(horizontal = 8.dp, vertical = 4.dp),
                                    modifier = Modifier.height(28.dp).testTag("uninstall_${board.fqbn.replace(":", "_")}")
                                ) {
                                    Icon(
                                        imageVector = Icons.Outlined.Delete,
                                        contentDescription = "Uninstall Board",
                                        modifier = Modifier.size(12.dp)
                                    )
                                    Spacer(modifier = Modifier.width(3.dp))
                                    Text("UNINSTALL", fontSize = 10.sp, fontWeight = FontWeight.SemiBold)
                                }

                                // Open / Select Button
                                Button(
                                    onClick = onOpen,
                                    enabled = !isActive && !isAnyActionBusy,
                                    colors = ButtonDefaults.buttonColors(
                                        containerColor = if (isActive) MaterialTheme.colorScheme.primary.copy(alpha = 0.5f) else MaterialTheme.colorScheme.primary,
                                        contentColor = MaterialTheme.colorScheme.onPrimary
                                    ),
                                    contentPadding = PaddingValues(horizontal = 10.dp, vertical = 4.dp),
                                    modifier = Modifier.height(28.dp).testTag("open_${board.fqbn.replace(":", "_")}")
                                ) {
                                    Icon(
                                        imageVector = if (isActive) Icons.Default.Check else Icons.Default.PlayArrow,
                                        contentDescription = null,
                                        modifier = Modifier.size(11.dp)
                                    )
                                    Spacer(modifier = Modifier.width(4.dp))
                                    Text(
                                        text = if (isActive) "ACTIVE" else "OPEN",
                                        fontSize = 10.sp,
                                        fontWeight = FontWeight.Bold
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
