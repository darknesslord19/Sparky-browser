// Sayfa ve çerçeve içindeki medya adreslerini uygulamaya bildirir.
(function () {
  if (window.__sparkySniff || !window.sparkySniff) return;
  window.__sparkySniff = true;
  var port = window.sparkySniff, seen = new Set();
  var EXT = /\.(m3u8|mpd|mp4|m4v|webm|mkv|mov|mp3|m4a|aac|ogg|flac)$/i;
  var SEGMENT = /\.(ts|m4s)$/i;
  function send(url, type) {
    try {
      if (!url) return;
      var u = new URL(String(url), document.baseURI);
      if (!/^https?:$/.test(u.protocol) || u.href.length > 4000 || SEGMENT.test(u.pathname)) return;
      if (!type && !EXT.test(u.pathname) && !/\.m3u8/i.test(u.href)) return;
      if (seen.has(u.href) || seen.size > 200) return;
      seen.add(u.href);
      port.postMessage(JSON.stringify({ u: u.href, t: type || '' }));
    } catch (e) {}
  }
  // Uzantısı olmayan adresler için sunucunun bildirdiği içerik türü.
  function kind(contentType) {
    var c = String(contentType || '').toLowerCase();
    if (c.indexOf('mpegurl') >= 0) return 'M3U8';
    if (c.indexOf('dash+xml') >= 0) return 'MPD';
    return '';
  }
  var realFetch = window.fetch;
  if (realFetch) window.fetch = function () {
    var result = realFetch.apply(this, arguments);
    result.then(function (r) { send(r.url, kind(r.headers.get('content-type'))); }, function () {});
    return result;
  };
  if (window.XMLHttpRequest) {
    var realOpen = XMLHttpRequest.prototype.open;
    XMLHttpRequest.prototype.open = function (method, url) {
      send(url);
      if (!this.__sparkyHooked) {
        this.__sparkyHooked = true;
        this.addEventListener('readystatechange', function () {
          if (this.readyState !== 2) return;
          try { send(this.responseURL, kind(this.getResponseHeader('content-type'))); } catch (e) {}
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
