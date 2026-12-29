package com.gamerunner.runtime;

import java.util.Locale;

/** Web resources are local unless the user explicitly grants internet to this package. */
public final class NetworkPolicy {
    private NetworkPolicy() {}
    public static boolean allowsExternal(boolean granted, boolean mainFrame, String scheme, String host, String userInfo) {
        if(!granted || mainFrame || !"https".equals(scheme) || host==null || host.isEmpty() || userInfo!=null) return false;
        String name=host.toLowerCase(Locale.ROOT);
        if(name.endsWith("."))name=name.substring(0,name.length()-1);
        return !name.endsWith(".invalid") && !name.equals("invalid") &&
            !name.equals("appassets.androidplatform.net");
    }
    public static String csp(boolean granted) {
        String remote=granted?" https:":"";
        return "default-src 'self' data: blob:; script-src 'self' 'unsafe-inline' 'unsafe-eval' blob:"+remote+
            "; style-src 'self' 'unsafe-inline'"+remote+
            "; img-src 'self' data: blob:"+remote+
            "; media-src 'self' data: blob:"+remote+
            "; font-src 'self' data:"+remote+
            "; connect-src 'self' blob: data:"+(granted?" https: wss:":"")+
            "; worker-src 'self' blob:; object-src 'none'; frame-src 'self' blob:; base-uri 'self'; form-action 'none'";
    }
}
