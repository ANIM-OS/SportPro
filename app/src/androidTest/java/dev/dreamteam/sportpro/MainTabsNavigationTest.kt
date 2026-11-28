package dev.dreamteam.sportpro

import android.Manifest
import androidx.compose.ui.test.assertIsSelected
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import dev.dreamteam.sportpro.navigation.SportProNavGraph
import dev.dreamteam.sportpro.ui.auth.AppRole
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
                    onEditRoles = {}
                )
            }
        }

        listOf("teams", "live", "community", "more", "home", "teams").forEach { route ->
            composeRule.onNodeWithTag("tab_$route").performClick()
            composeRule.onNodeWithTag("tab_$route").assertIsSelected()
        }

        composeRule.onNodeWithTag("tab_more").performClick()
        composeRule.onNodeWithText("Anuncios").performClick()
        composeRule.onNodeWithTag("tab_more").assertIsSelected()
        composeRule.onNodeWithTag("tab_teams").performClick()
        composeRule.onNodeWithTag("tab_teams").assertIsSelected()

        composeRule.onNodeWithTag("tab_home").performClick()
        composeRule.onNodeWithTag("home_Anuncios").performClick()
        composeRule.onNodeWithTag("tab_more").assertIsSelected()
        composeRule.onNodeWithTag("tab_teams").performClick()
        composeRule.onNodeWithTag("tab_teams").assertIsSelected()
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
                    onEditRoles = {}
                )
            }
        }

        composeRule.onNodeWithTag("home_Equipos").performClick()
        composeRule.onNodeWithTag("tab_teams").assertIsSelected()
    }
}
