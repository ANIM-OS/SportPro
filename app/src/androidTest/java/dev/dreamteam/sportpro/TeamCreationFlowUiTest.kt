package dev.dreamteam.sportpro

import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.test.ext.junit.runners.AndroidJUnit4
import dev.dreamteam.sportpro.data.model.Team
import dev.dreamteam.sportpro.ui.teams.CreateTeamScreen
import dev.dreamteam.sportpro.ui.teams.TeamManagementScreen
import dev.dreamteam.sportpro.ui.teams.TeamsViewModel
import dev.dreamteam.sportpro.ui.theme.SportProTheme
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class TeamCreationFlowUiTest {
    @get:Rule val composeRule = createComposeRule()

    @Test
    fun createFormShowsRequiredFieldsAndAdaptsToAcademy() {
        composeRule.setContent {
            SportProTheme(darkTheme = true) {
                CreateTeamScreen(onBack = {})
            }
        }

        composeRule.onNodeWithText("Nuevo equipo").assertExists()
        composeRule.onNodeWithText("CATEGORÍAS DEL EQUIPO *").assertExists()
        composeRule.onNodeWithText("CANCELAR").assertDoesNotExist()
        composeRule.onNodeWithText("Ciudad (opcional)").assertDoesNotExist()

        composeRule.onNodeWithTag("create_type_academia").performClick()
        composeRule.onNodeWithText("Nueva academia").assertExists()
        composeRule.onNodeWithText("CATEGORÍAS DE LA ACADEMIA *").assertExists()
        composeRule.onNodeWithText("Podrás vincularlos después de crearla.", substring = true).assertExists()
        composeRule.onNodeWithTag("create_optional_details").performClick()
        composeRule.onNodeWithText("Ciudad (opcional)").assertExists()
        composeRule.onNodeWithText("Seleccionar foto de la academia (opcional)").assertExists()
    }

    @Test
    fun academyHasLinkedTeamsWithoutPlayerOrMatchActions() {
        val academy = Team(id = "academy-test", createdBy = "coach", name = "Academia Halcones",
            type = "ACADEMIA", categories = listOf("SUB-15"))
        composeRule.setContent {
            SportProTheme(darkTheme = true) {
                TeamManagementScreen(team = academy, userId = "coach", viewModel = viewModel<TeamsViewModel>(),
                    canUseCoachTools = true, onBack = {}, onEmailInvite = {})
            }
        }

        composeRule.onNodeWithText("Equipos de la academia (0)").assertExists()
        composeRule.onNodeWithText("QR para unirse").assertDoesNotExist()
        composeRule.onNodeWithText("PLANTILLA").assertDoesNotExist()
        composeRule.onNodeWithText("ALINEACIÓN").assertDoesNotExist()
        composeRule.onNodeWithText("Invitar por correo").assertDoesNotExist()
    }

    @Test
    fun teamShowsInvitationFirstAndKeepsQrOptional() {
        val team = Team(id = "team-test", createdBy = "coach", name = "Halcones",
            type = "EQUIPO", categories = listOf("SUB-15"))
        composeRule.setContent {
            SportProTheme(darkTheme = true) {
                TeamManagementScreen(team = team, userId = "coach", viewModel = viewModel<TeamsViewModel>(),
                    canUseCoachTools = true, onBack = {}, onEmailInvite = {})
            }
        }

        composeRule.onNodeWithText("Invitar jugador a SUB-15").assertExists()
        composeRule.onNodeWithText("Usar QR para solicitar ingreso").assertExists()
        composeRule.onNodeWithText("QR para unirse").assertDoesNotExist()
    }
}
