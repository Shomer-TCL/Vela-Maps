package app.vela.voice

/** The bundled sherpa/ONNX runtime excludes every 32-bit ABI in app/build.gradle.kts. */
internal object BundledVoice {
    val available: Boolean by lazy { android.os.Process.is64Bit() }
}
