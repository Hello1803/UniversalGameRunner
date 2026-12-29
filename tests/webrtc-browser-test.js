// Optional real Chromium integration test: npm install playwright; node tests/webrtc-browser-test.js
// CHROMIUM_PATH may point to a locally installed Chromium executable.
const {chromium} = require('playwright');
const assert = require('node:assert/strict');
const http = require('node:http');
const fs = require('node:fs');
const path = require('node:path');
const root = path.join(__dirname,'../app/src/main/assets/rtc');
const game = 'a'.repeat(64);
(async()=>{
  const server=http.createServer((req,res)=>{
    const file=req.url==='/'?'index.html':req.url==='/transport.js'?'transport.js':null;
    if(!file){res.writeHead(403);res.end();return;}
    res.writeHead(200,{'Content-Type':file.endsWith('.html')?'text/html':'application/javascript',
      'Content-Security-Policy':"default-src 'none'; script-src 'self'; connect-src 'none'; object-src 'none'; base-uri 'none'; form-action 'none'; frame-src 'none'"});
    res.end(fs.readFileSync(path.join(root,file)));
  });
  await new Promise(r=>server.listen(0,'127.0.0.1',r));
  let browser;
  try {
    browser=await chromium.launch({headless:true,...(process.env.CHROMIUM_PATH?{executablePath:process.env.CHROMIUM_PATH}:{}),args:['--no-sandbox','--disable-dev-shm-usage',...(process.env.UGR_RTC_EXPECT_NO_ICE?['--allow-loopback-in-peer-connection','--disable-features=WebRtcHideLocalIpsWithMdns']:[])]});
    async function peer(){
      const context=await browser.newContext();
      const page=await context.newPage();
      await page.addInitScript(()=>{
        window.events=[];
        window.UgrRtcNative={postMessage:s=>window.events.push(JSON.parse(s)),onmessage:null};
        window.command=o=>window.UgrRtcNative.onmessage({data:JSON.stringify(o)});
      });
      page.on('pageerror',e=>console.error('Browser error:',e.message));
      await page.goto('http://127.0.0.1:'+server.address().port);
      await wait(page,{type:'ready'});
      return page;
    }
    async function wait(page,expected,from=0){
      try {
        await page.waitForFunction(({expected,from})=>window.events.slice(from).some(e=>Object.entries(expected).every(([k,v])=>e[k]===v)),{expected,from},{timeout:30000});
      } catch(e) {
        const status=await page.evaluate(()=>window.events.map(({code,payload,...event})=>event));
        console.error('Expected',expected,'got',status);
        throw e;
      }
      return page.evaluate(({expected,from})=>window.events.slice(from).find(e=>Object.entries(expected).every(([k,v])=>e[k]===v)),{expected,from});
    }
    const command=(p,obj)=>p.evaluate(o=>window.command(o),obj);
    const size=p=>p.evaluate(()=>window.events.length);
    const host=await peer();
    await command(host,{op:'init',host:true,game,iceServers:[]});
    await wait(host,{type:'state',state:'connected',players:1});
    if(process.env.UGR_RTC_EXPECT_NO_ICE){
      await command(host,{op:'offer'});
      await wait(host,{type:'error'});
      assert(!await host.evaluate(()=>window.events.some(e=>e.type==='progress'&&e.stage==='offer')));
      console.log('PASS: real Chromium WebRTC reports no-candidate failure without issuing an unusable invitation');
      return;
    }
    async function pair(guest,expectedPlayers){
      const from=await size(host);
      await command(host,{op:'offer'});
      const offer=(await wait(host,{type:'progress',stage:'offer'},from)).code;
      assert(offer.startsWith('UGR10O:'+game+':'));
      await command(guest,{op:'init',host:false,game,iceServers:[],code:offer});
      const answer=(await wait(guest,{type:'progress',stage:'answer'})).code;
      assert(answer.startsWith('UGR10A:'+game+':'));
      const check=await size(host);
      const wrong=answer.replace('UGR10A:'+game+':','UGR10A:'+'b'.repeat(64)+':');
      await command(host,{op:'accept',code:wrong});
      await wait(host,{type:'error'},check);
      await command(host,{op:'accept',code:answer});
      const state=await wait(guest,{type:'state',state:'connected',players:expectedPlayers});
      await wait(host,{type:'state',state:'connected',players:expectedPlayers},from);
      assert(/^[a-f0-9]{32}$/.test(state.self));
      return state.self;
    }
    const g1=await peer(), id1=await pair(g1,2);
    const g2=await peer(), id2=await pair(g2,3);
    assert.notEqual(id1,id2);
    await command(g1,{op:'send',data:{move:[1,2],spoof:'host'}});
    for(const p of [host,g1,g2])await wait(p,{type:'message',sender:id1,payload:'{"move":[1,2],"spoof":"host"}'});
    await command(host,{op:'send',data:{ok:true}});
    for(const p of [host,g1,g2])await wait(p,{type:'message',sender:'host',payload:'{"ok":true}'});
    const before=await size(host);
    await command(g2,{op:'close'});
    await wait(host,{type:'state',state:'connected',players:2},before);
    await command(host,{op:'close'});
    await wait(g1,{type:'state',state:'disconnected'});
    console.log('PASS: real WebRTC two guest data channels, manual SDP exchange, wrong game answer rejection, authoritative sender, broadcast/echo, guest leave and host closure');
  }finally{if(browser)await browser.close();await new Promise(r=>server.close(r));}
})().catch(e=>{console.error(e);process.exitCode=1;});
