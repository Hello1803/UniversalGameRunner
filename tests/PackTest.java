package com.gamerunner.importer;
import java.nio.file.*;
import java.io.*;
public final class PackTest {
    public static void main(String[] args) throws Exception {
        File dir=Files.createTempDirectory("lagoon").toFile();
        try {
            SafeZip.extract(new File("examples/lagoon.zip"),dir);
            PackRules.validate(dir);
            for(String path:new String[]{"../map.json","/map.json","missing.json","a.js","x.html","map.json/"}) {
                try { PackRules.asset(dir,path); throw new AssertionError(path); } catch(IOException expected) {}
            }
            for(String id:new String[]{"../base","a/b",".","", "a.b"}) {
                try { PackRules.id(id); throw new AssertionError(id); } catch(IllegalArgumentException expected) {}
            }
            File js=new File(dir,"code.js");
            Files.writeString(js.toPath(),"alert(1)");
            try { PackRules.validate(dir); throw new AssertionError("script"); } catch(IOException expected) {}
            System.out.println("PASS: Lagoon extraction, ID and path validation, script rejection");
        } finally { for(File f:dir.listFiles()) f.delete(); dir.delete(); }
    }
}
