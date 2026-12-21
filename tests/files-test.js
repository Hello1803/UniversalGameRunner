const vm=require('vm'),fs=require('fs'),assert=require('assert');
const payload=Buffer.alloc(300000,183);
let chunks=[],isShare;
const native={postMessage(raw){
 const q=JSON.parse(raw);
 let result=true;
 if(q.op==='fileBegin')chunks=[];
 if(q.op==='fileChunk')chunks.push(Buffer.from(q.data,'base64'));
 if(q.op==='fileFinish')isShare=q.share;
 if(q.op==='packList')result=[{id:'lagoon'}];
 if(q.op==='packRead')result={size:payload.length,data:payload.subarray(q.offset,q.offset+131072).toString('base64')};
 queueMicrotask(()=>native.onmessage({data:JSON.stringify({id:q.id,ok:true,result})}));
}};
const ctx={window:{GameRunnerNative:native},TextEncoder,Blob,atob,btoa,setTimeout,clearTimeout,console};
vm.runInNewContext(fs.readFileSync('sdk/gamerunner-sdk.js','utf8'),ctx);
(async()=>{
 const {files,packs}=ctx.window.GameRunnerSDK;
 await files.save('large.png',new Blob([payload]));
 assert(Buffer.concat(chunks).equals(payload)&&!isShare);
 await files.share('blank.txt',new Blob([]));assert(isShare&&chunks.length===1);
 assert.equal((await packs.list())[0].id,'lagoon');
 assert(Buffer.from(await (await packs.read('lagoon','a.bin')).arrayBuffer()).equals(payload));
 await assert.rejects(files.save('huge',new Blob([new Uint8Array(33554433)])),/32 MiB/);
 console.log('PASS: mocked multichunk read/write, empty share and export limit');
})().catch(e=>{console.error(e);process.exitCode=1});
