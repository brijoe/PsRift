// SPDX-License-Identifier: LicenseRef-AGPL-3.0-only-OpenSSL
// Based on Momiji v1.1.4 PsnSignIn.kt; uses the documented Custom Tabs intent protocol.
package io.github.brijoe.psrift.stream

import android.app.Activity
import android.app.PendingIntent
import android.content.Intent
import android.content.pm.PackageManager
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.net.Uri
import android.os.Bundle

/** External browser owns passwords/cookies. No WebView, page scraping or clipboard polling. */
object BrowserSignIn {
    const val RETURN_ACTION = "io.github.brijoe.psrift.COMPLETE_SONY_SIGN_IN"
    private const val PREFIX = "android.support.customtabs.extra."

    class Browser(val packageName: String, val label: String, val systemDefault: Boolean)

    fun supportedBrowsers(activity: Activity): List<Browser> {
        val pm = activity.packageManager
        val https = Intent(Intent.ACTION_VIEW, Uri.parse("https://www.playstation.com")).addCategory(Intent.CATEGORY_BROWSABLE)
        val handlers = pm.queryIntentActivities(https, PackageManager.MATCH_DEFAULT_ONLY).map { it.activityInfo.packageName }.toSet()
        val defaultBrowser = pm.resolveActivity(https, PackageManager.MATCH_DEFAULT_ONLY)?.activityInfo?.packageName
        return pm.queryIntentServices(Intent("android.support.customtabs.action.CustomTabsService"), 0)
            .filter { BrowserChoicePolicy.supportsFinish(it.serviceInfo.enabled && it.serviceInfo.applicationInfo.enabled, it.serviceInfo.packageName in handlers, true) }
            .distinctBy { it.serviceInfo.packageName }
            .map { Browser(it.serviceInfo.packageName, pm.getApplicationLabel(it.serviceInfo.applicationInfo).toString(), it.serviceInfo.packageName == defaultBrowser) }
            .sortedWith(compareByDescending<Browser> { it.systemDefault }.thenBy { it.label })
    }

    fun supportedBrowser(activity: Activity): String? = supportedBrowsers(activity).firstOrNull()?.packageName

    fun cancelReturn(activity: Activity) {
        val callback = Intent(activity, PairingActivity::class.java).setAction(RETURN_ACTION)
        PendingIntent.getActivity(activity, 41, callback, PendingIntent.FLAG_NO_CREATE or PendingIntent.FLAG_MUTABLE)?.cancel()
    }

    fun createIntent(activity: Activity, url: String, description: String): Intent =
        createIntent(activity, url, description, supportedBrowser(activity))

    fun createIntent(activity: Activity, url: String, description: String, browserPackage: String?): Intent {
        if (browserPackage == null) {
            cancelReturn(activity)
            return Intent(Intent.ACTION_VIEW, Uri.parse(url)).addCategory(Intent.CATEGORY_BROWSABLE)
        }
        require(supportedBrowsers(activity).any { it.packageName == browserPackage }) { "Selected browser is unavailable" }
        val callback = Intent(activity, PairingActivity::class.java)
            .setAction(RETURN_ACTION)
            .addFlags(Intent.FLAG_ACTIVITY_CLEAR_TOP or Intent.FLAG_ACTIVITY_SINGLE_TOP)
        // The browser must fill in the current page URI. The component/action stay explicit.
        val pending = PendingIntent.getActivity(activity, 41, callback,
            PendingIntent.FLAG_CANCEL_CURRENT or PendingIntent.FLAG_MUTABLE)
        val icon = Bitmap.createBitmap(48, 48, Bitmap.Config.ARGB_8888)
        val paint = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.WHITE; strokeWidth = 5f; style = Paint.Style.STROKE; strokeCap = Paint.Cap.ROUND }
        Canvas(icon).apply { drawLine(11f, 25f, 21f, 35f, paint); drawLine(21f, 35f, 39f, 13f, paint) }
        val toolbar = Bundle().apply {
            putInt("android.support.customtabs.customaction.ID", 0)
            putParcelable("android.support.customtabs.customaction.ICON", icon)
            putString("android.support.customtabs.customaction.DESCRIPTION", description)
            putParcelable("android.support.customtabs.customaction.PENDING_INTENT", pending)
        }
        val menu = Bundle().apply {
            putString("android.support.customtabs.customaction.MENU_ITEM_TITLE", description)
            putParcelable("android.support.customtabs.customaction.PENDING_INTENT", pending)
        }
        return Intent(Intent.ACTION_VIEW, Uri.parse(url)).apply {
            addCategory(Intent.CATEGORY_BROWSABLE)
            setPackage(browserPackage)
            putExtras(Bundle().apply { putBinder(PREFIX + "SESSION", null) })
            putExtra(PREFIX + "TOOLBAR_COLOR", Color.rgb(20, 30, 50))
            putExtra(PREFIX + "TITLE_VISIBILITY", 1)
            putExtra(PREFIX + "ACTION_BUTTON_BUNDLE", toolbar)
            putExtra(PREFIX + "TINT_ACTION_BUTTON", true)
            putParcelableArrayListExtra(PREFIX + "MENU_ITEMS", arrayListOf(menu))
            putExtra("androidx.browser.customtabs.extra.SHARE_STATE", 2)
        }
    }
}
