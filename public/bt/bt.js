/* Bluetooth transport: host phone runs the game logic, friends talk to it over RFCOMM. */
(function () {
  var N = window.HDBT || null;              // Java bridge
  var role = 'host', server, local, remote = null, peers = {}, waiting = [];

  function FakeWS() { this.readyState = 0; this.h = {}; }
  FakeWS.prototype.addEventListener = function (t, f) { (this.h[t] = this.h[t] || []).push(f); };
  FakeWS.prototype.removeEventListener = function (t, f) { this.h[t] = (this.h[t] || []).filter(function (x) { return x !== f; }); };
  FakeWS.prototype.fire = function (t, e) {
    if (this['on' + t]) this['on' + t](e || {});
    (this.h[t] || []).slice().forEach(function (f) { f(e || {}); });
  };

  function loadServer() {
    if (server) return server;
    var x = new XMLHttpRequest(); x.open('GET', '/bt/game-host.js', false); x.send();
    var onConn;
    var mods = {
      fs: { readFileSync: function (f) { var r = new XMLHttpRequest(); r.open('GET', f.replace(/^\/?public/, ''), false); r.send(); return r.responseText; } },
      path: { join: function () { return [].slice.call(arguments).filter(Boolean).join('/'); } },
      http: { createServer: function () { return {}; } },
      ws: { WebSocketServer: function () { this.on = function (t, f) { if (t === 'connection') onConn = f; }; } }
    };
    var api = new Function('require', 'module', 'process', '__dirname', x.responseText + '\n;return {rooms: rooms, CFG: CFG};')(
      function (n) { return mods[n]; }, {}, { env: {} }, '');
    api.CFG.MAX_HUMANS = Math.min(api.CFG.MAX_HUMANS, 6);
    api.accept = function (id, out) {
      var h = {}, s = { readyState: 1, on: function (t, f) { h[t] = f; },
        send: out, close: function () { this.readyState = 3; if (h.close) h.close(); },
        msg: function (d) { if (h.message) h.message(d); } };
      onConn(s, { headers: {}, socket: { remoteAddress: id } });
      return s;
    };
    return (server = api);
  }
  function roomList() {
    var s = loadServer(), list = [];
    s.rooms.forEach(function (r) {
      if (!r.sim && r.members.length < s.CFG.MAX_HUMANS) list.push({ code: r.code, hostName: r.host.name, players: r.members.length, max: s.CFG.MAX_HUMANS });
    });
    return list;
  }

  window.WebSocket = function () {
    var w = new FakeWS();
    setTimeout(function () {
      w.readyState = 1;
      if (role === 'client') {
        remote = w;
        w.send = function (d) { N.send('host', d); };
        w.close = function () { N.send('host', '{"__close":1}'); w.readyState = 3; remote = null; };
        N.send('host', '{"__open":1}');
      } else {
        var s = loadServer().accept('local', function (d) { setTimeout(function () { w.fire('message', { data: d }); }, 0); });
        w.send = function (d) { s.msg(d); };
        w.close = function () { w.readyState = 3; s.close(); };
        local = w;
      }
      w.fire('open');
    }, 0);
    return w;
  };

  var realFetch = window.fetch.bind(window);
  window.fetch = function (url, o) {
    if (url !== '/api/rooms') return realFetch(url, o);
    var p = role === 'client'
      ? new Promise(function (res) { waiting.push(res); N.send('host', '{"__rooms":1}'); })
      : Promise.resolve(roomList());
    return p.then(function (l) { return { json: function () { return { ok: true, rooms: l }; } }; });
  };

  function reset() {
    var mp = window.HDMP;
    if (mp && mp.ws) { mp.ws.close(); mp.ws = null; }
  }

  var panel, status;
  window.HDNet = {
    recv: function (id, line) {
      var m = JSON.parse(line);
      if (role === 'client') {
        if (m.__rooms) return waiting.splice(0).forEach(function (f) { f(m.__rooms); });
        if (remote) remote.fire('message', { data: line });
      } else if (m.__open) {
        if (peers[id]) peers[id].close();
        peers[id] = loadServer().accept(id, function (d) { N.send(id, d); });
      } else if (m.__close) { if (peers[id]) peers[id].close(); delete peers[id]; }
      else if (m.__rooms) N.send(id, JSON.stringify({ __rooms: roomList() }));
      else if (peers[id]) peers[id].msg(line);
    },
    event: function (type, id, text) {
      say(text);
      if (type === 'connected') { reset(); role = 'client'; }
      if (type === 'lost') {
        if (role === 'host') { if (peers[id]) peers[id].close(); delete peers[id]; }
        else { role = 'host'; if (remote) { var r = remote; remote = null; r.readyState = 3; r.fire('close'); } }
      }
    }
  };

  function say(t) { if (status) status.textContent = t; }
  function btn(label, fn, box) {
    var b = document.createElement('button'); b.textContent = label;
    b.style.cssText = 'display:block;width:100%;margin:6px 0;padding:11px;border:1px solid #7a2e2e;border-radius:10px;background:#2a1414;color:#ffe9c9;font-weight:700';
    b.onclick = fn; box.appendChild(b); return b;
  }
  addEventListener('DOMContentLoaded', function () {
    if (!N) return;
    var open = btn('📶 Bluetooth', function () { panel.style.display = 'block'; }, document.body);
    open.style.cssText += ';position:fixed;right:8px;top:8px;width:auto;z-index:99998';
    setInterval(function () { var m = window.HDMP; open.style.display = m && (m.inGame || (m.active && m.room)) ? 'none' : 'block'; }, 500);
    panel = document.createElement('div');
    panel.style.cssText = 'display:none;position:fixed;inset:12% 8%;overflow:auto;z-index:99999;background:#140a0af2;color:#ffe9c9;border-radius:16px;padding:16px;font-family:sans-serif';
    document.body.appendChild(panel);
    status = document.createElement('div'); status.textContent = 'Pehle phones ko Bluetooth settings mein pair karo.'; panel.appendChild(status);
    var list = document.createElement('div');
    btn('👑 Host banu (mera room)', function () { reset(); role = 'host'; list.innerHTML = ''; N.host(); }, panel);
    btn('🤝 Friend se judu', function () {
      list.innerHTML = '';
      JSON.parse(N.paired()).forEach(function (d) { btn(d.name, function () { reset(); N.connect(d.mac); }, list); });
      if (!list.children.length) say('Koi paired phone nahi mila. Bluetooth ON karke pair karo.');
    }, panel);
    panel.appendChild(list);
    btn('⚙️ Bluetooth settings', function () { N.settings(); }, panel);
    btn('✖ Band karo', function () { panel.style.display = 'none'; }, panel);
  });
})();
