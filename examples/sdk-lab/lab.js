(() => {
  const sdk = window.GameRunnerSDK, $ = id => document.getElementById(id);
  let count = 0, busy = false;
  const display = n => {$('counter').textContent=String(n);};
  function message(id,value){$(id).textContent=String(value);}
  async function action(fn){
    if(busy)return; busy=true;
    try{await fn();}catch(e){message('saveStatus',e.message);}finally{busy=false;}
  }
  if(!sdk.available){
    message('availability','Native SDK unavailable. Open this ZIP in Game Runner v0.6 or newer.');
    document.querySelectorAll('button').forEach(b=>b.disabled=true);return;
  }
  message('availability','Native SDK connected');
  async function load(){
    const value=await sdk.load('counter');
    count=value.found && Number.isSafeInteger(value.value)?value.value:0;
    display(count);message('saveStatus',value.found?'Saved value loaded.':'No native save yet.');
  }
  $('increment').onclick=()=>action(async()=>{await sdk.save('counter',count+1);display(++count);message('saveStatus','Saved in the app-private store.');});
  $('load').onclick=()=>action(load);
  $('reset').onclick=()=>action(async()=>{await sdk.remove('counter');count=0;display(count);message('saveStatus','Save removed.');});
  document.querySelectorAll('[data-effect]').forEach(b=>b.onclick=async()=>{
    try{const result=await sdk.haptic(b.dataset.effect);message('hapticStatus',result?'Feedback requested.':'Feedback unavailable or disabled.');}
    catch(e){message('hapticStatus',e.message);}
  });
  sdk.lan.subscribe(event=>{
    if(event.type==='state'){message('roomState',event.state+' · '+event.players+' players');$('ping').disabled=event.state!=='connected';}
    if(event.type==='message' && event.data?.kind==='sdk-ping')message('received','Received test message from '+(event.sender==='host'?'host':'a player')+'.');
    if(event.type==='error')message('received',event.message);
  });
  $('ping').onclick=()=>{if(!sdk.lan.send({kind:'sdk-ping'}))message('received','Not connected.');};
  sdk.capabilities().then(c=>{
    for(const [k,v]of Object.entries({'API version':c.apiVersion,'Runner version':c.runnerVersion,'Android API':c.androidApi,'Screen (dp)':c.screenWidthDp+' × '+c.screenHeightDp,'Native saves':c.nativeSaves?'Available':'Unavailable','LAN':c.lan?'Available':'Unavailable'})){
      const term=document.createElement('dt'),value=document.createElement('dd');term.textContent=k;value.textContent=v;$('caps').append(term,value);
    }
  }).catch(e=>message('availability',e.message));
  action(load);
})();
