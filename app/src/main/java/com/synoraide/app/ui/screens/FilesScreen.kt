package com.synoraide.app.ui.screens

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.MoreVert
import androidx.compose.material.icons.filled.Home
import androidx.compose.material.icons.outlined.Delete
import androidx.compose.material.icons.outlined.Edit
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.synoraide.app.data.database.Sketch
import com.synoraide.app.ui.viewmodel.IdeViewModel
import java.text.SimpleDateFormat
import java.util.*

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun FilesScreen(
    viewModel: IdeViewModel,
    modifier: Modifier = Modifier
) {
    val sketches by viewModel.allSketches.collectAsStateWithLifecycle()
    val activeSketch by viewModel.activeSketch.collectAsStateWithLifecycle()

    var showCreateDialog by remember { mutableStateOf(false) }
    var sketchNameToCreate by remember { mutableStateOf("") }

    var sketchToRename by remember { mutableStateOf<Sketch?>(null) }
    var newSketchName by remember { mutableStateOf("") }

    var sketchToDelete by remember { mutableStateOf<Sketch?>(null) }

    val dateFormat = remember { SimpleDateFormat("yyyy-MM-dd HH:mm", Locale.getDefault()) }

    Scaffold(
        floatingActionButton = {
            FloatingActionButton(
                onClick = {
                    sketchNameToCreate = ""
                    showCreateDialog = true
                },
                containerColor = MaterialTheme.colorScheme.primary,
                contentColor = MaterialTheme.colorScheme.onPrimary
            ) {
                Icon(Icons.Default.Add, contentDescription = "New Sketch")
            }
        },
        containerColor = MaterialTheme.colorScheme.background,
        modifier = modifier.fillMaxSize()
    ) { innerPadding ->
        Column(
            modifier = Modifier
                .padding(innerPadding)
                .fillMaxSize()
                .padding(16.dp)
        ) {
            Text(
                text = "SKETCHBOOK MANAGER",
                fontSize = 14.sp,
                fontWeight = FontWeight.Medium,
                color = MaterialTheme.colorScheme.onBackground,
                letterSpacing = 1.sp,
                modifier = Modifier.padding(bottom = 16.dp)
            )

            if (sketches.isEmpty()) {
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .weight(1f),
                    contentAlignment = Alignment.Center
                ) {
                    Column(horizontalAlignment = Alignment.CenterHorizontally) {
                        Icon(
                            imageVector = Icons.Default.Home,
                            contentDescription = "Empty",
                            tint = Color(0xFF938F99),
                            modifier = Modifier.size(64.dp)
                        )
                        Spacer(modifier = Modifier.height(16.dp))
                        Text(
                            text = "No sketches in sketchbook.",
                            color = MaterialTheme.colorScheme.onBackground,
                            fontSize = 15.sp
                        )
                        Text(
                            text = "Tap + to create your first Arduino sketch.",
                            color = Color(0xFF938F99),
                            fontSize = 12.sp
                        )
                    }
                }
            } else {
                LazyColumn(
                    verticalArrangement = Arrangement.spacedBy(10.dp),
                    modifier = Modifier.weight(1f)
                ) {
                    items(sketches) { sketch ->
                        val isActive = sketch.id == activeSketch?.id
                        Card(
                            colors = CardDefaults.cardColors(
                                containerColor = if (isActive) MaterialTheme.colorScheme.surface else MaterialTheme.colorScheme.background
                            ),
                            border = CardDefaults.outlinedCardBorder().copy(brush = androidx.compose.ui.graphics.SolidColor(
                                if (isActive) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.outline
                            )),
                            modifier = Modifier
                                .fillMaxWidth()
                                .clickable { viewModel.openSketch(sketch) }
                        ) {
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(horizontal = 12.dp, vertical = 8.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.SpaceBetween
                            ) {
                                Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                    modifier = Modifier.weight(1f)
                                ) {
                                    Icon(
                                        imageVector = Icons.Default.Home,
                                        contentDescription = "Sketch Folder",
                                        tint = if (isActive) MaterialTheme.colorScheme.primary else Color(0xFF938F99),
                                        modifier = Modifier.size(24.dp)
                                    )
                                    Spacer(modifier = Modifier.width(12.dp))
                                    Column {
                                        Text(
                                            text = sketch.name,
                                            fontWeight = FontWeight.SemiBold,
                                            color = MaterialTheme.colorScheme.onBackground,
                                            fontSize = 14.sp
                                        )
                                        Text(
                                            text = "Modified: ${dateFormat.format(Date(sketch.lastModified))}",
                                            color = Color(0xFF938F99),
                                            fontSize = 11.sp
                                        )
                                        Text(
                                            text = "Path: .../sketches/${sketch.name}/",
                                            color = Color(0xFF938F99).copy(alpha = 0.6f),
                                            fontSize = 9.sp
                                        )
                                    }
                                }

                                Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(4.dp)
                                ) {
                                    IconButton(
                                        onClick = {
                                            newSketchName = sketch.name
                                            sketchToRename = sketch
                                        },
                                        modifier = Modifier.size(32.dp)
                                    ) {
                                        Icon(
                                            imageVector = Icons.Outlined.Edit,
                                            contentDescription = "Rename Sketch",
                                            tint = Color(0xFFCAC4D0),
                                            modifier = Modifier.size(16.dp)
                                        )
                                    }
                                    IconButton(
                                        onClick = { sketchToDelete = sketch },
                                        modifier = Modifier.size(32.dp)
                                    ) {
                                        Icon(
                                            imageVector = Icons.Outlined.Delete,
                                            contentDescription = "Delete Sketch",
                                            tint = Color(0xFFFFB4AB),
                                            modifier = Modifier.size(16.dp)
                                        )
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }

        // CREATE DIALOG
        if (showCreateDialog) {
            AlertDialog(
                onDismissRequest = { showCreateDialog = false },
                title = { Text("Create New Sketch", color = MaterialTheme.colorScheme.onSurface) },
                text = {
                    Column {
                        Text(
                            "Enter a name for your sketch. A new folder and a matching .ino file will be created.",
                            color = Color(0xFF938F99),
                            fontSize = 13.sp,
                            modifier = Modifier.padding(bottom = 12.dp)
                        )
                        OutlinedTextField(
                            value = sketchNameToCreate,
                            onValueChange = { sketchNameToCreate = it },
                            label = { Text("Sketch Name") },
                            colors = OutlinedTextFieldDefaults.colors(
                                focusedBorderColor = MaterialTheme.colorScheme.primary,
                                focusedLabelColor = MaterialTheme.colorScheme.primary,
                                cursorColor = MaterialTheme.colorScheme.primary,
                                unfocusedBorderColor = MaterialTheme.colorScheme.outline
                            ),
                            singleLine = true,
                            modifier = Modifier.fillMaxWidth()
                        )
                    }
                },
                confirmButton = {
                    Button(
                        onClick = {
                            if (sketchNameToCreate.isNotBlank()) {
                                viewModel.createNewSketch(sketchNameToCreate)
                                showCreateDialog = false
                            }
                        },
                        colors = ButtonDefaults.buttonColors(containerColor = MaterialTheme.colorScheme.primary, contentColor = MaterialTheme.colorScheme.onPrimary)
                    ) {
                        Text("Create")
                    }
                },
                dismissButton = {
                    TextButton(onClick = { showCreateDialog = false }, colors = ButtonDefaults.textButtonColors(contentColor = MaterialTheme.colorScheme.primary)) {
                        Text("Cancel")
                    }
                },
                containerColor = MaterialTheme.colorScheme.surface,
                titleContentColor = MaterialTheme.colorScheme.onSurface,
                textContentColor = Color(0xFFCAC4D0)
            )
        }

        // RENAME DIALOG
        sketchToRename?.let { sketch ->
            AlertDialog(
                onDismissRequest = { sketchToRename = null },
                title = { Text("Rename Sketch", color = MaterialTheme.colorScheme.onSurface) },
                text = {
                    Column {
                        OutlinedTextField(
                            value = newSketchName,
                            onValueChange = { newSketchName = it },
                            label = { Text("New Name") },
                            colors = OutlinedTextFieldDefaults.colors(
                                focusedBorderColor = MaterialTheme.colorScheme.primary,
                                focusedLabelColor = MaterialTheme.colorScheme.primary,
                                cursorColor = MaterialTheme.colorScheme.primary,
                                unfocusedBorderColor = MaterialTheme.colorScheme.outline
                            ),
                            singleLine = true,
                            modifier = Modifier.fillMaxWidth()
                        )
                    }
                },
                confirmButton = {
                    Button(
                        onClick = {
                            if (newSketchName.isNotBlank() && newSketchName != sketch.name) {
                                viewModel.renameSketch(sketch, newSketchName)
                                sketchToRename = null
                            }
                        },
                        colors = ButtonDefaults.buttonColors(containerColor = MaterialTheme.colorScheme.primary, contentColor = MaterialTheme.colorScheme.onPrimary)
                    ) {
                        Text("Rename")
                    }
                },
                dismissButton = {
                    TextButton(onClick = { sketchToRename = null }, colors = ButtonDefaults.textButtonColors(contentColor = MaterialTheme.colorScheme.primary)) {
                        Text("Cancel")
                    }
                },
                containerColor = MaterialTheme.colorScheme.surface,
                titleContentColor = MaterialTheme.colorScheme.onSurface,
                textContentColor = Color(0xFFCAC4D0)
            )
        }

        // DELETE CONFIRMATION DIALOG
        sketchToDelete?.let { sketch ->
            AlertDialog(
                onDismissRequest = { sketchToDelete = null },
                title = { Text("Delete Sketch?", color = MaterialTheme.colorScheme.onSurface) },
                text = {
                    Text(
                        "Are you sure you want to delete \"${sketch.name}\"? This will permanently delete the folder and the .ino file from storage.",
                        color = Color(0xFF938F99)
                    )
                },
                confirmButton = {
                    Button(
                        onClick = {
                            viewModel.deleteSketch(sketch)
                            sketchToDelete = null
                        },
                        colors = ButtonDefaults.buttonColors(containerColor = Color(0xFFFFB4AB), contentColor = Color(0xFF381E72))
                    ) {
                        Text("Delete")
                    }
                },
                dismissButton = {
                    TextButton(onClick = { sketchToDelete = null }, colors = ButtonDefaults.textButtonColors(contentColor = MaterialTheme.colorScheme.primary)) {
                        Text("Cancel")
                    }
                },
                containerColor = MaterialTheme.colorScheme.surface,
                titleContentColor = MaterialTheme.colorScheme.onSurface,
                textContentColor = Color(0xFFCAC4D0)
            )
        }
    }
}
