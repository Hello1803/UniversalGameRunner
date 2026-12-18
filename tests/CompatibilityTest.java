package com.gamerunner.compat;

import com.gamerunner.importer.EntryResolver;
import java.nio.file.*;
import java.io.*;
import java.util.*;

public final class CompatibilityTest {
    static void check(boolean ok,String reason){if(!ok)throw new AssertionError(reason);}
    static void put(Path base,String file,String data)throws Exception {
        Path p=base.resolve(file);Files.createDirectories(p.getParent());Files.writeString(p,data);
    }
    static boolean has(CompatibilityScanner.Report r,String kind,String detail) {
        return r.findings.stream().anyMatch(f->f.kind.equals(kind)&&f.detail.contains(detail));
    }
    public static void main(String[] args)throws Exception{
        Path tmp=Files.createTempDirectory("ugr-compat");
        try {
            Path a=tmp.resolve("root-game");put(a,"game.html","<h1>Game</h1>");
            check(EntryResolver.choose(a.toFile()).equals("game.html"),"Root HTML name");
            Path b=tmp.resolve("nested");put(b,"play/index.html","<script src='../assets/main.js'></script>");
            put(b,"assets/main.js","console.log('valid');");
            check(EntryResolver.wrapper(b.toFile())==null,"Sibling assets must be preserved");
            check(EntryResolver.choose(b.toFile()).equals("play/index.html"),"Nested entry");
            CompatibilityScanner.Report valid=CompatibilityScanner.scan(b.toFile(),"play/index.html",false);
            check(valid.findings.isEmpty()&&valid.filesScanned==2,"Valid nested game reported issues");
            Path c=tmp.resolve("wrapper");put(c,"project/Start.html","<h1>Play</h1>");put(c,"__MACOSX/junk","junk");
            check(EntryResolver.wrapper(c.toFile()).getName().equals("project"),"Wrapper detection");
            Path ambiguous=tmp.resolve("ambiguous");put(ambiguous,"a.html","A");put(ambiguous,"b.html","B");
            try { EntryResolver.choose(ambiguous.toFile());throw new AssertionError("Ambiguous entry chosen"); }
            catch(IOException expected){check(expected.getMessage().contains("Multiple"),"Clear ambiguity error");}
            System.out.println("PASS: unnamed HTML entry, nested entry and sibling preservation, wrapper and ambiguity");

            Path bad=tmp.resolve("bad");
            put(bad,"index.html","<script src=\"https://cdn.example.com/main.js?secret=do-not-print\"></script>"+
                "<img src=\"images/Hero.png\"><script src=\"scripts/main.js\"></script>"+
                "<link rel='stylesheet' href='styles/game.css'><iframe src='pages/'></iframe>"+
                "<source src='build/game.wasm.gz'><img src='missing.png'>");
            put(bad,"images/hero.png","here");
            put(bad,"scripts/main.js","import './module.js'; import thing from 'bare-lib'; navigator.serviceWorker.register('sw.js'); fetch('https://api.example.com/x');");
            put(bad,"scripts/module.js","export const x=1;");
            put(bad,"styles/game.css","body { background:url('../images/hero.png') }");
            put(bad,"pages/index.html","<img src='/images/hero.png'>");
            put(bad,"build/game.wasm.gz","fake gzip data");
            CompatibilityScanner.Report r=CompatibilityScanner.scan(bad.toFile(),"index.html",false);
            for(CompatibilityScanner.Finding f:r.findings)System.out.println(f.kind+": "+f.detail);
            check(has(r,CompatibilityScanner.EXTERNAL,"cdn.example.com"),"External dependency");
            check(has(r,CompatibilityScanner.EXTERNAL,"api.example.com"),"External fetch");
            check(r.findings.stream().noneMatch(f->f.detail.contains("do-not-print")),"Query leaked");
            check(has(r,CompatibilityScanner.CASE,"images/Hero.png"),"Case mismatch");
            check(has(r,CompatibilityScanner.MISSING,"missing.png"),"Missing file");
            check(has(r,CompatibilityScanner.FEATURE,"Service worker"),"Service worker");
            check(has(r,CompatibilityScanner.FEATURE,"Bare module"),"Bare module");
            check(has(r,CompatibilityScanner.FEATURE,"Precompressed"),"Compression warning");
            check(r.filesScanned==5,"Reachable module/CSS/directory traversal "+r.filesScanned);
            check(!has(r,CompatibilityScanner.MISSING,"images/hero.png"),"Valid root-relative/CSS asset incorrectly flagged");
            Path single=tmp.resolve("single");put(single,"index.html","<img src='/asset.png'><img src='logo.png'>");
            CompatibilityScanner.Report h=CompatibilityScanner.scan(single.toFile(),"index.html",true);
            check(has(h,CompatibilityScanner.MISSING,"outside")&&has(h,CompatibilityScanner.MISSING,"logo.png"),"Standalone assets");
            System.out.println("PASS: CDN, missing/case mismatch, CSS/module references, directory index, feature warnings and secret redaction");

            Path bounded=tmp.resolve("bounded");put(bounded,"index.html","<script>"+" ".repeat(500000)+"</script>");
            check(CompatibilityScanner.scan(bounded.toFile(),"index.html",false).limited,"Large scan not marked partial");
            System.out.println("PASS: bounded scan");

            Path clean=Path.of("examples","compat-clean");
            check(EntryResolver.choose(clean.toFile()).equals("play/index.html"),"Clean ZIP entry");
            check(CompatibilityScanner.scan(clean.toFile(),"play/index.html",false).findings.isEmpty(),"Clean ZIP warnings");
            Path warning=Path.of("examples","compat-warnings");
            check(EntryResolver.choose(warning.toFile()).equals("game.html"),"Warning ZIP entry");
            CompatibilityScanner.Report wr=CompatibilityScanner.scan(warning.toFile(),"game.html",false);
            check(has(wr,CompatibilityScanner.MISSING,"missing.png")&&has(wr,CompatibilityScanner.CASE,"Check.svg")&&has(wr,CompatibilityScanner.EXTERNAL,"example.invalid"),"Warning fixture");
            System.out.println("PASS: both delivered Android fixtures");
            for(String name: new String[]{"lan-tic-tac-toe","zip-smoke","sdk-lab"}){
                Path path=Path.of("examples", name);
                CompatibilityScanner.Report result=CompatibilityScanner.scan(path.toFile(),"index.html",false);
                check(result.filesScanned>0,"Existing example not scanned");
                System.out.println("PASS: existing "+name+" example scanned ("+result.findings.size()+" advisories)");
            }
        }finally{try(var paths=Files.walk(tmp)){paths.sorted(Comparator.reverseOrder()).forEach(p->{try{Files.delete(p);}catch(Exception ignored){}});}}
    }
}
