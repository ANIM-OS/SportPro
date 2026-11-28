package dev.dreamteam.sportpro.ui.auth

import dev.dreamteam.sportpro.ui.components.Button
import dev.dreamteam.sportpro.ui.components.OutlinedButton
import dev.dreamteam.sportpro.ui.components.AppButtonShape
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

@Composable
fun RoleSelectionScreen(
    userEmail: String,
    userName: String = "Usuario SportPro",
    onEnterClick: (Set<String>) -> Unit,
    initialRoles: Set<String> = emptySet(),
    isGoogleAccount: Boolean = false,
    isLoading: Boolean = false,
    // true al entrar desde "Roles" con la cuenta ya completa; false al terminar el registro.
    isEditing: Boolean = false,
    // null mientras se consulta coachApprovals.
    coachApproved: Boolean? = false,
    onCancelClick: () -> Unit,
    isDarkTheme: Boolean = true,
    onToggleTheme: () -> Unit = {}
) {
    var selectedRoles by remember(initialRoles) { mutableStateOf(initialRoles) }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(MaterialTheme.colorScheme.background)
            .padding(24.dp)
    ) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .navigationBarsPadding()
                .statusBarsPadding(),
            verticalArrangement = Arrangement.Center,
            horizontalAlignment = Alignment.Start
        ) {
            // Header with Logo & Theme Toggle
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(
                        text = "Sport",
                        color = MaterialTheme.colorScheme.primary,
                        fontSize = 36.sp,
                        fontWeight = FontWeight.Bold
                    )
                    Spacer(modifier = Modifier.width(4.dp))
                    Text(
                        text = "Pro",
                        color = MaterialTheme.colorScheme.onBackground,
                        fontSize = 36.sp,
                        fontWeight = FontWeight.Bold
                    )
                }

                Surface(
                    onClick = onToggleTheme,
                    shape = AppButtonShape,
                    color = MaterialTheme.colorScheme.surface,
                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.surfaceVariant)
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 12.dp, vertical = 6.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(
                            text = if (isDarkTheme) "🌙 MODO OSCURO" else "☀️ MODO CLARO",
                            color = MaterialTheme.colorScheme.onSurface,
                            fontSize = 11.sp,
                            fontWeight = FontWeight.Bold
                        )
                    }
                }
            }

            Spacer(modifier = Modifier.height(20.dp))

            Text(
                text = if (isEditing) "TUS ROLES" else "ELIGE TU ROL",
                color = MaterialTheme.colorScheme.onBackground,
                fontSize = 24.sp,
                fontWeight = FontWeight.Bold
            )
            Spacer(modifier = Modifier.height(4.dp))
            Text(
                text = if (isEditing) "Actualiza los roles que describen tu perfil"
                else "Último paso para completar tu cuenta",
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                fontSize = 14.sp
            )

            Spacer(modifier = Modifier.height(24.dp))

            // User Info Card
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .background(MaterialTheme.colorScheme.surface, RoundedCornerShape(12.dp))
                    .border(1.dp, MaterialTheme.colorScheme.surfaceVariant, RoundedCornerShape(12.dp))
                    .padding(16.dp)
            ) {
                Column {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        if (isGoogleAccount) {
                            Text(text = " G ", color = Color(0xFF4285F4), fontWeight = FontWeight.Bold)
                            Spacer(modifier = Modifier.width(8.dp))
                        }
                        Text(
                            text = if (isGoogleAccount) "Datos recibidos de Google" else "Datos de tu cuenta",
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            fontSize = 12.sp
                        )
                    }
                    Spacer(modifier = Modifier.height(12.dp))
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Text(text = "Nombre", color = MaterialTheme.colorScheme.onSurfaceVariant, fontSize = 13.sp)
                        Text(text = userName, color = MaterialTheme.colorScheme.onSurface, fontSize = 13.sp, fontWeight = FontWeight.Medium)
                    }
                    Spacer(modifier = Modifier.height(6.dp))
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Text(text = "Correo", color = MaterialTheme.colorScheme.onSurfaceVariant, fontSize = 13.sp)
                        Text(text = userEmail, color = MaterialTheme.colorScheme.onSurface, fontSize = 13.sp, fontWeight = FontWeight.Medium)
                    }
                }
            }

            Spacer(modifier = Modifier.height(24.dp))

            Text(
                text = "¿CUÁL ES TU ROL EN LA PLATAFORMA?",
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                fontSize = 11.sp,
                fontWeight = FontWeight.Bold,
                letterSpacing = 1.sp
            )

            Spacer(modifier = Modifier.height(12.dp))

            RoleOptions(
                selectedRoles = selectedRoles,
                coachApproved = coachApproved,
                onToggleRole = { roleName ->
                    selectedRoles = if (roleName in selectedRoles) {
                        if (selectedRoles.size > 1) selectedRoles - roleName else selectedRoles
                    } else {
                        selectedRoles + roleName
                    }
                }
            )

            Spacer(modifier = Modifier.height(16.dp))

            Text(
                text = "Puedes seleccionar más de uno. Estos roles describen tu perfil; no te dan control sobre equipos de otras personas.",
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                fontSize = 12.sp
            )

            Spacer(modifier = Modifier.height(28.dp))

            if (selectedRoles.isEmpty()) {
                Text(
                    text = "Elige al menos un rol para continuar",
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    fontSize = 12.sp
                )
                Spacer(modifier = Modifier.height(8.dp))
            }

            // Enter Button
            Button(
                onClick = { onEnterClick(selectedRoles) },
                modifier = Modifier
                    .fillMaxWidth()
                    .height(50.dp),
                shape = RoundedCornerShape(12.dp),
                colors = ButtonDefaults.buttonColors(containerColor = MaterialTheme.colorScheme.primary),
                enabled = !isLoading && selectedRoles.isNotEmpty()
            ) {
                if (isLoading) {
                    CircularProgressIndicator(color = Color.White, modifier = Modifier.size(24.dp))
                } else {
                    Text(
                        text = if (isEditing) "GUARDAR CAMBIOS" else "ENTRAR A SPORT PRO",
                        color = Color.White,
                        fontWeight = FontWeight.Bold,
                        fontSize = 15.sp
                    )
                }
            }

            Spacer(modifier = Modifier.height(16.dp))

            Box(modifier = Modifier.fillMaxWidth(), contentAlignment = Alignment.Center) {
                Text(
                    text = if (isEditing) "Cancelar y volver" else "Cancelar y volver al inicio de sesión",
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    fontSize = 13.sp,
                    modifier = Modifier.clickable(enabled = !isLoading) { onCancelClick() }
                )
            }
        }
    }
}

/** Role buttons shared by registration and role selection. */
@Composable
internal fun RoleOptions(
    selectedRoles: Set<String>,
    coachApproved: Boolean? = false,
    onToggleRole: (String) -> Unit
) {
    val roles = listOf(
        "JUGADOR" to Color(0xFFFF6600),
        "ENTRENADOR" to Color(0xFFFFCC00),
        "PADRE / TUTOR" to Color(0xFF00C853)
    )

    // Role Buttons
    Column(
        modifier = Modifier.fillMaxWidth(),
        verticalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        roles.forEach { (roleName, roleColor) ->
            val isSelected = selectedRoles.contains(roleName)
            OutlinedButton(
                onClick = { onToggleRole(roleName) },
                modifier = Modifier
                    .fillMaxWidth()
                    .height(50.dp),
                shape = RoundedCornerShape(12.dp),
                border = BorderStroke(if (isSelected) 2.dp else 1.dp, if (isSelected) roleColor else MaterialTheme.colorScheme.surfaceVariant),
                colors = ButtonDefaults.outlinedButtonColors(
                    containerColor = if (isSelected) roleColor.copy(alpha = 0.15f) else MaterialTheme.colorScheme.surface
                )
            ) {
                Text(
                    text = roleName,
                    color = if (isSelected) roleColor else MaterialTheme.colorScheme.onSurface,
                    fontWeight = FontWeight.Bold,
                    fontSize = 14.sp
                )
            }
        }
        // Sin texto mientras coachApproved es null, para no mostrar "pendiente" a una entrenadora aprobada.
        if ("ENTRENADOR" in selectedRoles && coachApproved == true) {
            Text(
                text = "Tu rol de entrenador está aprobado.",
                color = MaterialTheme.colorScheme.primary,
                fontSize = 12.sp
            )
        } else if ("ENTRENADOR" in selectedRoles && coachApproved == false) {
            Text(
                text = "Los permisos de entrenador se activan cuando la administración aprueba tu rol.",
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                fontSize = 12.sp
            )
        }
    }
}
