const $ = id => document.getElementById(id);
$('status').textContent = 'Local JS, CSS and image loaded.';
let count = Number(localStorage.getItem('count') || 0);
$('count').textContent = count;
$('tap').onclick = () => { $('count').textContent = ++count; localStorage.setItem('count', count); };
try {
  const worker = new Worker('./worker.js');
  const timeout = setTimeout(() => { $('worker').textContent = 'Worker: no response'; worker.terminate(); }, 3000);
  worker.onmessage = e => { clearTimeout(timeout); $('worker').textContent = 'Worker: ' + e.data; worker.terminate(); };
  worker.onerror = () => { clearTimeout(timeout); $('worker').textContent = 'Worker: failed'; worker.terminate(); };
  worker.postMessage(21);
} catch(e) { $('worker').textContent = 'Worker: ' + e.message; }
try {
  const result = await WebAssembly.instantiateStreaming(fetch('./add.wasm'));
  $('wasm').textContent = 'WASM: 20 + 22 = ' + result.instance.exports.add(20,22);
} catch(e) { $('wasm').textContent = 'WASM: ' + e.message; }
try {
  await fetch('https://example.com/', {mode:'no-cors'});
  $('network').textContent = 'External network: unexpected response';
} catch(e) { $('network').textContent = 'External network: blocked'; }
