package dev.dreamteam.sportpro.ui.profile

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.Logout
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.AccountCircle
import androidx.compose.material3.Card
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.IconButton
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import dev.dreamteam.sportpro.ui.auth.AccountName
import dev.dreamteam.sportpro.ui.auth.AppRole
import dev.dreamteam.sportpro.ui.components.Button
import dev.dreamteam.sportpro.ui.components.TextButton

@Composable
fun ProfileScreen(
    userName: String?,
    userEmail: String?,
    accountName: AccountName?,
    roles: Set<AppRole>,
    coachApproved: Boolean?,
    isDarkTheme: Boolean,
    onToggleTheme: () -> Unit,
    onLogout: () -> Unit,
    isLoggingOut: Boolean,
    onSaveName: (String, String, (Boolean, String) -> Unit) -> Unit,
    onBack: () -> Unit
) {
    var editingName by rememberSaveable { mutableStateOf(false) }
    var firstName by rememberSaveable { mutableStateOf(accountName?.firstName.orEmpty()) }
    var lastName by rememberSaveable { mutableStateOf(accountName?.lastName.orEmpty()) }
    var savingName by remember { mutableStateOf(false) }
    var nameError by rememberSaveable { mutableStateOf<String?>(null) }
    var nameMessage by rememberSaveable { mutableStateOf<String?>(null) }
    LaunchedEffect(accountName, editingName) {
        if (!editingName) {
            firstName = accountName?.firstName.orEmpty()
            lastName = accountName?.lastName.orEmpty()
        }
    }

    Column(
        modifier = Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(20.dp),
        verticalArrangement = Arrangement.spacedBy(20.dp)
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            IconButton(onClick = onBack, modifier = Modifier.testTag("profile_back")) {
                Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "Volver")
            }
            Text("Mi perfil", style = MaterialTheme.typography.headlineSmall, fontWeight = FontWeight.Bold)
        }

        Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
            Text("Datos personales", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold)
            Card(modifier = Modifier.fillMaxWidth()) {
                Column(modifier = Modifier.padding(20.dp), verticalArrangement = Arrangement.spacedBy(14.dp)) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(16.dp)
                    ) {
                        Icon(
                            Icons.Default.AccountCircle,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.primary
                        )
                        Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                            Text(
                                userName?.takeIf { it.isNotBlank() }
                                    ?: userEmail?.takeIf { it.isNotBlank() }
                                    ?: "Cuenta SportPro",
                                style = MaterialTheme.typography.titleMedium,
                                fontWeight = FontWeight.SemiBold,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                            if (!userName.isNullOrBlank()) userEmail?.takeIf { it.isNotBlank() }?.let {
                                Text(it, style = MaterialTheme.typography.bodyMedium,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    maxLines = 1, overflow = TextOverflow.Ellipsis)
                            }
                        }
                    }
                    if (editingName) {
                        OutlinedTextField(
                            value = firstName,
                            onValueChange = { firstName = it; nameError = null },
                            label = { Text("Nombre") },
                            singleLine = true,
                            modifier = Modifier.fillMaxWidth().testTag("profile_first_name")
                        )
                        OutlinedTextField(
                            value = lastName,
                            onValueChange = { lastName = it; nameError = null },
                            label = { Text("Apellido") },
                            singleLine = true,
                            modifier = Modifier.fillMaxWidth().testTag("profile_last_name")
                        )
                        nameError?.let { Text(it, color = MaterialTheme.colorScheme.error,
                            style = MaterialTheme.typography.bodySmall) }
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            Button(
                                onClick = {
                                    savingName = true
                                    nameError = null
                                    onSaveName(firstName, lastName) { saved, message ->
                                        savingName = false
                                        if (saved) {
                                            editingName = false
                                            nameMessage = message
                                        } else nameError = message
                                    }
                                },
                                enabled = !savingName,
                                modifier = Modifier.testTag("profile_save_name")
                            ) {
                                if (savingName) CircularProgressIndicator(modifier = Modifier.size(20.dp), strokeWidth = 2.dp)
                                else Text("Guardar")
                            }
                            TextButton(onClick = { editingName = false; nameError = null }, enabled = !savingName) {
                                Text("Cancelar")
                            }
                        }
                    } else {
                        TextButton(
                            onClick = {
                                firstName = accountName?.firstName.orEmpty()
                                lastName = accountName?.lastName.orEmpty()
                                nameMessage = null
                                editingName = true
                            },
                            modifier = Modifier.testTag("profile_edit_name")
                        ) {
                            Text(if (accountName?.fullName.isNullOrBlank()) "Añadir nombre y apellido"
                                else "Editar nombre y apellido")
                        }
                    }
                }
            }
            nameMessage?.let {
                Text(it, style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.primary)
            }
        }

        Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
            Text("Participación", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold)
            Text(
                "Funciones asociadas a tu cuenta. El acceso a cada equipo depende de tu vinculación y aprobación.",
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
            roles.sortedBy { it.ordinal }.forEach { role ->
                val label = when (role) {
                    AppRole.COACH -> "Entrenador"
                    AppRole.PLAYER -> "Jugador"
                    AppRole.PARENT -> "Padre o tutor"
                }
                val status = if (role == AppRole.COACH) when (coachApproved) {
                    true -> "Aprobado"
                    false -> "Pendiente de aprobación"
                    null -> "Comprobando aprobación"
                } else null
                Card(modifier = Modifier.fillMaxWidth()) {
                    Row(
                        modifier = Modifier.fillMaxWidth().padding(16.dp),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(label, style = MaterialTheme.typography.bodyLarge)
                        status?.let {
                            Text(it, style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.primary)
                        }
                    }
                }
            }
        }

        HorizontalDivider()

        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Column {
                Text("Tema oscuro", style = MaterialTheme.typography.bodyLarge)
                Text("Apariencia de la app", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
            Switch(
                checked = isDarkTheme,
                onCheckedChange = { onToggleTheme() },
                modifier = Modifier.testTag("profile_theme")
            )
        }

        HorizontalDivider()

        OutlinedButton(
            onClick = onLogout,
            enabled = !isLoggingOut,
            modifier = Modifier.fillMaxWidth().testTag("profile_logout")
        ) {
            if (isLoggingOut) CircularProgressIndicator()
            else Icon(Icons.AutoMirrored.Filled.Logout, contentDescription = null)
            Text("Cerrar sesión", modifier = Modifier.padding(start = 8.dp))
        }
    }
}
