// Sayfa ve çerçeve içindeki medya adreslerini uygulamaya bildirir.
(function () {
  if (window.__sparkySniff || !window.sparkySniff) return;
  window.__sparkySniff = true;
  var port = window.sparkySniff, seen = new Map();
  var SKIP = /(^|\.)(youtube\.com|youtube-nocookie\.com|googlevideo\.com|youtu\.be)$/i;
  var EXT = /\.(m3u8|mpd|mp4|m4v|webm|mkv|mov|mp3|m4a|aac|ogg|flac)$/i;
  var SEGMENT = /\.(ts|m4s)$/i;
  function send(url, type, verified) {
    try {
      if (!url) return;
      var u = new URL(String(url), document.baseURI);
      if (!/^https?:$/.test(u.protocol) || u.href.length > 4000 || SEGMENT.test(u.pathname)) return;
      if (!type && !EXT.test(u.pathname) && !/\.m3u8/i.test(u.href)) return;
      // Aynı adres yalnızca daha kesin bir bilgiyle yeniden bildirilir.
      var rank = verified ? 3 : type === 'M3U8' || type === 'MPD' ? 2 : 1;
      if ((seen.get(u.href) || 0) >= rank || (!seen.has(u.href) && seen.size > 200)) return;
      seen.set(u.href, rank);
      port.postMessage(JSON.stringify({ u: u.href, t: type || '', v: !!verified }));
    } catch (e) {}
  }
  // Uzantısı olmayan adresler için sunucunun bildirdiği içerik türü.
  function kind(contentType) {
    var c = String(contentType || '').toLowerCase();
    if (c.indexOf('mpegurl') >= 0) return 'M3U8';
    if (c.indexOf('dash+xml') >= 0) return 'MPD';
    return '';
  }
  // Gövdenin başı "#EXTM3U" ise adres ne olursa olsun HLS listesidir.
  function playlist(text) { return /^\uFEFF?\s*#EXTM3U/.test(text); }
  function ascii(bytes) { return String.fromCharCode.apply(null, bytes.subarray(0, 64)).replace(/^\xEF\xBB\xBF/, ''); }
  function found(url) {
    try { if (!SKIP.test(new URL(url).hostname)) send(url, 'M3U8', true); } catch (e) {}
  }
  // Yalnızca sayfanın zaten aldığı yanıta bakılır; ek istek yapılmaz.
  var VAGUE = /^($|text\/|application\/(octet-stream|x-www-form-urlencoded)|binary\/|[^;]*mpegurl)/i;
  function byName(url) { return /\.m3u8/i.test(String(url)); }
  function response(r) {
    var declared = kind(r.headers.get('content-type'));
    var readable = r.ok && !r.bodyUsed && r.body && VAGUE.test(r.headers.get('content-type') || '');
    if (!readable) { send(r.url, declared); return; }
    // Gövde okunabiliyorsa uzantısız adreste sunucunun "mpegurl" sözü tek başına yetmez.
    if (declared !== 'M3U8' || byName(r.url)) send(r.url, declared);
    var reader = r.clone().body.getReader(), start = '';
    function next() {
      return reader.read().then(function (part) {
        if (part.value) start += ascii(part.value);
        if (!part.done && start.length < 10) return next();
        if (playlist(start)) found(r.url);
        else if (!start) send(r.url, declared);
        reader.cancel().catch(function () {});
      });
    }
    next().catch(function () {});
  }
  var realFetch = window.fetch;
  if (realFetch) window.fetch = function () {
    var result = realFetch.apply(this, arguments);
    result.then(function (r) {
      try { response(r); } catch (e) {}
    }, function () {});
    return result;
  };
  if (window.XMLHttpRequest) {
    var realOpen = XMLHttpRequest.prototype.open;
    XMLHttpRequest.prototype.open = function (method, url) {
      send(url);
      if (!this.__sparkyHooked) {
        this.__sparkyHooked = true;
        this.addEventListener('load', function () {
          try {
            if (this.status < 200 || this.status >= 300) return;
            var type = this.responseType, head = '';
            if (type === '' || type === 'text') head = this.responseText.slice(0, 64);
            else if (type === 'arraybuffer' && this.response) head = ascii(new Uint8Array(this.response, 0, Math.min(64, this.response.byteLength)));
            if (playlist(head)) { found(this.responseURL); return; }
            if (this.__sparkyDeclared === 'M3U8' && !head) send(this.responseURL, 'M3U8');
          } catch (e) {}
        });
        this.addEventListener('readystatechange', function () {
          if (this.readyState !== 2) return;
          try {
            var declared = this.__sparkyDeclared = kind(this.getResponseHeader('content-type'));
            var readable = /^(|text|arraybuffer)$/.test(this.responseType);
            if (declared !== 'M3U8' || !readable || byName(this.responseURL)) send(this.responseURL, declared);
          } catch (e) {}
        });
      }
      return realOpen.apply(this, arguments);
    };
  }
  function media(el) {
    if (!el || !/^(VIDEO|AUDIO|SOURCE)$/.test(el.tagName)) return;
    var url = el.currentSrc || el.src;
    var declared = kind(el.getAttribute && el.getAttribute('type'));
    // Oynatıcının kullandığı adres, uzantısı olmasa da medyadır.
    send(url, declared || (EXT.test(String(url).split(/[?#]/)[0]) ? '' : el.tagName === 'AUDIO' ? 'AUDIO' : el.tagName === 'VIDEO' ? 'VIDEO' : ''));
    if (el.querySelectorAll) el.querySelectorAll('source').forEach(media);
  }
  ['loadstart', 'loadedmetadata', 'play', 'playing'].forEach(function (name) {
    document.addEventListener(name, function (e) { media(e.target); }, true);
  });
  try {
    new PerformanceObserver(function (list) { list.getEntries().forEach(function (e) { send(e.name); }); })
      .observe({ type: 'resource', buffered: true });
  } catch (e) {}
  document.addEventListener('DOMContentLoaded', function () { document.querySelectorAll('video,audio').forEach(media); });
})();
