// Reklam gizleme: ayarı ve siteye özel seçicileri uygulamadan ister.
(function () {
  var port = window.sparkyAds;
  if (!port || window.__sparkyAds) return;
  window.__sparkyAds = true;
  var host = location.hostname;
  var base = ['ins.adsbygoogle', '.adsbygoogle', '[id^="div-gpt-ad"]', '[id^="google_ads_iframe"]',
    'iframe[src*="doubleclick.net"]', 'iframe[src*="googlesyndication.com"]', '[id^="taboola-"]',
    '.trc_related_container', '.OUTBRAIN', '[data-ad-slot]', '[data-ad-unit]'];
  var google = /(^|\.)google\.[a-z.]+$/.test(host);
  var youtube = /(^|\.)youtube\.com$/.test(host);
  if (google) base.push('#tads', '#tadsb', '#bottomads', '#tvcap', '[data-text-ad]', '.commercial-unit-mobile-top',
    '.commercial-unit-mobile-bottom', '.commercial-unit-desktop-top', '.cu-container', '.uEierd');
  if (youtube) base.push('ytm-promoted-sparkles-web-renderer', 'ytm-promoted-sparkles-text-search-renderer',
    'ytm-promoted-video-renderer', 'ytm-companion-ad-renderer', 'ytm-companion-slot', 'ytm-ad-slot-renderer',
    'ad-slot-renderer', 'ytd-ad-slot-renderer', 'ytd-promoted-sparkles-web-renderer', 'ytd-banner-promo-renderer',
    '#masthead-ad', '#player-ads', '.ytp-ad-overlay-container');
  function style(list) {
    // Her seçici ayrı kural: biri geçersizse diğerleri çalışmaya devam eder.
    var css = list.map(function (s) { return s + '{display:none!important}'; }).join('\n');
    (function put() {
      var root = document.head || document.documentElement;
      if (!root) return setTimeout(put, 20);
      var e = document.createElement('style');
      e.textContent = css;
      root.appendChild(e);
    })();
  }
  function skipVideoAds() {
    var muted = null;
    setInterval(function () {
      var player = document.querySelector('.html5-video-player');
      var video = player && player.querySelector('video');
      if (!video) return;
      if (player.classList.contains('ad-showing')) {
        if (muted === null) muted = video.muted;
        video.muted = true;
        if (isFinite(video.duration) && video.duration > 0) video.currentTime = video.duration;
        var skip = document.querySelector('.ytp-ad-skip-button, .ytp-ad-skip-button-modern, .ytp-skip-ad-button');
        if (skip) skip.click();
      } else if (muted !== null) {
        video.muted = muted;
        muted = null;
      }
    }, 400);
  }
  port.onmessage = function (event) {
    var config;
    try { config = JSON.parse(event.data); } catch (e) { return; }
    if (!config.on) return;
    style(base.concat(config.hide || []));
    if (youtube) skipVideoAds();
  };
  port.postMessage('hazir');
})();
