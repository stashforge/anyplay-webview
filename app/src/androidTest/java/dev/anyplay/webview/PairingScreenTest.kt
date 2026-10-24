package dev.anyplay.webview

import android.widget.Button
import androidx.test.core.app.ActivityScenario
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.lifecycle.Lifecycle
import androidx.test.platform.app.InstrumentationRegistry
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class PairingScreenTest {
    @Test fun hiddenScreenReleasesItsServiceBinding() {
        ActivityScenario.launch(LaunchActivity::class.java).use { scenario ->
            var activity: LaunchActivity? = null
            scenario.onActivity { activity = it }
            scenario.moveToState(Lifecycle.State.CREATED)
            InstrumentationRegistry.getInstrumentation().runOnMainSync {
                val field = LaunchActivity::class.java.getDeclaredField("bound").apply { isAccessible = true }
                assertFalse("Hidden screen retained controller binding", field.getBoolean(activity))
            }
        }
    }
    @Test fun copyIsUnavailableUntilUserRequestsAValidCode() {
        ActivityScenario.launch(LaunchActivity::class.java).use { scenario ->
            scenario.onActivity { activity ->
                val copy = activity.findViewById<Button>(R.id.copy_code)
                assertNotNull(copy)
                assertFalse(copy.isEnabled)
            }
        }
    }
}
