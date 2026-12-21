// node ui/tests/app.test.js  (zero-dependency, exits non-zero on failure)
const assert=require('assert');
const {analyse,normal,mule}=require('../app.js');
let passed=0; const check=(name,fn)=>{fn();passed++;console.log('PASS',name)};
const codes=r=>r.sig.map(s=>s[1]);
check('mule RED 100',()=>{const r=analyse(mule);assert.strictEqual(r.level,'RED');assert.strictEqual(r.score,100)});
check('normal GREEN 0',()=>assert.strictEqual(analyse(normal).score,0));
check('empty GREEN 0',()=>assert.strictEqual(analyse([]).score,0));
check('19/20 incoming boundary',()=>{
  const mk=n=>Array.from({length:n},(_,i)=>({dir:'IN',amt:123,cp:'s'+i,min:i}));
  assert.ok(!codes(analyse(mk(19))).includes('INCOMING_BURST'));
  assert.ok(codes(analyse(mk(20))).includes('INCOMING_BURST'));});
check('60-minute span is not under 60',()=>{
  const tx=Array.from({length:20},(_,i)=>({dir:'IN',amt:123,cp:'s'+i,min:60*i/19}));
  assert.ok(!codes(analyse(tx)).includes('INCOMING_BURST'));});
check('reversed years no false burst',()=>{
  const tx=Array.from({length:24},(_,i)=>({dir:'IN',amt:123,cp:'s'+i,min:(23-i)*100000}));
  assert.ok(!codes(analyse(tx)).includes('INCOMING_BURST'));});
check('duplicates counted once',()=>{
  const tx=Array.from({length:24},()=>({dir:'IN',amt:5000,cp:'s',min:0}));
  assert.ok(!codes(analyse(tx)).includes('INCOMING_BURST'));});
check('invalid rows ignored',()=>assert.strictEqual(
  analyse([{dir:'IN',amt:-5000,cp:'a',min:0},{dir:'IN',amt:NaN,cp:'b',min:1}]).score,0));
check('split years apart no chain',()=>{
  const tx=[0,1,2].map(i=>({dir:'OUT',amt:5000,cp:'c',min:i*525600}));
  assert.ok(!codes(analyse(tx)).includes('SPLIT_OUTGOING_CHAIN'));});
check('100k stress under 5s',()=>{
  const tx=Array.from({length:100000},(_,i)=>({dir:'IN',amt:5000,cp:'s'+(i%500),min:i*0.01}));
  const t=Date.now();const r=analyse(tx);
  assert.ok(codes(r).includes('INCOMING_BURST'));
  assert.ok(Date.now()-t<5000,'took '+(Date.now()-t)+'ms');});
console.log(passed+' passed, 0 failed');
