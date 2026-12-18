// CampusEats live-update demo (no frontend needed). Node 22+ and "npm install" in this folder.
//
//   node ws-demo.mjs                         # demo-alice orders; she has 2 connections, demo-bob 1
//   node ws-demo.mjs --user ana --other dan --password secret123
//   node ws-demo.mjs --origin http://evil.example   # shows that another origin is refused
//
// What it does:
//   1. sends a few REST calls and prints which gateway replica answered (X-Gateway-Instance)
//   2. registers (if needed) and logs in two users, by default "demo-alice" and "demo-bob"
//   3. opens WebSocket connections for alice until it has one on each replica (max 10 tries),
//      plus one connection for bob; each sends STOMP CONNECT with the JWT and subscribes
//      to /user/queue/orders
//   4. places an order as alice and prints every live update each connection receives
//   5. prints a summary: alice's connections should all get PREPARING and READY, bob nothing
import WebSocket from 'ws';

const args = Object.fromEntries(process.argv.slice(2).reduce((pairs, arg, i, all) =>
    arg.startsWith('--') ? [...pairs, [arg.slice(2), all[i + 1]]] : pairs, []));
const API = args.api ?? 'http://localhost:8080';
const ORIGIN = args.origin ?? 'http://localhost:3000';
const PASSWORD = args.password ?? 'secret123';
const TIMEOUT_S = Number(args.seconds ?? 30);
const WS_URL = API.replace(/^http/, 'ws') + '/ws';

const log = (...parts) => console.log(new Date().toISOString().slice(11, 23), ...parts);

// ---------- REST ----------

async function call(method, path, body, token) {
    const res = await fetch(API + path, {
        method,
        headers: {
            'Content-Type': 'application/json',
            ...(token ? { Authorization: 'Bearer ' + token } : {}),
        },
        body: body ? JSON.stringify(body) : undefined,
    });
    const text = await res.text();
    return { status: res.status, instance: res.headers.get('x-gateway-instance'), json: text ? JSON.parse(text) : null };
}

async function login(username) {
    const reg = await call('POST', '/api/auth/register', { username, password: PASSWORD });
    if (reg.status !== 201 && reg.status !== 409) throw new Error(`register ${username}: ${reg.status} ${JSON.stringify(reg.json)}`);
    const res = await call('POST', '/api/auth/login', { username, password: PASSWORD });
    if (res.status !== 200) throw new Error(`login ${username}: ${res.status} ${JSON.stringify(res.json)}`);
    log(`logged in as ${username} (answered by gateway ${res.instance})`);
    return res.json.token;
}

// ---------- STOMP over WebSocket ----------

function frame(command, headers = {}, body = '') {
    return command + '\n' + Object.entries(headers).map(([k, v]) => `${k}:${v}`).join('\n') + '\n\n' + body + '\0';
}

function parseFrame(raw) {
    const [head, ...rest] = raw.split('\n\n');
    const [command, ...headerLines] = head.split('\n');
    const headers = Object.fromEntries(headerLines.map(l => [l.slice(0, l.indexOf(':')), l.slice(l.indexOf(':') + 1)]));
    return { command, headers, body: rest.join('\n\n') };
}

/** Opens one connection, sends CONNECT + SUBSCRIBE. Resolves with { ws, instance, messages }. */
function connect(name, token) {
    return new Promise((resolve, reject) => {
        const conn = { name, instance: '?', messages: [] };
        const ws = new WebSocket(WS_URL, { origin: ORIGIN });
        conn.ws = ws;
        ws.on('upgrade', res => { conn.instance = res.headers['x-gateway-instance']; });
        ws.on('unexpected-response', (req, res) =>
            reject(new Error(`handshake refused: HTTP ${res.statusCode} (origin ${ORIGIN})`)));
        ws.on('error', reject);
        ws.on('open', () => ws.send(frame('CONNECT', { 'accept-version': '1.2', host: 'localhost', Authorization: 'Bearer ' + token })));
        ws.on('close', () => log(`[${conn.label ?? name}] connection closed`));
        ws.on('message', data => {
            for (const raw of data.toString().split('\0')) {
                if (!raw.trim()) continue; // heartbeat / end of frame
                const f = parseFrame(raw.replace(/^\n+/, ''));
                if (f.command === 'CONNECTED') {
                    conn.label = `${name}@${conn.instance}`;
                    ws.send(frame('SUBSCRIBE', { id: 'sub-0', destination: '/user/queue/orders' }));
                    resolve(conn);
                } else if (f.command === 'MESSAGE') {
                    const update = JSON.parse(f.body);
                    conn.messages.push(update);
                    log(`[${conn.label}] order ${update.orderId} -> ${update.status} (changedAt ${update.changedAt})`);
                } else if (f.command === 'ERROR') {
                    log(`[${conn.label ?? name}] STOMP ERROR: ${f.headers.message ?? f.body}`);
                    reject(new Error('STOMP ERROR ' + (f.headers.message ?? '')));
                }
            }
        });
    });
}

// ---------- the demo ----------

const sleep = ms => new Promise(r => setTimeout(r, ms));

async function main() {
    log(`API ${API}, WebSocket ${WS_URL}, Origin ${ORIGIN}`);

    // 1. load balancing of REST calls
    const seen = [];
    for (let i = 0; i < 6; i++) seen.push((await call('GET', '/actuator/health')).instance);
    log('6 x GET /actuator/health answered by:', seen.join(', '));

    // 2. two users
    const aliceToken = await login(args.user ?? 'demo-alice');
    const bobToken = await login(args.other ?? 'demo-bob');

    // 3. alice: one connection per replica (if 2 replicas are up); bob: one connection
    const alice = [];
    for (let attempt = 0; attempt < 10 && alice.length < 2; attempt++) {
        const conn = await connect('alice', aliceToken);
        if (alice.some(c => c.instance === conn.instance)) {
            conn.ws.close(); // same replica as an earlier connection: try again
        } else {
            alice.push(conn);
            log(`[${conn.label}] connected and subscribed to /user/queue/orders`);
        }
    }
    if (alice.length < 2) log('only one gateway replica answered: alice has a single connection');
    const bob = await connect('bob', bobToken);
    log(`[${bob.label}] connected and subscribed to /user/queue/orders`);
    await sleep(500); // let the SUBSCRIBE frames reach the broker

    // 4. place an order as alice
    const order = await call('POST', '/api/orders', { items: [{ menuItemId: 1, quantity: 2 }, { menuItemId: 8, quantity: 1 }] }, aliceToken);
    if (order.status !== 201) throw new Error(`place order: ${order.status} ${JSON.stringify(order.json)}`);
    const orderId = order.json.id;
    log(`alice placed order ${orderId} (status ${order.json.status}, total ${order.json.total}) via gateway ${order.instance}`);

    // 5. wait until every alice connection saw READY (or time out)
    const sawReady = c => c.messages.some(m => m.orderId === orderId && m.status === 'READY');
    const deadline = Date.now() + TIMEOUT_S * 1000;
    while (!alice.every(sawReady) && Date.now() < deadline) await sleep(200);
    await sleep(1000); // a wrong extra message would show up here

    console.log('\n---------- summary ----------');
    let ok = true;
    for (const c of alice) {
        const statuses = c.messages.filter(m => m.orderId === orderId).map(m => m.status);
        const pass = statuses.join(',') === 'PREPARING,READY';
        ok &&= pass;
        console.log(`${pass ? 'PASS' : 'FAIL'}  ${c.label} received: ${statuses.join(', ') || 'nothing'}`);
    }
    const bobPass = bob.messages.length === 0;
    ok &&= bobPass;
    console.log(`${bobPass ? 'PASS' : 'FAIL'}  ${bob.label} received: ${bob.messages.map(m => `${m.orderId}:${m.status}`).join(', ') || 'nothing'}`);
    console.log(`replicas used by alice's connections: ${alice.map(c => c.instance).join(', ')}`);

    for (const c of [...alice, bob]) c.ws.close();
    process.exitCode = ok ? 0 : 1;
}

main().catch(e => { console.error('ERROR:', e.message); process.exit(1); });
