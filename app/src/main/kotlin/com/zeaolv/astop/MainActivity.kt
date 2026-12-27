package com.zeaolv.astop

import android.content.Context
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.ui.res.stringResource
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.zeaolv.astop.data.LanguageController
import com.zeaolv.astop.data.LocalAppContainer
import com.zeaolv.astop.data.LocalAppInfo
import com.zeaolv.astop.designsystem.components.HelpLabels
import com.zeaolv.astop.designsystem.components.LocalHelpLabels
import com.zeaolv.astop.designsystem.theme.AStopTheme
import com.zeaolv.astop.ui.nav.AStopRoot

/** 唯一的 Activity。Android 12 的语言由 [LanguageController.wrap] 在 `attachBaseContext` 覆盖；用户解锁前使用默认外观。 */
class MainActivity : ComponentActivity() {
    override fun attachBaseContext(newBase: Context) {
        super.attachBaseContext(LanguageController.wrap(newBase))
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        val container = (application as AStopApp).container
        container.appInfo.prewarm()
        setContent {
            val prefs by container.appearance.prefs.collectAsStateWithLifecycle()
            CompositionLocalProvider(
                LocalAppContainer provides container,
                LocalAppInfo provides container.appInfo,
                LocalHelpLabels provides
                    HelpLabels(
                        badge = stringResource(R.string.help_badge),
                        close = stringResource(R.string.action_got_it),
                    ),
            ) {
                AStopTheme(prefs.appearance) { AStopRoot(container, onRecreate = { recreate() }) }
            }
        }
    }
}
