// Runs only when the user taps Check post on the original Reddit permalink.
// Return one canonical Reddit or RedGIFs media URL. Never inspect form fields, cookies or comments.
(() => {
  const match=location.pathname.match(/\/comments\/([a-z0-9]+)(?:\/|$)/i);
  if (!match) return {error:'missing'};
  const id=match[1].toLowerCase();
  const visible=el=>{
    const box=el.getBoundingClientRect(), style=getComputedStyle(el);
    return box.width>0 && box.height>0 && style.visibility==='visible' && style.opacity!=='0'
      && !el.closest('[hidden],[inert],[aria-hidden=true]');
  };
  const gate='[aria-modal=true],dialog[open],shreddit-age-gate,shreddit-content-gate,form[action*=over18]';
  if (Array.from(document.querySelectorAll(gate)).some(visible)) return {error:'gate'};

  const roots='shreddit-post,.thing.link[data-fullname]';
  const post=Array.from(document.querySelectorAll(roots)).find(el=>
    [el.id,el.getAttribute('post-id'),el.getAttribute('data-fullname')].includes('t3_'+id) ||
    (el.getAttribute('permalink')||'').split('/comments/')[1]?.split('/')[0]===id);
  if (!post || !visible(post) || post.matches('[promoted],.promoted')) return {error:'missing'};
  const found=new Set();
  const add=value=>{
    if (!value) return;
    try {
      const url=new URL(value,location.href);
      if (url.protocol!=='https:' || url.username || url.password || url.port) return;
      if (url.hostname==='v.redd.it') {
        const media=url.pathname.match(/^\/([a-z0-9]{6,32})(?:\/(?:DASHPlaylist\.mpd|HLSPlaylist\.m3u8|DASH_[0-9]+(?:_[0-9]+)?(?:_[KM]|\.mp4)|HLS_[0-9]+(?:_[0-9]+)?(?:_[KM]_v[0-9]+)?\.m3u8))?\/?$/i);
        if (media) found.add('https://v.redd.it/'+media[1]);
        return;
      }
      if (/^(?:www\.)?reddit\.com$/.test(url.hostname)) {
        const media=url.pathname.match(/^\/link\/[a-z0-9]{3,14}\/video\/([a-z0-9]{6,32})\/player\/?$/i);
        if (media && url.pathname.split('/')[2].toLowerCase()===id) found.add('https://v.redd.it/'+media[1]);
        return;
      }
      const slug=url.pathname.match(/^\/(?:ifr|watch)\/([a-z0-9]{3,100})\/?$/i);
      if (slug && /^(www\.)?redgifs\.com$/.test(url.hostname))
        found.add('https://www.redgifs.com/watch/'+slug[1].toLowerCase());
    } catch {}
  };
  // Check only media displayed within the target post. An embedded player can
  // live inside an open shadow root. No access to the third-party frame is needed.
  let blocked=false, playerVisible=false;
  const visit=root=>{
    for (const el of root.querySelectorAll('*')) {
      if (el.matches(roots) || el.closest('shreddit-comment,[slot=comments],shreddit-ad-post,.comment,.promoted,[promoted]')) continue;
      const owner=el.closest(roots);
      if (owner && owner!==post) continue;
      if (el.matches(gate) && visible(el)) blocked=true;
      if (el.matches('iframe[src],shreddit-embed,shreddit-player,shreddit-player-2,video') && visible(el)
          && !el.closest('shreddit-blurred-container,[blurred]')) {
        if (!el.matches('iframe')) playerVisible=true;
        for (const key of ['src','data-src','dash-url','hls-url','fallback-url']) add(el.getAttribute(key));
        if (el.matches('video')) {
          add(el.currentSrc);
          for (const src of el.querySelectorAll('source[src]')) add(src.src);
        }
      }
      if (el.matches('a[slot=outbound-link],a[data-testid=outbound-link],a.title') && visible(el)) add(el.href);
      if (el.shadowRoot && visible(el)) visit(el.shadowRoot);
    }
  };
  visit(post);
  if (post.shadowRoot) visit(post.shadowRoot);
  if (blocked || post.hasAttribute('blurred') || Array.from(post.querySelectorAll('shreddit-blurred-container')).some(visible))
    return {error:'gate'};
  if (!found.size && !playerVisible && post.matches('[nsfw],[spoiler],.over18')) return {error:'gate'};
  for (const attr of ['content-href','data-url','outbound-link']) add(post.getAttribute(attr));
  if (found.size!==1) return {error:'missing'};
  return {page:location.origin+location.pathname,id,url:Array.from(found)[0]};
})()
