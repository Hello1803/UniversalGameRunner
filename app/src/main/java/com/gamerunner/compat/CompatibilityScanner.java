package com.gamerunner.compat;

import com.gamerunner.importer.SafeZip;
import java.io.*;
import java.net.URI;
import java.nio.charset.StandardCharsets;
import java.util.*;
import java.util.regex.*;

/** Bounded advisory scan of reachable, statically referenced game assets.
 * No script execution, network access, or claim of full browser compatibility. */
public final class CompatibilityScanner {
    public static final String MISSING="Missing asset", EXTERNAL="External network", CASE="Filename case",
        FEATURE="Compatibility", UNSAFE="Invalid path";
    private static final int MAX_FILES=80, MAX_BYTES=4*1024*1024, MAX_SOURCE=384*1024, MAX_FINDINGS=40, MAX_REFS=1800;
    private static final Pattern TAG=Pattern.compile("(?is)<(script|link|img|audio|video|source|track|iframe|embed|object|image|base)\\b([^<>]{0,4096})>");
    private static final Pattern ATTR=Pattern.compile("(?is)([\\w:-]+)\\s*=\\s*(?:\"([^\"]*)\"|'([^']*)'|([^\\s<>]+))");
    private static final Pattern CSS_URL=Pattern.compile("(?is)\\burl\\(\\s*(?:\"([^\"]{1,1024})\"|'([^']{1,1024})'|([^\\s)'\"\\r\\n]{1,1024}))\\s*\\)");
    private static final Pattern CSS_IMPORT=Pattern.compile("(?is)@import\\s*[\"']([^\"'\\r\\n]{1,1024})[\"']");
    private static final Pattern JS_FROM=Pattern.compile("(?m)\\b(?:import|export)\\s+[^;\\r\\n]{0,240}?\\bfrom\\s*[\"']([^\"'\\r\\n]{1,1024})[\"']");
    private static final Pattern JS_SIDE=Pattern.compile("(?m)\\bimport\\s*[\"']([^\"'\\r\\n]{1,1024})[\"']");
    private static final Pattern JS_DYNAMIC=Pattern.compile("(?m)\\bimport\\s*\\(\\s*[\"']([^\"'\\r\\n]{1,1024})[\"']");
    private static final Pattern JS_NETWORK=Pattern.compile("(?im)\\b(?:fetch|WebSocket|EventSource|Worker)\\s*\\(\\s*[\"']((?:https?://|wss?://|//)[^\"'\\r\\n]{1,1024})[\"']");
    private static final Pattern JS_SERVICE=Pattern.compile("\\bnavigator\\s*\\.\\s*serviceWorker\\b");
    private static final Pattern JS_CAMERA=Pattern.compile("\\b(?:getUserMedia|navigator\\s*\\.\\s*mediaDevices)\\b");
    private static final Pattern JS_ISOLATION=Pattern.compile("\\b(?:SharedArrayBuffer|crossOriginIsolated)\\b");
    private static final Pattern JS_GPU=Pattern.compile("\\bnavigator\\s*\\.\\s*gpu\\b");
    public static final class Finding {
        public final String kind, source, detail;
        Finding(String kind,String source,String detail) { this.kind=kind; this.source=source; this.detail=detail; }
    }
    public static final class Report {
        public final List<Finding> findings;
        public final int filesScanned;
        public final boolean limited;
        Report(List<Finding> f,int n,boolean limited) { this.findings=Collections.unmodifiableList(new ArrayList<>(f)); this.filesScanned=n; this.limited=limited; }
    }
    private final File root;
    private final boolean singleHtml;
    private final String entry;
    private final Set<String> visited=new HashSet<>(), seenFindings=new HashSet<>();
    private final ArrayDeque<String> queue=new ArrayDeque<>();
    private final Map<String,File[]> directoryCache=new HashMap<>();
    private final ArrayList<Finding> findings=new ArrayList<>();
    private int filesScanned, bytesRead, references;
    private boolean limited;
    private CompatibilityScanner(File root,String entry,boolean singleHtml) throws IOException {
        this.root=root.getCanonicalFile(); this.entry=SafeZip.cleanPath(entry); this.singleHtml=singleHtml;
    }
    public static Report scan(File root,String entry,boolean singleHtml) throws IOException {
        CompatibilityScanner s=new CompatibilityScanner(root,entry,singleHtml);
        s.enqueue(s.entry);
        while(!s.queue.isEmpty()) {
            if(s.filesScanned>=MAX_FILES || s.bytesRead>=MAX_BYTES || s.references>=MAX_REFS) {s.limited=true; break;}
            s.inspect(s.queue.remove());
        }
        return new Report(s.findings,s.filesScanned,s.limited || s.references>=MAX_REFS);
    }
    private static String cleanDisplay(String s) {
        return s.replaceAll("[\\p{Cntrl}]"," ").substring(0,Math.min(180,s.length()));
    }
    private void add(String kind,String source,String detail) {
        if(!seenFindings.add(kind+"\n"+source+"\n"+detail)) return;
        if(findings.size()>=MAX_FINDINGS) {limited=true;return;}
        findings.add(new Finding(kind,cleanDisplay(source),cleanDisplay(detail)));
    }
    private void enqueue(String path) {
        if(visited.contains(path)) return;
        if(visited.size()>=MAX_FILES) {limited=true;return;}
        visited.add(path);queue.add(path);
    }
    private File local(String relative) throws IOException {
        File f=new File(root,relative).getCanonicalFile();
        if(!f.getPath().startsWith(root.getPath()+File.separator)) throw new IOException("Outside package");
        return f;
    }
    private void inspect(String path) throws IOException {
        File f=local(path);
        if(!f.isFile() || (singleHtml&&!path.equals(entry))) return;
        int allowance=Math.min(MAX_SOURCE,MAX_BYTES-bytesRead);
        if(allowance<=0){limited=true;return;}
        ByteArrayOutputStream out=new ByteArrayOutputStream(Math.min(allowance,8192));
        try(InputStream in=new FileInputStream(f)) {
            byte[] buffer=new byte[8192]; int total=0;
            while(total<allowance) {int n=in.read(buffer,0,Math.min(buffer.length,allowance-total)); if(n<0)break; out.write(buffer,0,n);total+=n;}
            if(in.read()!=-1)limited=true;
        }
        bytesRead+=out.size();filesScanned++;
        String content=new String(out.toByteArray(),StandardCharsets.UTF_8);
        String lower=path.toLowerCase(Locale.ROOT);
        if(lower.endsWith(".html")||lower.endsWith(".htm")) html(path,content);
        else if(lower.endsWith(".css")) css(path,content);
        else if(lower.endsWith(".js")||lower.endsWith(".mjs")) js(path,content);
    }
    private void html(String path,String text) {
        Matcher m=TAG.matcher(text);
        while(m.find() && references<MAX_REFS) {
            String tag=m.group(1).toLowerCase(Locale.ROOT);
            Map<String,String> attrs=new HashMap<>(); Matcher a=ATTR.matcher(m.group(2));
            while(a.find())attrs.put(a.group(1).toLowerCase(Locale.ROOT),first(a,2,4));
            if(tag.equals("base")) {
                if(attrs.containsKey("href"))add(FEATURE,path,"Custom base URL may not resolve inside the game package.");
                continue;
            }
            if(tag.equals("object")||tag.equals("embed")){add(FEATURE,path,"Embedded plug-in content is blocked.");continue;}
            if(tag.equals("link")) {
                String rel=attrs.getOrDefault("rel","").toLowerCase(Locale.ROOT);
                if(rel.contains("stylesheet")||rel.contains("preload")||rel.contains("icon")||rel.contains("manifest"))ref(path,attrs.get("href"),false);
            } else {
                ref(path,attrs.get("src"),false);
                if(tag.equals("video"))ref(path,attrs.get("poster"),false);
                if(tag.equals("image"))ref(path,attrs.get("href"),false);
            }
            if(attrs.containsKey("style"))css(path,attrs.get("style"));
            // srcset with data URLs is ambiguous; runtime diagnostics handle those.
            String srcset=attrs.get("srcset");
            if(srcset!=null && !srcset.contains("data:"))
                for(String candidate:srcset.split(",")){String[] parts=candidate.trim().split("\\s+",2);if(parts.length>0)ref(path,parts[0],false);}
        }
        blocks(path,text,"style",false);
        blocks(path,text,"script",true);
    }
    private void blocks(String path,String text,String tag,boolean script) {
        char[] chars=text.toCharArray();for(int i=0;i<chars.length;i++)if(chars[i]>='A'&&chars[i]<='Z')chars[i]=(char)(chars[i]+32);
        String lower=new String(chars); int cursor=0;
        while(cursor<text.length()&&references<MAX_REFS) {
            int begin=lower.indexOf("<"+tag,cursor);
            if(begin<0)return;
            int open=lower.indexOf('>',begin);
            if(open<0)return;
            int end=lower.indexOf("</"+tag,open+1);
            if(end<0)return;
            String body=text.substring(open+1,end);
            if(script)js(path,body);else css(path,body);
            cursor=end+tag.length()+2;
        }
    }
    private static String first(Matcher m,int a,int b){for(int i=a;i<=b;i++)if(m.group(i)!=null)return m.group(i);return "";}
    private void css(String path,String text) {
        Matcher m=CSS_URL.matcher(text);while(m.find()&&references<MAX_REFS)ref(path,first(m,1,3),false);
        m=CSS_IMPORT.matcher(text);while(m.find()&&references<MAX_REFS)ref(path,m.group(1),false);
    }
    private void js(String path,String text) {
        for(Pattern p:new Pattern[]{JS_FROM,JS_SIDE,JS_DYNAMIC}){
            Matcher m=p.matcher(text);while(m.find()&&references<MAX_REFS)ref(path,m.group(1),true);
        }
        Matcher m=JS_NETWORK.matcher(text);while(m.find()&&references<MAX_REFS)ref(path,m.group(1),false);
        if(JS_SERVICE.matcher(text).find())add(FEATURE,path,"Service worker API detected; service worker networking is blocked.");
        if(JS_CAMERA.matcher(text).find())add(FEATURE,path,"Camera/microphone API detected; permission is denied.");
        if(JS_ISOLATION.matcher(text).find())add(FEATURE,path,"Shared memory / cross-origin isolation detected; threaded builds may not work.");
        if(JS_GPU.matcher(text).find())add(FEATURE,path,"WebGPU API detected; actual support depends on the installed WebView/device.");
    }
    private void ref(String source,String raw,boolean module) {
        if(raw==null||raw.trim().isEmpty())return;
        if(++references>MAX_REFS){limited=true;return;}
        String value=raw.trim().replace("&amp;","&");
        String low=value.toLowerCase(Locale.ROOT);
        if(value.startsWith("#")||low.startsWith("data:")||low.startsWith("blob:")||low.startsWith("javascript:"))return;
        if(value.length()>1024){limited=true;return;}
        if(low.startsWith("http://")||low.startsWith("https://")||low.startsWith("ws://")||low.startsWith("wss://")||value.startsWith("//")){
            String host="external server";
            try {String h=new URI(value.startsWith("//")?"https:"+value:value).getHost();if(h!=null)host=h;}catch(Exception ignored){}
            add(EXTERNAL,source,"Blocked offline: "+host);return;
        }
        if(module&&!value.startsWith(".")&&!value.startsWith("/")&&!value.contains(":")){
            add(FEATURE,source,"Bare module import may need bundling or an import map: "+value.split("[?#]",2)[0]);return;
        }
        try {
            // Resolve as a browser URL, retaining case and decoding URL escapes.
            String prefix=singleHtml?"/game/":"/";
            URI base=new URI("https", "game.invalid",prefix+source,null);
            URI url=base.resolve(new URI(value.replace(" ","%20"))).normalize();
            if(!"https".equals(url.getScheme())||!"game.invalid".equals(url.getHost())||url.getUserInfo()!=null){
                add(UNSAFE,source,"Unsupported resource URL scheme or destination.");return;
            }
            String path=url.getPath();
            if(path==null||!path.startsWith(prefix)){add(MISSING,source,"Resource outside this game's content root.");return;}
            String relative=path.substring(prefix.length());
            if(relative.isEmpty()||relative.endsWith("/")) {
                String candidate=relative+"index.html";
                relative=local(candidate).isFile()?candidate:relative+"index.htm";
            }
            relative=SafeZip.cleanPath(relative);
            if(singleHtml&&!relative.equals(entry)){add(MISSING,source,relative+" (standalone HTML has no bundled assets)");return;}
            File target=local(relative);
            if(!target.isFile()) {
                String actual=casePath(relative);
                if(actual!=null) add(CASE,source,relative+" → "+actual);
                else add(MISSING,source,relative);
                return;
            }
            String n=relative.toLowerCase(Locale.ROOT);
            if(n.endsWith(".br")||n.endsWith(".gz")||n.endsWith(".unityweb"))
                add(FEATURE,source,"Precompressed asset may require an uncompressed Web export: "+relative);
            if(n.endsWith(".html")||n.endsWith(".htm")||n.endsWith(".css")||n.endsWith(".js")||n.endsWith(".mjs"))enqueue(relative);
        }catch(Exception e){add(UNSAFE,source,"Resource path cannot be safely resolved.");}
    }
    private String casePath(String relative) throws IOException {
        File at=root;StringBuilder corrected=new StringBuilder();
        for(String segment:relative.split("/")){
            File dir=at;
            File[] entries=directoryCache.computeIfAbsent(dir.getPath(),ignored->dir.listFiles());
            if(entries==null)return null;
            File match=null;
            for(File f:entries)if(f.getName().equals(segment)){match=f;break;}
            if(match==null)for(File f:entries)if(f.getName().equalsIgnoreCase(segment)){if(match!=null)return null;match=f;}
            if(match==null)return null;
            if(corrected.length()>0)corrected.append('/');
            corrected.append(match.getName());at=match;
        }
        return at.isFile()&&!corrected.toString().equals(relative)?corrected.toString():null;
    }
}
