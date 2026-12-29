/* UGR trusted data-only WebRTC transport; never loaded into imported game pages. */
(() => {
  'use strict';
  const bridge = window.UgrRtcNative;
  if (!bridge) return;
  const MAX = 16384, MAX_WIRE = 65536, MAX_BUFFER = 524288, MAX_PEERS = 7;
  const MAX_SDP = 24576, MAX_CODE = 34000, TICKET_TTL = 300000;
  const encoder = new TextEncoder(), decoder = new TextDecoder('utf-8', {fatal:true});
  const hex64 = /^[a-f0-9]{64}$/, hex32 = /^[a-f0-9]{32}$/;
  const peers = new Map();
  let started = false, ended = false, host = false, game = '', iceServers = [], pending = null, self = '', players = 0;
  let guest = null;
  function emit(value) { if (!ended) bridge.postMessage(JSON.stringify(value)); }
  function state(s) { emit({type:'state', state:s, self, host, players}); }
  function progress(stage, code = '', detail = '') { emit({type:'progress',stage,code,detail}); }
  function error(message) { emit({type:'error',message}); }
  function bytes(s) { return encoder.encode(s).length; }
  function token() {
    return Array.from(crypto.getRandomValues(new Uint8Array(16)), x => x.toString(16).padStart(2,'0')).join('');
  }
  function validSdp(s) {
    return typeof s === 'string' && bytes(s) <= MAX_SDP && s.startsWith('v=0\r\n') &&
      (s.match(/^m=/gm)||[]).length === 1 && /^m=application [0-9]+ UDP\/DTLS\/SCTP webrtc-datachannel\r?$/m.test(s) &&
      /^a=fingerprint:sha-256 (?:[A-Fa-f0-9]{2}:){31}[A-Fa-f0-9]{2}\r?$/m.test(s) &&
      /^a=ice-ufrag:/m.test(s) && /^a=ice-pwd:/m.test(s) && /^a=candidate:/m.test(s);
  }
  function encode(type, ticket, sdp) {
    if (!validSdp(sdp)) throw Error('invalid SDP');
    const raw = encoder.encode(sdp);
    let binary = ''; for(let i=0;i<raw.length;i++) binary += String.fromCharCode(raw[i]);
    return (type==='offer'?'UGR10O':'UGR10A')+':'+game+':'+ticket+':'+btoa(binary).replace(/\+/g,'-').replace(/\//g,'_').replace(/=+$/,'');
  }
  function decode(code,type) {
    if (typeof code !== 'string' || code.length>MAX_CODE) throw Error('invalid code');
    const p=code.trim().split(':');
    if(p.length!==4 || p[0] !== (type==='offer'?'UGR10O':'UGR10A') || p[1]!==game ||
       !hex32.test(p[2]) || !/^[A-Za-z0-9_-]+$/.test(p[3])) throw Error('wrong code or game');
    const sdp=decoder.decode(Uint8Array.from(atob(p[3].replace(/-/g,'+').replace(/_/g,'/')),c=>c.charCodeAt(0)));
    if(!validSdp(sdp)) throw Error('invalid SDP');
    return {ticket:p[2],sdp};
  }
  function isLive(p) { return !ended && !p.dead; }
  function active() { return [...peers.values()].filter(p=>p.admitted); }
  function parsePayload(data) {
    if (!data || typeof data !== 'object') return null;
    const raw=JSON.stringify(data);
    return bytes(raw)<=MAX ? raw : null;
  }
  function sendWire(p,obj) {
    if(!isLive(p)||p.channel?.readyState!=='open')return false;
    try {
      const raw=JSON.stringify(obj);
      if(bytes(raw)>MAX_WIRE||p.channel.bufferedAmount+bytes(raw)>MAX_BUFFER) {
        drop(p,'Peer connection overloaded.'); return false;
      }
      p.channel.send(raw);return true;
    } catch (_) { drop(p,'Peer send failed.');return false; }
  }
  function announce() {
    players=1+active().length;state('connected');
    for(const p of active()) sendWire(p,{t:'count',n:players});
  }
  function broadcast(sender,data) {
    const raw=parsePayload(data);if(raw===null)return;
    emit({type:'message',sender,payload:raw});
    for(const p of active()) sendWire(p,{t:'message',sender,data});
  }
  function drop(p,why='') {
    if(!p||p.dead)return;
    p.dead=true;clearTimeout(p.expiry);clearTimeout(p.disconnectTimer);
    try{p.channel?.close();p.pc.close();}catch(_){}
    if(host) {
      const wasPending=pending===p;
      if(wasPending)pending=null;
      peers.delete(p.ticket);
      if(p.admitted)announce();
      if(wasPending)progress('idle','',why);
      if(why)error(why);
    } else if(guest===p) {
      guest=null;players=0;self='';progress('closed','',why||'Room closed.');state('disconnected');
      if(why)error(why);
      emit({type:'ended'});ended=true;
    }
  }
  function wire(p,channel) {
    if (!isLive(p) || channel.label!=='ugr-data' || channel.ordered!==true ||
        channel.maxRetransmits!==null || channel.maxPacketLifeTime!==null || p.channel) {
      channel.close();return;
    }
    p.channel=channel;
    channel.onopen=()=>{
      if(!isLive(p))return;
      if(!host)sendWire(p,{t:'hello',ticket:p.ticket,game});
      // Admission still requires HELLO/welcome; never trust data just because ICE connected.
    };
    channel.onclose=()=>drop(p,host?'':'Host left the peer-to-peer room.');
    channel.onerror=()=>drop(p,'Peer data channel failed.');
    channel.onmessage=event=>{
      if(!isLive(p)||typeof event.data!=='string'||bytes(event.data)>MAX_WIRE) {drop(p,'Invalid peer frame.');return;}
      const now=performance.now();
      if(now-p.rateStart>=1000){p.rateStart=now;p.rate=0;}
      if(++p.rate>(host?125:1000)){drop(p,'Peer message rate exceeded.');return;}
      let m;try{m=JSON.parse(event.data);}catch(_){drop(p,'Invalid peer frame.');return;}
      if(!m||typeof m!=='object'){drop(p,'Invalid peer frame.');return;}
      if(host) {
        if(!p.admitted) {
          if(m.t!=='hello'||m.ticket!==p.ticket||m.game!==game||pending!==p||!p.answerApplied) {drop(p,'Peer authentication failed.');return;}
          p.admitted=true;clearTimeout(p.expiry);pending=null;
          if(!sendWire(p,{t:'welcome',id:p.ticket,n:1+active().length}))return;
          announce();progress('idle');return;
        }
        if(m.t==='leave'){drop(p);return;}
        if(m.t==='send'&&parsePayload(m.data)!==null)broadcast(p.ticket,m.data);
        else drop(p,'Invalid peer message.');
      } else {
        if(!p.admitted) {
          if(m.t!=='welcome'||m.id!==p.ticket||!Number.isInteger(m.n)||m.n<2||m.n>8){drop(p,'Host authentication failed.');return;}
          p.admitted=true;clearTimeout(p.expiry);self=m.id;players=m.n;
          progress('connected');state('connected');return;
        }
        if(m.t==='closed'){drop(p,'Host ended the room.');return;}
        if(m.t==='count'&&Number.isInteger(m.n)&&m.n>=2&&m.n<=8){players=m.n;state('connected');return;}
        if(m.t==='message'&&(m.sender==='host'||hex32.test(m.sender))&&parsePayload(m.data)!==null)
          emit({type:'message',sender:m.sender,payload:JSON.stringify(m.data)});
        else drop(p,'Invalid host message.');
      }
    };
  }
  function makePeer(ticket) {
    const pc=new RTCPeerConnection({iceServers,iceTransportPolicy:'all',bundlePolicy:'max-bundle'});
    const p={pc,ticket,channel:null,admitted:false,dead:false,answerApplied:false,rate:0,rateStart:performance.now()};
    p.expiry=setTimeout(()=>drop(p,'Pairing timed out. Create a new invitation.'),TICKET_TTL);
    pc.onconnectionstatechange=()=>{
      if(!isLive(p))return;
      const s=pc.connectionState;
      if(s==='failed'||s==='closed')drop(p,'WebRTC could not connect. Try TURN or the online relay.');
      else if(s==='disconnected') {
        clearTimeout(p.disconnectTimer);
        p.disconnectTimer=setTimeout(()=>drop(p,'Peer connection lost. Pair again.'),15000);
        if(!host&&p.admitted)state('reconnecting');
      } else if(s==='connected') {
        clearTimeout(p.disconnectTimer);
        if(!host&&p.admitted)state('connected');
      }
    };
    pc.ondatachannel=e=>{if(host) e.channel.close();else wire(p,e.channel);};
    return p;
  }
  // Non-trickle ICE: all discovered candidates are included in the shared SDP.
  function gather(p) {
    return new Promise((resolve,reject)=>{
      const pc=p.pc;
      let timer;
      const finish=()=>{
        clearTimeout(timer);pc.removeEventListener('icegatheringstatechange',complete);
        if(isLive(p)&&/^a=candidate:/m.test(pc.localDescription?.sdp||''))resolve();
        else reject(Error('No usable ICE candidate gathered'));
      };
      const complete=()=>{if(pc.iceGatheringState==='complete')finish();};
      // If a STUN server stalls, use candidates already collected (non-trickle).
      timer=setTimeout(finish,20000);
      pc.addEventListener('icegatheringstatechange',complete);complete();
    });
  }
  async function offer() {
    if(!host||pending||peers.size>=MAX_PEERS)return;
    let p;
    try {
      const ticket=token();p=makePeer(ticket);pending=p;peers.set(ticket,p);progress('gathering');
      wire(p,p.pc.createDataChannel('ugr-data',{ordered:true}));
      await p.pc.setLocalDescription(await p.pc.createOffer());
      await gather(p);
      if(isLive(p)&&pending===p)progress('offer',encode('offer',ticket,p.pc.localDescription.sdp));
    } catch(_) {
      if(p)drop(p,'Unable to gather WebRTC candidates. Check your network or ICE settings.');
      else{progress('idle');error('Unable to create WebRTC peer.');}
    }
  }
  async function join(code) {
    let p;
    try {
      const o=decode(code,'offer');p=makePeer(o.ticket);guest=p;progress('gathering');
      await p.pc.setRemoteDescription({type:'offer',sdp:o.sdp});
      await p.pc.setLocalDescription(await p.pc.createAnswer());
      await gather(p);
      if(isLive(p))progress('answer',encode('answer',p.ticket,p.pc.localDescription.sdp));
    } catch (_) {
      if(p)drop(p,'Unable to create answer. Check the invitation or network.');
      else {progress('closed');state('disconnected');error('Invalid peer-to-peer invitation.');emit({type:'ended'});ended=true;}
    }
  }
  async function accept(code) {
    const p=pending;
    if(!host||!p||p.answerApplied||p.accepting){error('No pending invitation.');return;}
    try {
      const o=decode(code,'answer');
      if(o.ticket!==p.ticket)throw Error('wrong invite');
      p.accepting=true;
      p.answerApplied=true;
      await p.pc.setRemoteDescription({type:'answer',sdp:o.sdp});
      if(isLive(p)&&pending===p)progress('connecting');
    }catch(_){
      if(p.accepting)drop(p,'Could not apply this answer. Generate another invitation.');
      else error('Answer does not match the current invitation and game.');
    }
  }
  function leave() {
    if(host)for(const p of active())sendWire(p,{t:'closed'});
    else if(guest?.admitted)sendWire(guest,{t:'leave'});
    ended=true;
    for(const p of [...peers.values(),guest].filter(Boolean)){
      p.dead=true;clearTimeout(p.expiry);clearTimeout(p.disconnectTimer);
      try{p.channel?.close();p.pc.close();}catch(_){}
    }
    peers.clear();pending=null;guest=null;
  }
  bridge.onmessage=event=>{
    let m;try{m=JSON.parse(event.data);}catch(_){return;}
    if(ended||!m||typeof m!=='object')return;
    if(m.op==='init'&&!started) {
      started=true;
      if(typeof RTCPeerConnection!=='function'||!hex64.test(m.game)) {
        error('This WebView does not support WebRTC. Update Android System WebView.');emit({type:'ended'});ended=true;return;
      }
      host=m.host===true;game=m.game;iceServers=Array.isArray(m.iceServers)?m.iceServers:[];
      if(host){self='host';players=1;state('connected');progress('idle');}
      else join(m.code);
    } else if(started) {
      if(m.op==='offer')offer();
      else if(m.op==='accept')accept(m.code);
      else if(m.op==='cancel'&&host&&pending)drop(pending);
      else if(m.op==='send') {
        const raw=parsePayload(m.data);if(raw===null)return;
        if(host)broadcast('host',m.data);
        else if(guest?.admitted)sendWire(guest,{t:'send',data:m.data});
      } else if(m.op==='close')leave();
    }
  };
  emit({type:'ready'});
})();
