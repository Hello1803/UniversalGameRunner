import { increment } from './counter.js';
const status=document.getElementById('status');let count=0;
status.textContent='Local ES module, CSS and sibling image loaded.';
document.getElementById('tap').onclick=()=>{count=increment(count);status.textContent='Taps: '+count;};
