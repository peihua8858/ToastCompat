package com.fz.toast

import android.content.ComponentCallbacks
import android.content.Context
import android.content.res.Configuration
import android.content.res.Resources
import android.graphics.Color
import android.os.Build
import android.provider.Settings
import android.util.TypedValue
import androidx.core.content.res.ResourcesCompat

/**
 * 厂商 ROM 的 Toast 着色错位检测。
 *
 * vivo OriginOS（Android 12+）会接管 text toast 并用自家深色统一材质绘制背景，
 * 但文字颜色按调用方 App 的主题方案取。当 App 固定浅色主题而系统处于深色模式时，
 * 会出现「黑底黑字」不可见的问题，此时应改走悬浮窗自绘路径。
 */
internal object OemRom {

    @Volatile
    private var sSystemNightCache: Boolean? = null

    @Volatile
    private var sListenerRegistered = false

    fun shouldBypassSystemToast(context: Context): Boolean {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.S) {
            return false
        }
        if (!isVivo()) {
            return false
        }
        registerNightModeListener()
        return isSystemNightMode(context) && isAppLightTheme(context)
    }

    private fun isVivo(): Boolean {
        if (Build.MANUFACTURER.contains("vivo", ignoreCase = true) ||
            Build.BRAND.contains("vivo", ignoreCase = true)
        ) {
            return true
        }
        return readSystemProperty("ro.vivo.os.name") != null ||
            readSystemProperty("ro.vivo.os.version") != null
    }

    private fun readSystemProperty(key: String): String? {
        return try {
            val clazz = Class.forName("android.os.SystemProperties")
            val get = clazz.getMethod("get", String::class.java)
            (get.invoke(null, key) as? String)?.takeIf { it.isNotEmpty() }
        } catch (e: Throwable) {
            null
        }
    }

    fun isSystemNightMode(context: Context): Boolean {
        sSystemNightCache?.let { return it }
        val night = resolveSystemNight(context)
        sSystemNightCache = night
        return night
    }

    private fun resolveSystemNight(context: Context): Boolean {
        if (Resources.getSystem().configuration.uiMode and
            Configuration.UI_MODE_NIGHT_MASK == Configuration.UI_MODE_NIGHT_YES
        ) {
            return true
        }
        // 部分机型 Resources.getSystem() 不随夜间切换，兜底读全局设置（1 = 强制夜间）
        return try {
            Settings.Secure.getInt(context.applicationContext.contentResolver, "ui_night_mode") == 1
        } catch (e: Throwable) {
            false
        }
    }

    private fun isAppLightTheme(context: Context): Boolean {
        val color = resolveWindowBackground(context)
            ?: return context.resources.configuration.uiMode and
            Configuration.UI_MODE_NIGHT_MASK != Configuration.UI_MODE_NIGHT_YES
        return isLightColor(color)
    }

    private fun resolveWindowBackground(context: Context): Int? {
        val tv = TypedValue()
        if (!context.theme.resolveAttribute(android.R.attr.windowBackground, tv, true)) {
            return null
        }
        if (tv.type in TypedValue.TYPE_FIRST_COLOR_INT..TypedValue.TYPE_LAST_COLOR_INT) {
            return tv.data
        }
        if (tv.resourceId != 0) {
            return try {
                ResourcesCompat.getColor(context.resources, tv.resourceId, context.theme)
            } catch (e: Throwable) {
                null
            }
        }
        return null
    }

    private fun isLightColor(color: Int): Boolean {
        if (Color.alpha(color) == 0) {
            return false
        }
        val luminance = 0.299f * Color.red(color) +
            0.587f * Color.green(color) +
            0.114f * Color.blue(color)
        return luminance > 127.5f
    }

    private fun registerNightModeListener() {
        if (sListenerRegistered) {
            return
        }
        sListenerRegistered = true
        try {
            val app = ToastCompat.application() ?: return
            app.registerComponentCallbacks(object : ComponentCallbacks {
                override fun onConfigurationChanged(newConfig: Configuration) {
                    sSystemNightCache = null
                }

                @Deprecated("Interface requires the implementation.", level = DeprecationLevel.WARNING)
                override fun onLowMemory() {
                }
            })
        } catch (e: Throwable) {
            e.printStackTrace()
        }
    }
}
