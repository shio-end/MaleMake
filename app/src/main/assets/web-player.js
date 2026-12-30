// Read the visible HTML5 player only after an explicit tap. Do not read
// cookies, form fields, storage, scripts or network requests.
(() => {
  const videos=[], frames=[];
  let adPlaying=false;
  const advert='.vjs-ad-playing,.vjs-ad-loading,.vjs-ad-waiting,.jw-flag-ads,.ad-showing,.ima-ad-container,.video-ads,.ad-overlay,.ads-overlay,.ad-banner,.ads-banner,.banner-ads,.ad-container,.ad-slot,.ad-wrapper,.ad-box,.ad-unit,[data-ad-slot],.midroll,.postroll,[data-ad-playing=true],[data-advertisement]';
  if (document.querySelector('dialog[open],[aria-modal=true],form input[type=password]')) return {error:'missing'};
  const visible=el=>{
    const view=el.ownerDocument.defaultView;
    const style=view.getComputedStyle(el), box=el.getBoundingClientRect();
    return box.width>0 && box.height>0 && box.top<view.innerHeight && box.left<view.innerWidth
      && box.right>0 && box.bottom>0 && style.visibility==='visible' && style.opacity!=='0'
      && !el.closest('[hidden],[inert],[aria-hidden=true],[data-ad],.ad,.ads,.advertisement,.preroll,.preview');
  };
  const visit=(root,depth)=>{
    if (!root || depth>4) return;
    for (const video of root.querySelectorAll('video')) {
      if (video.closest(advert)) {
        if (visible(video)) adPlaying=true;
        continue;
      }
      if (visible(video) && video.readyState>=1 && video.videoHeight>0 && video.currentTime>0
          && video.played.length>0 && !video.ended) videos.push(video);
    }
    for (const frame of root.querySelectorAll('iframe')) {
      if (!visible(frame)) continue;
      if (frame.closest(advert)) { adPlaying=true; continue; }
      if (frame.contentDocument) {
        visit(frame.contentDocument,depth+1);
      } else if (frame===document.activeElement && frame.src && frame.clientWidth>=160 && frame.clientHeight>=90
                 && !frame.closest('[data-drm],.ad-slot,.ad-container,.sponsor,.comments,.related')) {
        // A tap inside a cross-origin player focuses its frame. Only report the
        // published embed URL, without inspecting the other origin's document.
        frames.push(frame.src);
      }
    }
    for (const node of root.querySelectorAll('*')) {
      if (node.shadowRoot && visible(node)) visit(node.shadowRoot,depth+1);
    }
  };
  visit(document,0);
  const playing=videos.filter(video=>!video.paused);
  const choices=playing.length?playing:videos;
  if (!choices.length && adPlaying) return {error:'ad'};
  if (!choices.length && frames.length===1) {
    const frame=new URL(frames[0]);
    if (frame.protocol==='https:' && !frame.port && !frame.username && !frame.password)
      return {page:location.href,frame:frame.href,interacted:true};
  }
  if (!choices.length) return {error:'play'};
  if (choices.length!==1) return {error:'multiple'};
  const video=choices[0];
  if (video.mediaKeys || video.closest('[data-drm]')) return {error:'protected'};
  if (!Number.isFinite(video.duration)) return {error:'live'};
  let url;
  try { url=new URL(video.currentSrc||video.src); } catch { return {error:'missing'}; }
  if (url.protocol!=='https:' || url.username || url.password || url.port) return {error:'missing'};
  return {page:location.href,url:url.href,played:true,protected:false};
})()
