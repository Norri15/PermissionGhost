package com.dynperm.ghost.hook

import android.media.AudioRecord
import com.dynperm.ghost.core.MediaAccess
import de.robv.android.xposed.XC_MethodHook
import de.robv.android.xposed.XposedHelpers
import java.nio.ByteBuffer

/**
 * 麦克风权限 Hook。
 *
 * 被拦截时，模拟"麦克风被占用"的真实系统表现：
 * - AudioRecord.startRecording()：跳过原调用，录音状态保持 STOPPED，read() 返回 ERROR_INVALID_OPERATION
 * - MediaRecorder.start()：抛出 RuntimeException("start failed: -19")
 * 覆盖常见录音路径：系统录音机、语音消息、AudioRecord / MediaRecorder / 大部分第三方语音 SDK。
 */
object MicHooks {
    private val INT: Class<*> = Int::class.javaPrimitiveType!!
    fun install(classLoader: ClassLoader, runtime: HookRuntime) {
        val gate = object : XC_MethodHook() {
            override fun beforeHookedMethod(param: MethodHookParam) {
                val access = decide(runtime)
                if (access != MediaAccess.ALLOW) {
                    HookLog.throttled(
                        "mic_block",
                        "AudioRecord.startRecording blocked (${describe(access)}), foreground=${runtime.isForeground}"
                    )
                    // void 方法：设置 result 即跳过原方法
                    param.result = null
                }
            }
        }

        val stateHook = object : XC_MethodHook() {
            override fun beforeHookedMethod(param: MethodHookParam) {
                if (decide(runtime) != MediaAccess.ALLOW) {
                    param.result = AudioRecord.RECORDSTATE_STOPPED
                }
            }
        }

        val readHook = object : XC_MethodHook() {
            override fun beforeHookedMethod(param: MethodHookParam) {
                if (decide(runtime) != MediaAccess.ALLOW) {
                    param.result = AudioRecord.ERROR_INVALID_OPERATION
                }
            }
        }

        safeHook("AudioRecord.startRecording") {
            XposedHelpers.findAndHookMethod("android.media.AudioRecord", classLoader, "startRecording", gate)
        }
        safeHook("AudioRecord.getRecordingState") {
            XposedHelpers.findAndHookMethod("android.media.AudioRecord", classLoader, "getRecordingState", stateHook)
        }

        // AudioRecord.read 的各个公开重载（API 23+ 含 readMode 参数）
        hookRead(classLoader, readHook, ByteArray::class.java, INT, INT)
        hookRead(classLoader, readHook, ByteArray::class.java, INT, INT, INT)
        hookRead(classLoader, readHook, ShortArray::class.java, INT, INT)
        hookRead(classLoader, readHook, ShortArray::class.java, INT, INT, INT)
        hookRead(classLoader, readHook, FloatArray::class.java, INT, INT, INT)
        hookRead(classLoader, readHook, ByteBuffer::class.java, INT)
        hookRead(classLoader, readHook, ByteBuffer::class.java, INT, INT)

        safeHook("MediaRecorder.start") {
            XposedHelpers.findAndHookMethod(
                "android.media.MediaRecorder", classLoader, "start",
                object : XC_MethodHook() {
                    override fun beforeHookedMethod(param: MethodHookParam) {
                        val access = decide(runtime)
                        if (access != MediaAccess.ALLOW) {
                            HookLog.throttled(
                                "media_recorder_block",
                                "MediaRecorder.start blocked (${describe(access)}), foreground=${runtime.isForeground}"
                            )
                            param.throwable = RuntimeException("start failed: -19")
                        }
                    }
                }
            )
        }
        HookLog.i("mic hooks installed")
    }

    private fun hookRead(classLoader: ClassLoader, hook: XC_MethodHook, vararg params: Class<*>) {
        safeHook("AudioRecord.read(${params.joinToString { it.simpleName }})") {
            XposedHelpers.findAndHookMethod("android.media.AudioRecord", classLoader, "read", *params, hook)
        }
    }

    private fun decide(runtime: HookRuntime): MediaAccess {
        runtime.refreshIfNeeded()
        return runtime.engine.micDecision(runtime.isForeground)
    }

    private fun describe(access: MediaAccess): String = when (access) {
        MediaAccess.ALLOW -> "allow"
        MediaAccess.BLOCK_STEALTH -> "stealth"
        MediaAccess.BLOCK_BACKGROUND -> "background"
        MediaAccess.BLOCK_NOT_TRIGGERED -> "not-triggered"
    }

    private inline fun safeHook(tag: String, block: () -> Unit) {
        try {
            block()
        } catch (t: Throwable) {
            HookLog.i("hook $tag skipped: ${t.javaClass.simpleName}: ${t.message}")
        }
    }
}
