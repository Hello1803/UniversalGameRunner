// Minimal DOM for checking game rules. No Android or rendering assertions.
const fs=require('fs'),vm=require('vm'),assert=require('assert');
const page=fs.readFileSync('examples/pathlight/index.html','utf8');
const el=()=>({children:[],append(x){this.children.push(x)},replaceChildren(){this.children=[]},setAttribute(){}});
const nodes={main:el(),'#score':el(),'#reset':el(),footer:el(),h2:el()};
const document={querySelector:k=>nodes[k],createElement:el,body:{style:{setProperty(){}}}};
const packs={list:async()=>[{id:'lagoon',name:'Lagoon'}],json:async()=>JSON.parse(fs.readFileSync('examples/lagoon/map.json'))};
vm.runInNewContext(page.split('<script>')[1].split('</script>')[0],{document,GameRunnerSDK:{available:true,packs}});
setImmediate(()=>{
 for(const [i,route] of [[0,[1,6,7,8,13,14,19,24]],[1,[1,2,7,12,11,16,21,22,23,24]]]){
  nodes.footer.children[i].onclick();
  nodes.main.children[24].onclick();
  assert.equal(nodes['#score'].textContent,'0 moves');
  route.forEach(j=>{const tile=nodes.main.children[j];assert(!tile.disabled);tile.onclick()});
  assert.equal(nodes['#score'].textContent,'Finished in '+route.length+' moves');
 }
 console.log('PASS: both levels solved using simulated tile clicks');
});
