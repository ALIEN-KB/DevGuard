package com.example.core

import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.drawable.Drawable
import androidx.core.content.pm.ShortcutInfoCompat
import androidx.core.content.pm.ShortcutManagerCompat
import androidx.core.graphics.drawable.IconCompat
import com.example.R
import com.example.data.model.ProtectedAppConfig
import com.example.ui.SafeLaunchActivity

object ShortcutHelper {

  fun isPinSupported(context: Context): Boolean {
    return ShortcutManagerCompat.isRequestPinShortcutSupported(context)
  }

  fun pinSafeLaunchShortcut(
    context: Context,
    appConfig: ProtectedAppConfig,
  ): Boolean {
    if (!isPinSupported(context)) return false

    val launchIntent = Intent(context, SafeLaunchActivity::class.java).apply {
      action = SafeLaunchActivity.ACTION_SAFE_LAUNCH
      putExtra(SafeLaunchActivity.EXTRA_TARGET_PACKAGE, appConfig.packageName)
      putExtra(SafeLaunchActivity.EXTRA_TARGET_LABEL, appConfig.appLabel)
      addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP)
    }

    val icon = loadShortcutIcon(context, appConfig.packageName)
    val shortcut = ShortcutInfoCompat.Builder(context, "safe_launch_${appConfig.packageName}")
      .setShortLabel("Safe ${appConfig.appLabel}".take(25))
      .setLongLabel("Safe Launch ${appConfig.appLabel}")
      .setIcon(icon)
      .setIntent(launchIntent)
      .build()

    return try {
      ShortcutManagerCompat.requestPinShortcut(context, shortcut, null)
    } catch (_: Exception) {
      false
    }
  }

  fun launchTargetApp(context: Context, packageName: String): Boolean {
    val intent = context.packageManager.getLaunchIntentForPackage(packageName) ?: return false
    intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_RESET_TASK_IF_NEEDED)
    return try {
      context.startActivity(intent)
      true
    } catch (_: Exception) {
      false
    }
  }

  private fun loadShortcutIcon(context: Context, packageName: String): IconCompat {
    return try {
      val drawable = context.packageManager.getApplicationIcon(packageName)
      val bmp = drawable.toSquareBitmap(192)
      if (bmp != null) IconCompat.createWithBitmap(bmp)
      else IconCompat.createWithResource(context, R.mipmap.ic_launcher)
    } catch (_: Exception) {
      IconCompat.createWithResource(context, R.mipmap.ic_launcher)
    }
  }

  private fun Drawable.toSquareBitmap(sizePx: Int): Bitmap? {
    return try {
      val bmp = Bitmap.createBitmap(sizePx, sizePx, Bitmap.Config.ARGB_8888)
      val canvas = Canvas(bmp)
      setBounds(0, 0, canvas.width, canvas.height)
      draw(canvas)
      bmp
    } catch (_: Exception) {
      null
    }
  }
}
