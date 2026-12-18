package com.gamerunner.ui

import android.content.Context
import android.graphics.*
import android.util.LruCache
import android.view.View
import com.gamerunner.storage.GameInfo
import java.io.File

object CoverFiles {
    private val cache = object : LruCache<String, Bitmap>(12 * 1024 * 1024) {
        override fun sizeOf(key: String, value: Bitmap) = value.byteCount
    }
    fun manual(context: Context, id: String): File = File(File(context.filesDir, "covers"), "$id.img")
    fun bitmap(context: Context, game: GameInfo): Bitmap? {
        return runCatching {
        val custom = manual(context,game.id)
        val f = if(custom.isFile) custom else {
            if(game.thumbnail.isBlank()) return@runCatching null
            File(game.content,game.thumbnail).canonicalFile.also {
                if(!it.path.startsWith(game.content.canonicalPath + File.separator)) return@runCatching null
            }
        }
        if(!f.isFile || f.length() > 8L*1024*1024) return@runCatching null
        val key = f.path+":"+f.lastModified()+":"+f.length()
        synchronized(cache) { cache.get(key) }?.let { return@runCatching it }
        val opts = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        BitmapFactory.decodeFile(f.path,opts)
        if(opts.outWidth <= 0 || opts.outHeight <= 0) return@runCatching null
        var sample=1
        while(maxOf(opts.outWidth,opts.outHeight)/sample>640) sample*=2
        opts.inSampleSize=sample; opts.inJustDecodeBounds=false
        BitmapFactory.decodeFile(f.path,opts)?.also { synchronized(cache) { cache.put(key,it) } }
        }.getOrNull()
    }
}

/** Actual custom/package thumbnail if available; abstract monogram otherwise (not a fake screenshot). */
class GameCover(context: Context, private val name: String, private val identity: String,
    private val bitmap: Bitmap? = null) : View(context) {
    private val p = Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG)
    private val pairs = arrayOf(
        intArrayOf(0xff274b61.toInt(),0xff0e263c.toInt(),0xff8de5db.toInt()),
        intArrayOf(0xff653c72.toInt(),0xff252449.toInt(),0xffe3a7f3.toInt()),
        intArrayOf(0xff3d6751.toInt(),0xff172e31.toInt(),0xffbce7a6.toInt()),
        intArrayOf(0xff7c4c39.toInt(),0xff30263b.toInt(),0xffffc49a.toInt()),
        intArrayOf(0xff364983.toInt(),0xff1b2744.toInt(),0xffa8c9ff.toInt())
    )
    private val colors = pairs[(identity.hashCode() and Int.MAX_VALUE)%pairs.size]
    override fun onDraw(canvas: Canvas) {
        super.onDraw(canvas)
        val w=width.toFloat(); val h=height.toFloat()
        if(w<=0 || h<=0)return
        if(bitmap != null) {
            val s=maxOf(w/bitmap.width,h/bitmap.height)
            val bw=bitmap.width*s; val bh=bitmap.height*s
            canvas.drawBitmap(bitmap,null,RectF((w-bw)/2,(h-bh)/2,(w+bw)/2,(h+bh)/2),p)
            return
        }
        p.shader=LinearGradient(0f,0f,w,h,colors[0],colors[1],Shader.TileMode.CLAMP)
        canvas.drawRect(0f,0f,w,h,p); p.shader=null
        p.color=colors[2]; p.alpha=28; p.strokeWidth=maxOf(1f,w*.006f); p.style=Paint.Style.STROKE
        for(i in 0..5) {
            val r=minOf(w,h)*(.35f+i*.17f)
            canvas.drawCircle(w*.79f,h*.46f,r,p)
        }
        p.style=Paint.Style.FILL; p.alpha=255; p.color=colors[2]
        p.typeface=Typeface.create("sans-serif-condensed",Typeface.BOLD); p.textAlign=Paint.Align.CENTER
        p.textSize=minOf(w*.26f,h*.46f)
        val initials=name.trim().split(Regex("\\s+")).filter{it.isNotEmpty()}.take(2)
            .joinToString(""){it.first().uppercase()}.take(2).ifBlank{"G"}
        val baseline=h*.50f-(p.ascent()+p.descent())/2
        canvas.drawText(initials,w*.5f,baseline,p)
    }
}
