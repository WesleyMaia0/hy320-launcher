// Ponte entre o site (iPhone, computador, celular) e o projetor HY320.
//
// - O projetor abre uma conexão permanente (WebSocket) com /r/<CÓDIGO>/projector.
// - O site em /r/<CÓDIGO>/ é o mesmo site do projetor: cada pedido é repassado
//   para ele por essa conexão, e a resposta volta para o navegador.
// - Quem pode controlar continua sendo decidido pelo projetor (código na tela).

import { DurableObject } from "cloudflare:workers";

const ROOM_RE = /^[A-Z2-9]{8}$/;

export default {
  async fetch(request, env) {
    const url = new URL(request.url);
    const parts = url.pathname.split("/").filter(Boolean);

    // /K7P2QX9M  →  /r/K7P2QX9M/ (link curto)
    if (parts.length === 1 && ROOM_RE.test(parts[0].toUpperCase())) {
      return Response.redirect(`${url.origin}/r/${parts[0].toUpperCase()}/`, 302);
    }

    if (parts[0] === "r" && parts[1]) {
      const room = parts[1].toUpperCase();
      if (!ROOM_RE.test(room)) return new Response("Código inválido", { status: 404 });
      // Sem a barra final os links relativos do site quebram.
      if (parts.length === 2 && !url.pathname.endsWith("/")) {
        return Response.redirect(`${url.origin}/r/${room}/`, 301);
      }
      const stub = env.ROOM.get(env.ROOM.idFromName(room));
      return stub.fetch(request);
    }

    return new Response(LANDING, { headers: { "content-type": "text/html; charset=utf-8" } });
  },
};

export class Room extends DurableObject {
  constructor(ctx, env) {
    super(ctx, env);
    this.pending = new Map();
    // "ping" do projetor é respondido sem acordar o objeto (economiza).
    this.ctx.setWebSocketAutoResponse(new WebSocketRequestResponsePair("ping", "pong"));
  }

  async fetch(request) {
    const url = new URL(request.url);
    const parts = url.pathname.split("/").filter(Boolean); // ["r", ROOM, ...]
    const rest = "/" + parts.slice(2).join("/");

    if (rest === "/projector") return this.connectProjector(request, url);

    const sockets = this.ctx.getWebSockets("projector");
    if (!sockets.length) {
      if (rest === "/" || rest === "/index.html") return new Response(OFFLINE, { status: 503, headers: { "content-type": "text/html; charset=utf-8" } });
      return json(503, { ok: false, message: "O projetor está desligado ou sem internet" });
    }

    // Evita que alguém fique pedindo códigos sem parar.
    if (rest === "/api/pair/start") {
      const last = (await this.ctx.storage.get("lastPairStart")) || 0;
      if (Date.now() - last < 15000) return json(429, { ok: false, message: "Espere alguns segundos e peça o código de novo" });
      await this.ctx.storage.put("lastPairStart", Date.now());
    }

    const id = crypto.randomUUID();
    const message = {
      id,
      method: request.method,
      path: rest + url.search,
      token: request.headers.get("x-token") || "",
      body: request.method === "GET" || request.method === "HEAD" ? "" : await request.text(),
    };
    const answer = new Promise((resolve) => {
      this.pending.set(id, resolve);
      setTimeout(() => {
        if (this.pending.delete(id)) resolve(null);
      }, 20000);
    });
    try {
      sockets[sockets.length - 1].send(JSON.stringify(message));
    } catch (e) {
      this.pending.delete(id);
      return json(503, { ok: false, message: "O projetor desconectou. Tente de novo." });
    }
    const r = await answer;
    if (!r) return json(504, { ok: false, message: "O projetor demorou para responder" });

    const body = r.b64 ? Uint8Array.from(atob(r.body || ""), (c) => c.charCodeAt(0)) : r.body || "";
    return new Response(body, {
      status: r.status || 200,
      headers: {
        "content-type": r.type || "application/json; charset=utf-8",
        "cache-control": r.cache ? "max-age=3600" : "no-store",
      },
    });
  }

  async connectProjector(request, url) {
    if (request.headers.get("Upgrade") !== "websocket") return new Response("Esperado WebSocket", { status: 426 });
    const key = url.searchParams.get("key") || "";
    if (key.length < 32) return new Response("Chave inválida", { status: 403 });
    // O primeiro projetor que usa este código fica dono dele; outro aparelho não consegue se passar por ele.
    const keyHash = await sha256(key);
    const saved = await this.ctx.storage.get("keyHash");
    if (saved && saved !== keyHash) return new Response("Este código pertence a outro projetor", { status: 403 });
    if (!saved) await this.ctx.storage.put("keyHash", keyHash);

    for (const old of this.ctx.getWebSockets("projector")) {
      try { old.close(1000, "substituído"); } catch (e) {}
    }
    const pair = new WebSocketPair();
    const [client, server] = Object.values(pair);
    this.ctx.acceptWebSocket(server, ["projector"]);
    return new Response(null, { status: 101, webSocket: client });
  }

  async webSocketMessage(ws, message) {
    if (typeof message !== "string" || message === "ping") return;
    let m;
    try { m = JSON.parse(message); } catch (e) { return; }
    const resolve = this.pending.get(m.id);
    if (resolve) {
      this.pending.delete(m.id);
      resolve(m);
    }
  }

  async webSocketClose(ws, code, reason) {
    try { ws.close(code, reason); } catch (e) {}
  }

  async webSocketError(ws) {
    try { ws.close(1011, "erro"); } catch (e) {}
  }
}

function json(status, obj) {
  return new Response(JSON.stringify(obj), { status, headers: { "content-type": "application/json; charset=utf-8", "cache-control": "no-store" } });
}

async function sha256(text) {
  const digest = await crypto.subtle.digest("SHA-256", new TextEncoder().encode(text));
  return [...new Uint8Array(digest)].map((b) => b.toString(16).padStart(2, "0")).join("");
}

const STYLE = `
  *{box-sizing:border-box} body{margin:0;min-height:100vh;display:flex;align-items:center;justify-content:center;
  font-family:-apple-system,BlinkMacSystemFont,"Segoe UI",Roboto,sans-serif;color:#fff;
  background:linear-gradient(180deg,#2A0B5E 0%,#14062E 45%,#0A0414 100%);padding:24px}
  .card{width:100%;max-width:420px;background:rgba(34,16,71,.85);border:1px solid rgba(155,77,255,.35);border-radius:26px;padding:28px;text-align:center}
  h1{margin:0 0 6px;font-size:26px} p{color:rgba(255,255,255,.75);line-height:1.45}
  input{width:100%;font-size:26px;letter-spacing:.25em;text-align:center;text-transform:uppercase;color:#fff;background:#2E1463;
  border:2px solid rgba(155,77,255,.5);border-radius:18px;padding:14px;outline:none;margin-top:8px}
  input:focus{border-color:#B26BFF} button{width:100%;margin-top:12px;font-size:17px;font-weight:700;color:#fff;border:0;border-radius:18px;padding:15px;
  background:linear-gradient(90deg,#9B4DFF,#3D6BFF);cursor:pointer} .orb{width:64px;height:64px;border-radius:50%;margin:0 auto 14px;
  background:radial-gradient(circle at 35% 30%,#fff 0,#B26BFF 35%,#3D6BFF 100%);box-shadow:0 0 30px #9B4DFF}`;

const LANDING = `<!DOCTYPE html><html lang="pt-BR"><head><meta charset="utf-8">
<meta name="viewport" content="width=device-width,initial-scale=1"><meta name="theme-color" content="#2A0B5E">
<title>HY320 Controle</title><style>${STYLE}</style></head><body><div class="card">
<div class="orb"></div><h1>HY320 Controle</h1>
<p>Digite o código do projetor. Ele aparece na tela inicial do projetor, ao lado da versão.</p>
<input id="c" maxlength="8" autocomplete="off" autocapitalize="characters" placeholder="ABCD2345">
<button id="go">Entrar</button><p id="m"></p></div>
<script>
const saved = localStorage.getItem('hy320.room');
if (saved && !location.hash) location.replace('/r/' + saved + '/');
const go = () => {
  const c = document.getElementById('c').value.trim().toUpperCase().replace(/[^A-Z0-9]/g, '');
  if (!/^[A-Z2-9]{8}$/.test(c)) { document.getElementById('m').textContent = 'O código tem 8 letras e números.'; return; }
  localStorage.setItem('hy320.room', c);
  location.href = '/r/' + c + '/';
};
document.getElementById('go').onclick = go;
document.getElementById('c').addEventListener('keydown', (e) => { if (e.key === 'Enter') go(); });
</script></body></html>`;

const OFFLINE = `<!DOCTYPE html><html lang="pt-BR"><head><meta charset="utf-8">
<meta name="viewport" content="width=device-width,initial-scale=1"><meta name="theme-color" content="#2A0B5E">
<title>HY320 Controle</title><style>${STYLE}</style></head><body><div class="card">
<div class="orb" style="filter:grayscale(1)"></div><h1>Projetor desligado</h1>
<p>O projetor não está conectado agora. Ligue o projetor (com internet) e abra a HY320 Home.</p>
<button onclick="location.reload()">Tentar de novo</button>
<p><a href="/#trocar" style="color:#B26BFF" onclick="localStorage.removeItem('hy320.room')">Usar outro código</a></p>
</div><script>setTimeout(() => location.reload(), 15000)</script></body></html>`;
