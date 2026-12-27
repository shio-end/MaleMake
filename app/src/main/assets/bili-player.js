// Called only after the user taps Check quality in the isolated site window.
// The browser handles sign-in. Only the current player's media tracks leave it.
(slot => {
  const page=location.origin+location.pathname;
  const done=result=>{
    if (window[slot]===null && page===location.origin+location.pathname)
      window[slot]=result;
  };
  window[slot]=null;
  const match=location.pathname.match(/^\/(?:[a-z]{2}\/)?(?:play\/\d+\/(\d+)|video\/(\d+))\/?$/i);
  if (!match || !/^https:\/\/(?:(?:www|m)\.)?bilibili\.tv$/.test(location.origin))
    return done({error:'missing'});
  const player=Array.from(document.querySelectorAll('video')).filter(v=>
    v.clientWidth>0 && v.clientHeight>0 && v.readyState>=1 && v.videoHeight>0 &&
    (v.currentTime>0 || !v.paused) && !v.closest('[hidden],[aria-hidden=true]'))
    .sort((a,b)=>b.clientWidth*b.clientHeight-a.clientWidth*a.clientHeight)[0];
  if (!player) return done({error:'play'});
  if (player.mediaKeys) return done({error:'protected'});
  const endpoint=new URL('https://api.bilibili.tv/intl/gateway/web/playurl');
  endpoint.searchParams.set('platform','web');
  endpoint.searchParams.set(match[1]?'ep_id':'aid',match[1]||match[2]);
  // Use an explicit quality only if it was requested by this episode's own
  // player. Do not invent a higher tier or copy authentication parameters.
  const key=match[1]?'ep_id':'aid';
  for (const entry of performance.getEntriesByType('resource').reverse()) {
    if (!entry.name.startsWith(endpoint.origin+endpoint.pathname+'?')) continue;
    const params=new URL(entry.name).searchParams;
    if (params.get(key)!==endpoint.searchParams.get(key)) continue;
    for (const field of ['qn','quality']) {
      const value=params.get(field);
      if (value && /^[0-9]{1,5}$/.test(value)) endpoint.searchParams.set(field,value);
    }
    break;
  }
  const protectedMedia=item=>Boolean(item && (item.has_drm || item.is_drm || item.drm_type>0 ||
    item.drm===true || item.drm_info?.license_url || item.encrypted || item.is_encrypted));
  const safe=item=>item && typeof item.url==='string' && item.url.startsWith('https://') &&
    item.url.length<=8192 && !protectedMedia(item);
  const bitrate=item=>Number(item.bandwidth)||0;
  const track=item=>({url:item.url,width:Number(item.width),height:Number(item.height),
    size:Number(item.size)||0,protected:false});
  const controller=new AbortController();
  const timer=setTimeout(()=>controller.abort(),12000);
  fetch(endpoint,{credentials:'include',redirect:'error',cache:'no-store',signal:controller.signal})
    .then(response=>response.ok ? response.json() : {code:response.status})
    .then(body=>{
      if (body.code===10004001 || String(body.message).includes('版权地区受限')) return done({error:'region'});
      if ([10004004,10004005,10023006,401,403].includes(body.code)) return done({error:'login'});
      const play=body.data?.playurl;
      if (body.code!==0 || !Array.isArray(play?.video)) return done({error:'missing'});
      if (protectedMedia(play) || player.mediaKeys) return done({error:'protected'});
      if (play.is_preview || play.is_trial) return done({error:'preview'});
      const choices=new Map();
      let encrypted=false;
      for (const item of play.video) {
        const v=item.video_resource;
        if (protectedMedia(item) || protectedMedia(item.stream_info) || protectedMedia(v)) {
          encrypted=true;
          continue;
        }
        // The list can also advertise locked tiers with no resource.
        if (!safe(v) || !Number(v.height) || !Number(v.width)) continue;
        const key=Math.min(Number(v.width),Number(v.height));
        if (!choices.has(key) || bitrate(v)>bitrate(choices.get(key))) choices.set(key,v);
      }
      if (!choices.size) return done({error:encrypted?'protected':'missing'});
      const audio=Array.isArray(play.audio_resource)?play.audio_resource:[];
      const bestAudio=audio.filter(safe).sort((a,b)=>bitrate(b)-bitrate(a))[0];
      if (audio.length && !bestAudio) return done({error:audio.some(protectedMedia)?'protected':'missing'});
      const result={page,title:document.title.slice(0,300),played:true,protected:false,
        duration:Number.isFinite(player.duration)?Math.floor(player.duration):0,
        videos:Array.from(choices.values(),track),hasAudio:!!audio.length,
        audio:bestAudio?track(bestAudio):null};
      done(JSON.stringify(result).length<=48000?result:{error:'missing'});
    })
    .catch(()=>done({error:'missing'}))
    .finally(()=>clearTimeout(timer));
})
