// Gemeinsame Helfer für beide Oberflächen
const $=s=>document.querySelector(s), $$=s=>[...document.querySelectorAll(s)];
const esc=s=>String(s??'').replace(/[&<>"']/g,c=>({'&':'&amp;','<':'&lt;','>':'&gt;','"':'&quot;',"'":'&#39;'}[c]));
/** Kurze Meldung. Fehler (toastErr) bleiben stehen, bis man sie schließt, und lassen sich kopieren. */
function toast(t,err){let e=$('#toast');if(e&&!e.querySelector('.tmsg')){e.remove();e=null}
  if(!e){e=document.createElement('div');e.id='toast';e.className='toast';e.setAttribute('role','status');
    e.innerHTML='<div class="tmsg"></div><div class="tact"><button type="button" data-tcopy>Kopieren</button><button type="button" data-tx aria-label="Schließen">✕</button></div>';document.body.append(e);
    e.onclick=async ev=>{if(ev.target.closest('[data-tx]')){e.hidden=true;return}
      if(ev.target.closest('[data-tcopy]')){const txt=e.querySelector('.tmsg').textContent;
        try{await navigator.clipboard.writeText(txt)}catch(_){const r=document.createRange();r.selectNodeContents(e.querySelector('.tmsg'));getSelection().removeAllRanges();getSelection().addRange(r);document.execCommand('copy')}
        ev.target.textContent='Kopiert';setTimeout(()=>ev.target.textContent='Kopieren',1500)}};
    e.onmouseenter=()=>clearTimeout(toast.h);e.onmouseleave=()=>{if(!e.classList.contains('err'))toast.h=setTimeout(()=>e.hidden=true,2500)}}
  e.querySelector('.tmsg').textContent=t;e.classList.toggle('err',!!err);e.hidden=false;clearTimeout(toast.h);
  if(!err)toast.h=setTimeout(()=>e.hidden=true,Math.max(3200,t.length*60))}
function toastErr(t){toast(t,true)}
async function api(path,opt={}){
  const r=await fetch(path,{headers:{'Content-Type':'application/json'},credentials:'same-origin',...opt,body:opt.body&&typeof opt.body!=='string'?JSON.stringify(opt.body):opt.body});
  const ct=r.headers.get('content-type')||'';const data=ct.includes('json')?await r.json():await r.text();
  if(!r.ok){if(r.status===401)dispatchEvent(new Event('hh401'));const msg=(data&&data.error)||(data&&data.title)||(typeof data==='string'&&data)||('Fehler '+r.status);const e=new Error(msg);e.status=r.status;throw e}
  return data;
}
const mmss=s=>!isFinite(s)?'--:--':String(Math.floor(s/60)).padStart(2,'0')+':'+String(Math.floor(s%60)).padStart(2,'0');
/** Geführte Waffen mit Kampftechnik: grün = erlernt, rot = nicht erlernt (nur ersatzweise und erschwert, laut Regelwerk) */
function waffenBox(h){const w=h.waffen||[],r=h.ruestung||[];if(!w.length&&!r.length)return'';
  return `<details open class="sec"><summary><b>Waffen, Rüstung und Voraussetzungen</b> <span class="mut small">${w.length+r.length}</span></summary><ul class="waffen">${r.length?`<li class="${h.ruestungOk?'ja':'nein'}"><b>Rüstung:</b> ${r.map(esc).join(', ')}<div class="${h.ruestungOk?'small mut':'fehlt'}">${esc(h.ruestungInfo||'')}</div></li>`:''}${w.map(x=>`<li class="${x.fehlt||x.links_fehlt||(x.probleme&&x.probleme.length)?'nein':'ja'}"><b>${esc(x.eigen||x.waffe)}</b>${x.eigen?` <span class="small mut">(wie ${esc(x.waffe)})</span>`:''} · ${esc(x.talent)}${x.taw!=null?` (TaW ${x.taw})`:''}
    ${x.fehlt?`<div class="fehlt">${esc(x.fehlt)}</div>`:''}${x.links_fehlt?`<div class="fehlt">${esc(x.links_fehlt)}</div>`:''}
    ${(x.probleme||[]).map(p=>`<div class="fehlt">✘ ${esc(p)}</div>`).join('')}${(x.hinweise||[]).map(p=>`<div class="ok small">✔ ${esc(p)}</div>`).join('')}
    ${x.besonderheiten?`<div class="small mut">Besonderheiten laut ${esc(x.arsenal||'Arsenal')}: ${esc(x.waffenmeister?x.besonderheiten.slice(0,x.besonderheiten.indexOf(x.waffenmeister.split(' (gilt nur')[0])).trim()||'–':x.besonderheiten)}</div>`:''}${x.waffenmeister?`<div class="small mut">Waffenmeister: ${esc(x.waffenmeister)}</div>`:''}${x.ersatz?`<div class="small mut">Ersatzweise verwendbar: ${esc(x.ersatz)}${x.quelle?' · '+esc(x.quelle):''}</div>`:''}</li>`).join('')}</ul></details>`}
/** Gesamt-AP lesbar, z. B. „5.000 AP“ */
const fmtAp=ap=>ap!=null&&ap!==''?Number(ap).toLocaleString('de-AT')+' AP':'– AP';
const ICON=k=>`/common/icons/${k}.png`;

/** Hört den Soundboard-Stream wie Internetradio (Meister-Tab mit Ton und Spieler).
 *  Der Server schickt je Kanal einen Live-Datenstrom ab der aktuellen Stelle; der Browser spult nie selbst.
 *  Neu verbunden wird nur, wenn der Meister Titel wechselt, startet, anhält oder spult (anchor) oder die Verbindung abreißt. */
const SILENT='data:audio/wav;base64,UklGRkQDAABXQVZFZm10IBAAAAABAAEAQB8AAEAfAAABAAgAZGF0YSADAACAgICAgICAgICAgICAgICAgICAgICAgICAgICAgICAgICAgICAgICAgICAgICAgICAgICAgICAgICAgICAgICAgICAgICAgICAgICAgICAgICAgICAgICAgICAgICAgICAgICAgICAgICAgICAgICAgICAgICAgICAgICAgICAgICAgICAgICAgICAgICAgICAgICAgICAgICAgICAgICAgICAgICAgICAgICAgICAgICAgICAgICAgICAgICAgICAgICAgICAgICAgICAgICAgICAgICAgICAgICAgICAgICAgICAgICAgICAgICAgICAgICAgICAgICAgICAgICAgICAgICAgICAgICAgICAgICAgICAgICAgICAgICAgICAgICAgICAgICAgICAgICAgICAgICAgICAgICAgICAgICAgICAgICAgICAgICAgICAgICAgICAgICAgICAgICAgICAgICAgICAgICAgICAgICAgICAgICAgICAgICAgICAgICAgICAgICAgICAgICAgICAgICAgICAgICAgICAgICAgICAgICAgICAgICAgICAgICAgICAgICAgICAgICAgICAgICAgICAgICAgICAgICAgICAgICAgICAgICAgICAgICAgICAgICAgICAgICAgICAgICAgICAgICAgICAgICAgICAgICAgICAgICAgICAgICAgICAgICAgICAgICAgICAgICAgICAgICAgICAgICAgICAgICAgICAgICAgICAgICAgICAgICAgICAgICAgICAgICAgICAgICAgICAgICAgICAgICAgICAgICAgICAgICAgICAgICAgICAgICAgICAgICAgICAgICAgICAgICAgICAgICAgICAgICAgICAgICAgICAgICAgICAgICAgICAgICAgICAgICAgICAgICAgICAgICAgICAgICAgICAgICAgICAgICAgICAgICAgICAgICAgICAgICAgICAgICAgICAgICAgICAgICAgICAgICAgICAgICAgICAgICAgICAgICAgICAgICAgICAgA==';
class Player{
  constructor(){this.a={music:new Audio(),bg:new Audio()};this.gen={music:0,bg:0};this.master=1;this.enabled=false;this.skew=0;this.state=null;this.n=0;this.retry={};
    for(const k in this.a){const el=this.a[k];el.preload='none';
      // Stream abgerissen (Netz, Proxy, Server-Neustart): nach kurzer Pause live neu verbinden
      const lost=()=>{if(!el.dataset.want)return;el.dataset.want='';clearTimeout(this.retry[k]);this.retry[k]=setTimeout(()=>this.state&&this.apply(this.state),1500)};
      el.addEventListener('ended',lost);el.addEventListener('error',lost);
      ['waiting','playing','pause','loadstart','canplay'].forEach(ev=>el.addEventListener(ev,()=>this.onStatus&&this.onStatus(k)))}}
  url(f){if(f.startsWith('@'))return '/common/'+f.slice(1)+'.wav'; // eingebaute Geräusche, z. B. @wuerfel
    const [p,q]=f.split('?');return '/audio/'+p.split('/').map(encodeURIComponent).join('/')+(q?'?'+q:'')}
  /** Position laut Server, auf jetzt hochgerechnet */
  pos(k){const c=this.state&&this.state.ch[k];if(!c)return 0;return c.playing?c.pos+(Date.now()+this.skew-this.state.serverNow)/1000:c.pos}
  /** Uhrabgleich mit dem Server. Verspätete Nachrichten (Proxy puffert) lassen den Server-Zeitpunkt älter wirken;
   *  darum zählt die größte Differenz der letzten Minuten, nicht die letzte. Sonst springt der Titel zurück. */
  clock(serverNow){if(!serverNow)return;const s=serverNow-Date.now(),now=Date.now();
    this.samples=(this.samples||[]).filter(x=>now-x.t<300000);this.samples.push({t:now,s});this.skew=Math.max(...this.samples.map(x=>x.s))}
  apply(st){this.state=st;this.clock(st.serverNow);this.preloadFx(st.fxFiles);
    for(const k in this.a){const c=st.ch[k],el=this.a[k];
      el.volume=Math.max(0,Math.min(1,c.volume/100*this.master));
      if(!this.enabled||!c.file||!c.playing){this.drop(k);continue}
      const want='/stream/'+k+'?a='+encodeURIComponent(c.anchor);
      if(el.dataset.want!==want){el.dataset.want=want;el.src=want+'&n='+(++this.n);el.play().catch(()=>{})}
      else if(el.paused)el.play().catch(()=>{})}}
  /** Stream eines Kanals trennen (still und keine Daten mehr) */
  drop(k){const el=this.a[k];clearTimeout(this.retry[k]);if(!el.dataset.want&&!el.getAttribute('src'))return;el.dataset.want='';el.pause();el.removeAttribute('src');el.load()}
  /** alles aus (Spieler schaltet den Ton ab); beim Einschalten ist man wieder live */
  stop(){for(const k in this.a)this.drop(k)}
  /** sofort lokal anhalten (ohne auf den Server zu warten) */
  pauseNow(k){this.drop(k)}
  setVolumeNow(k,v){this.a[k].volume=Math.max(0,Math.min(1,v/100*this.master))}
  setMaster(v){this.master=v;if(this.state)for(const k in this.a)this.a[k].volume=Math.max(0,Math.min(1,this.state.ch[k].volume/100*v))}
  /** Ton einmal beim Klick freischalten (Browser spielen sonst nur, was direkt ein Klick auslöst) und alle Effekte vorladen */
  unlock(){if(this.unlocked)return;this.unlocked=true;
    for(const k in this.a){const el=this.a[k];if(!el.getAttribute('src')){el.src=SILENT;el.play().then(()=>{if(!el.dataset.want){el.pause();el.removeAttribute('src')}}).catch(()=>{})}}
    this.preloadFx(this.state&&this.state.fxFiles)}
  /** Effekt-Dateien vorab laden und (stumm) einmal anspielen: dann klingt ein Effekt sofort, ohne Nachladen über das Netz */
  preloadFx(files){if(!files||!this.unlocked)return;this.fxEl=this.fxEl||{};
    for(const f of files){if(this.fxEl[f])continue;const a=new Audio(this.url(f));a.preload='auto';this.fxEl[f]=a;
      a.muted=true;a.play().then(()=>{a.pause();a.currentTime=0;a.muted=false}).catch(()=>{a.muted=false})}}
  /** Effekt abspielen; id = Nummer vom Server, jede Nummer klingt genau einmal (sie kommt per Klick-Antwort UND per Abfrage) */
  fx(file,id){if(!this.enabled)return;this.fxSeen=this.fxSeen||new Set();if(id!=null){if(this.fxSeen.has(id))return;this.fxSeen.add(id)}
    this.fxEl=this.fxEl||{};let a=this.fxEl[file];
    if(!a||!a.paused&&a.currentTime>0){a=new Audio(this.url(file));if(!this.fxEl[file])this.fxEl[file]=a} // läuft schon: zweite Kopie überlagert
    a.onerror=()=>this.onFxError&&this.onFxError(file,a.error?('Code '+a.error.code+(a.error.message?': '+a.error.message:'')):'unbekannt');
    a.volume=Math.max(0,Math.min(1,this.master*((this.state?.fxVolume??80)/100)));a.muted=false;try{a.currentTime=0}catch(_){}
    a.play().catch(e=>this.onFxError&&this.onFxError(file,e.name==='NotAllowedError'?'Der Browser blockiert Ton, bis du einmal auf die Seite klickst.':e.name+': '+e.message))}
}

/** Abstimmungs-Übersicht: Zeilen = Termine, Spalten = Personen. mine = eigene Konto-ID (Spieler), sonst null. */
const SYM={ja:'✓',vielleicht:'?',nein:'✗'};
function pollMatrix(p,mine,draftAns,meinName='Du'){
  const vote=(o,a)=>p.votes.find(v=>String(v.option)===String(o)&&String(v.account)===String(a));
  const others=p.voters.filter(v=>String(v.id)!==String(mine));
  return `<div class="tw"><table><thead><tr><th>Termin</th>${mine!=null?`<th>${esc(meinName)}</th>`:''}${others.map(v=>`<th>${esc(v.name)}</th>`).join('')}<th>Summe</th></tr></thead><tbody>${p.options.map(o=>{
    const all=p.voters.map(v=>vote(o.id,v.id)).filter(Boolean),ja=all.filter(v=>v.answer==='ja').length,vi=all.filter(v=>v.answer==='vielleicht').length;
    const cur=draftAns&&draftAns[o.id]||(vote(o.id,mine)||{}).answer;
    return `<tr><td><b>${esc(o.label)}</b></td>${mine!=null?`<td><span class="ans" data-opt="${o.id}">${['ja','vielleicht','nein'].map(a=>`<button class="${a}" data-a="${a}" aria-pressed="${cur===a}">${{ja:'kann',vielleicht:'vielleicht',nein:'kann nicht'}[a]}</button>`).join('')}</span></td>`:''}
      ${others.map(v=>{const x=vote(o.id,v.id);return `<td class="${x?'v-'+x.answer:'mut'}" title="${x?esc(x.answer):'noch offen'}">${x?SYM[x.answer]:'·'}</td>`}).join('')}
      <td class="mono small">${ja} ✓ · ${vi} ?</td></tr>`}).join('')}</tbody></table></div>`}
function fmtTermin(v){try{const d=new Date(v);if(isNaN(d))return v;return d.toLocaleString('de-AT',{weekday:'short',day:'2-digit',month:'2-digit',year:'numeric',hour:'2-digit',minute:'2-digit'})}catch(e){return v}}

/** Impressum als Dialog (Text vom Server, Meister pflegt ihn in der Konfiguration) */
async function showImpressum(){let d=document.getElementById('imprDlg');
  if(!d){d=document.createElement('dialog');d.id='imprDlg';d.className='sheetdlg';d.style.maxWidth='720px';
    d.innerHTML='<div class="spread"><h2>Impressum</h2><button class="btn sm" type="button" data-x>Schließen</button></div><div class="impr" id="imprTxt">…</div>';
    document.body.append(d);d.addEventListener('click',e=>{if(e.target===d||e.target.closest('[data-x]'))d.close()})}
  d.showModal();try{const r=await fetch('/api/public').then(r=>r.json());d.querySelector('#imprTxt').textContent=r.impressum}catch(e){d.querySelector('#imprTxt').textContent='Impressum nicht erreichbar.'}}

/** Formatierter Backgroundstory-Editor (gleich wie bei der Heldenerstellung). save(html) wird beim Klick auf Speichern gerufen. */
function bgEditor(root,html,save,label='Backgroundstory'){
  root.innerHTML=`<div class="tb">
    <button type="button" data-cmd="bold" title="Fett"><b>F</b></button><button type="button" data-cmd="italic" title="Kursiv"><i>K</i></button><button type="button" data-cmd="underline" title="Unterstrichen"><u>U</u></button>
    <button type="button" data-cmd="formatBlock" data-v="h1" title="Überschrift 1 (groß)">Ü1</button><button type="button" data-cmd="formatBlock" data-v="h2" title="Überschrift 2">Ü2</button><button type="button" data-cmd="formatBlock" data-v="h3" title="Überschrift 3 (klein)">Ü3</button><button type="button" data-cmd="formatBlock" data-v="p" title="Absatz">¶</button>
    <button type="button" data-cmd="insertUnorderedList" title="Liste">• Liste</button><button type="button" data-cmd="insertOrderedList" title="Nummeriert">1. Liste</button>
    <button type="button" data-cmd="formatBlock" data-v="blockquote" title="Zitat">„Zitat“</button><button type="button" data-cmd="removeFormat" title="Formatierung entfernen">⌫ Format</button></div>
    <div class="ed" contenteditable="true" data-ph="${label==='Zusatzinfos'?'Z. B. Prinzipientreue, Geiz, Eitelkeit genauer beschrieben, Eigenheiten, Wünsche an den Meister …':'Woher kommt der Held? Was treibt ihn an? Familie, Feinde, Geheimnisse…'}"></div>
    <div class="row" style="margin-top:8px"><button type="button" class="btn sm pri" data-bgsave>${label} speichern</button><span class="small mut" data-bgst></span></div>`;
  const ed=root.querySelector('.ed'),tb=root.querySelector('.tb');ed.innerHTML=html||'';
  ed.oninput=()=>root.querySelector('[data-bgst]').textContent='nicht gespeichert';
  tb.onmousedown=e=>e.preventDefault();
  tb.onclick=e=>{const c=e.target.closest('[data-cmd]');if(!c)return;document.execCommand(c.dataset.cmd,false,c.dataset.v?`<${c.dataset.v}>`:null);ed.oninput()};
  root.querySelector('[data-bgsave]').onclick=async()=>{try{await save(ed.innerHTML);root.querySelector('[data-bgst]').textContent='gespeichert';toast(label+' gespeichert')}catch(x){toastErr(x.message)}};
}
/** PDF-Knopf mit Haken „Backgroundstory anhängen“. base = .../{file} */
/** PDF mit drei frei kombinierbaren Teilen: Heldenbogen, Backgroundstory & Zusatzinfos, Regelzusammenfassung */
function pdfLink(base,id,mailTo){const cb=(sfx,txt,tip)=>`<label class="small" style="display:inline-flex;gap:4px;align-items:center"${tip?` title="${tip}"`:''}><input type="checkbox" id="${id}${sfx}" checked> ${txt}</label>`;
  return `<span class="row" style="gap:8px;flex-wrap:wrap"><a class="btn sm" data-pdf="${base}" data-pdfbg="${id}" href="${base}/pdf">PDF</a>
  ${cb('b','Heldenbogen')}${cb('','Backgroundstory &amp; Zusatzinfos')}${cb('r','Regelzusammenfassung','Was die eigenen Vor- und Nachteile, Sonderfertigkeiten, Manöver, Talente, Liturgien, Zauber und Begleiter laut Regelwerk bewirken')}
  ${mailTo?`<button type="button" class="btn sm" data-pdfmail="${base}" data-pdfbg="${id}" title="Schickt das PDF mit den angekreuzten Teilen an ${esc(mailTo)}">Per Mail schicken</button>`:''}</span>`}
document.addEventListener('click',e=>{const a=e.target.closest('a[data-pdf]');if(!a)return;const g=s=>{const x=document.getElementById(a.dataset.pdfbg+s);return!x||x.checked};
  const bogen=g('b'),bg=g(''),regeln=g('r');
  if(!bogen&&!bg&&!regeln){e.preventDefault();toast('Bitte mindestens einen Teil ankreuzen: Heldenbogen, Backgroundstory oder Regelzusammenfassung.');return}
  a.href=a.dataset.pdf+'/pdf?bogen='+(bogen?1:0)+'&bg='+(bg?1:0)+'&regeln='+(regeln?1:0);toast(bogen?'PDF wird von der helden.jar erzeugt…':'PDF wird erstellt…')});
document.addEventListener('click',async e=>{const b=e.target.closest('[data-pdfmail]');if(!b||b.disabled)return;const g=s=>{const x=document.getElementById(b.dataset.pdfbg+s);return!x||x.checked};
  const q='bogen='+(g('b')?1:0)+'&bg='+(g('')?1:0)+'&regeln='+(g('r')?1:0);if(!g('b')&&!g('')&&!g('r'))return toast('Bitte mindestens einen Teil ankreuzen.');
  b.disabled=true;const t=b.textContent;b.textContent='wird erstellt …';
  try{const r=await api(b.dataset.pdfmail+'/pdfmail?'+q,{method:'POST'});toast('PDF ist unterwegs an '+r.to+'.')}catch(x){toastErr(x.message)}finally{b.disabled=false;b.textContent=t}});

/**
 * Verbindung zum Soundboard: der Browser fragt alle 0,7 s den Zustand ab (/api/sound/state).
 * Keine Dauerverbindung mehr: die wurde von Cloudflare/NPM gepuffert oder gekappt und hing dann stumm.
 * Jede Abfrage hat ein Zeitlimit; hängt eine, läuft die nächste trotzdem. Effekte haben Nummern und kommen genau einmal.
 */
function liveEvents(url,onMsg,onStatus=()=>{},query=()=>''){let lastOk=Date.now(),stopped=false,seenNow=0,lastFx=null,okShown=null,inflight=0;
  const status=()=>{const ok=Date.now()-lastOk<4000;if(ok!==okShown){okShown=ok;onStatus(ok)}};
  const fx=e=>{if(lastFx!==null&&e.id<=lastFx)return;lastFx=e.id;onMsg(e)};
  const state=m=>{if(lastFx===null)lastFx=m.fxSeq||0; // alte Effekte beim Öffnen nicht nachspielen
    try{pl.clock(m.serverNow)}catch(_){}
    if(m.serverNow<=seenNow)return;seenNow=m.serverNow;const s={...m};delete s.fx;onMsg(s)};
  const poll=async()=>{if(stopped||inflight>=3)return;inflight++;const ac=new AbortController(),to=setTimeout(()=>ac.abort(),3000);
    try{const r=await fetch('/api/sound/state'+query(),{cache:'no-store',credentials:'same-origin',signal:ac.signal});
      if(r.status===401){dispatchEvent(new Event('hh401'));return}
      if(r.ok){const m=await r.json();lastOk=Date.now();
        if(lastFx!==null)for(const e of (m.fx||[]))if(m.serverNow-e.at<5000)fx(e); // zu alte Effekte nicht mehr abspielen
        state(m)}}catch(_){}finally{clearTimeout(to);inflight--;status()}};
  const pt=setInterval(poll,700);
  document.addEventListener('visibilitychange',()=>{if(!stopped&&!document.hidden)poll()});
  poll();
  return {close(){stopped=true;clearInterval(pt)}}}

/** Info-Fenster zu Vor-/Nachteilen/Sonderfertigkeiten. Gezeigt werden Art/Kosten, der eigene Text des Meisters (hat Vorrang),
 *  die Regeltexte aus /data/regeln (per FTP abgelegt) und eine Suche in der Wiki Aventurica. editable = Meister darf Text pflegen. */
/* ⓘ-Texte im Hintergrund vorladen: name → {text, regel}. Dann zeigt ein Klick sofort, ohne auf den Server zu warten. */
const REGEL_CACHE={};
function vorladenRegeln(namen,art){const fehlen=[...new Set(namen)].filter(n=>n&&!REGEL_CACHE[n]);if(!fehlen.length)return;
  api('/api/regelinfo/vorladen',{method:'POST',body:{namen:fehlen,art:art||''}}).then(r=>Object.assign(REGEL_CACHE,r)).catch(()=>{})}
async function regelInfo(name,info,editable,art){let d=document.getElementById('riDlg');
  if(!d){d=document.createElement('dialog');d.id='riDlg';d.className='sheetdlg';d.style.maxWidth='680px';document.body.append(d);
    d.addEventListener('click',e=>{if(e.target===d||e.target.closest('[data-x]'))d.close()})}
  d.innerHTML=`<div class="spread sheethead"><h2>${esc(name)}</h2><button class="btn sm xclose" type="button" data-x aria-label="Schließen">✕</button></div>
    ${info?`<p><b>Kosten:</b> ${esc(info)}</p>`:''}
    <div id="riText" class="small">lädt …</div>
    <p class="small"><a href="https://de.wiki-aventurica.de/wiki/Spezial:Suche?search=${encodeURIComponent(name.replace(/^[^:]*:\s*/,'').replace(/\s*\(.*$/,'').replace(/[\[].*$/,'').trim())}" target="_blank" rel="noopener">In der Wiki Aventurica nachschlagen ↗</a></p>`;
  d.showModal();let r=REGEL_CACHE[name]||{text:'',regel:[]};if(!REGEL_CACHE[name]){try{r=await api('/api/regelinfo?name='+encodeURIComponent(name)+(art?'&art='+encodeURIComponent(art):''));REGEL_CACHE[name]=r}catch(e){}}
  const box=d.querySelector('#riText'),regel=r.regel||[];
  // Regeltexte sind serverseitig bereinigt (jsoup Safelist)
  const rt=regel.map(e=>`<div class="ritext"><p class="mut"><b>${esc(e.name)}</b>${e.zusatz?' · '+esc(e.zusatz):''} · <span class="nob">${esc(e.art?e.art+', ':'')}${esc(e.quelle)}</span></p>${e.text}</div>`).join('');
  const meister=r.text&&r.text.replace(/<[^>]*>/g,'').trim();
  if(editable){box.innerHTML='<h3>Eigener Text</h3><p class="mut">Für alle Spieler, steht über dem Regeltext (was es regeltechnisch bewirkt und was es im Spiel bedeutet):</p><div id="riEd"></div>'
      +(rt?`<h3>Aus dem Regelwerk</h3>${rt}`:'<p class="mut">Kein Regeltext gefunden (Datei unter /data/regeln, siehe Konfiguration).</p>');
    bgEditor(box.querySelector('#riEd'),r.text,async html=>{await api('/api/regelinfo',{method:'PUT',body:{name,text:html}});REGEL_CACHE[name]={...r,text:html}},'Text')}
  else if(meister)box.innerHTML='<h3>Vom Meister</h3>'+r.text+(rt?`<details open><summary>Aus dem Regelwerk</summary>${rt}</details>`:'');
  else box.innerHTML=rt?'<h3>Aus dem Regelwerk</h3>'+rt:`<span class="mut">Zu „${esc(name)}“ steht in den Regeldateien des Servers kein Text, und der Meister hat noch keinen eigenen eingetragen. Unten geht es zur Wiki Aventurica.</span>`}

/* Zahlenfelder bekommen links ein rotes − und rechts ein grünes + (statt der winzigen Pfeile).
   Gilt automatisch für jedes Zahlenfeld, auch für später eingefügte. Ein Klick löst dieselben Ereignisse aus wie Tippen. */
function stepperize(root){(root||document).querySelectorAll('input[type=number]:not([data-nostep])').forEach(inp=>{
  if(inp.parentElement&&inp.parentElement.classList.contains('stepper'))return;
  const w=document.createElement('span');w.className='stepper';inp.before(w);
  const mk=(cls,txt,d)=>{const b=document.createElement('button');b.type='button';b.className='step '+cls;b.textContent=txt;b.tabIndex=-1;
    b.setAttribute('aria-label',(d>0?'Plus':'Minus')+' 1');
    b.onclick=()=>{if(inp.disabled)return;const st=+inp.step||1,min=inp.min!==''?+inp.min:-Infinity,max=inp.max!==''?+inp.max:Infinity;
      const v=Math.min(max,Math.max(min,(+inp.value||0)+d*st));if(v===+inp.value)return;inp.value=v;
      inp.dispatchEvent(new Event('input',{bubbles:true}));inp.dispatchEvent(new Event('change',{bubbles:true}))};return b};
  const mi=mk('minus','−',-1),pl=mk('plus','+',1);w.append(mi,inp,pl);
  // nur zeigen, was geht: kein − am Minimum, kein + am Maximum (Platz bleibt, damit nichts springt)
  const vis=()=>{mi.style.visibility=inp.min!==''&&+inp.value<=+inp.min||inp.disabled?'hidden':'';pl.style.visibility=inp.max!==''&&+inp.value>=+inp.max||inp.disabled?'hidden':''};
  inp.addEventListener('input',vis);inp.addEventListener('change',vis);vis()})}
new MutationObserver(()=>stepperize()).observe(document.documentElement,{childList:true,subtree:true});
addEventListener('DOMContentLoaded',()=>stepperize());

/* Heldenbild: Vorschau, Hochladen (bis 10 MB, Server verkleinert), Entfernen. base = .../heroes/<datei> bzw. .../myheroes/<datei> */
function bildEditor(root,base){
  const load=()=>{root.innerHTML=`<div class="bildbox"><img alt="Heldenbild" hidden><span class="small mut nob">Noch kein Bild.</span>
    <div class="row"><label class="btn sm">Bild wählen<input type="file" accept="image/jpeg,image/png,image/gif,image/bmp" hidden></label><button class="btn sm danger" data-bdel hidden>Bild entfernen</button></div>
    <p class="small mut">JPG, PNG, GIF oder BMP, höchstens 10 MB. Wird verkleinert und oben rechts auf den Heldenbogen gedruckt.</p></div>`;
    const img=root.querySelector('img');img.onload=()=>{img.hidden=false;root.querySelector('.nob').hidden=true;root.querySelector('[data-bdel]').hidden=false};
    img.src=base+'/bild?t='+Date.now();
    root.querySelector('input').onchange=async e=>{const f=e.target.files[0];if(!f)return;
      if(f.size>10*1024*1024)return toastErr('Das Bild ist größer als 10 MB. Bitte ein kleineres nehmen.');
      const fd=new FormData();fd.append('bild',f);
      try{const r=await fetch(base+'/bild',{method:'POST',body:fd,credentials:'same-origin'});const d=await r.json().catch(()=>({}));
        if(!r.ok)throw new Error(d.error||d.title||'Hochladen hat nicht geklappt ('+r.status+').');toast('Bild gespeichert.');load()}catch(x){toastErr(x.message)}};
    root.querySelector('[data-bdel]').onclick=async()=>{try{await api(base+'/bild',{method:'DELETE'});toast('Bild entfernt.');load()}catch(x){toastErr(x.message)}}};
  load()}

/** Backgroundstory/Zusatzinfos zusätzlich als PDF: hochladen, ansehen, entfernen. art = bg | extra */
function pdfAnlage(root,base,art,label){const u=base+'/textpdf/'+art;const el=document.createElement('div');el.className='row small';el.style.marginTop='10px';root.append(el);
  const load=async()=>{let i={da:false};try{i=await api(u+'?info=1')}catch(e){}
    el.innerHTML=`${i.da?`<a class="btn sm" href="${u}" target="_blank" rel="noopener">${esc(label)} als PDF ansehen</a><span class="mut">${i.seiten} Seite${i.seiten===1?'':'n'}, ${i.kb} KB</span>`:`<span class="mut">Kein PDF hochgeladen.</span>`}
      <label class="btn sm">${i.da?'Anderes PDF wählen':esc(label)+' als PDF hochladen'}<input type="file" accept="application/pdf,.pdf" hidden></label>${i.da?'<button type="button" class="btn sm danger">PDF entfernen</button>':''}`;
    el.querySelector('input').onchange=async e=>{const f=e.target.files[0];if(!f)return;if(f.size>20e6)return toastErr('Das PDF ist größer als 20 MB. Bitte ein kleineres nehmen.');
      const fd=new FormData();fd.append('pdf',f);try{const r=await fetch(u,{method:'POST',body:fd,credentials:'same-origin'});const d=await r.json().catch(()=>({}));
        if(!r.ok)throw new Error(d.error||d.title||'Hochladen hat nicht geklappt ('+r.status+').');toast(label+' als PDF gespeichert.');load()}catch(x){toastErr(x.message)}};
    const b=el.querySelector('.danger');if(b)b.onclick=async()=>{if(b.dataset.ask!=='1'){b.dataset.ask='1';b.textContent='Wirklich entfernen?';return}
      try{await api(u,{method:'DELETE'});toast('PDF entfernt.');load()}catch(x){toastErr(x.message)}}};
  load()}
/** Formular für einen eigenen Gegenstand (nicht im Laden). opt: {werte, knopf, meister, anzahl, abziehen, senden(daten)} */
const EIGENART=[['','einfacher Gegenstand'],['Nahkampfwaffe','Nahkampfwaffe'],['Fernkampfwaffe','Fernkampfwaffe'],['Schild','Schild'],['Rüstung','Rüstung']];
const WERTFELDER=[
  ['Nahkampfwaffe',[['nk_tp','TP'],['nk_at','WM AT'],['nk_pa','WM PA'],['nk_ini','INI'],['nk_bf','BF'],['nk_kkab','TP/KK ab'],['nk_kkstufe','je'],['nk_dk','DK'],['nk_laenge','Länge']]],
  ['Fernkampfwaffe',[['fk_tp','TP'],['fk_laden','Laden'],['fk_e0','sehr nah'],['fk_e1','nah'],['fk_e2','mittel'],['fk_e3','weit'],['fk_e4','sehr weit'],['fk_m0','TP sehr nah'],['fk_m1','TP nah'],['fk_m2','TP mittel'],['fk_m3','TP weit'],['fk_m4','TP sehr weit']]],
  ['Schild',[['sc_at','WM AT'],['sc_pa','WM PA'],['sc_ini','INI'],['sc_bf','BF']]],
  ['Rüstung',[['ru_rs','RS'],['ru_be','BE'],['ru_kopf','Kopf'],['ru_brust','Brust'],['ru_ruecken','Rücken'],['ru_bauch','Bauch'],['ru_linkerarm','Arm li.'],['ru_rechterarm','Arm re.'],['ru_linkesbein','Bein li.'],['ru_rechtesbein','Bein re.']]]];
let eigenNr=0;
async function eigenForm(root,opt){await katalogLaden();const v=opt.werte||{},id='eg'+(++eigenNr);
  const artVon=EIGENART.slice(1).map(x=>x[0]).find(a=>(v.art||'').includes(a))||'';
  root.innerHTML=`<div class="row" style="align-items:end">
    <div class="field"><label class="label">Name<br><input type="text" data-f="name" maxlength="80" value="${esc(v.name||'')}" placeholder="z. B. Familienerbstück" style="width:210px"></label></div>
    <div class="field"><label class="label">Art<br><select data-f="art" style="width:auto">${EIGENART.map(([k,t])=>`<option value="${k}"${k===artVon?' selected':''}>${t}</option>`).join('')}</select></label></div>
    <div class="field" data-b><label class="label">Werte wie<br><input type="text" data-f="basis" list="${id}" value="${esc(artVon?v.basis||'':'')}" placeholder="z. B. Säbel" style="width:170px"></label><datalist id="${id}"></datalist></div>
        <div class="field"><label class="label">Preis je Stück<br><input type="text" data-f="preis" value="${v.preis!=null?esc(kreuzerText(v.preis)):''}" placeholder="z. B. 3D 5S" style="width:100px"></label></div>
    <div class="field"><label class="label">Gewicht (Unzen)<br><input type="number" data-f="gewicht" data-nostep min="0" step="any" value="${esc(v.gewicht??'')}" placeholder="40 = 1 Stein" style="width:110px"></label></div>
    ${opt.anzahl?`<div class="field"><label class="label">Anzahl<br><input type="number" data-f="anzahl" data-nostep min="1" value="${esc(v.anzahl||1)}" style="width:70px"></label></div>`:''}</div>
    <div data-werte></div>
    <div class="field"><label class="label">Bedingungen</label><div data-bed></div><button type="button" class="btn sm" data-bedneu>+ Bedingung</button></div>
    <div class="field"><label class="label">Beschreibung<br><input type="text" data-f="text" maxlength="500" value="${esc(v.text||'')}" placeholder="optional" style="width:min(100%,520px)"></label></div>
    <div class="row">${opt.meister&&!opt.fest?`<label class="small"><input type="checkbox" data-f="imladen"${v.imladen===0||opt.abziehen?'':' checked'}> im Laden anbieten</label>`:''}
      ${opt.abziehen?'<label class="small"><input type="checkbox" data-f="abziehen" checked> Preis vom Geld des Helden abziehen</label>':''}
      <button type="button" class="btn sm pri" data-egok>${esc(opt.knopf)}</button></div>`;
  const f=n=>root.querySelector(`[data-f="${n}"]`),zeig=()=>{const a=f('art').value;root.querySelector('[data-b]').hidden=!a;
    root.querySelector('datalist').innerHTML=a?KAT.filter(k=>!k.eigenId&&k.art.includes(a)).map(k=>`<option value="${esc(k.name)}">`).join(''):''};
  // Werte: leer = wie Vorlage (Vorlagenwert steht grau im Feld)
  const W={...(v.werte||{})};if(v.tp)W.nk_tp=v.tp;let wNr=0;
  const werteZeigen=async()=>{const nr=++wNr,el=root.querySelector('[data-werte]'),a=f('art').value,bn=f('basis').value.trim(),k=KAT.find(x=>x.name===bn);
    el.querySelectorAll('[data-w]').forEach(i=>{if(i.value==='')delete W[i.dataset.w];else W[i.dataset.w]=i.value});
    if(!a||!k){el.innerHTML='';return}
    let vw={};try{vw=await api('/api/vorlagewerte?name='+encodeURIComponent(bn))}catch(e){}if(nr!==wNr)return;
    el.innerHTML=WERTFELDER.filter(g=>k.art.replace('Parierwaffe','Schild').includes(g[0])).map(([art,fs])=>`<div class="field"><label class="label">Werte ${art}</label><div class="row" style="align-items:end">${fs.map(([key,t])=>`<label class="small">${t}<br><input ${/_tp$|_dk$/.test(key)?'type="text" data-txt':'type="number" data-nostep'} data-w="${key}" value="${esc(W[key]??'')}" placeholder="${esc(vw[key]??'Vorlage')}" style="width:74px"></label>`).join('')}</div></div>`).join('')+'<p class="small mut">Leer gelassen gilt der Wert der Vorlage (grau). '+(k.art.includes('Rüstung')?'Nur RS geändert: Alle geschützten Zonen ändern sich um dieselbe Differenz.':'')+'</p>'};
  const bedZeile=b=>{const d=document.createElement('div');d.className='row bedz';d.style.alignItems='center';
    d.innerHTML=`<span class="small">ab</span><select data-be style="width:auto" aria-label="Eigenschaft">${['MU','KL','IN','CH','FF','GE','KO','KK'].map(e=>`<option${e===(b.eig||'KK')?' selected':''}>${e}</option>`).join('')}</select><input type="number" data-bm data-nostep min="1" max="40" value="${esc(b.min??'')}" style="width:64px" aria-label="Mindestwert">
      <select data-bw style="width:auto" aria-label="Wirkung">${[['einhaendig','einhändig führbar'],['fuehrbar','überhaupt führbar'],['text','gilt:']].map(([x,t])=>`<option value="${x}"${x===b.wirkung?' selected':''}>${t}</option>`).join('')}</select><input type="text" data-bt maxlength="200" value="${esc(b.text||'')}" placeholder="Zusatz" style="width:220px" aria-label="Zusatz"><button type="button" class="btn sm" aria-label="Bedingung entfernen">✕</button>`;
    d.querySelector('button').onclick=()=>d.remove();root.querySelector('[data-bed]').append(d)};
  (W.bed||[]).forEach(bedZeile);root.querySelector('[data-bedneu]').onclick=()=>bedZeile({});
  f('art').onchange=()=>{zeig();werteZeigen()};f('basis').addEventListener('change',werteZeigen);zeig();werteZeigen();
  if(opt.fest){f('art').disabled=f('basis').disabled=true}
  f('basis').onchange=()=>{const k=KAT.find(x=>x.name===f('basis').value);if(!k)return;if(!f('gewicht').value)f('gewicht').value=k.gewicht;if(!f('preis').value)f('preis').value=kreuzerText(k.preis)};
  root.querySelector('[data-egok]').onclick=async()=>{const a=f('art').value,p=preisText(f('preis').value);
    if(!f('name').value.trim())return toastErr('Der Gegenstand braucht einen Namen.');
    if(a&&!f('basis').value.trim())return toastErr('Bitte bei „Werte wie“ eine Vorlage wählen, z. B. bei einer Nahkampfwaffe „Säbel“.');
    if(p==null||Number.isNaN(p))return toastErr('Preis fehlt oder ist nicht lesbar. Beispiele: „3D 5S“, „8H“, „0K“.');
    if(f('gewicht').value==='')return toastErr('Gewicht in Unzen fehlt (40 Unzen = 1 Stein).');
    const d={name:f('name').value.trim(),basis:a||opt.fest?f('basis').value.trim():'',tp:'',werte:{},preis:p,gewicht:+f('gewicht').value,text:f('text').value.trim()};
    root.querySelectorAll('[data-w]').forEach(i=>{if(i.value==='')return;if(i.dataset.w==='nk_tp')d.tp=i.value.trim();else d.werte[i.dataset.w]=i.dataset.txt!==undefined?i.value.trim():+i.value});
    d.werte.bed=[...root.querySelectorAll('.bedz')].map(r=>({eig:r.querySelector('[data-be]').value,min:+r.querySelector('[data-bm]').value,wirkung:r.querySelector('[data-bw]').value,text:r.querySelector('[data-bt]').value.trim()}));
    if(opt.fest&&!a)d.basis=v.basis;if(f('anzahl'))d.anzahl=+f('anzahl').value||1;if(f('imladen'))d.imladen=f('imladen').checked;if(f('abziehen'))d.abziehen=f('abziehen').checked;
    try{await opt.senden(d)}catch(x){toastErr(x.message)}}}

/* ---------- Ausrüstung & Laden (Meister und Spieler) ----------
   Katalog, Preise (Kreuzer) und Gewichte (Unzen) aus der helden.jar. base = '/api/heroes/<datei>' (Meister) oder '/api/myheroes/<datei>' (Spieler). */
let KAT=null;
async function katalogLaden(){if(!KAT){KAT=(await api('/api/katalog')).filter(x=>!/Modifikatoren/.test(x.art))}return KAT}
function kreuzerText(k){if(!k)return '0 K';const t=[];for(const[w,n]of[[1000,'D'],[100,'S'],[10,'H'],[1,'K']]){const c=Math.floor(k/w);k-=c*w;if(c)t.push(c+' '+n)}return t.join(' ')}
const SLOTNAME={nkwaffe1:'Nahkampfwaffe 1',nkwaffe2:'Nahkampfwaffe 2',fkwaffe1:'Fernkampfwaffe',schild1:'Schild / Parierwaffe',ruestung1:'Rüstung 1',ruestung2:'Rüstung 2',ruestung3:'Rüstung 3',ruestung4:'Rüstung 4',ruestung5:'Rüstung 5',ruestung6:'Rüstung 6'};
const SLOTART={nkwaffe1:'Nahkampfwaffe',nkwaffe2:'Nahkampfwaffe',fkwaffe1:'Fernkampfwaffe',schild1:'Schild',ruestung1:'Rüstung',ruestung2:'Rüstung',ruestung3:'Rüstung',ruestung4:'Rüstung',ruestung5:'Rüstung',ruestung6:'Rüstung'};
const setRsText=r=>r?`RS ${r.gesamtschutz??0}, BE ${r.behinderung??0} <span class="small mut">(Kopf ${r.kopf}, Brust ${r.brust}, Rücken ${r.ruecken}, Bauch ${r.bauch}, Arme ${r.linkerarm}/${r.rechterarm}, Beine ${r.linkesbein}/${r.rechtesbein}; BE laut helden.jar)</span>`:'keine Rüstung';
function ausrHtml(z,meister,ohneEinkauf,setId){
  const set=z.sets.find(s=>s.id===setId)||z.sets.find(s=>s.aktiv);z={...z,plaetze:set.plaetze};
  const laden=z.laden||{},fak=laden.faktor||100;
  const ruest=Object.keys(z.plaetze).filter(s=>s.startsWith('ruestung')).length;
  const slots=['nkwaffe1','nkwaffe2','fkwaffe1','schild1',...['ruestung1','ruestung2','ruestung3','ruestung4','ruestung5','ruestung6'].slice(0,Math.max(1,ruest+1))];
  const passt=(s,i)=>s==='schild1'?/Schild|Parierwaffe/.test(i.art):i.art.includes(SLOTART[s]);
  const slotZeile=s=>{const cand=z.inventar.filter(i=>passt(s,i));const waffe=s.startsWith('nk')||s==='fkwaffe1';
    const tal=z.kampftalente.filter(t=>s==='fkwaffe1'?/Armbrust|Belagerung|Blasrohr|Bogen|Diskus|Schleuder|Wurf/.test(t):!/Armbrust|Belagerung|Blasrohr|Bogen|Diskus|Schleuder|Wurf|Lanzenreiten/.test(t));
    return `<tr data-slot="${s}"><td><b>${SLOTNAME[s]}</b></td><td>${z.plaetze[s]?esc(z.plaetze[s]):'<span class="mut">frei</span>'}</td>
      <td>${cand.length?`<select class="aw-name" aria-label="${SLOTNAME[s]} wählen"><option value="">– ablegen –</option>${cand.map(i=>`<option${(z.plaetze[s]||'').startsWith(i.name)?' selected':''}>${esc(i.name)}</option>`).join('')}</select>
        ${waffe?`<select class="aw-tal" aria-label="Talent">${tal.map(t=>`<option${(z.plaetze[s]||'').includes('('+t+')')?' selected':''}>${esc(t)}</option>`).join('')}</select>`:''}
        <button class="btn sm" data-aw-anlegen>Übernehmen</button>`:'<span class="small mut">nichts Passendes im Gepäck</span>'}</td></tr>`};
  const teilAngelegt=`    <h4>Rüstungssets</h4>
    <div class="row" style="align-items:center">${z.sets.map(s=>`<button class="btn sm${s.id===set.id?' pri':''}" data-aw-set="${s.id}" aria-pressed="${s.id===set.id}">${esc(s.name)}${s.aktiv?' (getragen)':''}</button>`).join('')}</div>
    <p><b>${esc(set.name)}</b>: ${setRsText(set.rs)}</p>
    <div class="row" style="align-items:center">${set.aktiv?'':'<button class="btn sm pri" data-aw-op="anziehen">Dieses Set anziehen</button><button class="btn sm" data-aw-op="weg">Set löschen</button>'}
      <input type="text" class="aw-setname" maxlength="40" placeholder="Name, z. B. Fest" style="width:170px" aria-label="Name des Sets"><button class="btn sm" data-aw-op="name">Umbenennen</button>
      ${z.sets.length<3?'<button class="btn sm" data-aw-op="kopie">Neues Set als Kopie des getragenen</button><button class="btn sm" data-aw-op="neu">Neues leeres Set</button>':'<span class="small mut">Drei Sets sind das Maximum der helden.jar.</span>'}</div>
    <h4>${set.aktiv?'Angelegt':'Im Set „'+esc(set.name)+'“'}</h4><div class="tw"><table class="small zebra"><tbody>${slots.map(slotZeile).join('')}<tr><td><b>Kleidung</b></td><td>${set.kleidung.map(k=>`${esc(k)} <button class="btn sm" data-aw-kl="${esc(k)}" aria-label="${esc(k)} aus dem Set nehmen">✕</button>`).join(' ')||'<span class="mut">nichts</span>'}</td>
      <td>${(c=>c.length?`<select class="aw-kl" aria-label="Kleidung wählen">${c.map(i=>`<option>${esc(i.name)}</option>`).join('')}</select> <button class="btn sm" data-aw-klan>Dazu</button>`:'<span class="small mut">nichts Passendes im Gepäck</span>')(z.inventar.filter(i=>i.art==='Gegenstand'&&!set.kleidung.includes(i.name)))}</td></tr></tbody></table></div>
    <h4>Im Gepäck</h4><div class="aw-editbox"></div><div class="tw"><table class="small zebra"><thead><tr><th>Gegenstand</th><th>Anzahl</th><th>Gewicht</th><th>Wert</th><th></th></tr></thead><tbody>
      ${z.inventar.map(i=>`<tr data-item="${esc(i.name)}"><td>${esc(i.name)} <span class="small mut">${i.eigen?'eigen'+(i.art!=='Gegenstand'?', Werte wie '+esc(i.basis):''):esc(i.art)}</span>${i.text?`<div class="small mut">${esc(i.text)}</div>`:''}${(i.bed||[]).map(b=>`<div class="small ${b.ok?'ok':'fehlt'}">${b.ok?'✔':'✘'} ${esc(b.text)}</div>`).join('')}</td><td class="mono">${i.anzahl}</td>
        <td class="mono small">${i.gewicht!=null?Math.round(i.gewicht*i.anzahl)+' U':''}</td><td class="mono small">${i.preis!=null?kreuzerText(i.preis*i.anzahl):''}</td>
        <td class="nowrap"><button class="btn sm" data-aw-edit>${meister?'Bearbeiten':'Änderung beantragen'}</button> <button class="btn sm" data-aw-weg="1" title="einen weniger">−1</button>${i.anzahl>1?`<button class="btn sm" data-aw-weg="${i.anzahl}">alle weg</button>`:''}</td></tr>`).join('')||'<tr><td colspan="5" class="mut">Nichts im Gepäck.</td></tr>'}</tbody></table></div>
`;
  const teilEinkauf=`    <h4>${meister?'Gegenstand eintragen':'Einkaufen'}</h4>
    ${meister||laden.offen?`<div class="row" style="align-items:center"><input type="text" class="aw-neu" list="katlist" placeholder="Gegenstand suchen, z. B. Pfeil, Wolldecke" style="width:280px" aria-label="Gegenstand">
      <input type="number" class="aw-anz" min="1" value="1" data-nostep style="width:70px" aria-label="Anzahl"><span class="small aw-preis mut"></span>
      ${meister?'<button class="btn sm" data-aw-add="0">Eintragen (geschenkt)</button><button class="btn sm pri" data-aw-add="1">Kaufen (Geld abziehen)</button>':'<button class="btn sm pri" data-aw-add="1">Kaufen</button>'}</div>
      <p class="small mut">Preise und Gewichte aus der helden.jar (Aventurisches Arsenal, Meisterschirm …)${fak!==100?', Ladenpreise '+fak+' %':''}.</p>`
      :'<p class="small mut">Der Laden ist gerade zu. Der Meister öffnet ihn, wenn ihr einkaufen könnt.</p>'}
`;
  return `<div class="ausr">
    <p class="cost"><b>Geld ${esc(z.geldText)}</b> · Last <b>${z.gewichtStein}</b> von ${z.tragkraftStein} Stein Tragkraft <span class="small mut">(ohne getragene Rüstung)</span>${z.lastBe?` · <b class="warn">BE +${z.lastBe} durch Last</b>`:''} ${meister?'':` · Laden: <b>${laden.offen?'offen':'zu'}</b>${laden.offen&&fak!==100?' (Preise '+fak+' %)':''}`}</p>
${ohneEinkauf?teilAngelegt:meister?teilAngelegt+teilEinkauf:'<p class="small mut">Einkaufen geht über den Laden (Startseite, Kachel „Laden“): Warenkorb, der Meister gibt frei. Gekaufte Waffen, Schilde und Rüstungen legst du hier unter „Angelegt“ an, gekaufte Tiere stehen bei den Begleitern.</p>'+teilAngelegt}
    <datalist id="katlist"></datalist></div>`}
/** Ausrüstung in root anzeigen und bedienen. nachher(z) wird nach jeder Änderung aufgerufen. */
async function ausrOeffnen(root,base,meister,ohneEinkauf){let z,setId=null;
  try{[z]=await Promise.all([api(base+'/ausruestung'),katalogLaden()])}catch(e){root.innerHTML=`<p class="mut">${esc(e.message)}</p>`;return}
  const zeigen=()=>{root.innerHTML=ausrHtml(z,meister,ohneEinkauf,setId);const dl=root.querySelector('#katlist');if(dl)dl.innerHTML=KAT.map(k=>`<option value="${esc(k.name)}">${esc(k.art)} · ${kreuzerText(k.ladenpreis??k.preis)}</option>`).join('')};
  zeigen();
  const senden=async body=>{try{const r=await api(base+'/ausruestung',{method:'POST',body});toast(r.text);z=r.zustand;zeigen();return true}catch(x){toastErr(x.message)}};
  const aktSet=()=>(z.sets.find(s=>s.id===setId)||z.sets.find(s=>s.aktiv)).id;
  root.oninput=e=>{if(!e.target.closest('.aw-neu,.aw-anz'))return;const n=root.querySelector('.aw-neu').value,a=+root.querySelector('.aw-anz').value||1,k=KAT.find(x=>x.name===n),p=root.querySelector('.aw-preis');
    p.textContent=k?`Preis: ${kreuzerText(k.ladenpreis*a)}`+(k.ladenpreis!==k.preis?` (Standard ${kreuzerText(k.preis*a)})`:''):''};
  root.onclick=async e=>{const b=e.target.closest('button');if(!b)return;
    if(b.dataset.awAdd!==undefined){const n=root.querySelector('.aw-neu').value.trim(),a=+root.querySelector('.aw-anz').value||1;if(!n)return toast('Erst einen Gegenstand aus der Liste wählen');
      if(!KAT.some(k=>k.name===n))return toastErr('„'+n+'“ kennt die helden.jar nicht. Bitte aus der Liste wählen.');senden({name:n,anzahl:a,kaufen:b.dataset.awAdd==='1'})}
    if(b.dataset.awSet){setId=+b.dataset.awSet;zeigen()}
    if(b.dataset.awOp){const op=b.dataset.awOp,name=root.querySelector('.aw-setname').value.trim();
      if(/name|neu|kopie/.test(op)&&!name)return toast('Erst links einen Namen für das Set eintragen, z. B. „Fest“');
      if(op==='weg'&&b.dataset.ask!=='1'){b.dataset.ask='1';b.textContent='Wirklich löschen?';return}
      const alt=z.sets.map(s=>s.id),ok=await senden(/neu|kopie/.test(op)?{setOp:'neu',name,kopie:op==='kopie'}:{setOp:op,set:aktSet(),name});
      if(ok&&/neu|kopie/.test(op)){setId=z.sets.find(s=>!alt.includes(s.id)).id;zeigen()}
      if(ok&&op==='anziehen'&&typeof iniHeldenSync==='function')iniHeldenSync()}
    if(b.dataset.awKl)senden({setOp:'kleidung',set:aktSet(),item:b.dataset.awKl,an:false});
    if(b.dataset.awKlan!==undefined)senden({setOp:'kleidung',set:aktSet(),item:root.querySelector('.aw-kl').value,an:true});
    if(b.dataset.awEdit!==undefined){const n=b.closest('[data-item]').dataset.item,box=root.querySelector('.aw-editbox');
      try{const w=await api(base+'/gegenstand?name='+encodeURIComponent(n));box.innerHTML=`<div class="card"><div class="spread"><h4>${esc(n)} ${meister?'bearbeiten':'ändern lassen'}</h4><button class="btn sm" data-aw-editzu>Schließen</button></div><p class="small mut">${w.name===w.basis?'Braucht einen eigenen Namen, das Original im Laden bleibt unverändert. ':'Eigene Gegenstände gelten für alle Helden, die sie haben. '}${meister?'':'Der Meister muss zustimmen.'}</p><div class="ef"></div></div>`;
        await eigenForm(box.querySelector('.ef'),{werte:w,anzahl:w.name===w.basis,fest:true,knopf:meister?'Speichern':'An den Meister schicken',senden:async d=>{d.aendert=n;if(!d.anzahl)d.anzahl=w.anzahl;
          if(meister){const r=await api(base+'/gegenstand',{method:'PUT',body:d});toast(r.text);z=r.zustand;KAT=null;await katalogLaden();zeigen()}else{const r=await api(base+'/eigen',{method:'POST',body:d});toast(r.text);box.innerHTML='';if(typeof eigenLaden==='function'&&document.querySelector('#ladenHeld')?.value)eigenLaden()}}});
        box.scrollIntoView({behavior:'smooth',block:'nearest'})}catch(x){toastErr(x.message)}return}
    if(b.dataset.awEditzu!==undefined){root.querySelector('.aw-editbox').innerHTML='';return}
    if(b.dataset.awWeg){senden({name:b.closest('[data-item]').dataset.item,anzahl:-(+b.dataset.awWeg)})}
    if(b.dataset.awAnlegen!==undefined){const tr=b.closest('[data-slot]'),t=tr.querySelector('.aw-tal');senden({set:aktSet(),slot:tr.dataset.slot,name:tr.querySelector('.aw-name').value,talent:t?t.value:''})}}}

/* ---------- Laden-Browser (Meister und Spieler): stöbern nach Kategorien, suchen, sortieren ----------
   opt: {meister, kaufen(name,anzahl,geschenkt) → Promise, preisSetzen(name,kreuzer|null) → Promise} */
const LADENKAT=[
  ['Eigene Gegenstände',k=>!!k.eigenId],
  ['Tiere & Begleiter',k=>k.art==='Wesen'],
  ['Nahkampfwaffen',k=>/Nahkampfwaffe/.test(k.art)],
  ['Fernkampfwaffen',k=>/Fernkampfwaffe/.test(k.art)],
  ['Munition',k=>/^(Pfeil|Bolzen|Kugel|Bleikugel|Schleuderstein|Wurf)/i.test(k.name)&&!/Nahkampf|Fernkampf/.test(k.art)],
  ['Schilde & Parierwaffen',k=>/Schild|Parierwaffe/.test(k.art)],
  ['Rüstungen',k=>/Rüstung/.test(k.art)],
  ['Kleidung',k=>/hemd|hose|mantel|robe|stiefel|schuh|hut|umhang|kleid|gürtel|handschuh|mütze|kappe|weste|rock|tunika|wams|kittel|schal|socken|sandale|gewand|cape|kapuze|tuch\b/i.test(k.name)],
  ['Behälter & Taschen',k=>/rucksack|beutel|köcher|kiste|truhe|flasche|schlauch|tasche|sack|korb|fass|krug|dose|kästchen|schatulle|futteral|scheide|eimer/i.test(k.name)],
  ['Licht & Feuer',k=>/fackel|laterne|kerze|lampe|lampenöl|zunder|feuerstein|lunte|docht/i.test(k.name)],
  ['Reise & Lager',k=>/decke|zelt|schlafsack|kochgeschirr|kessel|pfanne|seil|haken|kompass|karte|proviant|rationen|hängematte|plane|wasserschlauch|angel/i.test(k.name)],
  ['Werkzeug',k=>/hammer|zange|säge|schaufel|spaten|hacke|meißel|feile|nadel|dietrich|brecheisen|axt\b|beil\b|bohrer|werkzeug|schere|amboss|kelle|messer\b/i.test(k.name)&&!/Nahkampf/.test(k.art)],
  ['Heilung & Kräuter',k=>/verband|kraut|trank|salbe|blüte|wurz|beere|pilz|tee\b|elixier|heil|gift|pflaster|wurzel|moos|rinde|blatt|samen/i.test(k.name)],
  ['Schreiben & Wissen',k=>/feder|tinte|papier|pergament|buch|siegel|schreib|kreide|karte/i.test(k.name)],
  ['Schmuck & Wertsachen',k=>/ring\b|ringe|kette|amulett|brosche|ohrring|armreif|diadem|edelstein|perle|gold|silber/i.test(k.name)&&!/Rüstung|Nahkampf/.test(k.art)],
  ['Reiten & Tiere',k=>/sattel|zaum|hufeisen|zügel|pferd|futter|sporen|halfter|geschirr|decke, satt/i.test(k.name)],
  ['Essen & Trinken',k=>/brot|käse|wein|bier|schnaps|met\b|fleisch|wurst|honig|salz|gewürz|pfeffer|mahlzeit|ration|obst|apfel|zucker|mehl|speck|fisch|kaffee|branntwein|likör|saft|milch|butter/i.test(k.name)&&!/Nahkampf|Rüstung/.test(k.art)],
  ['Haushalt & Pflege',k=>/seife|öl\b|öl,|duft|parfüm|kamm|bürste|spiegel|handtuch|becher|teller|löffel|schüssel|geschirr|besteck|kanne|topf|bad|rasier|nähzeug|zwirn|faden|wolle|stoff|leinen/i.test(k.name)&&!/Nahkampf|Rüstung/.test(k.art)],
  ['Kunst & Luxus',k=>/gemälde|statue|figur|teppich|wandbehang|vase|porzellan|kristall|glas\b/i.test(k.name)],
  ['Musik & Spiel',k=>/flöte|laute|harfe|trommel|fiedel|horn\b|leier|würfel|karten|spiel/i.test(k.name)],
];
function ladenKategorie(k){for(const[n,f]of LADENKAT)if(f(k))return n;return 'Sonstiges'}
async function ladenBrowser(root,opt){await katalogLaden();const st={kat:'',q:'',sort:'name',mehr:false};
  for(const k of KAT)k.kat=ladenKategorie(k);
  const kats=[...LADENKAT.map(x=>x[0]),'Sonstiges'].map(n=>[n,KAT.filter(k=>k.kat===n).length]).filter(x=>x[1]);
  root.innerHTML=`<div class="laden"><div class="ladenkat"><button class="link" data-lk="" aria-current="true">Alle <span class="mut">${KAT.length}</span></button>
      ${kats.map(([n,c])=>`<button class="link" data-lk="${esc(n)}">${esc(n)} <span class="mut">${c}</span></button>`).join('')}</div>
    <div class="ladenliste"><div class="row" style="align-items:center"><input type="search" class="lq" placeholder="Suchen, z. B. Pfeil, Laterne, Langschwert" style="flex:1;min-width:200px" aria-label="Im Laden suchen">
      <select class="ls" style="width:auto" aria-label="Sortieren"><option value="name">Name</option><option value="preis">Preis aufsteigend</option><option value="preisab">Preis absteigend</option><option value="gewicht">Gewicht</option></select></div>
      <div class="tw"><table class="small zebra"><thead><tr><th>Artikel</th><th>Kategorie</th><th>Gewicht</th><th>Preis</th>${opt.meister?'<th>Preis im Laden</th>':''}<th></th></tr></thead><tbody class="lb"></tbody></table></div>
      <p class="small mut lmehr"></p></div></div>`;
  const zeigen=()=>{const q=st.q.toLowerCase();let l=KAT.filter(k=>(!st.kat||k.kat===st.kat)&&(!q||k.name.toLowerCase().includes(q)));
    const p=k=>k.ladenpreis??k.preis;l.sort(st.sort==='preis'?(a,b)=>p(a)-p(b):st.sort==='preisab'?(a,b)=>p(b)-p(a):st.sort==='gewicht'?(a,b)=>a.gewicht-b.gewicht:(a,b)=>a.name.localeCompare(b.name));
    const n=l.length;if(!st.mehr)l=l.slice(0,150);
    root.querySelector('.lb').innerHTML=l.map(k=>`<tr data-ln="${esc(k.name)}"><td><b>${esc(k.name)}</b>${k.quelle?` <span class="small mut">${esc(k.quelle)}</span>`:''}</td><td class="small mut">${esc(k.kat)}</td>
      <td class="mono small">${k.art==='Wesen'?'–':k.gewicht>=40?(Math.round(k.gewicht/4)/10)+' Stein':k.gewicht+' U'}</td>
      <td class="mono">${k.art==='Wesen'&&!p(k)?'<span class="small mut">legt der Meister fest</span>':kreuzerText(p(k))}${p(k)!==k.preis?`<div class="small mut">Standard ${kreuzerText(k.preis)}</div>`:''}</td>
      ${opt.meister?`<td><input type="text" class="lpreis" value="${k.eigenerPreis?esc(kreuzerText(k.ladenpreis)):''}" placeholder="z. B. 3D 5S" style="width:90px" aria-label="Preis im Laden für ${esc(k.name)}"></td>`:''}
      <td class="nowrap">${opt.zu?.()?'':`<input type="number" class="lanz" min="1" value="1" data-nostep style="width:52px" aria-label="Anzahl">
        <button class="btn sm pri" data-lkauf="1">${esc(opt.knopf||'Kaufen')}</button>${opt.meister?'<button class="btn sm" data-lkauf="0" title="ohne Geld abzuziehen">Geben</button>':''}`}</td></tr>`).join('')||'<tr><td colspan="6" class="empty">Nichts gefunden.</td></tr>';
    root.querySelector('.lmehr').innerHTML=n>l.length?`${l.length} von ${n} angezeigt. <button class="link" data-lmehr>alle zeigen</button>`:`${n} Artikel`};
  zeigen();root.ladenNeu=zeigen;
  let t=null;root.querySelector('.lq').oninput=e=>{clearTimeout(t);t=setTimeout(()=>{st.q=e.target.value.trim();st.mehr=false;zeigen()},200)};
  root.querySelector('.ls').onchange=e=>{st.sort=e.target.value;zeigen()};
  root.onclick=async e=>{const k=e.target.closest('[data-lk]');if(k){st.kat=k.dataset.lk;st.mehr=false;root.querySelectorAll('[data-lk]').forEach(b=>b.setAttribute('aria-current',b===k));zeigen();return}
    if(e.target.closest('[data-lmehr]')){st.mehr=true;zeigen();return}
    const b=e.target.closest('[data-lkauf]');if(!b)return;const tr=b.closest('[data-ln]');
    await opt.kaufen(tr.dataset.ln,+tr.querySelector('.lanz').value||1,b.dataset.lkauf==='0')};
  root.addEventListener('change',async e=>{const i=e.target.closest('.lpreis');if(!i||!opt.preisSetzen)return;const name=i.closest('[data-ln]').dataset.ln,v=preisText(i.value);
    if(Number.isNaN(v))return toastErr('Preis nicht lesbar. Beispiele: „3D 5S“, „12 S“, „8H“ oder nur eine Zahl (Silbertaler).');
    await opt.preisSetzen(name,v);KAT=null;await katalogLaden();for(const x of KAT)x.kat=ladenKategorie(x);zeigen()})}
function preisText(t){t=String(t).trim().toUpperCase().replace(',','.');if(!t)return null;if(/^\d+(\.\d+)?$/.test(t))return Math.round(+t*100);
  let k=0,ok=false;for(const m of t.matchAll(/(\d+(?:\.\d+)?)\s*([DSHK])/g)){ok=true;k+=Math.round(+m[1]*{D:1000,S:100,H:10,K:1}[m[2]])}return ok?k:NaN}
