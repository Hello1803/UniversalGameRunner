/* Universal Game Runner SDK v1 — copy this file into an imported game package. */
(() => {
  'use strict';
  const native = window.GameRunnerNative;
  const relay = window.GameRunnerLan;
  const available = !!native && typeof native.postMessage === 'function';
  const lanAvailable = !!relay && typeof relay.postMessage === 'function';
  const pending = new Map();
  let nextId = 0;
  let room = Object.freeze({type:'state',state:'disconnected',self:'',host:false,players:0});
  const subscribers = new Set();
  const parse = event => { try { return JSON.parse(event.data); } catch (_) { return null; } };

  if (available) native.onmessage = event => {
    const answer = parse(event);
    if (!answer || !pending.has(answer.id)) return;
    const request = pending.get(answer.id);
    pending.delete(answer.id);
    clearTimeout(request.timer);
    if (answer.ok === true) request.resolve(answer.result);
    else request.reject(new Error(String(answer.error || 'Native SDK request failed')));
  };
  function request(op, args = {}) {
    if (!available) return Promise.reject(new Error('Native SDK unavailable: open this game in Game Runner v0.6+'));
    if (pending.size >= 16) return Promise.reject(new Error('Too many pending SDK requests'));
    return new Promise((resolve,reject) => {
      const id = 'r' + (++nextId).toString(36);
      let raw;
      try {
        raw = JSON.stringify({id,op,...args});
        if (new TextEncoder().encode(raw).length > (op==='fileChunk'?180000:32768)) throw new Error('SDK request is too large');
      } catch (error) { reject(error); return; }
      const timer = setTimeout(() => {
        pending.delete(id);
        reject(new Error('Native SDK request timed out'));
      }, op==='fileFinish'?300000:6000);
      pending.set(id,{resolve,reject,timer});
      try { native.postMessage(raw); } catch(error) {
        clearTimeout(timer); pending.delete(id); reject(error);
      }
    });
  }

  if (lanAvailable) {
    relay.onmessage = event => {
      const data = parse(event);
      if (!data || !['state','message','error'].includes(data.type)) return;
      if (data.type === 'state') room = Object.freeze({type:'state',state:'disconnected',self:'',host:false,players:0,...data});
      for (const listener of [...subscribers]) {
        try { listener(data); } catch (error) { console.error('LAN subscriber error',error); }
      }
    };
    relay.postMessage(JSON.stringify({op:'ready'}));
  }
  const lan = Object.freeze({
    available:lanAvailable,
    getState:() => ({...room}),
    subscribe(listener) {
      if (typeof listener !== 'function') throw new TypeError('Expected a listener');
      subscribers.add(listener);
      try { listener({...room}); } catch(error) { console.error('LAN subscriber error',error); }
      return () => subscribers.delete(listener);
    },
    send(data) {
      // Use JSON objects/arrays: server authoritatively supplies sender IDs.
      if (!lanAvailable || room.state !== 'connected') return false;
      if (data === null || typeof data !== 'object') return false;
      try {
        if (new TextEncoder().encode(JSON.stringify(data)).length > 16384) return false;
        relay.postMessage(JSON.stringify({op:'send',data}));
        return true;
      } catch (_) { return false; }
    }
  });
  const pause = () => new Promise(resolve => setTimeout(resolve, 32));
  let exporting = false;
  async function write(name,blob,share) {
    if(exporting) throw new Error('Export in progress');
    if(!(blob instanceof Blob) || blob.size>33554432) throw new Error('Expected Blob up to 32 MiB');
    exporting=true;
    try {
      await request('fileBegin',{name,size:blob.size});
      for(let offset=0;;offset+=131072) {
        const bytes=new Uint8Array(await blob.slice(offset,offset+131072).arrayBuffer());
        let raw='';
        for(let i=0;i<bytes.length;i+=8192) raw+=String.fromCharCode(...bytes.subarray(i,i+8192));
        await request('fileChunk',{offset,data:btoa(raw)});
        if(offset+bytes.length>=blob.size) break;
        await pause();
      }
      return await request('fileFinish',{share});
    } finally { exporting=false; }
  }
  async function read(pack,path) {
    let offset=0;
    const parts=[];
    for(;;) {
      const chunk=await request('packRead',{pack,path,offset});
      const bytes=Uint8Array.from(atob(chunk.data),c=>c.charCodeAt(0));
      parts.push(bytes);
      offset+=bytes.length;
      if(offset===chunk.size) return new Blob(parts);
      if(!bytes.length || offset>chunk.size) throw new Error('Invalid pack chunk');
      await pause();
    }
  }
  window.GameRunnerSDK = Object.freeze({
    files:Object.freeze({save:(name,blob)=>write(name,blob,false),share:(name,blob)=>write(name,blob,true)}),
    packs:Object.freeze({list:()=>request('packList'),read,json:async (id,path)=>JSON.parse(await (await read(id,path)).text())}),
    version:1, available,
    capabilities:() => request('capabilities'),
    save:(key,value) => request('save',{key,value}),
    load:key => request('load',{key}),
    remove:key => request('remove',{key}),
    keys:() => request('keys'),
    haptic:(style='tap') => request('haptic',{style}),
    lan
  });
})();
