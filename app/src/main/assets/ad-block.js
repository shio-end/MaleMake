// Isolated WebView only. No Android bridge, network requests, or access to storage.
(() => {
  if (location.protocol!=='https:' || window.__mmAdFilter) return;
  if (/^\/(?:[a-z]{2}\/)?(?:login|signin|account|passport|over18|verify|captcha)(?:\/|$)/i.test(location.pathname)) return;
  Object.defineProperty(window,'__mmAdFilter',{value:true});
  const gate='form,dialog,[role=dialog],[aria-modal=true],#age-check,#av-wrapper,.age-gate,[data-age-gate],shreddit-age-gate,shreddit-content-gate,.g-recaptcha,.cf-turnstile';
  const banner=[
    'ins.adsbygoogle','[id^="div-gpt-ad-"]','[id^="google_ads_iframe_"]','[data-ad-slot]',
    '[data-advertisement]','.ad-slot','.ad-banner','.ads-banner','.banner-ads','.ad-unit',
    '.ad-wrapper','.ad-box','.ad-container','.adsbox','.advertisement','.ad-overlay','.ads-overlay','.popup-ad','.ad-popup',
    '.popunder','.overlay-ad','.ad-click-overlay','.video-ad-overlay','[data-ad-overlay]',
    'a[rel~="sponsored"]>img','iframe[title="Advertisement" i]'
  ].join(',');
  const skip=[
    '.jw-skip','.vjs-skip-button','.vjs-skip-ad','.vjs-ad-skip-button','.vjs-skip-ads',
    '.ima-skip-button','.ytp-ad-skip-button','.ytp-skip-ad-button','.plyr__ads__skip',
    '.skip-ad','.skip-ads','.ad-skip','.skipAd','#skipAd','#skip-ad','[data-skip-ad]',
    'button[aria-label="Skip ad" i]','button[aria-label="Skip ads" i]','button[aria-label="ข้ามโฆษณา"]'
  ].join(',');
  const player='.jwplayer,.video-js,.html5-video-player,.plyr,#player,#video-player,#video_player,.video-player,.player,[data-video-player]';
  const ready=/^(?:skip(?:\s+ads?)?|ข้าม(?:\s*โฆษณา)?)\s*[»›⏭▶]*$/i;
  const clicked=new WeakSet();
  const roots=new Set([document]);
  function visible(el) {
    if (el.closest('[hidden],[aria-hidden=true],[inert]')) return false;
    const rect=el.getBoundingClientRect(), css=getComputedStyle(el);
    return rect.width>0 && rect.height>0 && rect.bottom>0 && rect.top<innerHeight
      && rect.right>0 && rect.left<innerWidth && css.visibility==='visible' && css.opacity!=='0';
  }
  function skipReady(button,root) {
    const surface=button.closest(player);
    if (!surface || !Array.from(surface.querySelectorAll('video')).some(visible) ||
        button.closest('a,[form],[href],[formaction],[role=link],[download],[data-href],'+gate) ||
        button.querySelector('a,input,form,[href],[role=link]')) return false;
    if (button.matches(':disabled,.disabled,[disabled],[aria-disabled=true],.jw-skip:not(.jw-skippable)') || !visible(button)) return false;
    const text=(button.innerText||'').trim().replace(/\s+/g,' ');
    const label=(button.getAttribute('aria-label')||'').trim();
    if ((!text && !label) || (text && !ready.test(text)) || (label && !ready.test(label))) return false;
    if (getComputedStyle(button).pointerEvents==='none' || button.closest('[data-drm]')) return false;
    const r=button.getBoundingClientRect();
    const hit=root.elementFromPoint(r.left+r.width/2,r.top+r.height/2);
    return hit===button || !!(hit && button.contains(hit));
  }
  function scan() {
    pending=false;
    if (document.hidden) return;
    const gated=Array.from(document.querySelectorAll('input[type=password],dialog[open],[aria-modal=true],#age-check,#av-wrapper,.age-gate,[data-age-gate],shreddit-age-gate,shreddit-content-gate,.cf-turnstile')).some(visible);
    for (const root of roots) {
      if (root.host && !root.host.isConnected) { roots.delete(root); continue; }
      for (const el of root.querySelectorAll(banner)) {
        if (el.closest(gate) || el.matches('video,form,button,input') || el.querySelector('video,form,dialog,input,'+skip)
            || el.style.getPropertyValue('display')==='none') continue;
        el.style.setProperty('display','none','important');
      }
      if (gated) continue;
      for (const button of root.querySelectorAll(skip)) {
        if (!skipReady(button,root)) {
          if (!visible(button) || button.matches(':disabled,[aria-disabled=true]')) clicked.delete(button);
          continue;
        }
        if (clicked.has(button)) continue;
        clicked.add(button);
        button.click();
        return;
      }
      for (const el of root.querySelectorAll('video-player,media-player,jw-player,shreddit-player,shreddit-player-2,[data-video-player]')) {
        if (el.shadowRoot && !roots.has(el.shadowRoot)) observe(el.shadowRoot);
      }
    }
  }
  let pending=false;
  function queue() {
    if (pending) return;
    pending=true;
    setTimeout(scan,120);
  }
  const observer=new MutationObserver(queue);
  function observe(root) {
    roots.add(root);
    observer.observe(root,{subtree:true,childList:true,characterData:true,attributes:true,
      attributeFilter:['class','hidden','disabled','aria-disabled','aria-hidden','aria-label','data-ad-slot']});
    queue();
  }
  observe(document);
  document.addEventListener('visibilitychange',queue);
  document.addEventListener('playing',queue,true);
  document.addEventListener('transitionend',queue,true);
  // Players sometimes enable the skip control by changing inline styles only.
  setInterval(()=>{ if (!document.hidden && document.querySelector(skip)) queue(); },1000);
})();
