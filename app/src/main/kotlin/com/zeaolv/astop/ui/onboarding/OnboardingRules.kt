package com.zeaolv.astop.ui.onboarding

import androidx.compose.runtime.Immutable
import com.zeaolv.astop.sdk.SetupState

/** 七页，顺序即显示顺序。 */
internal enum class OnboardingPage {
    Welcome,
    Privacy,
    Status,
    Appearance,
    Environment,
    License,
    Finish,
}

/** 六个步骤，顺序即依赖顺序。 */
internal enum class EnvStep {
    Root,
    Module,
    Daemon,
    LsPosed,
    Scope,
    Probe,
}

internal enum class EnvStatus {
    Done,

    /** 等待系统 / 守护进程。 */
    Working,

    /** 卡在这里，需用户处理。 */
    Problem,

    /** 前面的步骤未完成。 */
    Pending,
}

@Immutable internal data class EnvRow(val step: EnvStep, val status: EnvStatus)

internal enum class EnvNext {
    Ready,

    /** 只差重启：可先继续，主界面横幅会继续提醒。 */
    Later,

    /** 还有步骤要处理，不能继续。 */
    Blocked,
}

/** 引导流程的纯规则：由 [SetupState] 推出环境清单、各页前进条件与"跳过"去向。 */
internal object OnboardingRules {
    /** 当前卡住的步骤；`null` 表示全部就绪。 */
    fun blockingStep(state: SetupState): EnvStep? =
        when (state) {
            SetupState.SECONDARY_USER,
            SetupState.NO_ROOT,
            SetupState.ROOT_DENIED,
            SetupState.UNSUPPORTED -> EnvStep.Root
            SetupState.MODULE_MISSING,
            SetupState.MODULE_PENDING_REBOOT,
            SetupState.MODULE_OUTDATED -> EnvStep.Module
            SetupState.CONTROLLER_OTHER,
            SetupState.CONNECTING,
            SetupState.DAEMON_STOPPED,
            SetupState.DAEMON_UPDATING -> EnvStep.Daemon
            SetupState.LSPOSED_MISSING -> EnvStep.LsPosed
            SetupState.SCOPE_MISSING -> EnvStep.Scope
            SetupState.PROBE_PENDING_REBOOT -> EnvStep.Probe
            SetupState.READY,
            SetupState.DEGRADED -> null
        }

    /** 阻塞行是"进行中"（等待）还是"需要处理"。 */
    private fun isWorking(state: SetupState): Boolean =
        state == SetupState.CONNECTING || state == SetupState.DAEMON_UPDATING

    /** 阻塞行之前为已完成，阻塞行显示问题，之后为等待。 */
    fun rows(state: SetupState): List<EnvRow> {
        val blocking = blockingStep(state)
        return EnvStep.entries.map { step ->
            val status =
                when {
                    blocking == null -> EnvStatus.Done
                    step < blocking -> EnvStatus.Done
                    step == blocking ->
                        if (isWorking(state)) EnvStatus.Working else EnvStatus.Problem
                    else -> EnvStatus.Pending
                }
            EnvRow(step, status)
        }
    }

    fun envNext(state: SetupState): EnvNext =
        when (state) {
            SetupState.READY,
            SetupState.DEGRADED -> EnvNext.Ready
            SetupState.MODULE_PENDING_REBOOT,
            SetupState.PROBE_PENDING_REBOOT -> EnvNext.Later
            else -> EnvNext.Blocked
        }

    /** "跳过"的去向：只跳过没有硬性要求的页面，遇到"隐私与数据""环境就绪"就停下；这两页和最后一页不提供跳过。 */
    fun skipTarget(page: OnboardingPage): OnboardingPage? =
        when (page) {
            OnboardingPage.Welcome -> OnboardingPage.Privacy
            OnboardingPage.Status,
            OnboardingPage.Appearance -> OnboardingPage.Environment
            OnboardingPage.License -> OnboardingPage.Finish
            OnboardingPage.Privacy,
            OnboardingPage.Environment,
            OnboardingPage.Finish -> null
        }

    fun canAdvance(page: OnboardingPage, agreed: Boolean, state: SetupState): Boolean =
        when (page) {
            OnboardingPage.Privacy -> agreed
            OnboardingPage.Environment -> envNext(state) != EnvNext.Blocked
            else -> true
        }
}
