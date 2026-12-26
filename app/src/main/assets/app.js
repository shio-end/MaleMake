'use strict';
const $ = id => document.getElementById(id);
const paths = {
  zoom:'M17 10a7 7 0 1 1-14 0 7 7 0 1 1 14 0M15 15l6 6M7 10h6M10 7v6',
  bell:'M4 17h16l-2-3V9a6 6 0 0 0-12 0v5l-2 3M10 21q2 2 4 0M12 2v1',
  right:'M9 6l6 6-6 6',
  eye:'M3 3l18 18M10 5q7-2 12 7l-2 3M6 6l-4 6q6 10 15 6M9 9a4 4 0 0 0 6 6',
  waves:'M2 6q3-3 7 0t7 0q3-3 6 0M2 12q3-3 7 0t7 0q3-3 6 0M2 18q3-3 7 0t7 0q3-3 6 0',
  gauge:'M3 18a10 10 0 1 1 18 0H3zM12 15l5-7',
  shield:'M12 2l8 3v7q-1 6-8 10-7-4-8-10V5zM8 12l3 3 5-6',
  gear:'M9 3l1-2h4l1 2 2 1 2-.3 2 3.5-1.3 1.6.5 2 2 1v3l-2 1-1 1.8.4 2-3.5 2-1.6-1.3-2 .5-1 2H9l-1-2-2-1-2 .3-2-3.5 1.3-1.6-.5-2L1 12V9l2-1 1-2-.3-1.8L7.2 2 9 3ZM16 12a4 4 0 1 1-8 0 4 4 0 0 1 8 0',
  paste:'M8 5H6Q4 5 4 7v13q0 2 2 2h12q2 0 2-2V7q0-2-2-2h-2M8 3h8v4H8zM8 12h8M8 16h5',
  home:'M3 10l9-8 9 8v11h-6v-7H9v7H3z',
  link:'M10 14l4-4M8 11l-4 4a4 4 0 0 0 6 6l4-4M10 7l4-4a4 4 0 0 1 6 6l-4 4',
  down:'M12 3v12m-5-5 5 5 5-5M3 15v4q0 2 2 2h14q2 0 2-2v-4',
  folder:'M2 5h8l2 3h10v12H2z',
  recent:'M22 12a10 10 0 1 1-20 0 10 10 0 1 1 20 0M12 6v6l4 2',
  x:'M5 5l14 14M5 19L19 5',
  refresh:'M20 10a8 8 0 1 0-1 7M21 4v7h-7',
  play:'M7 4l12 8-12 8z',
  movie:'M3 6h12v12H3zM15 10l6-3v10l-6-3z',
  storage:'M4 6a8 3 0 1 0 16 0 8 3 0 1 0-16 0v12a8 3 0 0 0 16 0V6M4 12a8 3 0 0 0 16 0',
  arrow:'M4 12h16m-7-7 7 7-7 7'
};
function icon(key) {
  const svg=document.createElementNS('http://www.w3.org/2000/svg','svg');
  svg.setAttribute('viewBox','0 0 24 24');
  svg.setAttribute('aria-hidden','true');
  const path=document.createElementNS(svg.namespaceURI,'path');
  path.setAttribute('d',paths[key]);
  svg.append(path);
  return svg;
}
document.querySelectorAll('[data-icon]').forEach(el=>el.prepend(icon(el.dataset.icon)));
const nav=document.querySelectorAll('nav button');
let site=false, clip=null, selected=0, page=0, reading=false, state={}, previous='', hidden=Mobile.hidden();
const bytes=n=>n<=0?'ไม่ทราบขนาด':n>=1073741824?(n/1073741824).toFixed(2)+' GB':
  n>=1048576?(n/1048576).toFixed(1)+' MB':Math.ceil(n/1024)+' KB';
function clock(seconds) {
  let mins=Math.floor(seconds/60);
  return (mins>=60?Math.floor(mins/60)+':':'')+('0'+mins%60).slice(-2)+':'+('0'+seconds%60).slice(-2);
}
function error(message='') {
  $('error').hidden=!message;
  $('error').textContent=message;
}
function controls() {
  const busy=state.phase==='active';
  const hasLink=$('url').value.trim().length>0;
  $('clear').hidden=!hasLink;
  $('sitePanel').hidden=!site || !!clip;
  $('reopen').hidden=!site || !clip || busy;
  $('action').disabled=reading || (busy && !!clip);
  $('action').textContent=reading?'กำลังตรวจสอบลิงก์…':clip?(busy?'กำลังดาวน์โหลด':'ดาวน์โหลด'):
    site?'เปิดเว็บเพื่อยืนยันอายุ':hasLink?'ตรวจสอบลิงก์':'วางลิงก์และตรวจสอบ';
  $('action').prepend(icon(clip?'down':site?'shield':hasLink?'arrow':'down'));
  $('job').hidden=page!==1 || !state.phase;
  $('speed').hidden=!busy;
  $('speed').querySelector('b').textContent=state.speed || 'กำลังวัดความเร็ว';
  if (busy && state.progress===99 && !state.speed) $('speed').hidden=true;
  nav[1].classList.toggle('busy',busy);
  $('message').textContent=state.message||'';
  $('job').classList.toggle('error',state.phase==='error');
  $('cancel').hidden=!busy;
  $('viewFiles').hidden=state.phase!=='done';
  const p=document.querySelector('progress');
  p.hidden=!busy;
  $('percent').textContent=busy && state.progress>=0?state.progress+'%':'';
  if (state.progress>=0) p.value=state.progress;
  else p.removeAttribute('value');
}
function show(index) {
  page=index;
  document.body.classList.toggle('home',page===0);
  nav.forEach((el,i)=>{
    const active=i===(page===4?3:page);
    el.classList.toggle('active',active);
    if(active) el.setAttribute('aria-current','page'); else el.removeAttribute('aria-current');
  });
  $('settingsPanel').hidden=page!==4;
  if (page===4) refreshAlerts();
  $('editor').hidden=page>=2;
  document.body.classList.toggle('workspace',page<2);
  $('files').hidden=page===1||page===4;
  $('player').pause();
  if (!$('files').hidden) {
    $('listTitle').textContent=page===2?'ไฟล์ทั้งหมด':'ดาวน์โหลดล่าสุด';
    $('listTitle').prepend(icon(page===2?'folder':'recent'));
    $('all').hidden=page!==0;
    $('refresh').hidden=page===0;
    $('location').hidden=page===0;
    Mobile.files();
  }
  controls();
  window.scrollTo(0,0);
}
// Keep one player and one form mounted while Android changes the viewport.
function previewVisible(visible) {
  $('visual').hidden=!visible;
  document.body.classList.toggle('preview',visible);
}
function visual() {
  const player=$('player');
  player.pause();
  player.hidden=true;
  player.removeAttribute('src');
  player.load();
  previewVisible(!!clip && !hidden && !!(clip.cover || clip.preview));
  $('cover').hidden=!!clip && (hidden || !clip.cover);
  if (clip && !hidden && clip.cover) $('cover').src=clip.cover; else $('cover').removeAttribute('src');
  $('play').hidden=!clip || !clip.preview || hidden;
  $('duration').hidden=!clip || !clip.duration;
  $('duration').textContent=clip?clock(clip.duration):'';
}
function reset(){
  Mobile.clear();
  site=false;
  clip=null;
  reading=false;
  $('intro').hidden=false;
  $('details').hidden=true;
  error();
  visual();
  controls();
}
function inspect() {
  if (reading) return;
  if (!$('url').value.trim()) { Mobile.paste(); return; }
  error();
  reading=true;
  show(1);
  Mobile.inspect($('url').value);
}
function choose(index) {
  selected=index;
  const q=clip.quality[index];
  Array.from($('choices').children).forEach((b,i)=>{
    b.classList.toggle('chosen',i===selected);
    b.setAttribute('aria-pressed',String(i===selected));
  });
  $('type').textContent=q.ext.toUpperCase()+(q.muted?' · ไม่มีเสียง':'');
  $('size').textContent=(q.estimate && q.size?'≈ ':'')+bytes(q.size);
}
function revealQuality() {
  const choices=$('choices');
  const active=choices.children[selected];
  if (!active || !choices.clientWidth) return;
  const left=active.offsetLeft;
  if (left<choices.scrollLeft || left+active.offsetWidth>choices.scrollLeft+choices.clientWidth) {
    choices.scrollLeft=left-(choices.clientWidth-active.offsetWidth)/2;
  }
}
// Reposition the strip after a resize without jumping the page or refocusing the form.
if ('ResizeObserver' in window) new ResizeObserver(revealQuality).observe($('choices'));
else window.addEventListener('resize',revealQuality);
function details(data) {
  clip=data;
  reading=false;
  $('intro').hidden=true;
  $('details').hidden=false;
  $('title').textContent=clip.title;
  $('host').textContent=clip.host+(!clip.preview && clip.duration ? ' · '+clock(clip.duration) : '');
  $('choices').textContent='';
  let best=0;
  clip.quality.forEach((q,i)=>{
    const b=document.createElement('button');
    b.textContent=q.height===2160?'4K':q.height?q.height+'p':'ต้นฉบับ';
    b.onclick=()=>choose(i);
    $('choices').append(b);
    if(q.height<=1080) best=i;
  });
  visual();
  choose(best);
  controls();
  revealQuality();
}
function files(items) {
  const list=$('list');
  list.textContent='';
  $('empty').hidden=items.length>0;
  list.hidden=items.length===0;
  items.slice(0,page===0?3:items.length).forEach(item=>{
    const row=document.createElement('button');
    row.className='row';
    const label=document.createElement('span'), info=document.createElement('small');
    label.textContent=item.name;
    info.textContent=bytes(item.size)+'  ·  '+new Date(item.date*1000).toLocaleDateString('th-TH');
    label.append(info);
    row.append(icon('movie'),label,icon('play'));
    row.onclick=()=>Mobile.open(item.id);
    const entry=document.createElement('div');
    entry.className='entry';
    const zoom=document.createElement('button');
    zoom.className='magnify';
    zoom.textContent='ขยายซับ';
    zoom.prepend(icon('zoom'));
    zoom.setAttribute('aria-label','ขยายซับในภาพ '+item.name);
    zoom.onclick=()=>Mobile.magnify(item.id);
    entry.append(row,zoom);
    list.append(entry);
  });
}
function poll() {
  const json=Mobile.status();
  if (json===previous) return;
  previous=json;
  state=JSON.parse(json);
  controls();
  if (state.phase==='done' && page!==1 && page!==4) show(page);
}
function receive(event,payload) {
  switch(event) {
    case 'transfer': poll();show(1);break;
    case 'settings': show(4);break;
    case 'update': updateState(payload);break;
    case 'install': installState(payload);break;
    case 'shared':
      $('url').value=payload;
      reset();
      show(1);
      if(payload) inspect(); else error('ไม่พบลิงก์ https:// ในข้อความ');
      break;
    case 'site':
      site=true;
      reading=false;
      $('siteDomain').textContent=payload;
      controls();
      break;
    case 'siteClosed': controls();break;
    case 'error': reading=false; error(payload); controls(); break;
    case 'clip': details(JSON.parse(payload)); break;
    case 'refresh': poll(); if(page!==1 && page!==4) show(page); break;
    case 'files': files(JSON.parse(payload)); break;
    case 'fileError': $('empty').hidden=true; $('list').hidden=false; $('list').textContent=payload; break;
  }
}
$('url').oninput=reset;
$('clear').onclick=()=>{ $('url').value=''; reset(); $('url').focus(); };
$('paste').onclick=()=>Mobile.paste();
$('form').onsubmit=e=>{ e.preventDefault(); $('url').blur(); if(!clip) inspect(); };
$('reopen').onclick=()=>{error();Mobile.openSite();};
$('action').onclick=()=>{
  if(site && !clip) {error();Mobile.openSite();return;}
  if(!clip) { inspect(); return; }
  show(1);
  $('player').pause();
  $('player').hidden=true;
  Mobile.download(selected);
  setTimeout(()=>{poll(); $('job').scrollIntoView({block:'center'});},250);
};
$('cover').onerror=()=>{ $('cover').hidden=true; if(clip&&!clip.preview) previewVisible(false); };
$('play').onclick=()=>{
  const player=$('player');
  player.hidden=false;
  player.src=clip.preview;
  player.play().catch(()=>{
    if(!player.hidden) {player.hidden=true;error('เล่นตัวอย่างไม่ได้ แต่ยังลองดาวน์โหลดได้');}
  });
};
$('cancel').onclick=()=>Mobile.cancel();
$('viewFiles').onclick=()=>show(2);
$('refresh').onclick=()=>Mobile.files();
$('hide').checked=hidden;
$('hide').onchange=()=>{ hidden=$('hide').checked; Mobile.hide(hidden); visual(); };
let version='';
function refreshAlerts() {
  $('alertsSetting').querySelector('span').textContent=Mobile.alerts()?'เปิดอยู่':'ปิดอยู่';
}
function updateState(value) {
  const status={checking:'กำลังตรวจสอบ…',latest:'คุณใช้เวอร์ชันล่าสุดอยู่',offline:'เชื่อมต่อ GitHub ไม่ได้ ลองอีกครั้งภายหลัง'};
  if(value!=='checking') version=status[value]?'':value;
  $('check').disabled=value==='checking';
  $('upgrade').hidden=!version || value==='checking';
  $('upgrade').disabled=false;
  $('upgrade').querySelector('span').textContent='ดาวน์โหลดอัปเดต';
  $('checkState').classList.toggle('warn',value==='offline');
  $('available').hidden=!version;
  $('alerts').classList.toggle('new',!!version);
  $('available').querySelector('span').textContent='อัปเดตเป็น MaleMake '+version;
  $('checkState').textContent=status[value]||'เวอร์ชัน '+version+' พร้อมให้ดาวน์โหลด';
}
function installState(value) {
  const downloading=/^[0-9]+$/.test(value);
  const working=downloading || value==='preparing';
  $('check').disabled=working || value==='permission';
  $('upgrade').disabled=working;
  const messages={
    preparing:'กำลังส่งไฟล์ที่ตรวจสอบแล้วให้ Android…',
    submitted:'ยืนยันอัปเดตในหน้าติดตั้งของ Android หากไม่มีหน้าต่างขึ้น ลองเปิดหน้า GitHub',
    cancelled:'ยังไม่ได้ติดตั้ง แตะติดตั้งอีกครั้งได้โดยใช้ไฟล์เดิม',
    blocked:'Android บล็อกการติดตั้ง ตรวจสอบสิทธิ์ติดตั้งแอปจาก MaleMake หรือนโยบายของอุปกรณ์',
    conflict:'แพ็กเกจขัดแย้งกับแอปในเครื่อง ตรวจสอบว่าใช้ MaleMake รุ่นทางการก่อนติดตั้งทับ',
    incompatible:'รุ่นนี้ต้องใช้ Android 10 ขึ้นไปและระบบ 64 บิต (arm64 หรือ x86_64)',
    busy:'รอให้ดาวน์โหลดวิดีโอเสร็จก่อนอัปเดต',
    permission:'อนุญาตให้ติดตั้งแอปจาก MaleMake แล้วกลับมาที่นี่',
    size:'ขนาดไฟล์ APK ไม่ตรงกับ GitHub ลองดาวน์โหลดใหม่',
    digest:'ไฟล์ APK ไม่ผ่านการตรวจ SHA-256 ลบไฟล์แล้ว กรุณาดาวน์โหลดใหม่',
    archive:'Android อ่านไฟล์ APK ไม่ได้ ลองดาวน์โหลดไฟล์ .apk จาก GitHub',
    package:'ไฟล์นี้ไม่ใช่แพ็กเกจ MaleMake จึงหยุดการติดตั้ง',
    version:'รุ่นในไฟล์ APK ไม่ตรงกับรุ่นที่ประกาศหรือเก่ากว่าแอปนี้ แตะตรวจสอบตอนนี้อีกครั้ง',
    signer:'ลายเซ็นของ APK ต่างจากแอปที่ติดตั้งอยู่ จึงอัปเดตทับไม่ได้ กรุณาตรวจสอบที่มาของแอปเดิมก่อนถอนการติดตั้ง',
    unverified:'Android ตรวจสอบลายเซ็นไม่ได้ จึงหยุดการติดตั้ง',
    storage:'พื้นที่สำหรับดาวน์โหลดหรือติดตั้งไม่พอ ลองเพิ่มพื้นที่ว่างแล้วติดตั้งอีกครั้ง',
    installer:'เปิดตัวติดตั้ง Android ไม่ได้ ลองดาวน์โหลดไฟล์ .apk จาก GitHub',
    error:'ดาวน์โหลดอัปเดตไม่ได้ ตรวจสอบอินเทอร์เน็ตหรือเปิดหน้า GitHub'
  };
  $('checkState').classList.toggle('warn',!working && !['permission','busy','submitted','cancelled'].includes(value));
  $('checkState').textContent=downloading?(value==='100'?'กำลังตรวจสอบไฟล์ APK…':'กำลังดาวน์โหลดอัปเดต '+value+'%'):(messages[value]||messages.error);
  $('upgrade').querySelector('span').textContent=value==='permission'?'เปิดสิทธิ์ติดตั้ง':['cancelled','submitted','installer'].includes(value)?'ติดตั้งอีกครั้ง':'ดาวน์โหลดอัปเดต';
}
$('releases').onclick=()=>Mobile.releases();
$('version').textContent='MaleMake '+Mobile.version()+' · GitHub Releases';
$('auto').checked=Mobile.auto();
$('auto').onchange=()=>Mobile.setAuto($('auto').checked);
$('check').onclick=()=>Mobile.check();
$('upgrade').onclick=()=>Mobile.upgrade();
$('alertsSetting').onclick=()=>Mobile.notifications();
$('parallel').value=String(Mobile.parallel());
$('parallel').onchange=()=>Mobile.setParallel(Number($('parallel').value));
$('motion').checked=Mobile.motion();
function motion() {
  document.body.classList.toggle('still',!$('motion').checked || document.hidden);
}
motion();
document.addEventListener('visibilitychange',motion);
$('motion').onchange=()=>{ Mobile.animate($('motion').checked);motion(); };
$('alerts').onclick=$('available').onclick=()=>{show(4);$('updates').scrollIntoView({block:'center'});};
$('all').onclick=()=>show(2);
nav.forEach((btn,i)=>btn.onclick=()=>show(i===3?4:i));
poll();
show(state.phase==='active'?1:0);
setInterval(poll,600);
