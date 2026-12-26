// Invoked by the native check button, never on page load. No clicks or form input.
(() => {
  const visible = node => {
    if (!node || !node.getClientRects().length) return false;
    const rect = node.getBoundingClientRect();
    return rect.width > 0 && rect.height > 0 && getComputedStyle(node).visibility !== 'hidden';
  };
  if (['#age-check', '#age-check-yes', '#av-wrapper'].some(s => visible(document.querySelector(s))))
    return {error:'gate'};
  const video = document.querySelector('video#main_video_player, #main_video_player video, video#main_video_player_html5_api, video[data-testid="video-player"]');
  if (!visible(video) || video.error || video.readyState < 2 || !video.played.length ||
      video.closest('.vjs-ad-playing, .vjs-ad-loading, .vjs-ad-waiting') ||
      !(video.duration > 0 && Number.isFinite(video.duration))) return {error:'play'};
  if (video.mediaKeys) return {error:'protected'};
  const sources = new Set();
  function add(url) {
    if (typeof url === 'string' && url.length <= 4096 &&
        /^https:\/\/vdownload-\d+\.sb-cd\.com\/[^?#]+\.mp4(?:\?|$)/.test(url))
      sources.add(url);
  }
  add(video.currentSrc);
  for (const source of video.querySelectorAll('source[src]')) add(source.src);
  // The primary player may use a blob for playback and expose separate MP4 renditions.
  for (const label of ['144p','240p','320p','360p','480p','540p','720p','1080p','1440p','2160p','4k']) {
    const entry = window.stream_data && window.stream_data[label];
    add(Array.isArray(entry) ? entry[0] : entry);
    add(window['stream_url_' + label]);
  }
  return {
    page:location.href, played:true, blocked:false, protected:false,
    title:((document.querySelector('h1') || {}).textContent || '').trim().slice(0,180),
    duration:Math.round(video.duration), sources:Array.from(sources).slice(0,10)
  };
})()
