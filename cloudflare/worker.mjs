import { DurableObject } from "cloudflare:workers";
const response = (status, body=null) => new Response(body, {status,headers:{
  "Cache-Control":"private, no-store, no-transform", "Content-Type":"application/octet-stream",
  "X-Content-Type-Options":"nosniff"
}});
export default {
  async fetch(req,env) {
    const u=new URL(req.url);
    if(u.protocol!=="https:" && !["127.0.0.1","localhost"].includes(u.hostname))return response(403);
    if(!/^\/v1\/[a-f0-9]{64}$/.test(u.pathname)||u.search)return response(404);
    if(!["PUT","GET"].includes(req.method))return response(405);
    if(req.method==="PUT"){
      const size=Number(req.headers.get("Content-Length"));
      if(!Number.isInteger(size)||size<28||size>40000)return response(413);
    }
    return env.MAIL.get(env.MAIL.idFromName("friends-v1")).fetch(req);
  }
};
export class Mail extends DurableObject {
  constructor(ctx,env){
    super(ctx,env);
    this.db=ctx.storage.sql;
    this.db.exec("CREATE TABLE IF NOT EXISTS mail (slot TEXT PRIMARY KEY, packet BLOB, expires INTEGER)");
    this.db.exec("CREATE INDEX IF NOT EXISTS expiry ON mail(expires)");
  }
  async fetch(req){
    const slot=new URL(req.url).pathname.slice(4);
    if(req.method==="GET"){
      const [row]=this.db.exec("SELECT packet FROM mail WHERE slot=? AND expires>?",slot,Date.now()).toArray();
      return row?response(200,row.packet):response(204);
    }
    const data=await req.arrayBuffer();
    if(data.byteLength<28||data.byteLength>40000)return response(413);
    const now=Date.now();
    this.db.exec("DELETE FROM mail WHERE expires<=?",now);
    if(this.db.exec("SELECT count(*) AS n FROM mail").one().n>=512 &&
       !this.db.exec("SELECT 1 FROM mail WHERE slot=?",slot).toArray().length)return response(503);
    this.db.exec("INSERT OR REPLACE INTO mail VALUES(?,?,?)",slot,data,now+90000);
    if(await this.ctx.storage.getAlarm()===null)await this.ctx.storage.setAlarm(now+90000);
    return response(204);
  }
  async alarm(){
    this.db.exec("DELETE FROM mail WHERE expires<=?",Date.now());
    const next=this.db.exec("SELECT min(expires) AS t FROM mail").one().t;
    if(next!==null)await this.ctx.storage.setAlarm(next);
  }
}
