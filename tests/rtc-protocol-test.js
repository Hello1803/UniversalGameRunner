// A simulated WebRTC API tests the actual transport.js protocol, not real ICE/DTLS.
const vm=require('node:vm'),fs=require('node:fs'),path=require('node:path'),assert=require('node:assert/strict'),{webcrypto}=require('node:crypto');
const source=fs.readFileSync(path.join(__dirname,'../app/src/main/assets/rtc/transport.js'),'utf8');
const game='a'.repeat(64),pcs=new Map();let serial=0;
const later=f=>queueMicrotask(f);
const delay=()=>new Promise(r=>setImmediate(r));
const sdp=id=>`v=0\r\no=- 1 2 IN IP4 127.0.0.1\r\ns=-\r\nt=0 0\r\nm=application 9 UDP/DTLS/SCTP webrtc-datachannel\r\na=ice-ufrag:abcd\r\na=ice-pwd:123456789012345678901234\r\na=fingerprint:sha-256 ${Array(32).fill('AA').join(':')}\r\na=candidate:1 1 udp 2122260223 127.0.0.1 12345 typ host\r\na=mock-id:${id}\r\n`;
const idOf=d=>/a=mock-id:(\d+)/.exec(d.sdp)[1];
class Channel {
  constructor(){this.label='ugr-data';this.ordered=true;this.maxRetransmits=null;this.maxPacketLifeTime=null;this.readyState='connecting';this.bufferedAmount=0;}
  send(s){assert.equal(this.readyState,'open');const other=this.other;later(()=>{if(other.readyState==='open')other.onmessage?.({data:s});});}
  close(){if(this.readyState==='closed')return;this.readyState='closed';later(()=>this.onclose?.());if(this.other&&this.other.readyState!=='closed'){this.other.readyState='closed';later(()=>this.other.onclose?.());}}
}
class PC {
  constructor(){this.id=String(++serial);pcs.set(this.id,this);this.iceGatheringState='complete';this.connectionState='new';}
  createDataChannel(){this.channel=new Channel();return this.channel;}
  addEventListener(){}
  removeEventListener(){}
  async createOffer(){return {type:'offer',sdp:sdp(this.id)};}
  async createAnswer(){return {type:'answer',sdp:sdp(this.id)};}
  async setLocalDescription(d){this.localDescription=d;}
  async setRemoteDescription(d){
    this.remote=pcs.get(idOf(d));assert(this.remote);
    if(d.type==='answer'){
      const h=this.channel,g=new Channel();this.remote.channel=g;h.other=g;g.other=h;
      this.remote.ondatachannel?.({channel:g});
      this.connectionState=this.remote.connectionState='connected';
      h.readyState=g.readyState='open';later(()=>h.onopen?.());later(()=>g.onopen?.());
    }
  }
  close(){this.connectionState='closed';this.channel?.close();}
}
function make(){
  const events=[],bridge={postMessage:raw=>events.push(JSON.parse(raw))};
  // Unref expiry timers so successful tests can finish.
  const context={window:{UgrRtcNative:bridge},RTCPeerConnection:PC,TextEncoder,TextDecoder,performance,crypto:webcrypto,
    btoa,atob,Uint8Array,JSON,Map,Array,Number,setTimeout:(f,t)=>setTimeout(f,t).unref(),clearTimeout};
  vm.runInNewContext(source,context);
  return {events,command:o=>bridge.onmessage({data:JSON.stringify(o)})};
}
async function wait(p,expected,start=0){
  for(let j=0;j<60;j++){
    const e=p.events.slice(start).find(e=>Object.entries(expected).every(([k,v])=>e[k]===v));if(e)return e;
    await delay();
  }
  throw Error('Missing event '+JSON.stringify(expected)+'; got '+JSON.stringify(p.events.map(e=>({type:e.type,state:e.state,stage:e.stage,players:e.players}))));
}
(async()=>{
  const h=make();h.command({op:'init',host:true,game,iceServers:[]});
  await wait(h,{type:'state',state:'connected',players:1});
  const mismatched=make();
  async function pair(count){
    const start=h.events.length;h.command({op:'offer'});
    const offer=(await wait(h,{type:'progress',stage:'offer'},start)).code;
    if(count===2){
      mismatched.command({op:'init',host:false,game:'b'.repeat(64),iceServers:[],code:offer});
      await wait(mismatched,{type:'error'});
    }
    const g=make();g.command({op:'init',host:false,game,iceServers:[],code:offer});
    const answer=(await wait(g,{type:'progress',stage:'answer'})).code;
    const before=h.events.length;
    h.command({op:'accept',code:answer.replace(/^UGR10A:[a-f0-9]{64}:[a-f0-9]{32}:/,'UGR10A:'+game+':'+'f'.repeat(32)+':')});
    await wait(h,{type:'error'},before);
    h.command({op:'accept',code:answer});
    const s=await wait(g,{type:'state',state:'connected',players:count});
    await wait(h,{type:'state',state:'connected',players:count},start);
    return {g,id:s.self};
  }
  const a=await pair(2),b=await pair(3);assert.notEqual(a.id,b.id);
  a.g.command({op:'send',data:{move:1,sender:'host'}});
  for(const p of [h,a.g,b.g])await wait(p,{type:'message',sender:a.id,payload:'{"move":1,"sender":"host"}'});
  h.command({op:'send',data:{ok:true}});
  for(const p of [h,a.g,b.g])await wait(p,{type:'message',sender:'host',payload:'{"ok":true}'});
  const before=h.events.length;
  a.g.command({op:'send',data:{huge:'x'.repeat(17000)}});
  await delay();assert.equal(h.events.length,before);
  b.g.command({op:'close'});
  await wait(h,{type:'state',state:'connected',players:2},before);
  h.command({op:'close'});
  await wait(a.g,{type:'state',state:'disconnected'});
  console.log('PASS: simulated WebRTC offer/answer, game mismatch, ticket mismatch, two guests, host-authoritative sender, echo/broadcast, size limit, leave/close');
})().catch(e=>{console.error(e);process.exitCode=1;});
