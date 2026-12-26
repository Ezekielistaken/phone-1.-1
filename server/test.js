const { spawn } = require('child_process');
const fs = require('fs');
const WebSocket = require('ws');
const wait = (ms) => new Promise((r) => setTimeout(r, ms));

(async () => {
  fs.rmSync('test-data.json', { force: true });
  const srv = spawn('node', ['server.js'], { env: { ...process.env, DEV_AUTH: '1', PORT: '8999', DATA_FILE: 'test-data.json' } });
  await wait(500);
  const client = async (name, id) => {
    const ws = new WebSocket('ws://127.0.0.1:8999'), log = [];
    ws.on('message', (d) => log.push(JSON.parse(d)));
    await wait(200);
    const c = { ws, log, say: async (o) => { ws.send(JSON.stringify(o)); await wait(150); },
      last: (t) => log.filter((m) => m.type === t).pop() };
    await c.say({ type: 'auth', name, id });
    return c;
  };
  const check = (ok, what) => { console.log((ok ? 'PASS ' : 'FAIL ') + what); if (!ok) process.exitCode = 1; };
  const a = await client('Alex', 'aaaa');
  let b = await client('Steve', 'bbbb');
  await a.say({ type: 'friend', name: 'steve' });
  check(b.last('state').incoming.length === 1, 'friend request');
  await b.say({ type: 'respond', id: 'aaaa', accept: true });
  check(a.last('state').friends[0].online, 'accept and online status');
  await a.say({ type: 'send', chat: 'dm:aaaa:bbbb', text: 'hi' });
  check(b.last('msg')?.text === 'hi', 'direct message');
  await a.say({ type: 'group', name: 'Base', members: ['bbbb'] });
  const gid = b.last('state').groups[0]?.id;
  check(!!gid, 'group create');
  b.ws.close(); await wait(200);
  await a.say({ type: 'send', chat: gid, text: 'later' });
  b = await client('Steve', 'bbbb');
  check(b.last('msg')?.text === 'later', 'offline delivery');
  await b.say({ type: 'leave', chat: gid });
  check(a.last('state').groups[0].members.length === 1, 'leave group');
  await b.say({ type: 'block', id: 'aaaa' });
  await a.say({ type: 'send', chat: 'dm:aaaa:bbbb', text: 'x' });
  check(b.last('msg')?.text !== 'x', 'blocked player cannot message');
  a.ws.close(); b.ws.close(); srv.kill(); fs.rmSync('test-data.json', { force: true });
})();
