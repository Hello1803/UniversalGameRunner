package com.gamerunner

import android.app.Activity
import android.app.AlertDialog
import android.content.ClipData
import android.content.Intent
import android.content.res.Configuration
import android.graphics.BitmapFactory
import android.os.Bundle
import android.text.Editable
import android.text.TextWatcher
import android.text.TextUtils
import android.view.Gravity
import android.view.View
import android.widget.*
import androidx.core.content.FileProvider
import com.gamerunner.importer.GameImporter
import com.gamerunner.compat.CompatibilityScanner
import com.gamerunner.ui.CompatibilityUi
import com.gamerunner.runtime.GameRuntime
import com.gamerunner.runtime.InternetAccess
import com.gamerunner.storage.GameExport
import com.gamerunner.storage.GameInfo
import com.gamerunner.storage.GameStore
import com.gamerunner.ui.CoverFiles
import com.gamerunner.ui.GameCover
import com.gamerunner.ui.LauncherIcon
import com.gamerunner.ui.LauncherUi as U
import java.io.File
import java.util.Locale
import java.util.UUID

class LibraryActivity : Activity() {
    private lateinit var store: GameStore
    private lateinit var root: LinearLayout
    private lateinit var page: LinearLayout
    private lateinit var scroll: ScrollView
    private lateinit var nav: LinearLayout
    private lateinit var status: TextView
    private lateinit var grid: LinearLayout
    private val prefs by lazy { getSharedPreferences("launcher_ui", MODE_PRIVATE) }
    private var tab = 0
    private var filter = 0
    private var query = ""
    private var sort = 0
    private var busy = false
    private var pendingUpdate: String? = null
    private var pendingCover: String? = null
    private var games: List<GameInfo> = emptyList()

    private fun dp(v: Int) = U.dp(this,v)
    private fun text(s:String, size:Float, color:Int=U.ink, bold:Boolean=false) = U.text(this,s,size,color,bold)
    private fun column() = LinearLayout(this).apply { orientation=LinearLayout.VERTICAL }
    private fun row() = LinearLayout(this).apply { orientation=LinearLayout.HORIZONTAL; gravity=Gravity.CENTER_VERTICAL }
    private fun add(parent:LinearLayout, child:View, gap:Int=0, height:Int=-2) {
        parent.addView(child,LinearLayout.LayoutParams(-1,if(height<0)height else dp(height)).apply {bottomMargin=dp(gap)})
    }
    private fun pad(v:View,a:Int,b:Int=a,c:Int=a,d:Int=b) = v.setPadding(dp(a),dp(b),dp(c),dp(d))
    private fun control(s:String, primary:Boolean=false, action:()->Unit) = U.control(this,s,primary) { if(!busy)action() }
    private fun iconButton(kind:String, description:String, action:()->Unit):FrameLayout = FrameLayout(this).apply{
        background=U.ripple(this@LibraryActivity,U.surfaceHigh,12)
        addView(LauncherIcon(this@LibraryActivity,kind,U.ink),FrameLayout.LayoutParams(dp(22),dp(22),Gravity.CENTER))
        contentDescription=description
        isClickable=true; isFocusable=true
        setOnClickListener{if(!busy)action()}
    }
    private fun gap(parent:LinearLayout,width:Int) { parent.addView(View(this),LinearLayout.LayoutParams(dp(width),1)) }
    private fun favorites():Set<String> = prefs.getStringSet("favorites",emptySet())?.toSet().orEmpty()
    private fun savedCover(game:GameInfo) = CoverFiles.bitmap(this,game)
    private fun cover(game:GameInfo):GameCover = GameCover(this,game.name,game.id,savedCover(game))
    private fun sizeOf(game:GameInfo) = if(game.size >= 1024*1024)
        String.format(Locale.US,"%.1f MB",game.size/(1024.0*1024))
        else String.format(Locale.US,"%.1f KB",game.size/1024.0)

    override fun onCreate(savedInstanceState:Bundle?) {
        super.onCreate(savedInstanceState)
        store=GameStore(this); store.recoverUpdates()
        tab=savedInstanceState?.getInt("tab",0) ?: 0
        pendingUpdate=savedInstanceState?.getString("pendingUpdate")
        pendingCover=savedInstanceState?.getString("pendingCover")
        query=savedInstanceState?.getString("query").orEmpty()
        filter=savedInstanceState?.getInt("filter",0) ?: 0
        sort=getPreferences(MODE_PRIVATE).getInt("sort",0)
        root=column().apply {setBackgroundColor(U.bg)}
        root.setOnApplyWindowInsetsListener{v,insets->
            @Suppress("DEPRECATION")
            v.setPadding(insets.systemWindowInsetLeft,insets.systemWindowInsetTop,
                insets.systemWindowInsetRight,insets.systemWindowInsetBottom)
            insets
        }
        val header=row().apply {pad(this,20,16,20,12)}
        val logo=FrameLayout(this).apply {
            background=U.gradient(this@LibraryActivity,intArrayOf(U.accent,0xff579bce.toInt()),13)
            addView(LauncherIcon(this@LibraryActivity,"games",U.onAccent),FrameLayout.LayoutParams(dp(27),dp(27),Gravity.CENTER))
        }
        header.addView(logo,LinearLayout.LayoutParams(dp(43),dp(43)))
        gap(header,12)
        val brand=column()
        add(brand,text("Game Runner",22f,U.ink,true),4)
        add(brand,text("Offline game launcher",12f,U.muted))
        header.addView(brand,LinearLayout.LayoutParams(0,-2,1f))
        header.addView(control("+ Import",true){pick(null)},LinearLayout.LayoutParams(dp(96),dp(46)))
        root.addView(header)
        status=text("",13f,U.accent).apply {
            pad(this,20,5,20,8); visibility=View.GONE
        }
        root.addView(status)
        scroll=ScrollView(this).apply {
            isFillViewport=true; clipToPadding=false; isVerticalScrollBarEnabled=false
        }
        page=column().apply {pad(this,20,4,20,20)}
        scroll.addView(page)
        root.addView(scroll,LinearLayout.LayoutParams(-1,0,1f))
        root.addView(View(this).apply{setBackgroundColor(U.stroke)},LinearLayout.LayoutParams(-1,dp(1)))
        nav=row().apply {setBackgroundColor(U.surface); pad(this,10,8,10,8)}
        root.addView(nav,LinearLayout.LayoutParams(-1,dp(76)))
        setContentView(root)
        refresh()
    }
    override fun onSaveInstanceState(outState:Bundle) {
        outState.putString("pendingUpdate",pendingUpdate);outState.putString("pendingCover",pendingCover)
        outState.putInt("tab",tab);outState.putInt("filter",filter);outState.putString("query",query)
        super.onSaveInstanceState(outState)
    }
    override fun onResume(){super.onResume();if(::page.isInitialized && !busy)refresh()}
    override fun onConfigurationChanged(newConfig:Configuration) {
        super.onConfigurationChanged(newConfig)
        if(::page.isInitialized) render()
    }

    private fun refresh() {games=store.list();render()}
    private fun render() {
        page.removeAllViews();nav.removeAllViews()
        val destinations=listOf("Library" to "games","Multiplayer" to "lan","Settings" to "settings")
        destinations.forEachIndexed { i,(title,kind)->
            val selected=i==tab
            val item=column().apply {
                gravity=Gravity.CENTER
                background=U.ripple(this@LibraryActivity,if(selected)U.surfaceHigh else U.surface,14)
                isClickable=true;isFocusable=true;contentDescription=title
                setOnClickListener{if(!busy){
                    (getSystemService(INPUT_METHOD_SERVICE) as? android.view.inputmethod.InputMethodManager)
                        ?.hideSoftInputFromWindow(root.windowToken,0)
                    tab=i;render();scroll.scrollTo(0,0)
                }}
            }
            item.addView(LauncherIcon(this,kind,if(selected) U.accent else U.muted),LinearLayout.LayoutParams(dp(24),dp(24)).apply{bottomMargin=dp(4)})
            item.addView(text(title,12f,if(selected)U.accent else U.muted,selected))
            nav.addView(item,LinearLayout.LayoutParams(0,-1,1f).apply{leftMargin=dp(3);rightMargin=dp(3)})
        }
        when(tab){1->multiplayer();2->settings();else->library()}
    }

    private fun library(){
        add(page,text("Your library",30f,U.ink,true),6)
        add(page,text("${games.size} game${if(games.size==1)"" else "s"}  ·  ${games.count{it.multiplayer}} multiplayer",14f,U.muted),18)
        val last=prefs.getString("last",null)
        val recent=games.firstOrNull{it.id==last}
        if(recent!=null || games.isNotEmpty()) hero(recent ?: games.first(), recent!=null)
        val tools=row()
        val searchBox=row().apply {
            background=U.panel(this@LibraryActivity,U.surface,13,U.stroke);pad(this,12,0,12,0)
        }
        searchBox.addView(LauncherIcon(this,"search",U.muted),LinearLayout.LayoutParams(dp(21),dp(21)))
        gap(searchBox,10)
        val search=EditText(this).apply {
            hint="Search games";textSize=14f;setTextColor(U.ink);setHintTextColor(U.muted)
            background=null;setSingleLine(true);pad(this,0)
            inputType=android.text.InputType.TYPE_CLASS_TEXT
            setText(query)
        }
        searchBox.addView(search,LinearLayout.LayoutParams(0,-1,1f))
        tools.addView(searchBox,LinearLayout.LayoutParams(0,dp(50),1f))
        gap(tools,8)
        tools.addView(iconButton("sort","Sort library"){showSort()},LinearLayout.LayoutParams(dp(50),dp(50)))
        add(page,tools,12)
        val chips=row()
        listOf("All","Favorites","LAN").forEachIndexed{i,title->
            val item=text(title,13f,if(filter==i)U.onAccent else U.muted,true).apply {
                gravity=Gravity.CENTER;background=U.ripple(this@LibraryActivity,if(filter==i)U.accent else U.surface,14)
                pad(this,8,10);isClickable=true;isFocusable=true
                setOnClickListener{if(!busy){filter=i;render()}}
            }
            chips.addView(item,LinearLayout.LayoutParams(0,dp(42),1f))
            if(i!=2)gap(chips,8)
        }
        add(page,chips,16)
        grid=column();add(page,grid)
        search.addTextChangedListener(object:TextWatcher{
            override fun beforeTextChanged(s:CharSequence?,start:Int,count:Int,after:Int){}
            override fun onTextChanged(s:CharSequence?,start:Int,before:Int,count:Int){query=s.toString();renderGrid()}
            override fun afterTextChanged(s:Editable?){}
        })
        renderGrid()
    }

    private fun hero(game:GameInfo,isRecent:Boolean){
        val card=column().apply{background=U.panel(this@LibraryActivity,U.surface,22,U.stroke);clipToOutline=true}
        val art=FrameLayout(this)
        art.addView(cover(game),FrameLayout.LayoutParams(-1,-1))
        val overlay=text(if(isRecent)"LAST PLAYED" else "READY TO PLAY",11f,U.ink,true).apply{
            background=U.panel(this@LibraryActivity,0xcc0a0f19.toInt(),10);pad(this,12,8)
        }
        art.addView(overlay,FrameLayout.LayoutParams(-2,-2,Gravity.TOP or Gravity.START).apply{
            leftMargin=dp(14);topMargin=dp(14)
        })
        add(card,art,0,154)
        val bottom=row().apply{pad(this,16,15,16,15)}
        val title=column()
        add(title,text(game.name,21f,U.ink,true).apply{maxLines=2;ellipsize=TextUtils.TruncateAt.END},6)
        add(title,text(if(game.multiplayer)"LAN multiplayer" else "Offline  ·  ${game.format}",12f,U.muted))
        bottom.addView(title,LinearLayout.LayoutParams(0,-2,1f));gap(bottom,12)
        bottom.addView(control(if(isRecent)"Play again" else "Play",true){launch(game)},LinearLayout.LayoutParams(dp(102),dp(48)))
        add(card,bottom);add(page,card,20)
    }

    private fun renderGrid(){
        if(!::grid.isInitialized)return
        grid.removeAllViews()
        val selected=games.filter { game->
            game.name.contains(query.trim(),true) &&
                when(filter){1->game.id in favorites();2->game.multiplayer;else->true}
        }.let{items->when(sort){
            1->items.sortedBy{it.name.lowercase(Locale.ROOT)}
            2->items.sortedByDescending{it.size}
            3->items.sortedByDescending{prefs.getLong("played_${it.id}",0)}
            else->items
        }}
        add(grid,text(if(query.isNotBlank() || filter!=0)"${selected.size} matching games" else "Installed games",17f,U.ink,true),12)
        if(selected.isEmpty()){
            val empty=column().apply{background=U.panel(this@LibraryActivity,U.surface,18,U.stroke);pad(this,18,24);gravity=Gravity.CENTER}
            empty.addView(LauncherIcon(this,if(games.isEmpty())"games" else "search",U.accent),LinearLayout.LayoutParams(dp(42),dp(42)).apply{bottomMargin=dp(12)})
            add(empty,text(if(games.isEmpty())"Your collection starts here" else "No matching games",18f,U.ink,true).apply{gravity=Gravity.CENTER},8)
            add(empty,text(if(games.isEmpty())"Import an HTML or ZIP package to play." else "Try another search or filter.",14f,U.muted).apply{gravity=Gravity.CENTER},16)
            add(empty,control(if(games.isEmpty())"Import game" else "Reset filters",true){
                if(games.isEmpty())pick(null) else{query="";filter=0;render()}
            })
            add(grid,empty);return
        }
        val widthDp=resources.configuration.screenWidthDp
        val columns=when {widthDp<345->1;widthDp>=860->4;widthDp>=570->3;else->2}
        selected.chunked(columns).forEach{chunk->
            val strip=row().apply{gravity=Gravity.TOP}
            for(i in 0 until columns){
                val cell=if(i<chunk.size)gameCard(chunk[i]) else View(this)
                strip.addView(cell,LinearLayout.LayoutParams(0,-2,1f))
                if(i<columns-1)gap(strip,12)
            }
            add(grid,strip,12)
        }
    }

    private fun gameCard(game:GameInfo):View{
        val card=column().apply{background=U.panel(this@LibraryActivity,U.surface,18,U.stroke);clipToOutline=true}
        val art=FrameLayout(this)
        art.addView(cover(game),FrameLayout.LayoutParams(-1,-1))
        if(game.multiplayer){
            val badge=text("LAN",10f,U.accent,true).apply{background=U.panel(this@LibraryActivity,U.bg,8);pad(this,8,6)}
            art.addView(badge,FrameLayout.LayoutParams(-2,-2,Gravity.TOP or Gravity.START).apply{topMargin=dp(8);leftMargin=dp(8)})
        }
        if(game.id in favorites()){
            val mark=LauncherIcon(this,"star",U.accent)
            art.addView(mark,FrameLayout.LayoutParams(dp(24),dp(24),Gravity.TOP or Gravity.END).apply{topMargin=dp(8);rightMargin=dp(8)})
        }
        art.isClickable=true;art.isFocusable=true;art.contentDescription="Play ${game.name}"
        art.setOnClickListener{if(!busy)launch(game)}
        add(card,art,0,110)
        val info=column().apply{pad(this,12,12)}
        add(info,text(game.name,16f,U.ink,true).apply{minLines=2;maxLines=2;ellipsize=TextUtils.TruncateAt.END},6)
        add(info,text("${game.format} · ${sizeOf(game)}",11f,U.muted).apply{maxLines=1;ellipsize=TextUtils.TruncateAt.END},12)
        val row=row()
        row.addView(control("Play",true){launch(game)},LinearLayout.LayoutParams(0,dp(44),1f));gap(row,6)
        row.addView(iconButton("more","Manage ${game.name}"){manage(game)},LinearLayout.LayoutParams(dp(42),dp(44)))
        add(info,row);add(card,info)
        return card
    }
    private fun showSort(){
        val options=arrayOf("Recently updated","Name A–Z","Size (largest first)","Recently played")
        AlertDialog.Builder(this).setTitle("Sort library").setSingleChoiceItems(options,sort){dialog,which->
            sort=which;getPreferences(MODE_PRIVATE).edit().putInt("sort",which).apply();dialog.dismiss();renderGrid()
        }.setNegativeButton("Cancel",null).show()
    }

    private fun multiplayer(){
        add(page,text("Multiplayer",30f,U.ink,true),6)
        add(page,text("Play on local Wi-Fi or across the internet.",14f,U.muted),18)
        val note=column().apply{
            background=U.gradient(this@LibraryActivity,intArrayOf(0xff194b4c.toInt(),U.surface),20);pad(this,18)
        }
        val heading=row()
        heading.addView(LauncherIcon(this,"lan",U.accent),LinearLayout.LayoutParams(dp(28),dp(28)))
        gap(heading,10);heading.addView(text("Private rooms",19f,U.ink,true))
        add(note,heading,12)
        add(note,text("Players need the same ZIP and enabled packs. Choose Wi-Fi, online relay or WebRTC peer-to-peer.",14f,U.ink),10)
        add(note,text("Join by QR or paste invitations. WebRTC uses offer and answer codes.",12f,U.muted))
        add(page,note,24)
        add(page,text("Multiplayer games",19f,U.ink,true),14)
        val lan=games.filter{it.multiplayer}
        if(lan.isEmpty()){
            add(page,text("No multiplayer games imported.",15f,U.muted),16)
            add(page,control("Import game",true){pick(null)});return
        }
        lan.forEach{game->
            val card=column().apply{background=U.panel(this@LibraryActivity,U.surface,18,U.stroke);pad(this,14)}
            val top=row()
            top.addView(FrameLayout(this).apply{
                background=U.panel(this@LibraryActivity,U.surfaceHigh,12);clipToOutline=true
                addView(cover(game),FrameLayout.LayoutParams(-1,-1))
            },LinearLayout.LayoutParams(dp(62),dp(62)))
            gap(top,12)
            val info=column()
            add(info,text(game.name,18f,U.ink,true).apply{maxLines=2},5)
            add(info,text("v${game.version} · LAN / Online / P2P",12f,U.muted))
            top.addView(info,LinearLayout.LayoutParams(0,-2,1f))
            add(card,top,14)
            val actions=row()
            actions.addView(control("Host LAN",true){launch(game,"host")},LinearLayout.LayoutParams(0,dp(46),1f));gap(actions,8)
            actions.addView(control("Find rooms"){launch(game,"find")},LinearLayout.LayoutParams(0,dp(46),1f))
            add(card,actions,10)
            add(card,control("Host online (relay)"){launch(game,"online_host")},8)
            add(card,control("Host peer-to-peer"){launch(game,"rtc_host")},8)
            add(card,control("Join room"){launch(game,"join")})
            add(page,card,14)
        }
    }
    private fun settings(){
        add(page,text("Settings",30f,U.ink,true),6)
        add(page,text("Gameplay and launcher preferences",14f,U.muted),20)
        val panel=column().apply{background=U.panel(this@LibraryActivity,U.surface,20,U.stroke);pad(this,16)}
        add(panel,text("Gameplay",19f,U.ink,true),16)
        setting(panel,"Start in fullscreen","Show a small menu button instead of the toolbar.","fullscreen",false)
        setting(panel,"Frame rate overlay","Show a page frame callback estimate.","fps",false)
        setting(panel,"Keep screen awake","Prevent screen timeout during gameplay.","awake",true)
        add(page,panel,18)
        val tools=column().apply{background=U.panel(this@LibraryActivity,U.surface,20,U.stroke);pad(this,16)}
        add(tools,text("Developer tools",19f,U.ink,true),12)
        add(tools,control("Built-in games & benchmarks"){showBuiltins()},10)
        add(tools,control("Clear recently played"){
            prefs.edit().remove("last").apply()
            val changes=prefs.edit()
            prefs.all.keys.filter{it.startsWith("played_")}.forEach{changes.remove(it)}
            changes.apply();message("Recently played cleared.")
        },8)
        add(page,tools,18)
        add(page,text("Game Runner  v0.10.0",15f,U.muted,true),6)
        add(page,text("HTML / ZIP · Android WebView · LAN & online multiplayer",13f,U.muted))
    }

    private fun setting(parent:LinearLayout,title:String,sub:String,key:String,default:Boolean){
        val line=row()
        val info=column()
        add(info,text(title,15f,U.ink,true),6);add(info,text(sub,12f,U.muted))
        line.addView(info,LinearLayout.LayoutParams(0,-2,1f))
        gap(line,10)
        val toggle=Switch(this).apply{
            isChecked=prefs.getBoolean(key,default)
            contentDescription=title
            setOnCheckedChangeListener{_,on->prefs.edit().putBoolean(key,on).apply()}
        }
        line.addView(toggle,LinearLayout.LayoutParams(-2,-2));add(parent,line,19)
    }
    private fun launch(game:GameInfo,lanAction:String?=null){
        prefs.edit().putString("last",game.id).putLong("played_${game.id}",System.currentTimeMillis()).apply()
        startActivity(Intent(this,MainActivity::class.java).putExtra(GameRuntime.EXTRA_GAME_ID,game.id).apply{
            if(lanAction!=null)putExtra("lan_action",lanAction)
        })
    }

    @Suppress("DEPRECATION")
    private fun pick(id:String?){
        pendingUpdate=id
        startActivityForResult(Intent(Intent.ACTION_OPEN_DOCUMENT).apply{
            addCategory(Intent.CATEGORY_OPENABLE);type="*/*"
            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
        },1001)
    }
    @Suppress("DEPRECATION")
    private fun pickCover(game:GameInfo){
        pendingCover=game.id
        startActivityForResult(Intent(Intent.ACTION_OPEN_DOCUMENT).apply{
            addCategory(Intent.CATEGORY_OPENABLE);type="image/*"
            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
        },1002)
    }
    @Deprecated("Platform activity result API")
    override fun onActivityResult(requestCode:Int,resultCode:Int,data:Intent?){
        super.onActivityResult(requestCode,resultCode,data)
        if(requestCode==1001){
            val update=pendingUpdate;pendingUpdate=null
            if(resultCode!=RESULT_OK || busy)return
            val uri=data?.data ?:return
            work(if(update==null)"Importing and checking game…" else "Checking replacement…", {
                val game = GameImporter(applicationContext).importGame(uri,update)
                if (update != null) InternetAccess.revoke(applicationContext,game.id)
                val report = runCatching { CompatibilityScanner.scan(game.content,game.entry,game.format=="HTML") }.getOrNull()
                Pair(game,report)
            }) { result ->
                val (game, report) = result
                tab=0;filter=0;query=""
                val label=if(update==null)"Imported ${game.name}" else "Updated ${game.name}"
                message(if(report==null) "$label · scan unavailable" else if(report.findings.isEmpty() && !report.limited)
                    "$label · no obvious dependency issues" else "$label · compatibility warnings")
                if(report==null || report.limited || report.findings.isNotEmpty())
                    CompatibilityUi.show(this,game,report) { launch(game) }
            }
        }else if(requestCode==1002){
            val id=pendingCover;pendingCover=null
            val uri=data?.data
            if(resultCode!=RESULT_OK || busy || id==null || uri==null)return
            work("Saving cover image…",{
                store.get(id)
                val dest=CoverFiles.manual(applicationContext,id)
                check(dest.parentFile!!.isDirectory || dest.parentFile!!.mkdirs())
                val temp=File(dest.parentFile,".cover-${UUID.randomUUID()}")
                try{
                    (contentResolver.openInputStream(uri) ?:error("Cannot open image")).use{input->
                        temp.outputStream().use{output->
                            val buffer=ByteArray(8192);var total=0L
                            while(true){val n=input.read(buffer);if(n<0)break
                                total+=n;require(total<=8L*1024*1024){"Image exceeds 8 MiB"}
                                output.write(buffer,0,n)
                            }
                        }
                    }
                    val o=BitmapFactory.Options().apply{inJustDecodeBounds=true}
                    BitmapFactory.decodeFile(temp.path,o)
                    require(o.outMimeType in setOf("image/png","image/jpeg","image/webp") &&
                        o.outWidth in 1..16000 && o.outHeight in 1..16000 &&
                        o.outWidth.toLong()*o.outHeight<=50_000_000L){"Choose a valid PNG, JPEG or WebP image"}
                    check(temp.renameTo(dest)){"Could not save cover image"}
                }finally{temp.delete()}
            }){message("Cover updated.")}
        }
    }
    private fun message(s:String){status.text=s;status.visibility=View.VISIBLE}
    private fun <T> work(msg:String,operation:()->T,success:(T)->Unit){
        if(busy)return
        busy=true;message(msg)
        Thread{
            val result=runCatching(operation)
            runOnUiThread{
                if(isFinishing || isDestroyed)return@runOnUiThread
                busy=false
                result.fold({success(it)},{message("Failed: ${it.message ?: "Unknown error"}")})
                refresh()
            }
        }.start()
    }

    private fun manage(game:GameInfo){
        val isFavorite=game.id in favorites()
        val custom=CoverFiles.manual(this,game.id).isFile
        val options=mutableListOf(if(isFavorite)"Remove from favorites" else "Add to favorites","Set custom cover")
        if(custom)options.add("Reset custom cover")
        val internetOption = if (InternetAccess.enabled(this,game)) "Disable internet access" else "Enable internet access"
        options.addAll(listOf(internetOption,"Check compatibility","Update package","Share game","Delete game"))
        AlertDialog.Builder(this).setTitle(game.name).setItems(options.toTypedArray()){_,index->
            when(options[index]){
                internetOption -> InternetAccess.confirm(this,game) { message("Internet setting updated."); render() }
                "Add to favorites","Remove from favorites"->{
                    val updated=favorites().toMutableSet()
                    if(isFavorite)updated.remove(game.id) else updated.add(game.id)
                    prefs.edit().putStringSet("favorites",updated).apply();render()
                }
                "Set custom cover"->pickCover(game)
                "Reset custom cover"->{CoverFiles.manual(this,game.id).delete();render()}
                "Check compatibility"->work("Checking offline dependencies…", {
                    runCatching { CompatibilityScanner.scan(game.content,game.entry,game.format=="HTML") }.getOrNull()
                }) { report ->
                    message("Compatibility check complete.")
                    CompatibilityUi.show(this,game,report) { launch(game) }
                }
                "Update package"->AlertDialog.Builder(this).setTitle("Update ${game.name}?")
                    .setMessage("Choose a compatible ${game.format} package. Existing storage and the custom cover stay under the same game ID.")
                    .setNegativeButton("Cancel",null).setPositiveButton("Choose package"){_,_->pick(game.id)}.show()
                "Share game"->{
                    if(game.format=="ZIP" && !File(game.directory,"source.zip").isFile)
                        AlertDialog.Builder(this).setTitle("Share older ZIP")
                            .setMessage("Older imports are repackaged. Both players must import the same exported ZIP for compatible multiplayer.")
                            .setNegativeButton("Cancel",null).setPositiveButton("Share"){_,_->share(game)}.show()
                    else share(game)
                }
                "Delete game"->AlertDialog.Builder(this).setTitle("Delete ${game.name}?")
                    .setMessage("Imported files and installed content packs will be removed. This cannot be undone.")
                    .setNegativeButton("Cancel",null).setPositiveButton("Delete"){_,_->
                        work("Deleting…",{store.delete(game.id)}){deleted->
                            if(deleted){CoverFiles.manual(this,game.id).delete()
                                InternetAccess.revoke(this,game.id)
                                prefs.edit().putStringSet("favorites",favorites()-game.id).remove("played_${game.id}").apply()
                                if(prefs.getString("last",null)==game.id)prefs.edit().remove("last").apply()
                            }
                            message(if(deleted)"Game deleted." else "Could not delete game.")
                        }
                    }.show()
            }
        }.show()
    }
    private fun share(game:GameInfo){
        work("Preparing package…",{GameExport.prepare(applicationContext,game)}){file->
            val uri=FileProvider.getUriForFile(this,"$packageName.files",file)
            val intent=Intent(Intent.ACTION_SEND).apply{
                type=if(game.format=="ZIP")"application/zip" else "text/html"
                putExtra(Intent.EXTRA_STREAM,uri);clipData=ClipData.newRawUri("Game package",uri)
                addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
            }
            message("Choose Quick Share or another sharing app.")
            startActivity(Intent.createChooser(intent,"Share ${game.name}"))
        }
    }
    private fun showBuiltins(){
        val names=arrayOf("Neon Dodge","Neon Strike","GPU test","Individual meshes","Instanced meshes")
        val ids=arrayOf("dodge","strike","gpu","benchmark","instanced")
        AlertDialog.Builder(this).setTitle("Built-in tests").setItems(names){_,which->
            startActivity(Intent(this,MainActivity::class.java).putExtra(GameRuntime.EXTRA_BUILTIN,ids[which]))
        }.show()
    }
}
