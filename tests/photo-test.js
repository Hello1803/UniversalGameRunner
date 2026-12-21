// Simulates the web controls only. Real image decoding and Android UI need device tests.
const fs=require('fs'),vm=require('vm'),assert=require('assert');
const input={},canvas={getContext:()=>ctx,toBlob:fn=>fn(new Blob(['image']))},ctx={drawImage(){drawn++}},line={},buttons=[{},{},{}];
let drawn=0;
const calls=[];
const sandbox={document:{querySelector:k=>({input,canvas,p:line})[k],querySelectorAll:()=>buttons},
 Image:class{width=3200;height=1800;async decode(){}},URL:{createObjectURL:()=>'',revokeObjectURL(){}},
 GameRunnerSDK:{available:true,files:{save:async name=>calls.push(name),share:async name=>calls.push(name)}}};
vm.runInNewContext(fs.readFileSync('examples/photo-check/index.html','utf8').split('<script>')[1].split('</script>')[0],sandbox);
(async()=>{
 input.files=[{name:'a.jpg'},{name:'b.jpg'}];input.onchange();await new Promise(setImmediate);
 assert.equal(canvas.width,1600);assert.equal(canvas.height,900);assert.equal(ctx.filter,'grayscale(1)');
 buttons[0].onclick();await new Promise(setImmediate);assert.equal(drawn,2);assert(line.textContent.includes('b.jpg'));
 buttons[1].onclick();buttons[2].onclick();assert.deepEqual(calls,['grayscale.png','grayscale.png']);
 console.log('PASS: simulated multiple image selection, preview sizing and export buttons');
})().catch(e=>{console.error(e);process.exitCode=1});
