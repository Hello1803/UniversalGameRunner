package com.gamerunner.ui

import android.app.Activity
import android.app.Dialog
import android.graphics.Bitmap
import android.graphics.Color
import android.graphics.drawable.ColorDrawable
import android.view.Gravity
import android.view.View
import android.view.WindowManager
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import com.google.zxing.BarcodeFormat
import com.google.zxing.EncodeHintType
import com.google.zxing.qrcode.QRCodeWriter
import com.google.zxing.qrcode.decoder.ErrorCorrectionLevel

/** Native room panels use the same spacing, color and type as the game library. */
class LanRoomPanel(private val activity: Activity, title: String, subtitle: String? = null) {
    private val u = LauncherUi
    private fun dp(n: Int) = u.dp(activity, n)
    val dialog = Dialog(activity)
    val body = LinearLayout(activity).apply {
        orientation = LinearLayout.VERTICAL
        setPadding(dp(20), dp(20), dp(20), dp(20))
        background = u.panel(activity, u.surface, 22, u.stroke)
    }
    init {
        dialog.setContentView(ScrollView(activity).apply {
            isFillViewport = false
            addView(body, android.widget.FrameLayout.LayoutParams(-1, -2))
        })
        dialog.setCanceledOnTouchOutside(false)
        val heading = LinearLayout(activity).apply { gravity = Gravity.CENTER_VERTICAL }
        heading.addView(u.text(activity, title, 23f, u.ink, true), LinearLayout.LayoutParams(0, -2, 1f))
        heading.addView(u.control(activity, "Close") { dialog.dismiss() },
            LinearLayout.LayoutParams(dp(74), dp(46)))
        add(heading, 12)
        if (!subtitle.isNullOrEmpty()) add(u.text(activity, subtitle, 14f, u.muted), 14)
    }
    fun add(view: View, bottom: Int = 10) {
        body.addView(view, LinearLayout.LayoutParams(-1, -2).apply { bottomMargin = dp(bottom) })
    }
    fun text(value: String, size: Float = 14f, color: Int = u.muted, bold: Boolean = false): TextView =
        u.text(activity,value,size,color,bold).also { add(it) }
    fun button(value: String, primary: Boolean = false, onClick: () -> Unit) =
        add(u.control(activity, value, primary, onClick))
    fun action(title: String, description: String, icon: String, onClick: () -> Unit) {
        val row = LinearLayout(activity).apply {
            gravity = Gravity.CENTER_VERTICAL
            setPadding(dp(12),dp(13),dp(12),dp(13))
            background = u.ripple(activity,u.surfaceHigh,14,u.stroke)
            isClickable = true; isFocusable = true
            setOnClickListener { onClick() }
        }
        row.addView(LauncherIcon(activity,icon,u.accent), LinearLayout.LayoutParams(dp(26),dp(26)).apply { marginEnd=dp(14) })
        val column = LinearLayout(activity).apply { orientation = LinearLayout.VERTICAL }
        column.addView(u.text(activity,title,16f,u.ink,true))
        column.addView(u.text(activity,description,13f,u.muted), LinearLayout.LayoutParams(-1,-2).apply { topMargin=dp(5) })
        row.addView(column, LinearLayout.LayoutParams(0,-2,1f))
        add(row)
    }
    fun status(value: String): TextView = u.text(activity,value,15f,u.accent,true).apply {
        gravity=Gravity.CENTER
        background=u.panel(activity,u.surfaceHigh,12)
        setPadding(dp(10),dp(13),dp(10),dp(13))
        add(this,14)
    }
    fun buttons(first: String, second: String, a: () -> Unit, b: () -> Unit) {
        val row = LinearLayout(activity)
        row.addView(u.control(activity,first, false,a),LinearLayout.LayoutParams(0,dp(50),1f).apply { marginEnd=dp(8) })
        row.addView(u.control(activity,second,false,b),LinearLayout.LayoutParams(0,dp(50),1f))
        add(row)
    }
    fun qr(invite: String) {
        // Only native UI sees the bearer credential. Keep the QR local and offline.
        val side = 640
        val matrix = QRCodeWriter().encode(invite, BarcodeFormat.QR_CODE, side, side,
            mapOf(EncodeHintType.ERROR_CORRECTION to ErrorCorrectionLevel.M, EncodeHintType.MARGIN to 4))
        val pixels = IntArray(side*side) { i -> if(matrix.get(i % side, i / side)) Color.BLACK else Color.WHITE }
        val code = Bitmap.createBitmap(pixels,side,side,Bitmap.Config.ARGB_8888)
        val image = ImageView(activity).apply {
            setImageBitmap(code)
            adjustViewBounds=true
            scaleType=ImageView.ScaleType.FIT_CENTER
            contentDescription="Private room invitation QR code"
            setBackgroundColor(Color.WHITE)
        }
        val center = LinearLayout(activity).apply { gravity=Gravity.CENTER; orientation=LinearLayout.VERTICAL }
        val qrSide = minOf(dp(224), activity.resources.displayMetrics.widthPixels - dp(100)).coerceAtLeast(dp(128))
        center.addView(image,LinearLayout.LayoutParams(qrSide,qrSide))
        add(center,14)
        dialog.window?.addFlags(WindowManager.LayoutParams.FLAG_SECURE)
    }
    fun show() {
        dialog.show()
        dialog.window?.apply {
            setBackgroundDrawable(ColorDrawable(Color.TRANSPARENT))
            addFlags(WindowManager.LayoutParams.FLAG_DIM_BEHIND)
            setDimAmount(0.65f)
            setLayout(minOf(activity.resources.displayMetrics.widthPixels-dp(24),dp(440)), -2)
            setSoftInputMode(WindowManager.LayoutParams.SOFT_INPUT_ADJUST_RESIZE)
        }
    }
}
