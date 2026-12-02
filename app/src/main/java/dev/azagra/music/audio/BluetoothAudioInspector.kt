package dev.azagra.music.audio

import android.Manifest
import android.annotation.SuppressLint
import android.bluetooth.BluetoothA2dp
import android.bluetooth.BluetoothAdapter
import android.bluetooth.BluetoothCodecConfig
import android.bluetooth.BluetoothDevice
import android.bluetooth.BluetoothManager
import android.bluetooth.BluetoothProfile
import android.content.Context
import android.content.pm.PackageManager
import android.os.Build
import android.util.Log
import androidx.core.content.ContextCompat
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

data class BluetoothCodecInfo(
    val codecName: String,
    val sampleRateHz: Int?,
    val bitsPerSample: Int?,
    val isHiResCodec: Boolean,
)

/**
 * Inspects the active Bluetooth A2DP codec (LDAC, LHDC, aptX HD, aptX Adaptive/Lossless, AAC, SBC)
 * on Android 10–16 without crashing if BLUETOOTH_CONNECT is not granted or OEM hides vendor fields.
 */
class BluetoothAudioInspector(context: Context) {
    private val appContext = context.applicationContext
    private val bluetoothManager = appContext.getSystemService(BluetoothManager::class.java)
    private val bluetoothAdapter: BluetoothAdapter? = bluetoothManager?.adapter

    private val _codecInfo = MutableStateFlow<BluetoothCodecInfo?>(null)
    val codecInfo: StateFlow<BluetoothCodecInfo?> = _codecInfo.asStateFlow()

    @Volatile
    private var a2dpProxy: BluetoothA2dp? = null

    private val serviceListener = object : BluetoothProfile.ServiceListener {
        override fun onServiceConnected(profile: Int, proxy: BluetoothProfile) {
            if (profile == BluetoothProfile.A2DP) {
                a2dpProxy = proxy as? BluetoothA2dp
                refresh()
            }
        }

        override fun onServiceDisconnected(profile: Int) {
            if (profile == BluetoothProfile.A2DP) {
                a2dpProxy = null
                _codecInfo.value = null
            }
        }
    }

    init {
        runCatching {
            bluetoothAdapter?.getProfileProxy(appContext, serviceListener, BluetoothProfile.A2DP)
        }
    }

    private fun hasBluetoothConnectPermission(): Boolean {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.S) return true
        return ContextCompat.checkSelfPermission(
            appContext,
            Manifest.permission.BLUETOOTH_CONNECT,
        ) == PackageManager.PERMISSION_GRANTED
    }

    @SuppressLint("MissingPermission")
    fun refresh() {
        val proxy = a2dpProxy
        if (proxy == null || !hasBluetoothConnectPermission()) {
            _codecInfo.value = null
            return
        }
        val info = runCatching {
            val devices: List<BluetoothDevice> = proxy.connectedDevices ?: emptyList()
            val activeDevice: BluetoothDevice = devices.firstOrNull() ?: return@runCatching null
            val getStatusMethod = BluetoothA2dp::class.java.getMethod(
                "getCodecStatus",
                BluetoothDevice::class.java,
            )
            val status = getStatusMethod.invoke(proxy, activeDevice) ?: return@runCatching null
            val codecConfigMethod = status::class.java.getMethod("getCodecConfig")
            val codecConfig = codecConfigMethod.invoke(status) as? BluetoothCodecConfig
                ?: return@runCatching null
            parseCodecConfig(codecConfig)
        }.onFailure {
            Log.d(TAG, "Unable to inspect Bluetooth A2DP codec: ${it.message}")
        }.getOrNull()
        _codecInfo.value = info
    }

    private fun parseCodecConfig(config: BluetoothCodecConfig): BluetoothCodecInfo {
        val codecName = resolveCodecName(config)

        val sampleRate = when (config.sampleRate) {
            BluetoothCodecConfig.SAMPLE_RATE_44100 -> 44100
            BluetoothCodecConfig.SAMPLE_RATE_48000 -> 48000
            BluetoothCodecConfig.SAMPLE_RATE_88200 -> 88200
            BluetoothCodecConfig.SAMPLE_RATE_96000 -> 96000
            BluetoothCodecConfig.SAMPLE_RATE_176400 -> 176400
            BluetoothCodecConfig.SAMPLE_RATE_192000 -> 192000
            else -> null
        }

        val bits = when (config.bitsPerSample) {
            BluetoothCodecConfig.BITS_PER_SAMPLE_16 -> 16
            BluetoothCodecConfig.BITS_PER_SAMPLE_24 -> 24
            BluetoothCodecConfig.BITS_PER_SAMPLE_32 -> 32
            else -> null
        }

        val isHiRes = codecName in setOf("LDAC", "LHDC", "aptX HD", "aptX Adaptive", "Opus") ||
            (sampleRate ?: 0) >= 88200 ||
            (bits ?: 0) >= 24

        return BluetoothCodecInfo(
            codecName = codecName,
            sampleRateHz = sampleRate,
            bitsPerSample = bits,
            isHiResCodec = isHiRes,
        )
    }

    private fun resolveCodecName(config: BluetoothCodecConfig): String {
        if (Build.VERSION.SDK_INT >= 35) {
            val extendedName = runCatching {
                val getExtended = BluetoothCodecConfig::class.java.getMethod("getExtendedCodecType")
                val extObj = getExtended.invoke(config) ?: return@runCatching null
                val name = extObj::class.java.getMethod("getCodecName").invoke(extObj) as? String
                val id = (extObj::class.java.getMethod("getCodecId").invoke(extObj) as? Number)?.toLong()
                when {
                    !name.isNullOrBlank() -> normalizeVendorCodecName(name)
                    id != null -> decodeLegacyCodecType(id.toInt())
                    else -> null
                }
            }.getOrNull()
            if (!extendedName.isNullOrBlank()) return extendedName
        }
        return resolveLegacyCodecName(config)
    }

    @Suppress("DEPRECATION")
    private fun resolveLegacyCodecName(config: BluetoothCodecConfig): String =
        decodeLegacyCodecType(config.codecType)

    @Suppress("DEPRECATION")
    private fun decodeLegacyCodecType(type: Int): String = when (type) {
        BluetoothCodecConfig.SOURCE_CODEC_TYPE_SBC -> "SBC"
        BluetoothCodecConfig.SOURCE_CODEC_TYPE_AAC -> "AAC"
        BluetoothCodecConfig.SOURCE_CODEC_TYPE_APTX -> "aptX"
        BluetoothCodecConfig.SOURCE_CODEC_TYPE_APTX_HD -> "aptX HD"
        BluetoothCodecConfig.SOURCE_CODEC_TYPE_LDAC -> "LDAC"
        else -> when {
            Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU && type == 5 -> "LC3"
            Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU && type == 6 -> "Opus"
            type == 7 || type == 8 || type == 9 -> "LHDC"
            type == 10 || type == 11 -> "aptX Adaptive"
            else -> "Hi-Res BT (#$type)"
        }
    }

    private fun normalizeVendorCodecName(rawName: String): String {
        val upper = rawName.uppercase()
        return when {
            "LHDC" in upper -> "LHDC"
            "LDAC" in upper -> "LDAC"
            "APTX" in upper && "ADAPT" in upper -> "aptX Adaptive"
            "APTX" in upper && "HD" in upper -> "aptX HD"
            "APTX" in upper -> "aptX"
            "LC3" in upper -> "LC3"
            "OPUS" in upper -> "Opus"
            "AAC" in upper -> "AAC"
            "SBC" in upper -> "SBC"
            else -> rawName
        }
    }

    fun release() {
        runCatching {
            a2dpProxy?.let { proxy ->
                bluetoothAdapter?.closeProfileProxy(BluetoothProfile.A2DP, proxy)
            }
        }
        a2dpProxy = null
    }

    companion object {
        private const val TAG = "BluetoothAudioInspector"
    }
}
