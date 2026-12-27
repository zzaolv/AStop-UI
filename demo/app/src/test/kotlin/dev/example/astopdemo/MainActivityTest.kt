package dev.example.astopdemo

import android.os.Looper
import android.widget.TextView
import com.zeaolv.astop.sdk.AStopCore
import com.zeaolv.astop.sdk.FakeCoreClient
import com.zeaolv.astop.sdk.SetupState
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class MainActivityTest {
    @Test
    fun debugShowsFakeOverviewOnLaunch() {
        Robolectric.buildActivity(MainActivity::class.java).use { controller ->
            val activity = controller.setup().get()
            shadowOf(Looper.getMainLooper()).idle()
            val client = AStopCore.client
            assertTrue(client is FakeCoreClient)
            val count = runBlocking { client.status.overview.first().frozenCount }
            val label = activity.findViewById<TextView>(R.id.status)
            assertEquals(activity.getString(R.string.overview, SetupState.READY, count), label.text)
        }
    }
}
