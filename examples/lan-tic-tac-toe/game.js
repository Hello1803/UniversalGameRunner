(() => {
  const bridge = window.GameRunnerLan;
  const $ = id => document.getElementById(id);
  let room = {state:'disconnected', host:false, self:'', players:0};
  let board = Array(9).fill('');
  let turn = 'X', guest = '', winner = '';
  const cells = Array.from({length:9}, (_,i) => {
    const b = document.createElement('button'); b.setAttribute('aria-label','Cell '+(i+1));
    b.onclick = () => send({kind:'move', index:i}); $('board').append(b); return b;
  });
  function send(data) {
    if (bridge && room.state === 'connected') bridge.postMessage(JSON.stringify({op:'send',data}));
  }
  function publish() { send({kind:'state',board,turn,guest,winner}); }
  function render() {
    const me = room.host ? 'X' : room.self === guest && guest ? 'O' : '';
    const active = room.state === 'connected' && !!guest && !winner && turn === me;
    cells.forEach((cell,i)=>{ cell.textContent = board[i] || '·'; cell.disabled = !active || !!board[i]; });
    $('room').textContent = room.state === 'connected' ? (room.host?'Hosting':'Joined')+' · '+room.players+' player(s)' : 'Use the runner’s LAN button to host or join.';
    $('turn').textContent = room.state !== 'connected' ? 'Waiting for room' : !guest ? 'Waiting for player O' : winner ? (winner==='draw'?'Draw':winner+' wins') : (me? 'You: '+me+' · ':'Spectating · ')+turn+"'s turn";
    $('reset').disabled = !room.host || room.state !== 'connected';
  }
  const lines = [[0,1,2],[3,4,5],[6,7,8],[0,3,6],[1,4,7],[2,5,8],[0,4,8],[2,4,6]];
  function onMessage(event) {
    let msg; try { msg=JSON.parse(event.data); } catch {return;}
    if (msg.type==='error') { $('room').textContent=msg.message; return; }
    if (msg.type==='state') {
      const previous=room;
      room=msg;
      if (room.state !== 'connected') { board=Array(9).fill(''); turn='X'; guest=''; winner=''; }
      else if (room.host) {
        if (room.players===1 || previous.state!=='connected') { board=Array(9).fill(''); turn='X'; guest=''; winner=''; }
        publish();
      } else send({kind:'hello'});
      render(); return;
    }
    if (msg.type!=='message' || !msg.data || typeof msg.data!=='object') return;
    const d=msg.data;
    if (room.host) {
      if (d.kind==='hello' && msg.sender!=='host') {
        if (!guest) guest=msg.sender;
        publish();
      }
      if (d.kind==='move' && guest && !winner &&
          msg.sender===(turn==='X'?'host':guest) &&
          Number.isInteger(d.index) && d.index>=0 && d.index<9 && !board[d.index]) {
        board[d.index]=turn;
        if (lines.some(line=>line.every(i=>board[i]===turn))) winner=turn;
        else if (board.every(Boolean)) winner='draw';
        else turn=turn==='X'?'O':'X';
        publish();
      }
    }
    if (!room.host && msg.sender==='host' && d.kind==='state' && Array.isArray(d.board) && d.board.length===9) {
      board=d.board.slice(); turn=d.turn; guest=d.guest; winner=d.winner;
    }
    render();
  }
  $('reset').onclick=()=>{ if (room.host) { board=Array(9).fill(''); turn='X'; winner=''; publish(); render(); } };
  if (bridge) { bridge.onmessage=onMessage; bridge.postMessage(JSON.stringify({op:'ready'})); }
  render();
})();
