package com.example

import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import com.example.ai.GeneratedPolicyDraft
import com.example.ai.GeneratedRouteDraft
import com.example.ai.GeneratedRouteStepDraft
import com.example.ui.HubUiState
import com.example.ui.screens.AiGovernanceScreen
import com.example.ui.screens.DashboardScreen
import com.example.ui.theme.McpHubTheme
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36], qualifiers = "w411dp-h915dp-xxhdpi")
class HubModalUiTest {

    @get:Rule
    val composeRule = createComposeRule()

    @Test
    fun `ai governance shows analyzing banner and error recovery hint`() {
        var openedSettings = false
        composeRule.mainClock.autoAdvance = false
        composeRule.setContent {
            McpHubTheme(darkTheme = true) {
                AiGovernanceScreen(
                    state = HubUiState(
                        isAnalyzingAi = true,
                        aiError = "Simulated connectivity timeout",
                    ),
                    onBack = {},
                    onRunAnalysis = {},
                    onApplyAction = {},
                    onDismissAction = {},
                    onClearActions = {},
                    onDeleteMemory = {},
                    onSendAdvisorMessage = {},
                    onClearAdvisorChat = {},
                    onSaveSnapshot = {},
                    onRestoreSnapshot = {},
                    onDeleteSnapshot = {},
                    onAddSubscription = { _, _, _, _ -> },
                    onToggleSubscription = { _, _ -> },
                    onDeleteSubscription = {},
                    onClearAnomalies = {},
                    onGenerateMtlsIdentity = {},
                    onToggleWatchdog = {},
                    onToggleSchemaValidation = {},
                    onToggleSsrfShield = {},
                    onToggleHedgedFailover = {},
                    onGenerateRoute = {},
                    onSaveRouteDraft = {},
                    onGeneratePolicy = {},
                    onSavePolicyDraft = {},
                    onClearDrafts = {},
                    onOpenSettings = { openedSettings = true },
                )
            }
        }
        composeRule.mainClock.advanceTimeBy(100)

        composeRule.onNodeWithTag("ai_analyzing_banner").performScrollTo().assertIsDisplayed()
        composeRule.onNodeWithText("Simulated connectivity timeout").performScrollTo().assertIsDisplayed()
        composeRule.onNodeWithText("Open Settings").performScrollTo().performClick()
        assertTrue(openedSettings)
    }

    @Test
    fun `ai studio tab displays route and policy drafts and handles save`() {
        var savedRoute = false
        var savedPolicy = false
        val routeDraft = GeneratedRouteDraft(
            name = "Telemetry Sync",
            description = "Reads device status and stores in KV",
            triggerType = "MANUAL",
            steps = listOf(
                GeneratedRouteStepDraft(
                    label = "Read Status",
                    targetPluginId = "hub_core",
                    targetToolName = "device_status",
                    argumentsTemplateJson = "{}",
                ),
            ),
            modelUsed = "gemini-4-hydrogen",
        )
        val policyDraft = GeneratedPolicyDraft(
            name = "Approve HTTP Relay",
            ruleType = "REQUIRE_APPROVAL",
            targetPattern = "hub_core.http_relay",
            ruleValue = "",
            rationale = "Human review required before outbound calls",
            modelUsed = "gemini-4-hydrogen",
        )

        composeRule.setContent {
            McpHubTheme(darkTheme = false) {
                AiGovernanceScreen(
                    state = HubUiState(
                        aiRouteDraft = routeDraft,
                        aiPolicyDraft = policyDraft,
                    ),
                    onBack = {},
                    onRunAnalysis = {},
                    onApplyAction = {},
                    onDismissAction = {},
                    onClearActions = {},
                    onDeleteMemory = {},
                    onSendAdvisorMessage = {},
                    onClearAdvisorChat = {},
                    onSaveSnapshot = {},
                    onRestoreSnapshot = {},
                    onDeleteSnapshot = {},
                    onAddSubscription = { _, _, _, _ -> },
                    onToggleSubscription = { _, _ -> },
                    onDeleteSubscription = {},
                    onClearAnomalies = {},
                    onGenerateMtlsIdentity = {},
                    onToggleWatchdog = {},
                    onToggleSchemaValidation = {},
                    onToggleSsrfShield = {},
                    onToggleHedgedFailover = {},
                    onGenerateRoute = {},
                    onSaveRouteDraft = { savedRoute = true },
                    onGeneratePolicy = {},
                    onSavePolicyDraft = { savedPolicy = true },
                    onClearDrafts = {},
                )
            }
        }

        composeRule.onNodeWithTag("ai_gov_tab_studio").performClick()
        composeRule.onNodeWithText("Telemetry Sync").performScrollTo().assertIsDisplayed()
        composeRule.onNodeWithTag("ai_save_route_button").performScrollTo().performClick()
        assertTrue(savedRoute)

        composeRule.onNodeWithText("Approve HTTP Relay").performScrollTo().assertIsDisplayed()
        composeRule.onNodeWithTag("ai_save_policy_button").performScrollTo().performClick()
        assertTrue(savedPolicy)
    }

    @Test
    fun `dashboard quick start checklist dismisses cleanly`() {
        composeRule.setContent {
            McpHubTheme(darkTheme = true) {
                DashboardScreen(
                    state = HubUiState(),
                    onToggleServer = {},
                    onCopyText = { _, _ -> },
                    onOpenPlugins = {},
                    onOpenPluginDetail = {},
                    onOpenRegisterPlugin = {},
                    onOpenRoutes = {},
                    onCreateRoute = {},
                    onRunRoute = {},
                    onToggleRoute = { _, _ -> },
                    onOpenLogs = {},
                    onRunLoopbackTest = {},
                    onOpenQrPairing = {},
                    onOpenMesh = {},
                    onOpenPolicies = {},
                    onOpenPerfLab = {},
                    onOpenAiGovernance = {},
                    onSelectWorkspace = {},
                )
            }
        }

        composeRule.onNodeWithTag("onboarding_checklist_card").assertIsDisplayed()
        composeRule.onNodeWithTag("dismiss_onboarding_button").performClick()
        composeRule.onNodeWithTag("onboarding_checklist_card").assertDoesNotExist()
    }
}
