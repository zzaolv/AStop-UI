package dev.example.astopdemo

import android.app.Application
import android.os.Bundle
import android.widget.TextView
import androidx.activity.ComponentActivity
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.lifecycleScope
import androidx.lifecycle.repeatOnLifecycle
import com.zeaolv.astop.sdk.AStopCore
import com.zeaolv.astop.sdk.CoreException
import com.zeaolv.astop.sdk.CoreOptions
import com.zeaolv.astop.sdk.FakeCoreClient
import com.zeaolv.astop.sdk.FakeScenario
import com.zeaolv.astop.sdk.SetupState
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.launch

class DemoApp : Application() {
    override fun onCreate() {
        super.onCreate()
        val options =
            if (BuildConfig.DEBUG) {
                CoreOptions(client = FakeCoreClient(FakeScenario.Ready))
            } else {
                CoreOptions()
            }
        AStopCore.init(this, options)
    }
}

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContentView(R.layout.activity_main)
        val client = AStopCore.client
        val label = findViewById<TextView>(R.id.status)
        findViewById<TextView>(R.id.source)
            .setText(if (client is FakeCoreClient) R.string.simulated else R.string.device)
        lifecycleScope.launch {
            repeatOnLifecycle(Lifecycle.State.STARTED) {
                client.setup.state.collectLatest { state ->
                    label.text = getString(R.string.setup, state)
                    if (state == SetupState.READY || state == SetupState.DEGRADED) {
                        try {
                            client.status.overview.collect { data ->
                                label.text = getString(R.string.overview, state, data.frozenCount)
                            }
                        } catch (e: CoreException.LicenseRequired) {
                            label.setText(R.string.activation_required)
                        } catch (e: CoreException) {
                            label.setText(R.string.read_failed)
                        }
                    }
                }
            }
        }
    }
}
