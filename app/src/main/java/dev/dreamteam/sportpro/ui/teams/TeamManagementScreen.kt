package dev.dreamteam.sportpro.ui.teams

import android.content.Intent
import android.graphics.Bitmap
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import dev.dreamteam.sportpro.ui.components.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilterChip
import androidx.compose.material3.MaterialTheme
import dev.dreamteam.sportpro.ui.components.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Tab
import androidx.compose.material3.TabRow
import androidx.compose.material3.Text
import dev.dreamteam.sportpro.ui.components.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.google.zxing.BarcodeFormat
import com.google.zxing.MultiFormatWriter
import dev.dreamteam.sportpro.data.model.Team
import dev.dreamteam.sportpro.data.model.TeamLineup
import dev.dreamteam.sportpro.data.model.TeamMember
import dev.dreamteam.sportpro.domain.access.TeamAccess

@Composable
fun TeamManagementScreen(team: Team, userId: String, viewModel: TeamsViewModel, canUseCoachTools: Boolean, onBack: () -> Unit,
    onEmailInvite: (category: String) -> Unit, onOpenTeam: (Team) -> Unit = {}, onOpenMatches: () -> Unit = {},
    isPendingSync: Boolean = false) {
    val state by viewModel.uiState.collectAsState()
    val owner = TeamAccess.canManage(team, userId)
    // Invitar, QR y alineaciones exigen aprobación; editar el equipo y su plantilla, no.
    val approvedOwner = owner && canUseCoachTools && team.type == "EQUIPO"
    var tab by remember(team.id) { mutableStateOf(0) }
    var category by remember(team.id) { mutableStateOf(team.categories.firstOrNull().orEmpty()) }
    var editingMember by remember { mutableStateOf<TeamMember?>(null) }
    var removingMember by remember { mutableStateOf<TeamMember?>(null) }
    var selectingAcademyTeam by remember { mutableStateOf(false) }
    var showJoinQr by remember(team.id) { mutableStateOf(false) }
    var formation by remember(team.id, category) { mutableStateOf("4-3-3") }
    var positions by remember(team.id, category) { mutableStateOf<Map<String, String>>(emptyMap()) }
    var selectedSlot by remember { mutableStateOf<Int?>(null) }
    val context = LocalContext.current

    val photoPicker = rememberLauncherForActivityResult(
        ActivityResultContracts.PickVisualMedia()
    ) { uri ->
        if (uri != null) {
            try {
                val flag = Intent.FLAG_GRANT_READ_URI_PERMISSION
                context.contentResolver.takePersistableUriPermission(uri, flag)
            } catch (_: Exception) {}
            viewModel.uploadTeamPhoto(context, team, uri)
        }
    }

    LaunchedEffect(team.id) {
        if (team.type == "EQUIPO") viewModel.openTeam(team)
    }
    DisposableEffect(team.id) { onDispose { viewModel.closeTeam() } }
    LaunchedEffect(team.id, category) { if (team.type == "EQUIPO" && category.isNotBlank()) viewModel.watchLineup(team, category) }
    LaunchedEffect(state.lineup, category) {
        formation = state.lineup?.formation ?: "4-3-3"
        positions = state.lineup?.positions ?: emptyMap()
    }

    editingMember?.let { member ->
        MemberDialog(team, member, state.managementBusy, state.managementError,
            onDismiss = { editingMember = null },
            onSave = { viewModel.updateMember(team, it); editingMember = null },
            onRemove = { editingMember = null; removingMember = member })
    }
    removingMember?.let { member ->
        AlertDialog(onDismissRequest = { removingMember = null }, title = { Text("Retirar jugador") },
            text = { Text("${member.playerName} dejará de pertenecer a ${team.name}.") },
            confirmButton = { TextButton(onClick = { viewModel.removeMember(team, member); removingMember = null }) { Text("Retirar") } },
            dismissButton = { TextButton(onClick = { removingMember = null }) { Text("Cancelar") } })
    }
    if (selectingAcademyTeam) {
        val candidates = state.teams.filter { it.academyId != team.id && TeamAccess.canLinkToAcademy(team, it, userId) }
        val closeDialog = { viewModel.clearTeamError(); selectingAcademyTeam = false }
        AlertDialog(onDismissRequest = closeDialog,
            title = { Text("Vincular equipo") },
            text = {
                Column(Modifier.heightIn(max = 360.dp).verticalScroll(rememberScrollState())) {
                    if (candidates.isEmpty()) Text("No hay equipos tuyos cuyas categorías estén incluidas en esta academia.")
                    candidates.forEach { candidate ->
                        TextButton(enabled = !state.isSavingTeam, onClick = {
                            viewModel.setTeamAcademy(candidate, team.id)
                            selectingAcademyTeam = false
                        }) { Text(candidate.name) }
                    }
                    state.teamActionError?.let { Text(it, color = MaterialTheme.colorScheme.error) }
                }
            },
            confirmButton = { TextButton(onClick = closeDialog) { Text("Cerrar") } })
    }
    selectedSlot?.let { index ->
        val available = state.members.filter { it.category == category &&
            (it.userId == positions["P$index"] || it.userId !in positions.values) }
        AlertDialog(onDismissRequest = { selectedSlot = null }, title = { Text("Elegir jugador") },
            text = {
                Column(Modifier.heightIn(max = 320.dp).verticalScroll(rememberScrollState())) {
                    TextButton(onClick = { positions = positions - "P$index"; selectedSlot = null }) { Text("Sin asignar") }
                    available.forEach { member ->
                        TextButton(onClick = { positions = positions + ("P$index" to member.userId); selectedSlot = null }) {
                            Text("${member.playerName}${member.jerseyNumber?.let { " · #$it" } ?: ""}")
                        }
                    }
                }
            },
            confirmButton = { TextButton(onClick = { selectedSlot = null }) { Text("Cancelar") } })
    }

    Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(16.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            TextButton(onClick = onBack) { Text("← Volver") }
            Text(team.name, fontSize = 20.sp, fontWeight = FontWeight.Bold)
        }
        if (isPendingSync) Text("Creación pendiente de sincronizar con el servidor.",
            color = MaterialTheme.colorScheme.primary, style = MaterialTheme.typography.bodySmall)
        Card(Modifier.fillMaxWidth()) {
            Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                TeamPhoto(team)
                if (owner) {
                    TextButton(
                        onClick = {
                            viewModel.clearTeamError()
                            photoPicker.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly))
                        },
                        enabled = !state.isUploadingPhoto
                    ) {
                        Text(if (state.isUploadingPhoto) "Subiendo logo…" else "📷 Cambiar / Agregar logo ${if (team.type == "ACADEMIA") "de la academia" else "del equipo"}")
                    }
                }
                state.teamActionError?.let { Text(it, color = MaterialTheme.colorScheme.error) }
                Text(if (team.type == "ACADEMIA") "ACADEMIA" else "EQUIPO", style = MaterialTheme.typography.labelLarge,
                    color = MaterialTheme.colorScheme.primary, fontWeight = FontWeight.Bold)
                if (team.city.isNotBlank()) Text("📍 ${team.city}")
                if (team.description.isNotBlank()) Text(team.description)
                Text("Categorías: ${team.categories.joinToString(" · ")}", color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
        }
        if (team.type == "EQUIPO") {
            Spacer(Modifier.height(12.dp))
            Button(onClick = onOpenMatches, modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp)) {
                Text("Ver partidos y convocatorias")
            }
        }
        if (owner && team.type == "ACADEMIA") {
            val academyTeams = state.teams.filter { TeamAccess.canManageTeamInAcademy(team, it, userId) }
            Spacer(Modifier.height(10.dp))
            Card(Modifier.fillMaxWidth()) {
                Column(Modifier.fillMaxWidth().padding(16.dp)) {
                    Text("Equipos de la academia (${academyTeams.size})", fontWeight = FontWeight.Bold,
                        style = MaterialTheme.typography.titleMedium)
                    if (academyTeams.isEmpty()) {
                        Text("Aún no hay equipos vinculados. Crea un equipo y vincúlalo aquí después.",
                            color = MaterialTheme.colorScheme.onSurfaceVariant)
                    } else academyTeams.forEach { academyTeam ->
                        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.SpaceBetween) {
                            TextButton(onClick = { onOpenTeam(academyTeam) }) {
                                Text("${academyTeam.name} · ${academyTeam.categories.joinToString(" / ")}")
                            }
                            TextButton(enabled = !state.isSavingTeam, onClick = {
                                viewModel.setTeamAcademy(academyTeam, null)
                            }) { Text("Desvincular") }
                        }
                    }
                    OutlinedButton(onClick = { viewModel.clearTeamError(); selectingAcademyTeam = true }, enabled = !state.isSavingTeam) {
                        Text("Vincular equipo existente")
                    }
                }
            }
        }
        if (approvedOwner) {
            TextButton(enabled = !isPendingSync, onClick = {
                showJoinQr = !showJoinQr
                if (showJoinQr) viewModel.loadOrCreateJoinCode(team)
            }) { Text(if (showJoinQr) "Ocultar QR" else "Usar QR para solicitar ingreso") }
        }
        if (approvedOwner && showJoinQr) {
            Card(Modifier.fillMaxWidth()) {
                Column(Modifier.fillMaxWidth().padding(16.dp), horizontalAlignment = Alignment.CenterHorizontally) {
                    Text("QR para unirse", fontWeight = FontWeight.Bold, style = MaterialTheme.typography.titleMedium)
                    Spacer(Modifier.height(8.dp))
                    when {
                        state.joinCode != null -> {
                            val code = state.joinCode!!
                            QrImage("sportpro://join/${code.id}")
                            Text("${code.teamName} · ${code.categories.joinToString(" · ")}", textAlign = TextAlign.Center)
                            Text("QR válido hasta su vencimiento; los jugadores solicitan ingreso y tú decides si aprobarlo.",
                                color = MaterialTheme.colorScheme.onSurfaceVariant, textAlign = TextAlign.Center)
                        }
                        state.managementBusy -> CircularProgressIndicator()
                        else -> Text("Aún no hay un QR vigente. Genera uno para invitar jugadores.", textAlign = TextAlign.Center)
                    }
                    state.joinCodeError?.let { Text(it, color = MaterialTheme.colorScheme.error, textAlign = TextAlign.Center) }
                    Spacer(Modifier.height(8.dp))
                    OutlinedButton(onClick = { viewModel.createJoinCode(team) }, enabled = !state.managementBusy) {
                        Text(if (state.joinCode == null) "Generar QR" else "Renovar QR")
                    }
                }
            }
        }
        if (team.type == "EQUIPO") {
            Spacer(Modifier.height(12.dp))
            TabRow(selectedTabIndex = tab) {
                Tab(selected = tab == 0, onClick = { tab = 0 }, text = { Text("PLANTILLA") })
                Tab(selected = tab == 1, onClick = { tab = 1 }, text = { Text("ALINEACIÓN") })
            }
            Spacer(Modifier.height(12.dp))
            Row(Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                team.categories.forEach { item ->
                    FilterChip(selected = item == category, onClick = { category = item }, label = { Text(item) })
                }
            }
            state.managementError?.let { Text(it, color = MaterialTheme.colorScheme.error) }
            state.managementMessage?.let { Text(it, color = MaterialTheme.colorScheme.primary) }
            if (state.membersLoading) CircularProgressIndicator()
            if (tab == 0) {
                if (owner && state.joinRequests.isNotEmpty()) {
                    Text("Solicitudes de ingreso", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
                    state.joinRequests.forEach { request ->
                        Card(Modifier.fillMaxWidth().padding(vertical = 4.dp)) {
                            Column(Modifier.padding(14.dp)) {
                                Text("${request.playerName} · ${request.category}")
                                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                    TextButton(enabled = !state.managementBusy,
                                        onClick = { viewModel.resolveJoinRequest(team, request, true) }) { Text("Aprobar") }
                                    TextButton(enabled = !state.managementBusy,
                                        onClick = { viewModel.resolveJoinRequest(team, request, false) }) { Text("Rechazar") }
                                }
                            }
                        }
                    }
                    Spacer(Modifier.height(10.dp))
                }
                if (approvedOwner) {
                    Button(onClick = { onEmailInvite(category) }, enabled = !isPendingSync,
                        modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp)) {
                        Text("Invitar jugador a $category")
                    }
                    Spacer(Modifier.height(10.dp))
                }
                val roster = state.members.filter { it.category == category }
                Text("${roster.size} ${if (roster.size == 1) "jugador" else "jugadores"} en $category", fontWeight = FontWeight.SemiBold)
                if (roster.isEmpty()) Text("Todavía no hay jugadores en esta categoría.", color = MaterialTheme.colorScheme.onSurfaceVariant)
                roster.forEach { member ->
                    Card(Modifier.fillMaxWidth().padding(vertical = 5.dp)) {
                        Row(Modifier.fillMaxWidth().padding(14.dp), verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.SpaceBetween) {
                            Text("${member.jerseyNumber?.let { "#$it  " } ?: ""}${member.playerName}")
                            if (owner) TextButton(onClick = { editingMember = member }) { Text("Editar") }
                        }
                    }
                }
                val uncategorized = state.members.filter { it.category.isBlank() }
                if (uncategorized.isNotEmpty()) {
                    Spacer(Modifier.height(14.dp))
                    Text("SIN CATEGORÍA", fontWeight = FontWeight.Bold)
                    uncategorized.forEach { member ->
                        if (owner) TextButton(onClick = { editingMember = member }) { Text("${member.playerName} · Asignar categoría") }
                        else Text(member.playerName)
                    }
                }
            } else {
                Text("FORMACIÓN BASE", style = MaterialTheme.typography.labelMedium)
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    listOf("4-3-3", "4-4-2", "3-5-2").forEach { item ->
                        FilterChip(selected = formation == item, onClick = { if (approvedOwner) { formation = item; positions = emptyMap() } },
                            label = { Text(item) })
                    }
                }
                Text(if (approvedOwner) "Toca una posición para asignar un jugador" else "Alineación guardada", style = MaterialTheme.typography.bodySmall)
                Spacer(Modifier.height(10.dp))
                LineupPitch(formation, positions, state.members, approvedOwner) { selectedSlot = it }
                Spacer(Modifier.height(12.dp))
                if (approvedOwner) Button(onClick = { viewModel.saveLineup(team, TeamLineup(category, formation, positions)) },
                    enabled = !state.managementBusy && !state.lineupLoading && category.isNotBlank(), modifier = Modifier.fillMaxWidth()) {
                    Text("Guardar alineación")
                }
            }
        }
    }
}

@Composable
private fun MemberDialog(team: Team, member: TeamMember, busy: Boolean, error: String?,
                         onDismiss: () -> Unit, onSave: (TeamMember) -> Unit, onRemove: () -> Unit) {
    var category by remember(member.userId) { mutableStateOf(member.category.ifBlank { team.categories.firstOrNull().orEmpty() }) }
    var jersey by remember(member.userId) { mutableStateOf(member.jerseyNumber?.toString().orEmpty()) }
    AlertDialog(onDismissRequest = onDismiss, title = { Text("Editar jugador") },
        text = {
            Column(Modifier.heightIn(max = 350.dp).verticalScroll(rememberScrollState())) {
                Text(member.playerName, style = MaterialTheme.typography.titleMedium)
                Text("El jugador cambia su nombre desde Mi perfil.", style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant)
                OutlinedTextField(jersey, { jersey = it.filter(Char::isDigit).take(2) }, label = { Text("Dorsal") })
                team.categories.forEach { item -> FilterChip(selected = item == category, onClick = { category = item }, label = { Text(item) }) }
                error?.let { Text(it, color = MaterialTheme.colorScheme.error) }
                TextButton(onClick = onRemove, enabled = !busy) { Text("Retirar del equipo", color = MaterialTheme.colorScheme.error) }
            }
        },
        confirmButton = { TextButton(onClick = { onSave(member.copy(category = category, jerseyNumber = jersey.toIntOrNull())) }, enabled = !busy) { Text("Guardar") } },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Cancelar") } })
}

@Composable
private fun QrImage(value: String) {
    val bitmap = remember(value) {
        val matrix = MultiFormatWriter().encode(value, BarcodeFormat.QR_CODE, 512, 512)
        val pixels = IntArray(512 * 512) { index ->
            if (matrix[index % 512, index / 512]) android.graphics.Color.BLACK else android.graphics.Color.WHITE
        }
        Bitmap.createBitmap(pixels, 512, 512, Bitmap.Config.ARGB_8888).asImageBitmap()
    }
    Image(bitmap, contentDescription = "Código QR para unirse", modifier = Modifier.size(260.dp).background(Color.White))
}
