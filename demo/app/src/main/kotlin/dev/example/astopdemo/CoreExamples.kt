package dev.example.astopdemo

import com.zeaolv.astop.sdk.ActivationResult
import com.zeaolv.astop.sdk.AppConfigPatch
import com.zeaolv.astop.sdk.AppFilter
import com.zeaolv.astop.sdk.AppKey
import com.zeaolv.astop.sdk.AppSummary
import com.zeaolv.astop.sdk.CoreClient
import com.zeaolv.astop.sdk.CoreException
import com.zeaolv.astop.sdk.FreezeMode
import com.zeaolv.astop.sdk.Page
import com.zeaolv.astop.sdk.SetupState

// 以下操作由调用方响应用户操作发起。示例首页只订阅状态。
suspend fun runSetupStep(client: CoreClient) {
    val setup = client.setup
    when (setup.state.value) {
        SetupState.NO_ROOT,
        SetupState.ROOT_DENIED -> setup.requestRoot()
        SetupState.MODULE_MISSING,
        SetupState.MODULE_OUTDATED -> setup.installModule()
        SetupState.MODULE_PENDING_REBOOT,
        SetupState.DAEMON_STOPPED -> setup.deployDaemon()
        SetupState.SCOPE_MISSING -> setup.requestScope()
        else -> setup.refresh()
    }
}

suspend fun activate(client: CoreClient, orderOrCode: String): String =
    when (val result = client.license.activate(orderOrCode)) {
        ActivationResult.Success -> "已激活"
        is ActivationResult.Rejected -> result.message ?: "激活被拒绝"
        is ActivationResult.OrderPending -> "订单待验证"
        ActivationResult.NetworkError -> "网络错误"
        ActivationResult.NeedIdentityConfirmation -> "请补充身份信息"
        is ActivationResult.PrimaryElsewhere -> "已有主设备，请选择设备角色"
        is ActivationResult.TransferCooldown -> "下次可转移时间 ${result.nextAt}"
    }

suspend fun loadPage(client: CoreClient, cursor: String? = null): Page<AppSummary> =
    client.apps.list(
        filter = AppFilter(includeSystem = false),
        cursor = cursor,
        limit = 50,
    )

suspend fun saveMode(client: CoreClient, key: AppKey, mode: FreezeMode): String {
    return try {
        val detail = client.apps.get(key)
        if (!detail.config.editable) return "该应用的配置只读"
        val result = client.apps.setConfig(key, AppConfigPatch(mode = mode))
        if (result.clamped.isEmpty()) "已保存，版本 ${result.revision}" else "部分设置已调整，请刷新"
    } catch (e: CoreException.Conflict) {
        "配置已变化，请刷新后重新确认"
    } catch (e: CoreException.LicenseRequired) {
        "请先激活授权"
    } catch (e: CoreException.DaemonUnreachable) {
        "守护进程未连接，请回到引导页"
    }
}
