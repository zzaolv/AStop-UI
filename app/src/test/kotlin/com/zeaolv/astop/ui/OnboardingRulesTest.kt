package com.zeaolv.astop.ui

import com.zeaolv.astop.sdk.SetupState
import com.zeaolv.astop.ui.onboarding.EnvNext
import com.zeaolv.astop.ui.onboarding.EnvStatus
import com.zeaolv.astop.ui.onboarding.EnvStep
import com.zeaolv.astop.ui.onboarding.OnboardingPage
import com.zeaolv.astop.ui.onboarding.OnboardingRules
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** 引导流程规则：环境清单由单个 SetupState 推出、前进条件、跳过去向。 */
class OnboardingRulesTest {
    private fun statusOf(state: SetupState) =
        OnboardingRules.rows(state).associate { it.step to it.status }

    @Test
    fun readyAndDegradedMakeEverythingDone() {
        listOf(SetupState.READY, SetupState.DEGRADED).forEach { s ->
            assertTrue(OnboardingRules.rows(s).all { it.status == EnvStatus.Done })
            assertEquals(EnvNext.Ready, OnboardingRules.envNext(s))
        }
    }

    @Test
    fun rowsBeforeBlockingAreDoneAndAfterArePending() {
        val m = statusOf(SetupState.SCOPE_MISSING)
        assertEquals(EnvStatus.Done, m[EnvStep.Root])
        assertEquals(EnvStatus.Done, m[EnvStep.Daemon])
        assertEquals(EnvStatus.Done, m[EnvStep.LsPosed])
        assertEquals(EnvStatus.Problem, m[EnvStep.Scope])
        assertEquals(EnvStatus.Pending, m[EnvStep.Probe])
    }

    @Test
    fun connectingIsWorkingOnDaemonRow() {
        val m = statusOf(SetupState.CONNECTING)
        assertEquals(EnvStatus.Done, m[EnvStep.Module])
        assertEquals(EnvStatus.Working, m[EnvStep.Daemon])
        assertEquals(EnvStatus.Pending, m[EnvStep.LsPosed])
    }

    @Test
    fun rootProblemsBlockAtTheFirstRow() {
        listOf(
                SetupState.SECONDARY_USER,
                SetupState.NO_ROOT,
                SetupState.ROOT_DENIED,
                SetupState.UNSUPPORTED,
            )
            .forEach { s ->
                assertEquals(EnvStep.Root, OnboardingRules.blockingStep(s))
                assertEquals(EnvNext.Blocked, OnboardingRules.envNext(s))
                assertFalse(OnboardingRules.canAdvance(OnboardingPage.Environment, true, s))
            }
    }

    @Test
    fun pendingRebootAllowsContinuing() {
        listOf(SetupState.MODULE_PENDING_REBOOT, SetupState.PROBE_PENDING_REBOOT).forEach { s ->
            assertEquals(EnvNext.Later, OnboardingRules.envNext(s))
            assertTrue(OnboardingRules.canAdvance(OnboardingPage.Environment, true, s))
        }
    }

    @Test
    fun everyStateHasConsistentRows() {
        SetupState.entries.forEach { s ->
            assertEquals(s.name, EnvStep.entries.size, OnboardingRules.rows(s).size)
        }
    }

    @Test
    fun privacyNeedsAgreement() {
        assertFalse(OnboardingRules.canAdvance(OnboardingPage.Privacy, false, SetupState.READY))
        assertTrue(OnboardingRules.canAdvance(OnboardingPage.Privacy, true, SetupState.NO_ROOT))
        assertTrue(OnboardingRules.canAdvance(OnboardingPage.License, false, SetupState.NO_ROOT))
    }

    @Test
    fun skipNeverPassesRequirementPages() {
        assertEquals(OnboardingPage.Privacy, OnboardingRules.skipTarget(OnboardingPage.Welcome))
        assertEquals(OnboardingPage.Environment, OnboardingRules.skipTarget(OnboardingPage.Status))
        assertEquals(
            OnboardingPage.Environment,
            OnboardingRules.skipTarget(OnboardingPage.Appearance),
        )
        assertEquals(OnboardingPage.Finish, OnboardingRules.skipTarget(OnboardingPage.License))
        assertNull(OnboardingRules.skipTarget(OnboardingPage.Privacy))
        assertNull(OnboardingRules.skipTarget(OnboardingPage.Environment))
        assertNull(OnboardingRules.skipTarget(OnboardingPage.Finish))
    }
}
