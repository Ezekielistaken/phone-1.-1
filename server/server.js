const fs = require('fs');
const crypto = require('crypto');
const { WebSocketServer } = require('ws');

const DEV = process.env.DEV_AUTH === '1'; // trusts names: local testing only
const PORT = Number(process.env.PORT || 8765);
const HOST = DEV ? '127.0.0.1' : (process.env.HOST || '0.0.0.0');
const FILE = process.env.DATA_FILE || 'data.json';

const db = fs.existsSync(FILE) ? JSON.parse(fs.readFileSync(FILE, 'utf8')) : { users: {}, groups: {} };
const online = new Map(); // uuid -> socket
const save = () => { fs.writeFileSync(FILE + '.tmp', JSON.stringify(db)); fs.renameSync(FILE + '.tmp', FILE); };
const send = (ws, o) => ws.readyState === 1 && ws.send(JSON.stringify(o));
const user = (id) => db.users[id];
const has = (list, id) => list.includes(id);
const drop = (list, id) => { const i = list.indexOf(id); if (i >= 0) list.splice(i, 1); };
const brief = (id) => ({ id, name: user(id).name });

function state(id) {
  const u = user(id);
  return {
    type: 'state', me: id,
    friends: u.friends.map((f) => ({ ...brief(f), online: online.has(f), dnd: !!user(f).dnd })),
    incoming: u.incoming.map(brief),
    blocked: u.blocked.map(brief),
    groups: Object.entries(db.groups).filter(([, g]) => has(g.members, id))
      .map(([gid, g]) => ({ id: gid, name: g.name, members: g.members.map(brief) })),
  };
}
const refresh = (...ids) => new Set(ids).forEach((id) => online.has(id) && send(online.get(id), state(id)));

// Delivered now, or queued (newest 200) until the player comes back.
function deliver(id, msg) {
  if (online.has(id)) return send(online.get(id), msg);
  user(id).queue = [...user(id).queue, msg].slice(-200);
}
const notice = (id, kind, text) => deliver(id, { type: 'notice', kind, text });

function recipients(me, chat) {
  if (chat.startsWith('g:')) {
    const g = db.groups[chat];
    return g && has(g.members, me) ? g.members.filter((m) => m !== me && !has(user(m).blocked, me)) : null;
  }
  const [kind, a, b] = chat.split(':');
  const other = a === me ? b : b === me ? a : null;
  return kind === 'dm' && other && has(user(me).friends, other) ? [other] : null;
}

const handlers = {
  friend(me, m, ws) {
    const want = String(m.name || '').toLowerCase();
    const id = Object.keys(db.users).find((k) => user(k).name.toLowerCase() === want);
    const fail = (text) => send(ws, { type: 'error', text });
    if (!id) return fail('No Phone Mod user with that name');
    if (id === me) return fail('That is you');
    if (has(user(me).friends, id)) return fail('Already friends');
    if (has(user(me).blocked, id)) return fail('Unblock them first');
    if (has(user(me).incoming, id)) return handlers.respond(me, { id, accept: true });
    if (!has(user(id).blocked, me) && !has(user(id).incoming, me)) {
      user(id).incoming.push(me);
      notice(id, 'request', `${user(me).name} sent you a friend request`);
      refresh(id);
    }
    send(ws, { type: 'error', text: 'Request sent' });
  },
  respond(me, m) {
    if (!has(user(me).incoming, m.id)) return;
    drop(user(me).incoming, m.id);
    if (m.accept) {
      drop(user(m.id).incoming, me);
      user(me).friends.push(m.id);
      user(m.id).friends.push(me);
      notice(m.id, 'accepted', `${user(me).name} accepted your request`);
    }
    refresh(me, m.id);
  },
  unfriend(me, m) {
    if (!user(m.id)) return;
    drop(user(me).friends, m.id);
    drop(user(m.id).friends, me);
    refresh(me, m.id);
  },
  block(me, m) {
    if (!user(m.id) || m.id === me || has(user(me).blocked, m.id)) return;
    user(me).blocked.push(m.id);
    drop(user(me).incoming, m.id);
    handlers.unfriend(me, m);
  },
  unblock(me, m) { drop(user(me).blocked, m.id); refresh(me); },
  dnd(me, m) { user(me).dnd = !!m.value; refresh(me, ...user(me).friends); },
  send(me, m, ws) {
    const text = String(m.text || '').trim().slice(0, 500);
    const to = recipients(me, String(m.chat));
    if (!text) return;
    if (!to) return send(ws, { type: 'error', text: 'You cannot message this chat' });
    const msg = { type: 'msg', chat: m.chat, from: me, name: user(me).name, text, ts: Date.now() };
    send(ws, msg);
    to.forEach((id) => deliver(id, msg));
  },
  typing(me, m) {
    (recipients(me, String(m.chat)) || []).forEach((id) =>
      online.has(id) && send(online.get(id), { type: 'typing', chat: m.chat, name: user(me).name }));
  },
  group(me, m) {
    const name = String(m.name || '').trim().slice(0, 24);
    const others = [...new Set(m.members || [])].filter((id) => has(user(me).friends, id)).slice(0, 19);
    if (!name || !others.length) return;
    const gid = 'g:' + crypto.randomUUID();
    db.groups[gid] = { name, members: [me, ...others] };
    others.forEach((id) => notice(id, 'group', `${user(me).name} added you to ${name}`));
    refresh(me, ...others);
  },
  groupAdd(me, m) {
    const g = db.groups[m.chat];
    if (!g || !has(g.members, me) || !has(user(me).friends, m.id) || has(g.members, m.id) || g.members.length >= 20) return;
    g.members.push(m.id);
    notice(m.id, 'group', `${user(me).name} added you to ${g.name}`);
    refresh(...g.members);
  },
  leave(me, m) {
    const g = db.groups[m.chat];
    if (!g || !has(g.members, me)) return;
    drop(g.members, me);
    if (!g.members.length) delete db.groups[m.chat];
    refresh(me, ...g.members);
  },
};

// Mojang confirms the player really owns the account before we trust the UUID.
async function verify(name, nonce, devId) {
  if (DEV) return { id: String(devId).replace(/-/g, ''), name };
  const url = 'https://sessionserver.mojang.com/session/minecraft/hasJoined?' +
    new URLSearchParams({ username: name, serverId: nonce });
  const res = await fetch(url, { signal: AbortSignal.timeout(8000) });
  return res.status === 200 ? res.json() : null;
}

const wss = new WebSocketServer({ host: HOST, port: PORT, maxPayload: 8192 });
wss.on('connection', (ws) => {
  const nonce = crypto.randomBytes(16).toString('hex');
  let me = null, busy = false, count = 0;
  const timer = setInterval(() => { count = 0; }, 5000);
  ws.on('error', () => {});
  ws.on('message', async (raw) => {
    if (++count > 40) return ws.close(1008, 'Too fast');
    try {
      const m = JSON.parse(raw);
      if (!me) {
        if (m.type !== 'auth' || busy || !/^\w{1,16}$/.test(m.name)) return;
        busy = true;
        const p = await verify(m.name, nonce, m.id);
        if (!p || ws.readyState !== 1) return ws.close(1008, 'Login failed');
        me = p.id;
        const u = db.users[me] ||= { friends: [], incoming: [], blocked: [], queue: [] };
        u.name = p.name;
        online.get(me)?.close(4000, 'Logged in elsewhere');
        online.set(me, ws);
        send(ws, { type: 'ready' });
        refresh(me, ...u.friends);
        u.queue.splice(0).forEach((q) => send(ws, q));
      } else if (Object.hasOwn(handlers, m.type)) {
        handlers[m.type](me, m, ws);
      }
      save();
    } catch (e) {
      console.warn('Bad request:', e.message);
    }
  });
  ws.on('close', () => {
    clearInterval(timer);
    if (me && online.get(me) === ws) { online.delete(me); refresh(...user(me).friends); }
  });
  send(ws, { type: 'hello', nonce });
});
console.log(`Phone Mod server on ${HOST}:${PORT}${DEV ? ' (DEV login, local only)' : ''}`);
