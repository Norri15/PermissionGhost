package com.dynperm.ghost.hook

import android.hardware.camera2.CameraDevice
import android.hardware.camera2.CameraManager
import android.os.Handler
import android.os.SystemClock
import com.dynperm.ghost.core.MediaAccess
import de.robv.android.xposed.XC_MethodHook
import de.robv.android.xposed.XposedHelpers
import java.util.concurrent.Executor

/**
 * 相机权限 Hook。
 *
 * 被拦截时，尽力模拟"设备摄像头被占用"的真实系统行为：
 * - Camera1：Camera.open() 抛出 RuntimeException("Fail to connect to camera service")
 * - Camera2 / CameraX：CameraManager.openCamera() 异步回调 onError(..., ERROR_CAMERA_IN_USE)
 */
object CameraHooks {
    fun install(classLoader: ClassLoader, runtime: HookRuntime) {
        // ---- Camera1 ----
        safeHook("Camera.open()") {
            XposedHelpers.findAndHookMethod(
                "android.hardware.Camera", classLoader, "open",
                object : XC_MethodHook() {
                    override fun beforeHookedMethod(param: MethodHookParam) {
                        val access = decide(runtime)
                        if (access != MediaAccess.ALLOW) {
                            HookLog.throttled(
                                "camera1_block",
                                "Camera1 blocked (${describe(access)}), foreground=${runtime.isForeground}"
                            )
                            param.throwable = RuntimeException("Fail to connect to camera service")
                        }
                    }
                }
            )
        }
        safeHook("Camera.open(int)") {
            XposedHelpers.findAndHookMethod(
                "android.hardware.Camera", classLoader, "open", Int::class.javaPrimitiveType,
                object : XC_MethodHook() {
                    override fun beforeHookedMethod(param: MethodHookParam) {
                        val access = decide(runtime)
                        if (access != MediaAccess.ALLOW) {
                            HookLog.throttled(
                                "camera1_block",
                                "Camera1 blocked (${describe(access)}), foreground=${runtime.isForeground}"
                            )
                            param.throwable = RuntimeException("Fail to connect to camera service")
                        }
                    }
                }
            )
        }

        // ---- Camera2 / CameraX ----
        val openCameraHook = object : XC_MethodHook() {
            override fun beforeHookedMethod(param: MethodHookParam) {
                val access = decide(runtime)
                if (access == MediaAccess.ALLOW) return

                val callback = param.args.firstOrNull { it is CameraDevice.StateCallback } as? CameraDevice.StateCallback
                    ?: return
                val cameraId = param.args.firstOrNull { it is String } as? String ?: "0"
                val executor = param.args.firstOrNull { it is Executor } as? Executor
                val handler = param.args.firstOrNull { it is Handler } as? Handler

                // 跳过原方法调用，直接以"摄像头被占用"回调通知应用
                param.result = null
                val action = Runnable {
                    try {
                        // 打开失败时没有真实 CameraDevice 实例可传，通过反射以 null 回调 onError(camera, error)；
                        // 大多数相机库（含 CameraX）只依据 error 码 ERROR_CAMERA_IN_USE 判断"摄像头被占用"。
                        CameraDevice.StateCallback::class.java
                            .getMethod("onError", CameraDevice::class.java, Int::class.javaPrimitiveType)
                            .invoke(callback, null, CameraDevice.StateCallback.ERROR_CAMERA_IN_USE)
                    } catch (t: Throwable) {
                        HookLog.i("openCamera onError dispatch failed: $t")
                    }
                }
                try {
                    when {
                        executor != null -> executor.execute(action)
                        handler != null -> handler.post(action)
                        else -> action.run()
                    }
                } catch (t: Throwable) {
                    HookLog.i("openCamera dispatch failed: $t")
                    action.run()
                }
                HookLog.throttled(
                    "camera2_block",
                    "Camera2 openCamera($cameraId) blocked with ERROR_CAMERA_IN_USE (${describe(access)}), foreground=${runtime.isForeground}"
                )
            }
        }

        safeHook("CameraManager.openCamera(String, StateCallback, Handler)") {
            XposedHelpers.findAndHookMethod(
                "android.hardware.camera2.CameraManager", classLoader, "openCamera",
                String::class.java, CameraDevice.StateCallback::class.java, Handler::class.java,
                openCameraHook
            )
        }
        safeHook("CameraManager.openCamera(String, Executor, StateCallback)") {
            XposedHelpers.findAndHookMethod(
                "android.hardware.camera2.CameraManager", classLoader, "openCamera",
                String::class.java, Executor::class.java, CameraDevice.StateCallback::class.java,
                openCameraHook
            )
        }
        HookLog.i("camera hooks installed")
    }

    private fun decide(runtime: HookRuntime): MediaAccess {
        runtime.refreshIfNeeded()
        return runtime.engine.cameraDecision(runtime.isForeground)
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
