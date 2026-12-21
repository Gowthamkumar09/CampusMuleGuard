// CampusMuleGuard dashboard - core scoring mirrored from Java/Python.
// Synthetic data only. Stress-hardened: sorted two-pointer windows (was
// O(n^2) and assumed pre-sorted input, so reversed timestamps produced a
// false burst), exact-duplicate removal, invalid rows ignored, time-bounded
// split/pass-through/sender signals, empty-safe chart.
const normal = [
 {dir:'IN',amt:8000,cp:'parent',min:0},{dir:'OUT',amt:180,cp:'canteen',min:60},
 {dir:'OUT',amt:649,cp:'bookstore',min:120},{dir:'IN',amt:500,cp:'friend',min:150},
 {dir:'OUT',amt:450,cp:'bus-pass',min:240}];
const mule = [];
for(let i=0;i<24;i++) mule.push({dir:'IN',amt:5000,cp:'sender-'+(i%20),min:i*2});
for(let i=0;i<23;i++) mule.push({dir:'OUT',amt:5000,cp:'collector',min:50+i});

function maxInWindow(mins,window){ // mins sorted; span strictly < window
  let best=0,left=0;
  for(let right=0;right<mins.length;right++){
    while(mins[right]-mins[left]>=window)left++;
    best=Math.max(best,right-left+1);
  }
  return best;
}
function analyse(tx){
  const seen=new Set(), clean=[];
  for(const t of tx||[]){
    if(!t||(t.dir!=='IN'&&t.dir!=='OUT'))continue;
    if(!Number.isFinite(t.amt)||t.amt<=0||!Number.isFinite(t.min))continue;
    const key=t.dir+'|'+t.amt+'|'+t.cp+'|'+t.min;
    if(seen.has(key))continue; seen.add(key); clean.push(t);
  }
  const ins=clean.filter(t=>t.dir==='IN').sort((a,b)=>a.min-b.min);
  const outs=clean.filter(t=>t.dir==='OUT').sort((a,b)=>a.min-b.min);
  const sig=[];
  const maxW=maxInWindow(ins.map(t=>t.min),60);
  if(maxW>=20)sig.push(['Watcher','INCOMING_BURST',30,maxW+' incoming in under 60 minutes']);
  const split=maxInWindow(outs.filter(t=>t.amt>=4000&&t.amt<=6000).map(t=>t.min),60);
  if(split>=3)sig.push(['Pattern','SPLIT_OUTGOING_CHAIN',25,split+' outgoing in Rs.4,000-6,000 split band within 60 minutes']);
  const ti=ins.reduce((s,t)=>s+t.amt,0);
  let rapidOut=0;
  if(ins.length){
    const first=ins[0].min, deadline=ins[ins.length-1].min+1440;
    rapidOut=outs.filter(t=>t.min>=first&&t.min<=deadline).reduce((s,t)=>s+t.amt,0);
  }
  if(ti&&rapidOut>=0.9*ti){
    sig.push(['Pattern','RAPID_PASS_THROUGH',25,'Rs.'+rapidOut+' of Rs.'+ti+' sent out within 24h of receipt']);
    const retained=(ti-rapidOut)/ti;
    if(retained>=0.02&&retained<=0.05)
      sig.push(['Pattern','COMMISSION_CUT',5,'Retained '+(retained*100).toFixed(1)+'% - consistent with a mule commission cut']);
  }
  // distinct senders within any 24h window (two pointers + counter map)
  let senders=0,left=0; const counts=new Map();
  for(let right=0;right<ins.length;right++){
    counts.set(ins[right].cp,(counts.get(ins[right].cp)||0)+1);
    while(ins[right].min-ins[left].min>=1440){
      const c=counts.get(ins[left].cp)-1;
      if(c===0)counts.delete(ins[left].cp);else counts.set(ins[left].cp,c);
      left++;
    }
    senders=Math.max(senders,counts.size);
  }
  if(senders>=15)sig.push(['Graph','MANY_NEW_SENDERS',10,senders+' distinct senders within 24h']);
  if(clean.length>=5&&clean.filter(t=>t.amt%1000===0).length/clean.length>=0.7)
    sig.push(['Pattern','ROUND_AMOUNTS',10,'>=70% exact round thousands']);
  const score=Math.min(100,sig.reduce((s,x)=>s+x[2],0));
  return {score,level:score>=70?'RED':score>=40?'YELLOW':'GREEN',sig};
}
function draw(tx){
  const c=document.getElementById('chart'),x=c.getContext('2d');
  x.clearRect(0,0,c.width,c.height);
  x.fillStyle='#9fb0c0';x.font='13px system-ui';
  x.fillText('green = money in   red = money out   x = time',30,18);
  if(!tx||!tx.length)return;
  let maxMin=1,maxAmt=1;
  for(const t of tx){maxMin=Math.max(maxMin,t.min);maxAmt=Math.max(maxAmt,t.amt);}
  tx.forEach(t=>{const px=30+(t.min/maxMin)*(c.width-60), h=(t.amt/maxAmt)*170;
    x.fillStyle=t.dir==='IN'?'#35c759':'#ff5c5c'; x.fillRect(px-3,c.height-20-h,6,h);});
}
function run(tx){
  const r=analyse(tx);
  document.getElementById('score').textContent=r.score+'/100';
  const lv=document.getElementById('level'); lv.textContent=r.level;
  lv.style.color=r.level==='RED'?'#ff5c5c':r.level==='YELLOW'?'#ffc53d':'#35c759';
  const bar=document.getElementById('bar-fill');
  bar.style.width=r.score+'%'; bar.style.background=lv.style.color;
  document.getElementById('signals').innerHTML=r.sig.length
    ? r.sig.map(s=>`<li><b>[${s[0]}] ${s[1]}</b> (+${s[2]}): ${s[3]}</li>`).join('')
    : '<li>No risk signals. Normal behaviour.</li>';
  draw(tx);
}
if(typeof document!=='undefined'){
  document.getElementById('btn-normal').onclick=()=>run(normal);
  document.getElementById('btn-mule').onclick=()=>run(mule);
  run(mule);
}
if(typeof module!=='undefined')module.exports={analyse,normal,mule};
