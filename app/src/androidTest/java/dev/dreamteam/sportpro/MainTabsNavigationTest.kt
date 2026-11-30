package dev.dreamteam.sportpro

import android.Manifest
import androidx.compose.ui.test.assertIsSelected
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTextReplacement
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import dev.dreamteam.sportpro.navigation.SportProNavGraph
import dev.dreamteam.sportpro.data.model.AnnouncementAccess
import dev.dreamteam.sportpro.data.model.AnnouncementTeam
import dev.dreamteam.sportpro.ui.announcements.AnnouncementFeed
import dev.dreamteam.sportpro.ui.announcements.AnnouncementsScreen
import dev.dreamteam.sportpro.ui.teams.CreateTeamScreen
import dev.dreamteam.sportpro.ui.auth.AppRole
import dev.dreamteam.sportpro.ui.auth.AccountName
import dev.dreamteam.sportpro.ui.theme.SportProTheme
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class MainTabsNavigationTest {
    @get:Rule val composeRule = createComposeRule()

    @Test
    fun mainTabsAndHomeShortcutOpenTeams() {
        val instrumentation = InstrumentationRegistry.getInstrumentation()
        instrumentation.uiAutomation.grantRuntimePermission(
            instrumentation.targetContext.packageName,
            Manifest.permission.POST_NOTIFICATIONS
        )
        composeRule.setContent {
            SportProTheme(darkTheme = true) {
                SportProNavGraph(
                    userName = "Alex",
                    roles = emptySet(),
                    coachApproved = null,
                    onLogout = {},
                    onSaveName = { _, _, done -> done(true, "Datos personales actualizados") }
                )
            }
        }

        listOf("teams", "live", "community", "more", "home", "teams").forEach { route ->
            composeRule.onNodeWithTag("tab_$route").performClick()
            composeRule.onNodeWithTag("tab_$route").assertIsSelected()
            composeRule.onNodeWithTag("open_profile").assertExists()
        }

        composeRule.onNodeWithTag("tab_more").performClick()
        composeRule.onNodeWithText("Anuncios").performClick()
        composeRule.onNodeWithTag("tab_more").assertIsSelected()
        composeRule.onNodeWithContentDescription("Volver a Más").performClick()
        composeRule.onNodeWithText("Anuncios").assertExists()
        composeRule.onNodeWithTag("tab_teams").performClick()
        composeRule.onNodeWithTag("tab_teams").assertIsSelected()

        composeRule.onNodeWithTag("open_profile").performClick()
        composeRule.onNodeWithText("Mi perfil").assertExists()
        composeRule.onNodeWithTag("profile_theme").assertExists()
        composeRule.onNodeWithTag("profile_logout").assertExists()
        composeRule.onNodeWithText("Roles").assertDoesNotExist()
        composeRule.onNodeWithTag("profile_back").performClick()
        composeRule.onNodeWithTag("tab_teams").assertIsSelected()
        composeRule.onNodeWithTag("tab_home").performClick()
        composeRule.onNodeWithTag("tab_home").assertIsSelected()

        composeRule.onNodeWithTag("home_Anuncios").performClick()
        composeRule.onNodeWithTag("tab_more").assertIsSelected()
        composeRule.onNodeWithTag("tab_teams").performClick()
        composeRule.onNodeWithTag("tab_teams").assertIsSelected()
    }

    @Test
    fun announcementInboxShowsAutomaticSourceAndBackAction() {
        var returned = false
        composeRule.setContent {
            SportProTheme(darkTheme = true) {
                AnnouncementsScreen(
                    feed = AnnouncementFeed(
                        teams = listOf(AnnouncementTeam("equipo-1", "Equipo Azul", AnnouncementAccess.OWNER)),
                        loading = false
                    ),
                    isAdmin = false,
                    onBack = { returned = true }
                )
            }
        }
        composeRule.onNodeWithText("Todavía no hay anuncios. Aparecerán al guardar una convocatoria, planificar un entrenamiento o cambiar un horario.").assertExists()
        composeRule.onNodeWithText("Nuevo").assertDoesNotExist()
        composeRule.onNodeWithContentDescription("Volver a Más").performClick()
        composeRule.runOnIdle { assert(returned) }
    }

    @Test
    fun homeTeamsShortcutOpensTeams() {
        val instrumentation = InstrumentationRegistry.getInstrumentation()
        instrumentation.uiAutomation.grantRuntimePermission(
            instrumentation.targetContext.packageName,
            Manifest.permission.POST_NOTIFICATIONS
        )
        composeRule.setContent {
            SportProTheme(darkTheme = true) {
                SportProNavGraph(
                    userName = "Alex",
                    roles = setOf(AppRole.PLAYER),
                    coachApproved = null,
                    onLogout = {},
                    onSaveName = { _, _, done -> done(true, "Datos personales actualizados") }
                )
            }
        }

        composeRule.onNodeWithTag("home_Equipos").performClick()
        composeRule.onNodeWithTag("tab_teams").assertIsSelected()
    }

    @Test
    fun teamFormUsesItsOwnHeaderAndBackAction() {
        var returned = false
        composeRule.setContent {
            SportProTheme(darkTheme = true) {
                CreateTeamScreen(onBack = { returned = true })
            }
        }

        composeRule.onNodeWithText("Nuevo equipo").assertExists()
        composeRule.onNodeWithTag("tab_teams").assertDoesNotExist()
        composeRule.onNodeWithContentDescription("Volver").performClick()
        composeRule.runOnIdle { assert(returned) }
    }

    @Test
    fun coachHomeActionsKeepTheirDestinations() {
        val instrumentation = InstrumentationRegistry.getInstrumentation()
        instrumentation.uiAutomation.grantRuntimePermission(
            instrumentation.targetContext.packageName,
            Manifest.permission.POST_NOTIFICATIONS
        )
        composeRule.setContent {
            SportProTheme(darkTheme = true) {
                SportProNavGraph(
                    userName = "Alex",
                    roles = setOf(AppRole.COACH),
                    coachApproved = true,
                    onLogout = {},
                    onSaveName = { _, _, done -> done(true, "Datos personales actualizados") }
                )
            }
        }

        composeRule.onNodeWithTag("coach_Equipos").performClick()
        composeRule.onNodeWithTag("tab_teams").assertIsSelected()
        composeRule.onNodeWithTag("tab_home").performClick()
        composeRule.onNodeWithTag("quick_Partidos").performClick()
        composeRule.onNodeWithTag("tab_live").assertIsSelected()
        composeRule.onNodeWithTag("tab_home").performClick()
        composeRule.onNodeWithTag("home_plan_session").performClick()
        composeRule.onNodeWithTag("tab_more").assertIsSelected()
        composeRule.onNodeWithText("NUEVA SESIÓN").assertExists()
        composeRule.onNodeWithContentDescription("Volver").performClick()
        composeRule.onNodeWithText("SESIONES DE ENTRENAMIENTO").assertExists()
    }

    @Test
    fun editingAccountNameUpdatesProfileAndHomeGreeting() {
        val instrumentation = InstrumentationRegistry.getInstrumentation()
        instrumentation.uiAutomation.grantRuntimePermission(
            instrumentation.targetContext.packageName,
            Manifest.permission.POST_NOTIFICATIONS
        )
        var accountName by mutableStateOf(AccountName("Alex", "Rojas"))
        composeRule.setContent {
            SportProTheme(darkTheme = true) {
                SportProNavGraph(
                    userName = accountName.fullName,
                    accountName = accountName,
                    roles = emptySet(),
                    coachApproved = null,
                    onLogout = {},
                    onSaveName = { first, last, done ->
                        accountName = AccountName(first, last)
                        done(true, "Datos personales actualizados")
                    }
                )
            }
        }

        composeRule.onNodeWithTag("open_profile").performClick()
        composeRule.onNodeWithTag("profile_edit_name").performClick()
        composeRule.onNodeWithTag("profile_first_name").performTextReplacement("Brayan")
        composeRule.onNodeWithTag("profile_last_name").performTextReplacement("Huamani")
        composeRule.onNodeWithTag("profile_save_name").performClick()
        composeRule.onNodeWithText("Brayan Huamani").assertExists()
        composeRule.onNodeWithTag("profile_back").performClick()
        composeRule.onNodeWithText("Brayan Huamani").assertExists()
    }
}
