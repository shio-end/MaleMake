'use strict';
const $ = id => document.getElementById(id);
const paths = {
  gear:'M9 3l1-2h4l1 2 2 1 2-.3 2 3.5-1.3 1.6.5 2 2 1v3l-2 1-1 1.8.4 2-3.5 2-1.6-1.3-2 .5-1 2H9l-1-2-2-1-2 .3-2-3.5 1.3-1.6-.5-2L1 12V9l2-1 1-2-.3-1.8L7.2 2 9 3ZM16 12a4 4 0 1 1-8 0 4 4 0 0 1 8 0',
  paste:'M8 5H5v17h14V5h-3M8 3h8v4H8z',
  home:'M3 10l9-8 9 8v11h-6v-7H9v7H3z',
  link:'M10 14l4-4M8 11l-4 4a4 4 0 0 0 6 6l4-4M10 7l4-4a4 4 0 0 1 6 6l-4 4',
  down:'M12 3v13m-6-6 6 6 6-6M4 21h16',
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
let clip=null, selected=0, page=0, reading=false, state={}, previous='', hidden=Mobile.hidden();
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
  $('action').disabled=reading || (busy && !!clip);
  $('action').textContent=reading?'กำลังตรวจสอบลิงก์…':clip?(busy?'กำลังดาวน์โหลด':'ดาวน์โหลด'):
    hasLink?'ตรวจสอบลิงก์':'วางลิงก์';
  $('action').prepend(icon(clip?'down':hasLink?'arrow':'paste'));
  $('job').hidden=page!==1 || !state.phase;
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
  nav.forEach((el,i)=>el.classList.toggle('active',i===page));
  $('settingsPanel').hidden=page!==4;
  $('settings').classList.toggle('active',page===4);
  $('editor').hidden=page>=2;
  $('files').hidden=page===1||page===4;
  $('player').pause();
  if (!$('files').hidden) {
    $('listTitle').textContent=page===2?'ไฟล์ทั้งหมด':'ดาวน์โหลดล่าสุด';
    $('location').hidden=page===0;
    Mobile.files();
  }
  controls();
  window.scrollTo(0,0);
}
function visual() {
  const player=$('player');
  player.pause();
  player.hidden=true;
  player.removeAttribute('src');
  player.load();
  $('visual').hidden=!!clip && (hidden || (!clip.cover&&!clip.preview));
  $('hero').hidden=!!clip;
  $('cover').hidden=!!clip && (hidden || !clip.cover);
  $('cover').src=clip && !hidden && clip.cover?clip.cover:'alpine.jpg';
  $('play').hidden=!clip || !clip.preview || hidden;
  $('duration').hidden=!clip || !clip.duration;
  $('duration').textContent=clip?clock(clip.duration):'';
}
function reset(){
  Mobile.clear();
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
  const active=$('choices').children[best];
  $('choices').scrollLeft=active.offsetLeft-$('choices').offsetLeft-35;
}
function files(items) {
  const list=$('list');
  list.textContent='';
  if(page===0 && items.length===0) { $('files').hidden=true; return; }
  if(!items.length) {
    const p=document.createElement('p');
    p.textContent='ยังไม่มีวิดีโอที่บันทึกไว้';
    list.append(p);
  }
  items.slice(0,page===0?3:page===3?10:items.length).forEach(item=>{
    const row=document.createElement('button');
    row.className='row';
    const label=document.createElement('span'), info=document.createElement('small');
    label.textContent=item.name;
    info.textContent=bytes(item.size)+'  ·  '+new Date(item.date*1000).toLocaleDateString('th-TH');
    label.append(info);
    row.append(icon('movie'),label,icon('play'));
    row.onclick=()=>Mobile.open(item.id);
    list.append(row);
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
    case 'shared':
      $('url').value=payload;
      reset();
      show(1);
      if(payload) inspect(); else error('ไม่พบลิงก์ https:// ในข้อความ');
      break;
    case 'error': reading=false; error(payload); controls(); break;
    case 'clip': details(JSON.parse(payload)); break;
    case 'refresh': poll(); if(page!==1 && page!==4) show(page); break;
    case 'files': files(JSON.parse(payload)); break;
    case 'fileError': $('list').textContent=payload; break;
  }
}
$('url').oninput=reset;
$('clear').onclick=()=>{ $('url').value=''; reset(); $('url').focus(); };
$('paste').onclick=()=>Mobile.paste();
$('form').onsubmit=e=>{ e.preventDefault(); $('url').blur(); if(!clip) inspect(); };
$('action').onclick=()=>{
  if(!clip) { inspect(); return; }
  show(1);
  Mobile.download(selected);
  setTimeout(()=>{poll(); $('job').scrollIntoView({block:'center'});},250);
};
$('cover').onerror=()=>{ $('cover').hidden=true; if(clip&&!clip.preview) $('visual').hidden=true; };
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
$('settings').onclick=()=>show(page===4?0:4);
nav.forEach((btn,i)=>btn.onclick=()=>show(i));
poll();
show(state.phase?1:0);
setInterval(poll,600);
