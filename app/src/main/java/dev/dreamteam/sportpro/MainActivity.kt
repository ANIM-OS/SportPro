package dev.dreamteam.sportpro

import dev.dreamteam.sportpro.ui.components.Button
import android.os.Bundle
import android.util.Log
import android.widget.Toast
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.credentials.ClearCredentialStateRequest
import androidx.credentials.exceptions.ClearCredentialException
import androidx.credentials.exceptions.GetCredentialCancellationException
import androidx.credentials.exceptions.GetCredentialException
import androidx.credentials.exceptions.GetCredentialProviderConfigurationException
import androidx.credentials.exceptions.NoCredentialException
import androidx.credentials.CredentialManager
import androidx.credentials.CustomCredential
import androidx.credentials.GetCredentialRequest
import androidx.lifecycle.viewmodel.compose.viewModel
import com.google.android.libraries.identity.googleid.GetSignInWithGoogleOption
import com.google.android.libraries.identity.googleid.GoogleIdTokenParsingException
import com.google.android.libraries.identity.googleid.GoogleIdTokenCredential
import com.google.firebase.auth.FirebaseAuth
import com.google.firebase.auth.GoogleAuthProvider
import dev.dreamteam.sportpro.ui.auth.*
import dev.dreamteam.sportpro.ui.theme.SportProTheme
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.launch
import dev.dreamteam.sportpro.navigation.SportProNavGraph

enum class Screen {
    LOGIN,
    REGISTER,
    ROLE_SELECTION,
    HOME
}

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        setContent {
            var isDarkTheme by remember { mutableStateOf(true) }

            SportProTheme(darkTheme = isDarkTheme) {
                val authViewModel: AuthViewModel = viewModel()
                val authState by authViewModel.authState.collectAsState()
                val sessionRoles by authViewModel.sessionRoles.collectAsState()
                val coachApproved by authViewModel.coachApproved.collectAsState()
                val currentUser = FirebaseAuth.getInstance().currentUser
                val context = LocalContext.current
                val webClientId = stringResource(R.string.default_web_client_id)
                val scope = rememberCoroutineScope()
                val credentialManager = remember(context) { CredentialManager.create(context) }

                var currentScreen by remember {
                    mutableStateOf(Screen.LOGIN)
                }
                LaunchedEffect(Unit) { authViewModel.checkSession() }
                var errorMessage by remember { mutableStateOf<String?>(null) }
                var isEmailError by remember { mutableStateOf(false) }
                var isSigningOut by remember { mutableStateOf(false) }
                val isLoading = authState is AuthState.Loading || isSigningOut
                val isGoogleLoading = (authState as? AuthState.Loading)?.isGoogle == true
                var registeredEmail by remember { mutableStateOf(currentUser?.email ?: "") }
                var editingRoles by remember { mutableStateOf(false) }

                // Handle AuthState changes
                LaunchedEffect(authState) {
                    when (val state = authState) {
                        is AuthState.Loading -> {
                            errorMessage = null
                        }
                        is AuthState.Success -> {
                            errorMessage = null
                            registeredEmail = FirebaseAuth.getInstance().currentUser?.email ?: "usuario@sportpro.dev"
                            currentScreen = if (state.needsRoleSelection) Screen.ROLE_SELECTION else Screen.HOME
                            if (!state.needsRoleSelection) editingRoles = false
                            state.message?.let { Toast.makeText(context, it, Toast.LENGTH_LONG).show() }
                            authViewModel.resetState()
                        }
                        is AuthState.Error -> {
                            errorMessage = state.message
                            isEmailError = state.isEmailError
                            Toast.makeText(context, state.message, Toast.LENGTH_LONG).show()
                            authViewModel.resetState()
                        }
                        is AuthState.Idle -> Unit
                    }
                }

                val signOut: () -> Unit = {
                    if (!isSigningOut && authViewModel.authState.value !is AuthState.Loading) {
                        isSigningOut = true
                        scope.launch {
                            try {
                                // US-17: baja de los temas FCM de los equipos antes de salir.
                                dev.dreamteam.sportpro.notifications.TeamTopics.unsubscribeAll(context)
                                FirebaseAuth.getInstance().signOut()
                                credentialManager.clearCredentialState(ClearCredentialStateRequest())
                            } catch (e: ClearCredentialException) {
                                Log.w("GoogleSignIn", "Could not clear credential state", e)
                                Toast.makeText(context, "Sesión cerrada. No se pudo limpiar el selector de cuentas de Google", Toast.LENGTH_LONG).show()
                            } finally {
                                authViewModel.clearSession()
                                errorMessage = null
                                currentScreen = Screen.LOGIN
                                isSigningOut = false
                            }
                        }
                    }
                }

                val startGoogleSignIn: () -> Unit = {
                    val busy = isSigningOut || authViewModel.authState.value is AuthState.Loading
                    if (!busy && !isOnline(context)) {
                        // Sin red, el selector de Google se cierra como si se cancelara.
                        authViewModel.googleSignInFailed(NO_CONNECTION_MESSAGE)
                    } else if (!busy && authViewModel.beginGoogleSignIn()) {
                        scope.launch {
                            try {
                                val googleIdOption = GetSignInWithGoogleOption.Builder(
                                    webClientId
                                ).build()

                                val request = GetCredentialRequest.Builder()
                                    .addCredentialOption(googleIdOption)
                                    .build()

                                val result = credentialManager.getCredential(context, request)
                                val credential = result.credential

                                if (credential is CustomCredential && credential.type == GoogleIdTokenCredential.TYPE_GOOGLE_ID_TOKEN_CREDENTIAL) {
                                    val googleIdTokenCredential = GoogleIdTokenCredential.createFrom(credential.data)
                                    val googleIdToken = googleIdTokenCredential.idToken
                                    authViewModel.signInWithGoogle(googleIdToken)
                                } else {
                                    authViewModel.googleSignInFailed("Credencial de Google no válida")
                                }
                            } catch (e: GetCredentialCancellationException) {
                                // Si se perdió la red durante el selector, no es una cancelación real.
                                if (isOnline(context)) authViewModel.cancelGoogleSignIn()
                                else authViewModel.googleSignInFailed(NO_CONNECTION_MESSAGE)
                            } catch (e: CancellationException) {
                                authViewModel.cancelGoogleSignIn()
                                throw e
                            } catch (e: GoogleIdTokenParsingException) {
                                authViewModel.googleSignInFailed("No se pudo validar la credencial de Google")
                            } catch (e: NoCredentialException) {
                                Log.w("GoogleSignIn", "No Google credential: ${e.type}", e)
                                authViewModel.googleSignInFailed(
                                    if (isOnline(context)) "No hay ninguna cuenta de Google disponible en este dispositivo. Añade una en Ajustes e inténtalo de nuevo"
                                    else NO_CONNECTION_MESSAGE
                                )
                            } catch (e: GetCredentialProviderConfigurationException) {
                                Log.w("GoogleSignIn", "Credential provider unavailable: ${e.type}", e)
                                authViewModel.googleSignInFailed("Google Play Services no está disponible o necesita actualizarse")
                            } catch (e: GetCredentialException) {
                                Log.w("GoogleSignIn", "Google sign-in failed: ${e.type}", e)
                                authViewModel.googleSignInFailed(
                                    if (isOnline(context)) "No se pudo iniciar sesión con Google. Inténtalo de nuevo"
                                    else NO_CONNECTION_MESSAGE
                                )
                            }
                        }
                    }
                }

                Surface(
                    modifier = Modifier.fillMaxSize(),
                    color = MaterialTheme.colorScheme.background
                ) {
                    when (currentScreen) {
                        Screen.LOGIN -> LoginScreen(
                            onLoginClick = { email, pass ->
                                authViewModel.login(email, pass)
                            },
                            onGoogleLoginClick = startGoogleSignIn,
                            onForgotPasswordClick = { email -> authViewModel.sendPasswordReset(email) },
                            onNavigateToRegister = {
                                errorMessage = null
                                currentScreen = Screen.REGISTER
                            },
                            errorMessage = errorMessage,
                            isLoading = isLoading,
                            isGoogleLoading = isGoogleLoading,
                            isDarkTheme = isDarkTheme,
                            onToggleTheme = { isDarkTheme = !isDarkTheme }
                        )
                        Screen.REGISTER -> RegisterScreen(
                            onRegisterClick = { firstName, lastName, email, pass, roles ->
                                authViewModel.register(firstName, lastName, email, pass, roles)
                            },
                            onGoogleRegisterClick = startGoogleSignIn,
                            onNavigateToLogin = {
                                errorMessage = null
                                currentScreen = Screen.LOGIN
                            },
                            onClearError = { errorMessage = null },
                            errorMessage = errorMessage,
                            isEmailError = isEmailError,
                            isLoading = isLoading,
                            isGoogleLoading = isGoogleLoading,
                            isDarkTheme = isDarkTheme,
                            onToggleTheme = { isDarkTheme = !isDarkTheme }
                        )
                        Screen.ROLE_SELECTION -> RoleSelectionScreen(
                            userEmail = registeredEmail,
                            userName = FirebaseAuth.getInstance().currentUser?.displayName?.takeIf { it.isNotBlank() }
                                ?: registeredEmail.substringBefore("@").replace(".", " ").replaceFirstChar { it.uppercase() },
                            onEnterClick = { roles -> authViewModel.saveRoles(roles) },
                            initialRoles = sessionRoles.map { it.code }.toSet(),
                            isGoogleAccount = FirebaseAuth.getInstance().currentUser?.providerData.orEmpty()
                                .any { it.providerId == GoogleAuthProvider.PROVIDER_ID },
                            isLoading = isLoading,
                            isEditing = editingRoles,
                            coachApproved = coachApproved,
                            onCancelClick = {
                                if (editingRoles) {
                                    editingRoles = false
                                    currentScreen = Screen.HOME
                                } else signOut()
                            },
                            isDarkTheme = isDarkTheme,
                            onToggleTheme = { isDarkTheme = !isDarkTheme }
                        )
                        Screen.HOME -> SportProNavGraph(
                            userName = FirebaseAuth.getInstance().currentUser?.displayName,
                            roles = sessionRoles,
                            coachApproved = coachApproved,
                            onLogout = signOut,
                            onEditRoles = {
                                editingRoles = true
                                currentScreen = Screen.ROLE_SELECTION
                            },
                            isLoading = isSigningOut,
                            isDarkTheme = isDarkTheme,
                            onToggleTheme = { isDarkTheme = !isDarkTheme }
                        )
                    }
                }
            }
        }
    }
}

@Composable
fun HomeScreen(userEmail: String, onLogout: () -> Unit, isLoading: Boolean = false, isDarkTheme: Boolean = true, onToggleTheme: () -> Unit = {}) {
    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(MaterialTheme.colorScheme.background)
            .padding(24.dp),
        contentAlignment = Alignment.Center
    ) {
        Column(horizontalAlignment = Alignment.CenterHorizontally) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(text = "Sport", color = MaterialTheme.colorScheme.primary, fontSize = 38.sp, fontWeight = FontWeight.Bold)
                Spacer(modifier = Modifier.width(4.dp))
                Text(text = "Pro", color = MaterialTheme.colorScheme.onBackground, fontSize = 38.sp, fontWeight = FontWeight.Bold)
            }
            Spacer(modifier = Modifier.height(16.dp))
            Text(text = "¡Bienvenido de nuevo!", color = MaterialTheme.colorScheme.onBackground, fontSize = 18.sp, fontWeight = FontWeight.SemiBold)
            Spacer(modifier = Modifier.height(8.dp))
            Text(text = userEmail, color = MaterialTheme.colorScheme.onSurfaceVariant, fontSize = 14.sp)
            Spacer(modifier = Modifier.height(32.dp))
            Button(
                onClick = onLogout,
                enabled = !isLoading,
                colors = ButtonDefaults.buttonColors(containerColor = MaterialTheme.colorScheme.surfaceVariant),
                shape = RoundedCornerShape(12.dp)
            ) {
                Text(text = "Cerrar sesión", color = MaterialTheme.colorScheme.onSurface, fontWeight = FontWeight.Bold)
            }
        }
    }
}
