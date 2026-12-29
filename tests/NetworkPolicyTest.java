package com.gamerunner.runtime;
public final class NetworkPolicyTest {
    static void check(boolean ok,String message) {if(!ok)throw new AssertionError(message);}
    public static void main(String[] args) {
        check(!NetworkPolicy.allowsExternal(false,false,"https","api.example.com",null),"offline network allowed");
        check(NetworkPolicy.allowsExternal(true,false,"https","api.example.com",null),"HTTPS subresource denied");
        check(!NetworkPolicy.allowsExternal(true,true,"https","api.example.com",null),"external navigation allowed");
        check(!NetworkPolicy.allowsExternal(true,false,"http","api.example.com",null),"cleartext allowed");
        check(!NetworkPolicy.allowsExternal(true,false,"content","files",null),"content URL allowed");
        check(!NetworkPolicy.allowsExternal(true,false,"https","game-other.invalid",null),"other game allowed");
        check(!NetworkPolicy.allowsExternal(true,false,"https","GAME-OTHER.INVALID.",null),"other game allowed with case/trailing dot");
        check(!NetworkPolicy.allowsExternal(true,false,"https","appassets.androidplatform.net",null),"built-in assets exposed");
        check(!NetworkPolicy.allowsExternal(true,false,"https","api.example.com","secret"),"userinfo allowed");
        check(!NetworkPolicy.csp(false).contains("https:")&&!NetworkPolicy.csp(false).contains("wss:"),"offline CSP allows network");
        check(NetworkPolicy.csp(true).contains("connect-src 'self' blob: data: https: wss:")&&
            NetworkPolicy.csp(true).contains("frame-src 'self' blob:")&&NetworkPolicy.csp(true).contains("form-action 'none'"),"online CSP restrictions");
        System.out.println("PASS: offline/online request policy, CSP and cross-game origin checks");
    }
}
