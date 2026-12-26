// Runs in every page opened by a TV. Keeps the main video filling the screen,
// applies the TV volume and reports playback state to the mod.
(() => {
  if (window.__clientTv) return;

  const MEDIA_PLAYERS = '#movie_player, .html5-video-player, .video-js, .plyr, .jwplayer, .shaka-video-container, [data-a-target="video-player"]';
  const CSS = `
    html.ctv-fill, html.ctv-fill body { overflow: hidden !important; background: #000 !important; }
    html.ctv-fill body { visibility: hidden !important; }
    html.ctv-fill [data-ctv-path] {
      transform: none !important; filter: none !important; backdrop-filter: none !important;
      perspective: none !important; contain: none !important; container-type: normal !important;
      will-change: auto !important; clip-path: none !important; mask: none !important;
      opacity: 1 !important; overflow: visible !important; content-visibility: visible !important;
    }
    html.ctv-fill [data-ctv-main] {
      visibility: visible !important; display: block !important; position: fixed !important;
      inset: 0 !important; margin: 0 !important; padding: 0 !important; border: 0 !important;
      width: 100vw !important; height: 100vh !important;
      min-width: 0 !important; min-height: 0 !important; max-width: none !important; max-height: none !important;
      transform: none !important; border-radius: 0 !important; z-index: 2147483647 !important; background: #000 !important;
    }
    html.ctv-fill [data-ctv-main] .html5-video-container { width: 100% !important; height: 100% !important; }
    html.ctv-fill [data-ctv-main] video, html.ctv-fill video[data-ctv-main] {
      width: 100% !important; height: 100% !important; left: 0 !important; top: 0 !important;
      max-width: none !important; max-height: none !important; object-fit: contain !important;
    }`;

  let volume = 0;
  let fill = false;
  let main = null;       // element stretched over the page
  let video = null;      // video the remote controls
  let page = location.href;
  let resume = null;
  let fillRequest = null;

  const host = location.hostname;
  const isYouTube = /(^|\.)youtube\.com$/.test(host);
  const onYouTubeVideo = () => /^\/(watch|live|embed|shorts)/.test(location.pathname);

  const area = (v) => { const r = v.getBoundingClientRect(); return r.width * r.height; };

  function findVideo() {
    if (isYouTube && !onYouTubeVideo()) return null;
    const all = [...document.querySelectorAll('video')].filter((v) => v.readyState > 0 || v.currentSrc || v.srcObject);
    if (!all.length) return null;
    if (video && all.includes(video) && main) return video;
    const best = all.reduce((a, b) => (area(b) > area(a) ? b : a));
    // Small videos are previews or adverts inside a page, not what the viewer is watching.
    return isYouTube || area(best) >= innerWidth * innerHeight * 0.15 ? best : null;
  }

  function release() {
    if (!main) return;
    document.documentElement.classList.remove('ctv-fill');
    document.querySelectorAll('[data-ctv-path]').forEach((e) => e.removeAttribute('data-ctv-path'));
    main.removeAttribute('data-ctv-main');
    main = null;
    dispatchEvent(new Event('resize'));
  }

  function stretch(element) {
    if (main === element && document.documentElement.classList.contains('ctv-fill') && element.isConnected) return;
    release();
    main = element;
    main.setAttribute('data-ctv-main', '');
    for (let e = main.parentElement; e && e !== document.body; e = e.parentElement) e.setAttribute('data-ctv-path', '');
    document.documentElement.classList.add('ctv-fill');
    dispatchEvent(new Event('resize'));
  }

  function applyVolume(media) {
    if (Math.abs(media.volume - volume) > 0.004) media.volume = volume;
    if (media === video && media.muted !== (volume === 0)) media.muted = volume === 0;
  }

  function refresh() {
    if (page !== location.href) {
      page = location.href;
      release();
      video = null;
    }
    video = findVideo();
    if (video && resume !== null && video.readyState >= 1 && Number.isFinite(video.duration)) {
      if (resume < video.duration - 5) video.currentTime = resume;
      resume = null;
    }
    if (fill && video) stretch(video.closest(MEDIA_PLAYERS) || video);
    else release();
    document.querySelectorAll('video, audio').forEach(applyVolume);
  }

  const number = (n) => (Number.isFinite(n) ? n : 0);

  window.__clientTv = Object.freeze({
    sync(newVolume, newFill) {
      volume = newVolume;
      fill = newFill;
      refresh();
      const request = fillRequest;
      fillRequest = null;
      return JSON.stringify({
        url: location.href,
        title: document.title,
        video: !!video,
        paused: !video || video.paused,
        time: video ? number(video.currentTime) : 0,
        duration: video ? number(video.duration) : 0,
        fillRequest: request,
      });
    },
    resumeAt(seconds) { resume = seconds; },
    toggle() { if (video) { if (video.paused) video.play().catch(() => {}); else video.pause(); } },
    pause() { document.querySelectorAll('video, audio').forEach((m) => m.pause()); },
    play() { if (video) video.play().catch(() => {}); },
    seekBy(seconds) { if (video) video.currentTime = Math.max(0, Math.min(video.currentTime + seconds, number(video.duration) || 1e9)); },
    seekTo(seconds) { if (video) video.currentTime = seconds; },
  });

  // "Full screen" buttons fill the TV, never the player's monitor.
  const enter = function () { fill = true; fillRequest = true; setTimeout(refresh); return Promise.resolve(); };
  const leave = function () { fill = false; fillRequest = false; setTimeout(refresh); return Promise.resolve(); };
  for (const name of ['requestFullscreen', 'webkitRequestFullscreen', 'webkitRequestFullScreen']) {
    if (name in Element.prototype) Element.prototype[name] = function () { return main ? leave() : enter(); };
  }
  if (window.HTMLVideoElement) {
    for (const name of ['webkitEnterFullscreen', 'webkitEnterFullScreen']) HTMLVideoElement.prototype[name] = enter;
    HTMLVideoElement.prototype.requestPictureInPicture = () => Promise.reject(new DOMException('Not available on a TV', 'NotAllowedError'));
  }

  // One TV is one page: links that would open a window open in place.
  window.open = (url) => { if (url) location.href = url; return null; };
  addEventListener('click', (event) => {
    const link = event.target instanceof Element && event.target.closest('a[target]');
    if (link && link.target !== '_self') link.target = '_self';
  }, true);

  for (const type of ['play', 'loadedmetadata', 'volumechange']) {
    document.addEventListener(type, (event) => { if (event.target instanceof HTMLMediaElement) applyVolume(event.target); }, true);
  }

  // A constructed style sheet is not subject to the page's content security policy.
  const sheet = new CSSStyleSheet();
  sheet.replaceSync(CSS);
  const install = () => { if (!document.adoptedStyleSheets.includes(sheet)) document.adoptedStyleSheets = [...document.adoptedStyleSheets, sheet]; };
  install();
  document.addEventListener('DOMContentLoaded', install);
})();
