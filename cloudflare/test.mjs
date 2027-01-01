import assert from "node:assert/strict";
import {randomBytes} from "node:crypto";
const origin="http://127.0.0.1:8788";
const slot=()=>origin+"/v1/"+randomBytes(32).toString("hex");
const url=slot();
const put=body=>fetch(url,{method:"PUT",body});
assert.equal((await fetch(url)).status,204);
for(const size of [28,34000,40000]){
  const data=randomBytes(size);
  assert.equal((await put(data)).status,204);
  const r=await fetch(url);
  assert.equal(r.status,200);
  assert.match(r.headers.get("cache-control"),/no-store/);
  assert.deepEqual(Buffer.from(await r.arrayBuffer()),data);
}
assert.equal((await fetch(slot())).status,204);
for(const n of [27,40001])assert.equal((await put(randomBytes(n))).status,413);
assert.equal((await fetch(origin+"/v1/bad")).status,404);
assert.equal((await fetch(url,{method:"DELETE"})).status,405);
console.log("PASS mailbox roundtrip, isolation, overwrite, size limits and routing");
if(process.argv.includes("--expiry")){
  await new Promise(resolve=>setTimeout(resolve,92000));
  assert.equal((await fetch(url)).status,204);
  console.log("PASS expiration");
}
