package com.gamerunner.ui

import android.content.Context
import android.content.res.ColorStateList
import android.graphics.*
import android.graphics.drawable.GradientDrawable
import android.graphics.drawable.RippleDrawable
import android.view.Gravity
import android.view.View
import android.widget.TextView

/** Native design tokens shared by library and gameplay controls. */
object LauncherUi {
    val bg = Color.rgb(10, 15, 25)
    val surface = Color.rgb(20, 28, 43)
    val surfaceHigh = Color.rgb(30, 41, 59)
    val stroke = Color.rgb(42, 55, 74)
    val ink = Color.rgb(246, 249, 255)
    val muted = Color.rgb(163, 178, 199)
    val accent = Color.rgb(126, 233, 205)
    val onAccent = Color.rgb(11, 39, 36)
    val danger = Color.rgb(251, 146, 154)
    fun dp(context: Context, value: Int) = (value * context.resources.displayMetrics.density + 0.5f).toInt()
    fun panel(context: Context, color: Int, radius: Int = 16, border: Int? = null): GradientDrawable =
        GradientDrawable().apply {
            setColor(color)
            cornerRadius = dp(context, radius).toFloat()
            if (border != null) setStroke(dp(context, 1), border)
        }
    fun gradient(context: Context, colors: IntArray, radius: Int = 20): GradientDrawable =
        GradientDrawable(GradientDrawable.Orientation.TL_BR, colors).apply { cornerRadius = dp(context, radius).toFloat() }
    fun ripple(context: Context, color: Int, radius: Int = 12, border: Int? = null): RippleDrawable =
        RippleDrawable(ColorStateList.valueOf(0x30FFFFFF), panel(context, color, radius, border),
            panel(context, Color.WHITE, radius))
    fun text(context: Context, value: String, size: Float, color: Int = ink, bold: Boolean = false): TextView =
        TextView(context).apply {
            text = value
            textSize = size
            setTextColor(color)
            typeface = Typeface.create("sans-serif", if (bold) Typeface.BOLD else Typeface.NORMAL)
            includeFontPadding = false
        }
    fun control(context: Context, value: String, primary: Boolean = false, listener: () -> Unit): TextView =
        text(context, value, 14f, if (primary) onAccent else ink, true).apply {
            gravity = Gravity.CENTER
            setPadding(dp(context, 12), dp(context, 9), dp(context, 12), dp(context, 9))
            minHeight = dp(context, 48)
            background = ripple(context, if (primary) accent else surfaceHigh, 12)
            isClickable = true
            isFocusable = true
            setOnClickListener { listener() }
        }
}

/** Small line icons; avoids missing glyphs and works on all supported Android versions. */
class LauncherIcon(context: Context, private val kind: String, private val tint: Int) : View(context) {
    private val p = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = tint; strokeWidth = 1.7f; style = Paint.Style.STROKE
        strokeCap = Paint.Cap.ROUND; strokeJoin = Paint.Join.ROUND
    }
    override fun onDraw(c: Canvas) {
        super.onDraw(c)
        val scale = minOf(width, height) / 24f
        c.save(); c.translate((width - scale * 24f) / 2f, (height - scale * 24f) / 2f); c.scale(scale, scale)
        fun line(a: Float,b: Float,d: Float,e: Float) = c.drawLine(a,b,d,e,p)
        fun circle(x: Float,y: Float,r: Float) = c.drawCircle(x,y,r,p)
        when(kind) {
            "games" -> {
                val path = Path().apply {
                    moveTo(6f,6f); lineTo(18f,6f); quadTo(20f,6f,21f,10f)
                    lineTo(22f,16f); quadTo(22f,20f,18f,18f)
                    lineTo(15f,15f); lineTo(9f,15f); lineTo(6f,18f)
                    quadTo(2f,20f,2f,16f); lineTo(3f,10f); quadTo(4f,6f,6f,6f); close()
                }
                c.drawPath(path,p)
                line(6f,11f,10f,11f); line(8f,9f,8f,13f); circle(16.5f,10f,0.6f); circle(18.5f,12f,0.6f)
            }
            "lan" -> {
                for (r in listOf(9f,6f,3f)) c.drawArc(12-r,13-r,12+r,13+r,210f,120f,false,p)
                circle(12f,15f,1f)
            }
            "settings" -> {
                circle(12f,12f,6.5f); circle(12f,12f,2.4f)
                for (i in 0..7) {
                    val a=i*Math.PI/4
                    line((12+6.5*kotlin.math.cos(a)).toFloat(),(12+6.5*kotlin.math.sin(a)).toFloat(),
                        (12+9.5*kotlin.math.cos(a)).toFloat(),(12+9.5*kotlin.math.sin(a)).toFloat())
                }
            }
            "qr" -> {
                c.drawRect(3f,3f,9f,9f,p); c.drawRect(15f,3f,21f,9f,p); c.drawRect(3f,15f,9f,21f,p)
                p.style=Paint.Style.FILL; c.drawRect(5f,5f,7f,7f,p); c.drawRect(17f,5f,19f,7f,p); c.drawRect(5f,17f,7f,19f,p)
                c.drawRect(12f,12f,15f,15f,p); c.drawRect(18f,12f,21f,15f,p); c.drawRect(15f,18f,18f,21f,p); c.drawRect(20f,19f,22f,22f,p)
                p.style=Paint.Style.STROKE
            }
            "search" -> { circle(10f,10f,5.5f); line(14f,14f,20f,20f) }
            "plus" -> { line(5f,12f,19f,12f); line(12f,5f,12f,19f) }
            "sort" -> { line(4f,6f,20f,6f); line(4f,12f,15f,12f); line(4f,18f,10f,18f) }
            "play" -> {
                val path=Path().apply {moveTo(8f,5f); lineTo(19f,12f); lineTo(8f,19f); close()}
                p.style=Paint.Style.FILL; c.drawPath(path,p); p.style=Paint.Style.STROKE
            }
            "more" -> { p.style=Paint.Style.FILL; circle(5f,12f,1.6f); circle(12f,12f,1.6f); circle(19f,12f,1.6f); p.style=Paint.Style.STROKE }
            "back" -> { line(19f,12f,5f,12f); line(5f,12f,11f,6f); line(5f,12f,11f,18f) }
            "star" -> {
                val path=Path()
                for(i in 0..9) {
                    val a = -Math.PI/2+i*Math.PI/5; val r = if(i%2==0) 9f else 4f
                    val x=(12+r*kotlin.math.cos(a)).toFloat(); val y=(12+r*kotlin.math.sin(a)).toFloat()
                    if(i==0)path.moveTo(x,y) else path.lineTo(x,y)
                }
                path.close(); c.drawPath(path,p)
            }
        }
        c.restore()
    }
}
