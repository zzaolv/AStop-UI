package com.zeaolv.astop.ui.account

import androidx.navigation.NavGraphBuilder
import androidx.navigation.NavHostController
import com.zeaolv.astop.data.AppContainer
import com.zeaolv.astop.ui.common.appViewModel
import com.zeaolv.astop.ui.license.AccountScreen
import com.zeaolv.astop.ui.license.AccountViewModel
import com.zeaolv.astop.ui.license.BackupScreen
import com.zeaolv.astop.ui.license.BackupViewModel
import com.zeaolv.astop.ui.license.LicenseRoute
import com.zeaolv.astop.ui.license.LicenseViewModel
import com.zeaolv.astop.ui.nav.Routes
import com.zeaolv.astop.ui.nav.page

fun NavGraphBuilder.accountGraph(nav: NavHostController, c: AppContainer) {
    val back: () -> Unit = { nav.popBackStack() }
    val go: (String) -> Unit = { nav.navigate(it) { launchSingleTop = true } }

    page(Routes.ACCOUNT_CENTER) {
        AccountCenterScreen(
            appViewModel { AccountCenterViewModel(it.client, it.bus) },
            onBack = back,
            onOpenLicense = { go(Routes.LICENSE) },
            onOpenAccount = { go(Routes.ACCOUNT) },
            onOpenBackup = { go(Routes.BACKUP) },
        )
    }
    page(Routes.LICENSE) {
        val vm = appViewModel { LicenseViewModel(it.client, it.bus) }
        LicenseRoute(vm, back)
    }
    page(Routes.ACCOUNT) {
        AccountScreen(appViewModel { AccountViewModel(it.client, it.bus) }, back)
    }
    page(Routes.BACKUP) {
        BackupScreen(
            appViewModel { BackupViewModel(it.client, it.bus) },
            back,
            onOpenAccount = { go(Routes.ACCOUNT) },
        )
    }
}
