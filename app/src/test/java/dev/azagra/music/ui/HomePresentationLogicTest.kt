package dev.azagra.music.ui

import android.media.AudioDeviceInfo
import dev.azagra.music.audio.OutputConfiguration
import dev.azagra.music.ui.components.AudioRouteKind
import dev.azagra.music.ui.components.classifyAudioRouteKind
import dev.azagra.music.ui.theme.nextAppThemeState
import org.junit.Assert.assertEquals
import org.junit.Test

class HomePresentationLogicTest {

    @Test
    fun nextAppThemeStateCyclesSystemLightDarkAmoledSystem() {
        val afterSystem = nextAppThemeState(currentThemeMode = 0, currentAmoled = false)
        assertEquals(1 to false, afterSystem)

        val afterLight = nextAppThemeState(currentThemeMode = afterSystem.first, currentAmoled = afterSystem.second)
        assertEquals(2 to false, afterLight)

        val afterDark = nextAppThemeState(currentThemeMode = afterLight.first, currentAmoled = afterLight.second)
        assertEquals(2 to true, afterDark)

        val afterAmoled = nextAppThemeState(currentThemeMode = afterDark.first, currentAmoled = afterDark.second)
        assertEquals(0 to false, afterAmoled)
    }

    @Test
    fun nextAppThemeStateHandlesSystemWithAmoledFlagEnabled() {
        assertEquals(1 to false, nextAppThemeState(currentThemeMode = 0, currentAmoled = true))
        assertEquals(2 to false, nextAppThemeState(currentThemeMode = 1, currentAmoled = true))
    }

    @Test
    fun classifyAudioRouteKindPrioritizesAndroidAutoOverOtherOutputs() {
        val kind = classifyAudioRouteKind(
            isCarModeActive = true,
            hasBluetoothCodec = true,
            outputDeviceType = OutputConfiguration.Device.Type.USB,
            connectedAndroidDeviceTypes = setOf(
                AudioDeviceInfo.TYPE_BLUETOOTH_A2DP,
                AudioDeviceInfo.TYPE_USB_DEVICE,
            ),
        )
        assertEquals(AudioRouteKind.ANDROID_AUTO, kind)
    }

    @Test
    fun classifyAudioRouteKindDetectsBluetoothByCodecOutputOrDevice() {
        assertEquals(
            AudioRouteKind.BLUETOOTH,
            classifyAudioRouteKind(
                isCarModeActive = false,
                hasBluetoothCodec = true,
                outputDeviceType = null,
                connectedAndroidDeviceTypes = emptySet(),
            ),
        )
        assertEquals(
            AudioRouteKind.BLUETOOTH,
            classifyAudioRouteKind(
                isCarModeActive = false,
                hasBluetoothCodec = false,
                outputDeviceType = OutputConfiguration.Device.Type.BLUETOOTH,
                connectedAndroidDeviceTypes = emptySet(),
            ),
        )
        assertEquals(
            AudioRouteKind.BLUETOOTH,
            classifyAudioRouteKind(
                isCarModeActive = false,
                hasBluetoothCodec = false,
                outputDeviceType = null,
                connectedAndroidDeviceTypes = setOf(AudioDeviceInfo.TYPE_BLUETOOTH_A2DP),
            ),
        )
    }

    @Test
    fun classifyAudioRouteKindDetectsHeadphonesAndUsbDac() {
        assertEquals(
            AudioRouteKind.HEADPHONES_DAC,
            classifyAudioRouteKind(
                isCarModeActive = false,
                hasBluetoothCodec = false,
                outputDeviceType = OutputConfiguration.Device.Type.USB,
                connectedAndroidDeviceTypes = emptySet(),
            ),
        )
        assertEquals(
            AudioRouteKind.HEADPHONES_DAC,
            classifyAudioRouteKind(
                isCarModeActive = false,
                hasBluetoothCodec = false,
                outputDeviceType = null,
                connectedAndroidDeviceTypes = setOf(AudioDeviceInfo.TYPE_USB_HEADSET),
            ),
        )
        assertEquals(
            AudioRouteKind.HEADPHONES_DAC,
            classifyAudioRouteKind(
                isCarModeActive = false,
                hasBluetoothCodec = false,
                outputDeviceType = null,
                connectedAndroidDeviceTypes = setOf(AudioDeviceInfo.TYPE_WIRED_HEADPHONES),
            ),
        )
    }

    @Test
    fun classifyAudioRouteKindFallsBackToSpeaker() {
        assertEquals(
            AudioRouteKind.SPEAKER,
            classifyAudioRouteKind(
                isCarModeActive = false,
                hasBluetoothCodec = false,
                outputDeviceType = OutputConfiguration.Device.Type.BUILTIN,
                connectedAndroidDeviceTypes = setOf(AudioDeviceInfo.TYPE_BUILTIN_SPEAKER),
            ),
        )
    }
}
