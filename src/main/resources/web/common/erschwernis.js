/* Erschwernisrechner für den Meister: alle Modifikatoren frei kombinierbar.
   Plus = Erschwernis, Minus = Erleichterung. Quellen: WdS S. 57–73, 197–200; WdZ S. 14–23, 28; WdG S. 243–249, 321. Nur Zahlen und eigene kurze Worte.
   Eintrag: [art, id, Text, Wirkung]; art: 's' Auswahl ([Text, Wirkung][]), 'c' Haken, 'n' Zahl (Funktion n → Wirkung). Wirkung: {at, pa, aw, …}. */
const ERS_LE=['s','le','Lebensenergie',[['mindestens die Hälfte',{}],['unter 1/2',{e:1,t:3}],['unter 1/3',{e:2,t:6}],['unter 1/4',{e:3,t:9}]]];
const leK=w=>({at:w.e||0,pa:w.e||0,aw:w.e||0}),leS=['s','le','Lebensenergie',ERS_LE[3].map(([t,w])=>[t,leK(w)])];
const N=f=>f;
const ERS={
 nk:{titel:'Nahkampf',gruppen:[
  ['Angriff (Manöver)',[
   ['s','man','Manöver',[['normale Attacke',{}],['Wuchtschlag (nur Ansage)',{}],['Finte (nur Ansage)',{}],['Ausfall (Einleiten)',{at:4,nb:'PA des Gegners +4'}],['Gezielter Stich (+4, dazu ½ RS unten)',{at:4,rs:1}],['Todesstoß (+8, dazu ½ RS unten)',{at:8,rs:1}],['Hammerschlag',{at:8,nb:'verbraucht alle Aktionen der KR'}],['Niederwerfen',{at:4}],['Sturmangriff',{at:4,nb:'TP +4 + ½ GS'}],['Befreiungsschlag (+4 je Gegner, Gegnerzahl unten)',{bef:1}],['Entwaffnen',{at:8}],['Umreißen',{at:8}],['Festnageln',{at:4}],['Schildspalter (dazu PA-WM des Schildes als Erleichterung unter „Sonstiges“)',{at:8}],['Schild-Attacke (dazu AT-WM des Schildes)',{at:3,nb:'ohne Schildkampf II, Knaufschlag oder Schmutzige Tricks'}],['Doppelangriff, Haupthand',{at:2,nb:'andere Hand zusätzlich „falsche Hand“'}],['Klingensturm (Wert: ½ AT + 2 je Gegner)',{halb:1}],['Stumpfer Schlag: Stab, Knüppel',{at:2}],['Stumpfer Schlag: flache Seite',{at:4}],['Stumpfer Schlag: andere Waffe',{at:8}],['Betäubungsschlag: Knüppel',{at:2}],['Betäubungsschlag: stumpfe Seite',{at:4}],['Betäubungsschlag: andere',{at:8}]]],
   ['n','ansAt','freiwillige Ansage (AT)',N(n=>({at:n,ans:n}))],
   ['s','ziel','Gezielter Schlag',[['–',{}],['Beine',{at:2,ans:2}],['Kopf, Bauch, Schwertarm',{at:4,ans:4}],['Brust, Schildarm',{at:6,ans:6}]]],
   ['n','rsG','RS des Gegners (Gezielter Stich, Todesstoß)',N(n=>({rsG:n}))],
   ['n','gegB','Gegner beim Befreiungsschlag (1–3)',N(n=>({gegB:n}))]]],
  ['Abwehr (Manöver)',[
   ['s','pman','Manöver',[['normale Parade',{}],['Meisterparade (nur Ansage)',{}],['Binden',{bind:4}],['Entwaffnen aus der Parade',{pa:8}],['Gegenhalten (Wurf auf AT)',{at:4}],['Waffe zerbrechen',{pa:8}],['Windmühle (wie gegnerische Erschwernis, mindestens 8)',{bind:8}]]],
   ['n','ansPa','freiwillige Ansage (PA)',N(n=>({pa:n,ansP:n}))],
   ['n','finte','gegnerische Finte/Meisterparade (volle oder halbe Ansage)',N(n=>({pa:n,aw:n}))],
   ['n','gegAns','Gesamt-Ansage des Gegners (für Binden, Windmühle)',N(n=>({gegAns:n}))]]],
  ['Distanz und Waffe',[
   ['s','dk','Eigene Waffe in dieser Distanz',[['passt',{}],['eine Klasse zu kurz',{at:6}],['zwei oder mehr zu kurz',{sperrAt:'AT unmöglich'}],['eine Klasse zu lang',{at:6,pa:6}],['zwei oder mehr zu lang',{sperrAt:'AT unmöglich',sperrPa:'PA unmöglich'}]]],
   ['s','hand','Waffenhand',[['richtige Hand',{}],['falsche Hand',{at:9,pa:9}],['falsche Hand, SF Linkhand',{at:6,pa:6}],['falsche Hand, Beidhändiger Kampf I',{at:3,pa:3}],['falsche Hand, Beidhändiger Kampf II',{}]]],
   ['n','wmAt','WM der Waffe auf AT',N(n=>({at:-n}))],['n','wmPa','WM der Waffe auf PA',N(n=>({pa:-n}))],
   ['n','beAt','eBE auf AT',N(n=>({at:n}))],['n','bePa','eBE auf PA',N(n=>({pa:n}))]]],
  ['Ausweichen',[
   ['s','awdk','Distanzklasse',[['Pike',{}],['Stangenwaffe',{awdk:1}],['Nahkampf',{awdk:2}],['Handgemenge',{awdk:4}]]],
   ['c','awg','Gezieltes Ausweichen (DK-Wert zählt doppelt)',{awg:1}],
   ['n','awgeg','zusätzliche Gegner',N(n=>n>=3?{aw:n*2,sperrAw:'umstellt (4 oder mehr Gegner): unmöglich'}:{aw:n*2})],
   ['n','awbe','BE',N(n=>({aw:n}))],
   ['s','awsf','Sonderfertigkeit (nur, wenn nicht schon im Wert)',[['–',{}],['Ausweichen I',{aw:-3}],['Ausweichen II',{aw:-6}],['Ausweichen III',{aw:-9}]]],
   ['n','akro','TaW Akrobatik (nur, wenn nicht schon im Wert)',N(n=>n>9?{aw:-Math.floor((n-9)/3)}:{})]]],
  ['Sicht',[['s','sicht','Licht',[['normal',{}],['Mondlicht',{at:3,pa:3}],['Sternenlicht',{at:5,pa:5}],['völlige Dunkelheit',{at:8,pa:8}]]],['c','unsicht','Gegner unsichtbar',{at:6,pa:6}]]],
  ['Umgebung',[['s','wasser','Wasser',[['trocken',{}],['knietief',{pa:2}],['hüfttief',{at:2,pa:4}],['schultertief',{at:4,pa:6}],['unter Wasser',{at:6,pa:6}]]],
   ['s','eng','Enge',[['genug Platz',{}],['eng, lange Schwungwaffe',{at:6,pa:2}],['eng, kurze Schwungwaffe',{at:2}],['eng, Stangenwaffe',{at:2,pa:2}]]]]],
  ['Position',[['s','ich','Eigene Position',[['steht',{}],['kniet',{at:1,pa:1}],['liegt',{at:3,pa:3}]]],
   ['s','er','Gegner',[['steht',{}],['kniet',{at:-1,pa:-3}],['liegt am Boden',{at:-3,pa:-5}],['fliegt',{at:2,pa:4}]]],
   ['s','wehr','Verteidiger',[['wehrhaft',{}],['überrumpelt',{at:-5}],['schläft, bewusstlos, gefesselt',{at:-8}],['völlig unbeweglich',{at:-10}]]],
   ['s','ueb','Überzahl',[['ausgeglichen',{}],['ein Gegner mehr',{pa:1}],['zwei oder mehr Gegner mehr',{pa:2}],['eigene Seite in der Überzahl',{at:-1}]]]]],
  ['Zustand',[['n','wund','Wunden (ohne Zonenregel)',N(n=>({at:2*n,pa:2*n,aw:2*n}))],leS,
   ['n','mis','misslungene Ansage der letzten Aktion',N(n=>({at:n,pa:n,aw:n}))],
   ['n','vor','Vorteil aus Meisterparade/Binden (Erleichterung AT)',N(n=>({at:-n}))]]],
  ['Sonstiges',[['n','sAt','AT',N(n=>({at:n}))],['n','sPa','PA',N(n=>({pa:n}))],['n','sAw','Ausweichen',N(n=>({aw:n}))]]]]},
 fk:{titel:'Fernkampf',gruppen:[
  ['Ziel',[['s','gr','Zielgröße',[['mittel (Mensch, Elf, Ork)',{g:2}],['winzig (Münze, Maus)',{g:8}],['sehr klein (Schlange, Rabe)',{g:6}],['klein (Wolf, Reh)',{g:4}],['groß (Pferd, Oger)',{g:0}],['sehr groß (Drache, Scheunentor)',{g:-2}]]],
   ['n','grk','zusätzlich kleiner, in Größenklassen',N(n=>({g:2*n}))],
   ['s','ent','Entfernung',[['sehr nah',{fk:-2}],['nah',{}],['mittel',{fk:4}],['weit',{fk:8}],['extrem weit',{fk:12}]],1],
   ['s','deck','Deckung',[['keine',{}],['halb',{g:2}],['drei Viertel',{g:4}]]],
   ['s','bew','Bewegung',[['leicht',{bw:0}],['fest montiert',{bw:-4}],['steht still',{bw:-2}],['schnell',{bw:2}],['sehr schnell',{bw:4}]]],
   ['n','geth','Kampfgetümmel: Kämpfer in Handgemenge/Nahkampf',N(n=>n?{fk:2*n,get:1}:{})],['n','getn','Kampfgetümmel: Kämpfer in Stangenwaffen-Distanz',N(n=>n?{fk:3*n,get:1}:{})]]],
  ['Sicht',[['s','nebel','Nebel',[['klar',{}],['Dunst',{g:2}],['Nebel',{g:4}]]],
   ['s','licht','Licht',[['hell',{}],['Dämmerung',{li:2}],['Mondlicht',{li:4}],['Sternenlicht',{li:6}],['Finsternis',{li:8}]]],
   ['s','auge','Augen des Schützen',[['normal',{}],['Dämmerungssicht',{auge:'d'}],['Nachtsicht',{auge:'n'}],['Nachtblind',{auge:'b'}]]],
   ['c','unsicht','Ziel unsichtbar',{g:8}]]],
  ['Schütze',[['s','stufe','Ausbildung (mit dieser Waffe)',[['normaler Schütze',{st:0}],['Scharfschütze',{st:1}],['Meisterschütze',{st:2}]]],
   ['c','schnell','Schnellschuss',{schnell:1}],['n','ziel','Aktionen gezielt',N(n=>({zielA:n}))],
   ['s','zwei','Zweiter Angriff in der KR',[['nein',{}],['zweiter Schuss',{fk:4}],['zweiter Wurf',{fk:2}]]],
   ['n','ans','Ansage',N(n=>({fk:n,ans:n}))],
   ['c','entf','Entfernungssinn',{fk:-2}],['c','einaug','Einäugig, Ziel unter 10 Schritt',{fk:4}],['c','farb','Farbenblind, Ziel über 50 Schritt',{fk:4}]]],
  ['Gezielter Schuss',[['s','gez','Körperteil',[['–',{}],['Zweibeiner: Kopf',{gz:[10,7,5]}],['Zweibeiner: Brust, Bauch',{gz:[6,4,3]}],['Zweibeiner: Arm',{gz:[10,7,5]}],['Zweibeiner: Bein',{gz:[8,5,4]}],['Zweibeiner: Hand, Fuß',{gz:[16,11,8]}],['Zweibeiner: Auge, Herz',{gz:[20,13,10]}],['Vierbeiner: Rumpf',{gz:[4,3,2]}],['Vierbeiner: Bein',{gz:[10,7,5]}],['Vierbeiner: verwundbare Stelle',{gz:[12,8,6]}],['Vierbeiner: Kopf, Sinnesorgan',{gz:[16,11,8]}],['Vierbeiner: Schwanz, groß',{gz:[8,5,4]}],['Vierbeiner: Schwanz, klein',{gz:[16,11,8]}]]],
   ['c','gzbew','Körperteil bewegt sich',{g:2}]]],
  ['Umstände',[['s','steil','Steilschuss',[['nein',{}],['nach unten',{fk:2}],['nach oben, Schuss',{fk:4}],['nach oben, Wurf',{fk:8}]]],
   ['s','wind','Seitenwind',[['keiner',{}],['böig',{fk:4}],['stark und böig',{fk:8}]]],
   ['s','reit','Vom Reittier',[['nein',{}],['steht, Schuss',{fk:2}],['steht, Wurf',{fk:1}],['Schritt, Schuss',{fk:4}],['Schritt, Wurf',{fk:2}],['Galopp, Schuss',{fk:8}],['Galopp, Wurf',{fk:4}]]],
   ['s','sattel','Sattel und Steigbügel',[['vorhanden',{}],['ohne, Schuss',{fk:4}],['ohne, Wurf',{fk:2}]]],['c','wasser','unter Wasser (Zielgröße oben zusätzlich verkleinern)',{fk:3}]]],
  ['Zustand',[['n','be','eBE',N(n=>({fk:n}))],['n','wund','Wunden (ohne Zonenregel)',N(n=>({fk:2*n}))],['s','le','Lebensenergie',ERS_LE[3].map(([t,w])=>[t,{fk:w.e||0}])],['n','mis','misslungene Ansage der letzten Aktion',N(n=>({fk:n}))],['n','so','Sonstiges',N(n=>({fk:n}))]]]]},
 za:{titel:'Magie',gruppen:[
  ['Ziel',[['n','mr','MR des Ziels (bei mehreren: die höchste)',N(n=>({mr:n}))],['n','geg','Anzahl Gegner (mehrere unfreiwillige Ziele)',N(n=>n>1?{p:n,m:1,zd:1}:{})],
   ['n','gef','Anzahl Gefährten (mehrere freiwillige Ziele)',N(n=>n>1?{zfp:3,p:n,m:1,zd:1}:{})],
   ['s','zo','Zielobjekt ändern',[['nein',{}],['unfreiwillig statt freiwillig (MR oben)',{zfp:5,m:1,zd:1}],['freiwillig statt unfreiwillig (halbe MR als Erleichterung)',{zfp:2,m:1,zd:1,mrh:1}]]]]],
  ['Spontane Modifikationen',[['n','tech','Veränderte Technik: fehlende Komponenten',N(n=>({zfp:7*n,m:n,zd:3*n}))],['n','techz','Veränderte Technik: fehlende zentrale Komponenten',N(n=>({zfp:12*n,m:n,zd:3*n}))],
   ['n','zdh','Zauberdauer halbieren (wie oft)',N(n=>({zfp:5*n,m:n,zdh:n}))],['c','zdv','Zauberdauer verdoppeln',{p:-3,m:1,zdv:1}],
   ['n','erz','Erzwingen: Punkte Erleichterung',N(n=>n>0?{p:-n,m:1,zd:n,asp:n===1?1:2**(n-1),erz:n}:{})],
   ['n','spar','AsP sparen: je 10 %, höchstens 5',N(n=>n>0?{zfp:3*n,m:n,zd:n,spar:n}:{})],
   ['n','rw','Reichweite/Wirkungsradius vergrößern, Stufen',N(n=>({zfp:5*n,m:n,zd:n,rw:n}))],['n','rwk','Reichweite/Wirkungsradius verkleinern, Stufen',N(n=>({zfp:3*n,m:n,zd:n}))],
   ['n','wd','Wirkungsdauer verdoppeln (wie oft)',N(n=>({zfp:7*n,m:n,zd:n}))],['n','wdh','Wirkungsdauer halbieren (wie oft)',N(n=>({zfp:3*n,m:n,zd:n}))],['c','fest','„aufrechterhalten“ auf feste Dauer ändern',{zfp:7,m:1,zd:1}],
   ['n','vari','Varianten des Zaubers (Anzahl)',N(n=>({m:n}))],['n','varp','Erschwernis durch Varianten',N(n=>({zfp:n}))]]],
  ['Regeln des Zauberers',[['c','borb','borbaradianische Repräsentation (Reichweite 7 statt 5 ZfP)',{borb:1}],['c','matr','SF Matrixverständnis (+1 Modifikation, keine längere Dauer)',{matr:1}],['c','fok','Stabzauber Modifikationsfokus (+1 Modifikation)',{fok:1}],['n','leit','Leiteigenschaft (KL oder IN)',N(n=>({leit:n})),0],['n','basis','Grund-Zauberdauer in Aktionen',N(n=>({zdb:n}))]]],
  ['Zustand',[['c','stoer','Störung (Richtwert +7)',{p:7}],['s','le','Lebensenergie',ERS_LE[3].map(([t,w])=>[t,{p:w.t||0}])],['n','auf','Zauber, die gerade aufrechterhalten werden: Erschwernis',N(n=>({p:n}))],['n','eisen','Eisen und andere Banne',N(n=>({p:n}))],['n','so','Sonstiges',N(n=>({p:n}))]]]]},
 li:{titel:'Liturgien',gruppen:[
  ['Liturgie',[['s','grad','Grad',[['0 (primäre Segnung)',{p:-2,kap:2,gr:0}],['I',{kap:5,gr:1}],['II',{p:2,kap:10,gr:2}],['III',{p:4,kap:15,gr:3}],['IV',{p:6,kap:20,gr:4}],['V',{p:8,kap:25,gr:5}],['VI',{p:10,kap:30,gr:6}]],1],
   ['n','auf','Aufstufungen (je Grad +1 und zusätzlich +2)',N(n=>({auf:n}))],['c','eig','selbst entwickelt oder rekonstruiert',{p:-3}],['n','wdh','sofortige Wiederholungen nach Misserfolg',N(n=>({p:3*n}))],['c','mir','Es ist ein Mirakel (Motivation und Zeit zählen halb)',{mir:1}],
   ['s','tal','Mirakel: Talent/Eigenschaft',[['erwünscht',{}],['neutral',{mtal:6}],['missbilligt',{mtal:18}]]]]],
  ['Motivation und Seelenlage',[['c','not','aus einer Notlage',{h:-3}],['n','auftrag','göttlicher oder kirchlicher Auftrag (0 bis 7, erleichtert)',N(n=>({h:-n}))],['n','eigen','eigensüchtig (0 bis 7, erschwert)',N(n=>({h:n}))],['c','beh','unter Beherrschung oder Beeinflussung',{h:12}],['c','konv','frisch konvertiert',{h:3}],['s','frev','Geweihter ist',[['unbescholten',{}],['Eidbrecher',{h:3}],['Frevler',{h:7}]]]]],
  ['Ort',[['s','ort','Ort',[['gewöhnlich',{}],['geweihter Boden eines anderen Zwölfgottes',{p:-1}],['Kapelle oder Schrein der Gottheit',{p:-2}],['Tempel der Gottheit',{p:-3}],['Heiliger Ort der Gottheit',{p:-4}]]],
   ['c','ungT','tief im Gebiet Ungläubiger',{p:3}],['c','ungG','in Gegenwart vieler Ungläubiger',{p:3}],['n','limb','andere Welt, Globule, Limbus (mindestens 7)',N(n=>({p:n}))],['n','daem','dämonisch verzerrtes Gebiet (mindestens 7)',N(n=>({p:n}))]]],
  ['Zeit und Umstände',[['c','mon','Monat der Gottheit',{h:-1}],['c','feier','Feiertag der Gottheit',{h:-3}],['c','nl','Namenlose Tage',{h:7}],['n','harm','Harmonie mit dem Weltgeschehen (−2 bis +7)',N(n=>({p:n}))],['s','zf','Ziel einer Segnung',[['unbescholten',{}],['Eidbrecher',{p:2}],['Frevler',{p:5}]]]]],
  ['Gemeinsam gewirkt',[['s','mit','Mitbeter',[['keine',{}],['1–6',{p:-1}],['7–12',{p:-2}],['13–59',{p:-3}],['60 und mehr',{p:-5}]]],['n','bonus','Bonus-LkP von Geweihten und Akoluthen',N(n=>({p:-n}))]]],
  ['Zustand',[['n','entr','Entrückung: Punkte (Bonus 1/10, höchstens 7)',N(n=>({p:-Math.min(7,Math.floor(n/10))}))],['s','le','Lebensenergie',ERS_LE[3].map(([t,w])=>[t,{p:w.t||0}])],['n','so','Sonstiges',N(n=>({p:n}))]]]]}};

/** Rechnet alle gewählten Einträge zusammen. w = {id: Wert}. Liefert Summen, Einzelposten und Hinweise. */
function ersRechne(art,w){const S={},posten=[],hin=[];
  const add=x=>{for(const[k,v]of Object.entries(x))if(typeof v==='number')S[k]=(S[k]||0)+v;else if(k==='gz'||k==='auge')S[k]=v;else if(k==='nb'||k.startsWith('sperr'))hin.push(v),S[k]=v};
  for(const[,es]of ERS[art].gruppen)for(const[typ,id,text,wirk,std]of es){let x={},t=text;
    if(typ==='s'){const i=w[id]??std??0;x=wirk[i][1];t=text+': '+wirk[i][0]}else if(typ==='c'){if(w[id])x=wirk}else{const n=+w[id]||0;if(n){x=wirk(n);t=text+' '+n}}
    add(x);const z={};for(const k of ['at','pa','aw','fk','p','zfp','h'])if(x[k])z[k]=x[k];if(Object.keys(z).length)posten.push([t,z])}
  const p=(t,z)=>{posten.push([t,z]);for(const[k,v]of Object.entries(z))S[k]=(S[k]||0)+v};
  const g=k=>S[k]||0,out={posten,hin,S};
  if(art==='nk'){
    if(g('rs')){const h=Math.ceil(g('rsG')/2);if(h)p('halber RS des Gegners',{at:h})}
    if(g('bef'))p('Befreiungsschlag, '+(Math.min(3,g('gegB')||1))+' Gegner',{at:4*Math.min(3,g('gegB')||1)});
    if(g('bind')){const v=Math.max(g('bind'),g('gegAns'));p('Binden/Windmühle',{pa:v})}
    if(g('awdk'))p('Ausweichen: Distanzklasse',{aw:g('awdk')*(g('awg')?2:1)});
    if(g('halb'))hin.push('Klingensturm: zuerst AT-Wert halbieren und 2 addieren, keine Ansagen erlaubt');
    out.werte=[['AT','at'],['PA','pa'],['Ausweichen','aw']]}
  if(art==='fk'){
    const bw=g('get')?0:g('bw');let li=g('li');if(S.auge==='d')li=Math.ceil(li/2);if(S.auge==='n')li=Math.min(5,Math.ceil(li/2));if(S.auge==='b')li=Math.min(8,li*2);
    if(g('get')&&g('bw'))hin.push('Im Kampfgetümmel gibt es keinen Zuschlag für Bewegung.');
    if(li)p('Dunkelheit',{fk:li});
    const gr=Math.max(-2,g('g')+bw);p('Zielgröße samt Deckung, Bewegung, Sicht',{fk:gr});
    const st=g('st');if(g('schnell'))p('Schnellschuss',{fk:[2,1,0][st]});
    if(g('zielA')){const z=Math.min(4,st?g('zielA'):Math.floor(g('zielA')/2));if(z)p('Zielen',{fk:-z})}
    if(S.gz)p('Gezielter Schuss',{fk:S.gz[st]});
    if(g('schnell')&&g('zielA'))hin.push('Schnellschuss und Zielen schließen sich sinngemäß aus.');
    out.werte=[['FK','fk']]}
  if(art==='za'){
    if(g('mrh')){const h=Math.ceil(g('mr')/2);if(h)p('halbe MR als Erleichterung',{p:-h})}else if(g('mr'))p('Magieresistenz',{p:g('mr')});
    if(g('borb')&&g('rw'))p('borbaradianisch: Reichweite',{zfp:2*g('rw')});
    if(g('zfp')){posten.push(['Summe Modifikationen (ZfP)',{p:g('zfp')}]);S.p=g('p')+g('zfp')}
    const m=g('m'),frei=g('matr')+g('fok'),noetig=m-frei>0?12+m-frei:0;
    if(m){hin.push(`${m} Modifikation${m>1?'en':''}: nötige Leiteigenschaft ${noetig||'–'}${g('leit')?(g('leit')>=noetig?' ✓':' – reicht nicht ('+g('leit')+')'):''}`);
      hin.push(`ZfP für Modifikationen: ${g('zfp')} (höchstens so viele wie der ZfW)`)}
    if(g('zdb')){let d=g('zdb')+(g('matr')?0:g('zd'));if(g('zdv'))d*=2;d=Math.max(1,Math.ceil(d/2**g('zdh')));hin.push('Zauberdauer: '+d+' Aktionen')}else if(g('zd')&&!g('matr'))hin.push('Zauberdauer +'+g('zd')+' Aktionen');
    if(g('asp'))hin.push('Erzwingen kostet '+g('asp')+' AsP zusätzlich');
    if(g('spar'))hin.push('Kosten −'+Math.min(50,g('spar')*10)+' % (mindestens je 1 AsP)');
    if(g('spar')>5)hin.push('Mehr als 50 % sparen geht nicht.');
    if(g('erz')&&g('spar'))hin.push('Erzwingen und AsP sparen gehen nicht zusammen.');
    if((w.zdv)&&g('zdh'))hin.push('Zauberdauer verdoppeln und halbieren zugleich ergibt keinen Sinn.');
    out.werte=[['Zauberprobe','p']]}
  if(art==='li'){
    if(g('mir')){const gp=[-2,0,2,4,6,8,10][g('gr')];if(gp){posten.push(['Grad zählt beim Mirakel nicht',{p:-gp}]);S.p=g('p')-gp}
      if(g('h'))p('Motivation und Zeit, halb',{p:Math.trunc(g('h')/2)});if(g('mtal'))p('Talent/Eigenschaft des Mirakels',{p:g('mtal')});hin.push('Kosten: 5 KaP')}
    else{if(g('h'))p('Motivation und Zeit',{p:g('h')});const a=g('auf');if(a){const n=g('gr')+a;p(`Aufstufung auf Grad ${n}`,{p:4*a});if(n>8)hin.push('Über Grad VIII geht es nicht.')}
      const n=g('gr')+a,per=n>=7?5:n===6?3:n===5?1:0;hin.push(`Kosten: ${n?5*n:2} KaP${per?', davon '+per+' permanent':''}${n>=8?' (Grad VIII: permanente Kosten Meisterentscheid)':''}`)}
    out.werte=[['Mirakelprobe','p']]}
  return out}
const ersVz=n=>n>0?'+'+n:n<0?'−'+(-n):'±0';
/** Karte aufbauen. opt.helden() → Heldenliste, opt.probe(n) übernimmt die Erschwernis in die Probenzeile */
function ersOeffnen(root,opt){let art=LS.get('hh-ersart','nk');if(!ERS[art])art='nk';const W={nk:{},fk:{},za:{},li:{}},H={file:'',wert:''};
  const werte=h=>{if(!h)return[];const sec=t=>((h.sheet||{}).sections||[]).find(s=>s.title===t)?.rows||[],E=h.E||{},T=h.T||{};
    if(art==='nk')return sec('Kampfwerte').map(r=>{const m=/AT (-?\d+) \/ PA (-?\d+)/.exec(r.value);return m&&{n:r.name,at:+m[1],pa:+m[2],taw:T[r.name]}}).filter(Boolean);
    if(art==='fk'){const b=Math.round(((E.IN||0)+(E.FF||0)+(E.KK||0))/5);return Object.keys(T).filter(t=>/^(Armbrust|Belagerungswaffen|Blasrohr|Bogen|Diskus|Schleuder|Wurfbeile|Wurfmesser|Wurfspeere)$/.test(t)).map(t=>({n:t,fk:b+T[t],taw:T[t]}))}
    if(art==='za')return sec('Zauber').map(r=>({n:r.name,p:+r.value})).filter(x=>!isNaN(x.p));
    return Object.keys(T).filter(t=>/Liturgiekenntnis/.test(t)).map(t=>({n:t,p:T[t]}))};
  const feld=([typ,id,text,wirk,std])=>{const v=W[art][id];
    if(typ==='s')return `<label class="small ersf"><span>${esc(text)}</span><select data-e="${id}">${wirk.map(([t],i)=>`<option value="${i}"${i===(v??std??0)?' selected':''}>${esc(t)}</option>`).join('')}</select></label>`;
    if(typ==='c')return `<label class="small ersf ersc"><input type="checkbox" data-e="${id}"${v?' checked':''}> ${esc(text)}</label>`;
    return `<label class="small ersf"><span>${esc(text)}</span><input type="number" data-e="${id}" data-nostep value="${esc(v??'')}" placeholder="0" style="width:70px"></label>`};
  const bauen=()=>{const hs=opt.helden(),h=hs.find(x=>x.file===H.file),ws=werte(h);
    root.innerHTML=`<div class="row">${Object.entries(ERS).map(([k,x])=>`<button type="button" class="btn sm${k===art?' pri':''}" data-ea="${k}">${x.titel}</button>`).join('')}
      <label class="small">Held <select data-eh style="width:auto"><option value="">–</option>${hs.map(x=>`<option value="${esc(x.file)}"${x.file===H.file?' selected':''}>${esc(x.name)}</option>`).join('')}</select></label>
      ${h?`<select data-ew style="width:auto" aria-label="Fertigkeit">${ws.map((x,i)=>`<option value="${i}"${x.n===H.wert?' selected':''}>${esc(x.n)}</option>`).join('')||'<option value="">keine passende Fertigkeit</option>'}</select>`:''}
      <button type="button" class="btn sm" data-ereset>Zurücksetzen</button></div>
      <div class="erserg"></div>
      <div class="ersgr">${ERS[art].gruppen.map(([t,es])=>`<fieldset><legend>${esc(t)}</legend>${es.map(feld).join('')}</fieldset>`).join('')}</div>`;
    if(h&&ws.length&&!ws.some(x=>x.n===H.wert))H.wert=ws[0].n;rechnen()};
  const rechnen=()=>{const r=ersRechne(art,W[art]),h=opt.helden().find(x=>x.file===H.file),x=werte(h).find(y=>y.n===H.wert);
    const hin=[...r.hin];if(art==='nk'&&x){const a=r.S.ans||0;if(a&&x.taw!=null&&a>x.taw)hin.push(`Ansage ${a} ist höher als der TaW ${x.taw}`);const b=r.S.ansP||0;if(b&&x.taw!=null&&b>x.taw)hin.push(`PA-Ansage ${b} ist höher als der TaW ${x.taw}`)}
    if(art==='za'&&x&&(r.S.zfp||0)>x.p)hin.push(`Modifikationen brauchen ${r.S.zfp} ZfP, der ZfW ist nur ${x.p}`);
    const ziel=k=>{if(!x||x[k]==null)return'';const m=r.S[k]||0;if(art==='za'||art==='li'){const rest=x.p-m;return ` <span class="small mut">${art==='za'?'ZfW':'LkW'} ${x.p}: ${rest>=0?rest+' Punkte zum Ausgleichen':'jede Eigenschaft um '+(-rest)+' gesenkt'}</span>`}
      let b=x[k];if(k==='at'&&r.S.halb)b=Math.floor(b/2)+2;return ` <span class="small mut">Wert ${b} → höchstens <b>${b-m}</b> würfeln</span>`};
    const sperr={at:'sperrAt',pa:'sperrPa',aw:'sperrAw'};
    root.querySelector('.erserg').innerHTML=`<p class="erssum">${r.werte.map(([n,k])=>r.S[sperr[k]]?`<b>${n} unmöglich</b>`:`<b>${n} ${ersVz(r.S[k]||0)}</b>${ziel(k)}`).join(' · ')}
      ${(art==='za'||art==='li')&&opt.probe?' <button type="button" class="btn sm" data-eprobe>In die Probe übernehmen</button>':''}</p>
      ${r.posten.length?`<p class="small mut">${r.posten.map(([t,z])=>esc(t)+' ('+Object.entries(z).map(([k,v])=>({at:'AT ',pa:'PA ',aw:'AW ',zfp:'ZfP '}[k]||'')+ersVz(v)).join(', ')+')').join(' · ')}</p>`:''}
      ${hin.length?`<p class="small">${hin.map(esc).join(' · ')}</p>`:''}`};
  root.onclick=e=>{const a=e.target.closest('[data-ea]');if(a){art=a.dataset.ea;LS.set('hh-ersart',art);H.wert='';bauen();return}
    if(e.target.closest('[data-ereset]')){W[art]={};bauen();return}
    if(e.target.closest('[data-eprobe]')){const n=ersRechne(art,W[art]).S.p||0;opt.probe(n);toast('Erschwernis '+ersVz(n)+' in die Probenzeile übernommen')}};
  root.oninput=e=>{const t=e.target;if(t.dataset.e){W[art][t.dataset.e]=t.type==='checkbox'?t.checked:+t.value||0;rechnen()}
    else if(t.hasAttribute('data-eh')){H.file=t.value;H.wert='';bauen()}else if(t.hasAttribute('data-ew')){H.wert=t.selectedOptions[0]?.text||'';rechnen()}};
  root.ersNeu=bauen;bauen()}
