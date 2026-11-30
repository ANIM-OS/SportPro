package dev.dreamteam.sportpro.ui.teams

import dev.dreamteam.sportpro.ui.components.Button
import dev.dreamteam.sportpro.ui.components.OutlinedButton
import dev.dreamteam.sportpro.ui.components.TextButton
import android.content.Intent
import android.graphics.BitmapFactory
import android.util.Base64
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.Image
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.viewmodel.compose.viewModel
import dev.dreamteam.sportpro.data.model.Team
import dev.dreamteam.sportpro.data.model.TeamInvite
import dev.dreamteam.sportpro.domain.access.TeamAccess
import com.google.mlkit.vision.codescanner.GmsBarcodeScannerOptions
import com.google.mlkit.vision.codescanner.GmsBarcodeScanning
import com.google.mlkit.vision.barcode.common.Barcode
import dev.dreamteam.sportpro.ui.callups.CallupRepository
import dev.dreamteam.sportpro.ui.callups.GuardianCallups

@Composable
fun TeamsScreen(
    accountDisplayName: String?,
    onCreateTeamClick: () -> Unit,
    canCreateTeam: Boolean,
    canJoinWithCode: Boolean,
    canRespondAsGuardian: Boolean = false,
    newlyCreatedTeamId: String? = null,
    onNewTeamOpened: () -> Unit = {},
    onOpenEventCatalog: (Team) -> Unit = {},
    onOpenMatches: (String, Boolean) -> Unit = { _, _ -> },
    viewModel: TeamsViewModel = viewModel()
) {
    var showGuardianLinks by rememberSaveable { mutableStateOf(false) }
    if (showGuardianLinks && canRespondAsGuardian) {
        Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)) {
            TextButton(onClick = { showGuardianLinks = false }) { Text("← Equipos") }
            Text("Vincular jugador", style = MaterialTheme.typography.headlineSmall)
            Text("Cuando el jugador confirme el vínculo, sus partidos aparecerán en Partidos.",
                color = MaterialTheme.colorScheme.onSurfaceVariant)
            GuardianCallups(remember { CallupRepository() }, linkOnly = true)
        }
        return
    }
    val uiState by viewModel.uiState.collectAsState()
    var inviteTeam by remember { mutableStateOf<Team?>(null) }
    var invitedEmail by remember { mutableStateOf("") }
    var inviteCategory by remember { mutableStateOf("") }
    var editingTeam by remember { mutableStateOf<Team?>(null) }
    var deletingTeam by remember { mutableStateOf<Team?>(null) }
    var photoTeam by remember { mutableStateOf<Team?>(null) }
    var selectedTeamId by rememberSaveable { mutableStateOf<String?>(null) }
    var returnToTeamId by rememberSaveable { mutableStateOf<String?>(null) }
    val context = LocalContext.current
    val scanner = remember(context) {
        GmsBarcodeScanning.getClient(context,
            GmsBarcodeScannerOptions.Builder().setBarcodeFormats(Barcode.FORMAT_QR_CODE).build())
    }
    val photoPicker = rememberLauncherForActivityResult(
        ActivityResultContracts.PickVisualMedia()
    ) { uri ->
        val team = photoTeam
        if (uri != null && team != null) {
            try {
                val flag = Intent.FLAG_GRANT_READ_URI_PERMISSION
                context.contentResolver.takePersistableUriPermission(uri, flag)
            } catch (_: Exception) {}
            viewModel.uploadTeamPhoto(context, team, uri)
        }
        photoTeam = null
    }

    uiState.pendingJoinCode?.let { code ->
        val playerName = accountDisplayName?.trim().orEmpty()
        var category by remember(code.id) { mutableStateOf(code.categories.firstOrNull().orEmpty()) }
        AlertDialog(onDismissRequest = { if (!uiState.managementBusy) viewModel.clearPendingJoinCode() },
            title = { Text("Solicitar ingreso a ${code.teamName}") },
            text = {
                Column {
                    Text("Envía tus datos al entrenador. Podrás recibir convocatorias cuando apruebe tu ingreso.")
                    Text("Nombre: ${playerName.ifBlank { "Sin registrar" }}")
                    if (playerName.isBlank() || playerName.length > 80) {
                        Text("Completa o corrige tu nombre en Mi perfil antes de solicitar ingreso.",
                            color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.bodySmall)
                    }
                    code.categories.forEach { item ->
                        FilterChip(selected = category == item, onClick = { category = item }, label = { Text(item) })
                    }
                    uiState.managementError?.let { Text(it, color = MaterialTheme.colorScheme.error) }
                }
            },
            confirmButton = {
                TextButton(enabled = !uiState.managementBusy && playerName.isNotBlank() && playerName.length <= 80 && category.isNotBlank(),
                    onClick = { viewModel.joinWithCode(code, playerName, category) }) { Text("Enviar solicitud") }
            },
            dismissButton = { TextButton(onClick = viewModel::clearPendingJoinCode, enabled = !uiState.managementBusy) { Text("Cancelar") } })
    }

    val selectedTeam = selectedTeamId?.let { id -> uiState.teams.firstOrNull { it.id == id } }

    LaunchedEffect(newlyCreatedTeamId, uiState.teams) {
        val createdTeam = newlyCreatedTeamId?.let { id -> uiState.teams.firstOrNull { it.id == id } }
        if (createdTeam != null) {
            selectedTeamId = createdTeam.id
            onNewTeamOpened()
        }
    }

    editingTeam?.let { team ->
        TeamDetailsDialog(
            team = team,
            saving = uiState.isSavingTeam,
            error = uiState.teamActionError,
            onDismiss = { if (!uiState.isSavingTeam) editingTeam = null },
            onSave = { details -> viewModel.saveTeamDetails(team, details) { editingTeam = null } }
        )
    }

    deletingTeam?.let { team ->
        AlertDialog(
            onDismissRequest = { if (uiState.deletingTeamId == null) deletingTeam = null },
            title = { Text("Eliminar ${team.name}") },
            text = {
                Column {
                    Text(if (team.type == "ACADEMIA")
                        "Se eliminará la academia y su foto. Esta acción no se puede deshacer."
                        else "Se eliminarán el equipo, su foto, solicitudes, membresías, partidos, convocatorias y respuestas. Esta acción no se puede deshacer.")
                    uiState.teamActionError?.let { Text(it, color = MaterialTheme.colorScheme.error) }
                }
            },
            confirmButton = {
                TextButton(
                    enabled = uiState.deletingTeamId == null,
                    onClick = { viewModel.deleteTeam(team) { deletingTeam = null } }
                ) { Text(if (uiState.deletingTeamId == team.id) "Eliminando…" else "Eliminar", color = MaterialTheme.colorScheme.error) }
            },
            dismissButton = { TextButton(onClick = { deletingTeam = null }, enabled = uiState.deletingTeamId == null) { Text("Cancelar") } }
        )
    }

    inviteTeam?.let { team ->
        AlertDialog(
            onDismissRequest = { if (!uiState.isInviting) inviteTeam = null },
            title = { Text("Invitar a ${team.name}") },
            text = {
                Column {
                    Text("Usa el correo de una cuenta registrada con rol Jugador.")
                    Spacer(modifier = Modifier.height(12.dp))
                    OutlinedTextField(
                        value = invitedEmail,
                        onValueChange = { invitedEmail = it },
                        label = { Text("Correo del jugador") },
                        singleLine = true
                    )
                    Spacer(modifier = Modifier.height(12.dp))
                    Text("Categoría del jugador", style = MaterialTheme.typography.labelMedium)
                    team.categories.forEach { item ->
                        FilterChip(selected = inviteCategory == item, onClick = { inviteCategory = item }, label = { Text(item) })
                    }
                    uiState.inviteActionError?.let { error ->
                        Text(error, color = MaterialTheme.colorScheme.error)
                    }
                }
            },
            confirmButton = {
                TextButton(
                    enabled = invitedEmail.isNotBlank() && inviteCategory in team.categories && !uiState.isInviting,
                    onClick = {
                        viewModel.invitePlayer(team, invitedEmail, inviteCategory) {
                            inviteTeam = null
                            invitedEmail = ""
                        }
                    }
                ) { Text(if (uiState.isInviting) "Enviando…" else "Enviar") }
            },
            dismissButton = {
                TextButton(onClick = { inviteTeam = null }, enabled = !uiState.isInviting) {
                    Text("Cancelar")
                }
            }
        )
    }

    if (selectedTeam != null) {
        TeamManagementScreen(selectedTeam, uiState.currentUserId, viewModel,
            canUseCoachTools = canCreateTeam,
            isPendingSync = selectedTeam.id in uiState.pendingCreationIds,
            onOpenMatches = { onOpenMatches(selectedTeam.id, TeamAccess.canManage(selectedTeam, uiState.currentUserId)) },
            onBack = {
                selectedTeamId = returnToTeamId
                returnToTeamId = null
            },
            onEmailInvite = { category ->
                viewModel.clearInviteError(); invitedEmail = ""; inviteCategory = category; inviteTeam = selectedTeam
            },
            onOpenTeam = {
                returnToTeamId = selectedTeam.id
                selectedTeamId = it.id
            })
        return
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(MaterialTheme.colorScheme.background)
            .padding(16.dp)
    ) {
        // Top Header
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text(
                text = if (canCreateTeam) "Mis equipos y academias" else "Mis equipos",
                color = MaterialTheme.colorScheme.onBackground,
                style = MaterialTheme.typography.titleLarge,
                modifier = Modifier.weight(1f),
                fontWeight = FontWeight.Bold
            )

            if (canJoinWithCode) {
                TextButton(onClick = {
                    scanner.startScan()
                        .addOnSuccessListener { barcode -> viewModel.loadJoinCode(barcode.rawValue.orEmpty()) }
                        .addOnFailureListener { error -> viewModel.showManagementError(error.localizedMessage ?: "No se pudo abrir el escáner") }
                }) { Text("Escanear QR") }
            }
        }

        Spacer(modifier = Modifier.height(16.dp))

        if (canRespondAsGuardian) {
            OutlinedButton(onClick = { showGuardianLinks = true }, modifier = Modifier.fillMaxWidth()) {
                Text("Vincular jugador como tutor")
            }
            Spacer(modifier = Modifier.height(12.dp))
        }

        if (canJoinWithCode && !uiState.emailVerified) {
            Card(modifier = Modifier.fillMaxWidth()) {
                Column(modifier = Modifier.padding(16.dp)) {
                    Text("Verifica tu correo para recibir invitaciones a equipos.")
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        TextButton(
                            onClick = viewModel::sendVerificationEmail,
                            enabled = !uiState.isSendingVerification
                        ) { Text("Enviar enlace") }
                        TextButton(onClick = viewModel::refreshEmailVerification) {
                            Text("Ya verifiqué")
                        }
                    }
                    uiState.verificationMessage?.let { Text(it) }
                }
            }
            Spacer(modifier = Modifier.height(12.dp))
        }

        uiState.invitesError?.let { Text(it, color = MaterialTheme.colorScheme.error) }
        uiState.managementError?.let { Text(it, color = MaterialTheme.colorScheme.error) }
        uiState.managementMessage?.let { Text(it, color = MaterialTheme.colorScheme.primary) }
        if (editingTeam == null) uiState.teamActionError?.let { Text(it, color = MaterialTheme.colorScheme.error) }
        if (uiState.pendingCreationIds.isNotEmpty()) {
            Text("Creación pendiente de sincronizar. Verás el resultado cuando el servidor confirme.",
                color = MaterialTheme.colorScheme.primary, style = MaterialTheme.typography.bodySmall)
        }
        if (inviteTeam == null) {
            uiState.inviteActionError?.let { Text(it, color = MaterialTheme.colorScheme.error) }
        }

        if (uiState.isLoading) {
            Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                CircularProgressIndicator(color = MaterialTheme.colorScheme.primary)
            }
        } else if (uiState.teamsError != null) {
            Column(
                modifier = Modifier.fillMaxSize(),
                verticalArrangement = Arrangement.Center,
                horizontalAlignment = Alignment.CenterHorizontally
            ) {
                Text(
                    text = uiState.teamsError ?: "No se pudieron cargar los equipos",
                    color = MaterialTheme.colorScheme.error
                )
                Spacer(modifier = Modifier.height(12.dp))
                Button(onClick = viewModel::loadTeams) {
                    Text("Reintentar")
                }
            }
        } else {
            LazyColumn(
                modifier = Modifier
                    .weight(1f)
                    .fillMaxWidth(),
                verticalArrangement = Arrangement.spacedBy(14.dp)
            ) {
                val pendingRequests = uiState.myJoinRequests.filter { request ->
                    request.status == "PENDING" && uiState.teams.none { team -> team.id == request.teamId } }
                if (pendingRequests.isNotEmpty()) {
                    item { Text("SOLICITUDES DE INGRESO", fontWeight = FontWeight.Bold) }
                    items(pendingRequests, key = { "join_${it.id}" }) { request ->
                        Card(Modifier.fillMaxWidth()) {
                            Column(Modifier.padding(16.dp)) {
                                Text("${request.teamName.ifBlank { "Equipo" }} · ${request.category}: esperando aprobación del entrenador.")
                                TextButton(enabled = !uiState.managementBusy,
                                    onClick = { viewModel.cancelJoinRequest(request) }) { Text("Cancelar solicitud") }
                            }
                        }
                    }
                }
                if (uiState.pendingInvites.isNotEmpty()) {
                    item { Text("INVITACIONES PENDIENTES", fontWeight = FontWeight.Bold) }
                    items(uiState.pendingInvites, key = { "invite_${it.id}" }) { invite ->
                        val blockReason = when {
                            !canJoinWithCode -> "Para aceptar necesitas una cuenta con rol Jugador."
                            accountDisplayName.isNullOrBlank() || accountDisplayName.trim().length > 80 ->
                                "Completa o corrige tu nombre en Mi perfil antes de aceptar."
                            else -> null
                        }
                        TeamInviteCard(
                            invite = invite,
                            blockReason = blockReason,
                            alreadyMember = uiState.teams.any { it.id == invite.teamId },
                            processing = uiState.processingInviteId == invite.id,
                            onAccept = { viewModel.acceptInvite(invite, canJoinWithCode, accountDisplayName.orEmpty()) },
                            onDecline = { viewModel.declineInvite(invite) }
                        )
                    }
                }

                items(uiState.teams, key = { "team_${it.id}" }) { team ->
                    TeamCard(
                        team = team,
                        canManage = TeamAccess.canManage(team, uiState.currentUserId),
                        canInvite = canCreateTeam && team.type == "EQUIPO" && TeamAccess.canManage(team, uiState.currentUserId),
                        onInvite = {
                            viewModel.clearInviteError()
                            invitedEmail = ""
                            inviteCategory = team.categories.firstOrNull().orEmpty()
                            inviteTeam = team
                        },
                        onEdit = { viewModel.clearTeamError(); editingTeam = team },
                        onDelete = { viewModel.clearTeamError(); deletingTeam = team },
                        onPhoto = { photoTeam = team; photoPicker.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly)) },
                        isUploadingPhoto = uiState.isUploadingPhoto,
                        isDeleting = uiState.deletingTeamId == team.id,
                        onManage = { selectedTeamId = team.id },
                        // US-12: catálogo de eventos del equipo, solo dueña aprobada y equipos (no academias).
                        onEventCatalog = if (canCreateTeam && TeamAccess.canManage(team, uiState.currentUserId) && team.type == "EQUIPO")
                            ({ onOpenEventCatalog(team) }) else null
                    )
                }

                if (uiState.teams.isEmpty()) {
                    item {
                        if (canCreateTeam) {
                            Column(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(vertical = 32.dp),
                                horizontalAlignment = Alignment.CenterHorizontally
                            ) {
                                Text(
                                    text = "Aún no has creado ningún equipo o academia.",
                                    color = MaterialTheme.colorScheme.onBackground,
                                    fontWeight = FontWeight.Bold,
                                    fontSize = 16.sp,
                                    textAlign = TextAlign.Center
                                )
                                Spacer(modifier = Modifier.height(8.dp))
                                Text(
                                    text = "Crea tu primer equipo para organizar categorías, plantillas y actividades.",
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    fontSize = 13.sp,
                                    textAlign = TextAlign.Center
                                )
                                Spacer(modifier = Modifier.height(20.dp))
                                Button(
                                    onClick = onCreateTeamClick,
                                    colors = ButtonDefaults.buttonColors(containerColor = MaterialTheme.colorScheme.primary),
                                    shape = RoundedCornerShape(12.dp),
                                    modifier = Modifier.fillMaxWidth().heightIn(min = 52.dp)
                                ) {
                                    Icon(imageVector = Icons.Default.Add, contentDescription = null, tint = MaterialTheme.colorScheme.onPrimary)
                                    Spacer(modifier = Modifier.width(8.dp))
                                    Text("Crear equipo o academia", style = MaterialTheme.typography.labelLarge, fontWeight = FontWeight.Bold)
                                }
                            }
                        } else {
                            Text(
                                text = "Aún no tienes equipos. Puedes aceptar una invitación para unirte a uno.",
                                modifier = Modifier.fillMaxWidth().padding(vertical = 24.dp),
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                    }
                }

                if (canCreateTeam && uiState.teams.isNotEmpty()) {
                    item {
                        Spacer(modifier = Modifier.height(8.dp))
                        Button(
                            onClick = onCreateTeamClick,
                            modifier = Modifier
                                .fillMaxWidth()
                                .heightIn(min = 52.dp),
                            shape = RoundedCornerShape(12.dp),
                            colors = ButtonDefaults.buttonColors(containerColor = MaterialTheme.colorScheme.primary)
                        ) {
                            Icon(
                                imageVector = Icons.Default.Add,
                                contentDescription = null,
                                tint = MaterialTheme.colorScheme.onPrimary
                            )
                            Spacer(modifier = Modifier.width(8.dp))
                            Text(
                                text = "Crear equipo o academia",
                                style = MaterialTheme.typography.labelLarge,
                                fontWeight = FontWeight.Bold
                            )
                        }
                        Spacer(modifier = Modifier.height(16.dp))
                    }
                }
            }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun TeamCard(
    team: Team,
    canManage: Boolean,
    canInvite: Boolean,
    onInvite: () -> Unit,
    onEdit: () -> Unit,
    onDelete: () -> Unit,
    onPhoto: () -> Unit,
    isUploadingPhoto: Boolean,
    isDeleting: Boolean,
    onManage: () -> Unit,
    onEventCatalog: (() -> Unit)? = null
) {
    val badgeColor = MaterialTheme.colorScheme.secondaryContainer
    val textColor = MaterialTheme.colorScheme.onSecondaryContainer

    Card(
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(16.dp),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.surfaceVariant)
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(14.dp),
                verticalAlignment = Alignment.Top
            ) {
                // Left side: Square Crest / Logo
                TeamPhoto(team, onPhoto, canManage && !isUploadingPhoto && !isDeleting)

                // Right side: Name, Type, City, Description
                Column(
                    modifier = Modifier.weight(1f),
                    verticalArrangement = Arrangement.spacedBy(4.dp)
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(
                            text = team.name,
                            color = MaterialTheme.colorScheme.onSurface,
                            style = MaterialTheme.typography.titleMedium,
                            fontWeight = FontWeight.Bold,
                            modifier = Modifier.weight(1f),
                            maxLines = 3
                        )

                        Surface(
                            shape = RoundedCornerShape(6.dp),
                            color = badgeColor
                        ) {
                            Text(
                                text = team.type,
                                modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp),
                                color = textColor,
                                style = MaterialTheme.typography.labelMedium,
                                fontWeight = FontWeight.Bold
                            )
                        }
                    }

                    if (team.city.isNotBlank()) {
                        Text(
                            text = "📍 ${team.city}",
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            style = MaterialTheme.typography.bodyMedium
                        )
                    }

                    if (team.description.isNotBlank()) {
                        Text(
                            text = team.description,
                            color = MaterialTheme.colorScheme.onSurface,
                            style = MaterialTheme.typography.bodyMedium,
                            maxLines = 2
                        )
                    }
                }
            }

            // Categories pills
            FlowRow(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                team.categories.forEach { category ->
                    Surface(
                        shape = RoundedCornerShape(8.dp),
                        color = MaterialTheme.colorScheme.surfaceVariant
                    ) {
                        Text(
                            text = category,
                            modifier = Modifier.padding(horizontal = 8.dp, vertical = 3.dp),
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            style = MaterialTheme.typography.labelMedium,
                            fontWeight = FontWeight.Medium
                        )
                    }
                }
            }

            Spacer(modifier = Modifier.height(2.dp))

            Button(
                onClick = onManage,
                modifier = Modifier.fillMaxWidth().heightIn(min = 52.dp),
                shape = RoundedCornerShape(12.dp),
                colors = ButtonDefaults.buttonColors(containerColor = MaterialTheme.colorScheme.primary)
            ) {
                Text(if (team.type == "ACADEMIA") "Ver equipos de la academia" else "Plantilla y alineación general",
                    fontWeight = FontWeight.Bold, style = MaterialTheme.typography.labelLarge)
            }

            onEventCatalog?.let {
                OutlinedButton(onClick = it, enabled = !isDeleting,
                    modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp), shape = RoundedCornerShape(12.dp)) {
                    Text("Catálogo de eventos", style = MaterialTheme.typography.labelLarge)
                }
            }

            if (canManage) {
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    if (canInvite) {
                        OutlinedButton(onClick = onInvite, enabled = !isDeleting,
                            modifier = Modifier.weight(1f).heightIn(min = 48.dp), shape = RoundedCornerShape(12.dp)) {
                            Text("Invitar jugador", style = MaterialTheme.typography.labelLarge)
                        }
                    }
                    OutlinedButton(onClick = onPhoto, enabled = !isUploadingPhoto && !isDeleting,
                        modifier = Modifier.weight(1f).heightIn(min = 48.dp), shape = RoundedCornerShape(12.dp)) {
                        Text(if (isUploadingPhoto) "Subiendo…" else "Cambiar foto", style = MaterialTheme.typography.labelLarge)
                    }
                }
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedButton(onClick = onEdit, enabled = !isDeleting,
                        modifier = Modifier.weight(1f).heightIn(min = 48.dp), shape = RoundedCornerShape(12.dp)) {
                        Text("Editar", style = MaterialTheme.typography.labelLarge)
                    }
                    OutlinedButton(onClick = onDelete, enabled = !isDeleting,
                        colors = ButtonDefaults.outlinedButtonColors(contentColor = MaterialTheme.colorScheme.error),
                        modifier = Modifier.weight(1f).heightIn(min = 48.dp), shape = RoundedCornerShape(12.dp)) {
                        Text("Eliminar", style = MaterialTheme.typography.labelLarge)
                    }
                }
            }
        }
    }
}

@Composable
fun TeamPhoto(team: Team, onPhoto: (() -> Unit)? = null, canClick: Boolean = false) {
    val image = remember(team.photoBase64) {
        if (team.photoBase64.isNotBlank()) {
            try {
                val bytes = Base64.decode(team.photoBase64, Base64.DEFAULT)
                BitmapFactory.decodeByteArray(bytes, 0, bytes.size)?.asImageBitmap()
            } catch (_: Exception) {
                null
            }
        } else null
    }

    Box(
        modifier = Modifier
            .size(76.dp)
            .clip(RoundedCornerShape(12.dp))
            .background(MaterialTheme.colorScheme.surfaceVariant)
            .then(if (canClick && onPhoto != null) Modifier.clickable { onPhoto() } else Modifier),
        contentAlignment = Alignment.Center
    ) {
        if (image != null) {
            Image(
                bitmap = image,
                contentDescription = "Logo de ${team.name}",
                modifier = Modifier.fillMaxSize(),
                contentScale = ContentScale.Crop
            )
        } else {
            Text(
                text = team.name.take(2).uppercase(),
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                style = MaterialTheme.typography.titleLarge,
                fontWeight = FontWeight.Bold
            )
        }
    }
}

@Composable
private fun TeamDetailsDialog(
    team: Team,
    saving: Boolean,
    error: String?,
    onDismiss: () -> Unit,
    onSave: (TeamDetails) -> Unit
) {
    var name by remember(team.id) { mutableStateOf(team.name) }
    var city by remember(team.id) { mutableStateOf(team.city) }
    var description by remember(team.id) { mutableStateOf(team.description) }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Editar ${team.name}", fontWeight = FontWeight.Bold) },
        text = {
            Column(modifier = Modifier.heightIn(max = 440.dp).verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                OutlinedTextField(name, { name = it.take(80) }, label = { Text("Nombre") }, singleLine = true, shape = RoundedCornerShape(12.dp))
                OutlinedTextField(city, { city = it.take(80) }, label = { Text("Ciudad") }, singleLine = true, shape = RoundedCornerShape(12.dp))
                OutlinedTextField(description, { description = it.take(500) }, label = { Text("Descripción") }, minLines = 2, shape = RoundedCornerShape(12.dp))
                error?.let { Text(it, color = MaterialTheme.colorScheme.error, fontSize = 13.sp) }
            }
        },
        confirmButton = {
            Button(
                enabled = !saving && name.isNotBlank(),
                onClick = { onSave(TeamDetails(name, city, description)) },
                shape = RoundedCornerShape(12.dp),
                colors = ButtonDefaults.buttonColors(containerColor = MaterialTheme.colorScheme.primary)
            ) { Text(if (saving) "Guardando…" else "Guardar", fontWeight = FontWeight.Bold) }
        },
        dismissButton = { OutlinedButton(onClick = onDismiss, enabled = !saving, shape = RoundedCornerShape(12.dp)) { Text("Cancelar") } },
        shape = RoundedCornerShape(16.dp)
    )
}

@Composable
private fun TeamInviteCard(
    invite: TeamInvite,
    blockReason: String?,
    alreadyMember: Boolean,
    processing: Boolean,
    onAccept: () -> Unit,
    onDecline: () -> Unit
) {
    Card(
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(16.dp),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.primary)
    ) {
        Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Text("Invitación a un equipo", fontWeight = FontWeight.Bold,
                color = MaterialTheme.colorScheme.onSurface, style = MaterialTheme.typography.titleMedium)
            Text(
                text = invite.teamName +
                    invite.category.takeIf { it.isNotBlank() }?.let { " · $it" }.orEmpty(),
                color = MaterialTheme.colorScheme.onSurface,
                fontSize = 13.sp,
                fontWeight = FontWeight.Medium
            )
            if (alreadyMember) {
                Text(
                    text = "Ya participas en este equipo",
                    color = MaterialTheme.colorScheme.primary,
                    fontSize = 12.sp
                )
            }
            if (blockReason != null) Text(blockReason,
                color = MaterialTheme.colorScheme.onSurfaceVariant, style = MaterialTheme.typography.bodySmall)
            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Button(
                    onClick = onAccept,
                    enabled = blockReason == null && !processing && !alreadyMember,
                    colors = ButtonDefaults.buttonColors(containerColor = MaterialTheme.colorScheme.primary),
                    modifier = Modifier.weight(1f),
                    shape = RoundedCornerShape(12.dp)
                ) {
                    Text("Aceptar", fontWeight = FontWeight.Bold)
                }
                OutlinedButton(
                    onClick = onDecline,
                    enabled = !processing,
                    modifier = Modifier.weight(1f),
                    shape = RoundedCornerShape(12.dp),
                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.surfaceVariant)
                ) {
                    Text("Rechazar", color = MaterialTheme.colorScheme.onSurface, fontWeight = FontWeight.Bold)
                }
            }
        }
    }
}
