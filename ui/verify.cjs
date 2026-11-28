const {chromium}=require('playwright');
const {pathToFileURL}=require('url');
const path=require('path');
const fs=require('fs');
const assert=require('assert/strict');
(async()=>{
 const browser=await chromium.launch({headless:true,args:['--no-sandbox','--disable-dev-shm-usage']});
 const page=await browser.newPage({viewport:{width:1200,height:800},deviceScaleFactor:1});
 const errors=[];page.on('pageerror',e=>errors.push(e.message));
 const base=pathToFileURL(path.join(__dirname,'PsRift-交互稿-v1.html')).href;
 const state=()=>page.evaluate(()=>window.__PSRIFT_TEST__.state());
 const click=a=>page.locator(`[data-a="${a}"]`).first().click();
 const out=path.join(__dirname,'previews');fs.mkdirSync(out,{recursive:true});
 for(const lang of ['zh','en']){
  await page.goto(base+'?lang='+lang);await page.evaluate(()=>document.fonts.ready);
  assert.equal((await state()).page,'home');assert.equal(await page.locator(':focus').getAttribute('data-a'),'connect');
  await page.keyboard.press('ArrowRight');assert.notEqual(await page.locator(':focus').getAttribute('data-a'),'connect');
  await page.goto(base+'?lang='+lang);await page.keyboard.press('Enter');assert.equal((await state()).page,'connecting');assert.equal((await state()).core.state,'connecting');
   const generation=(await state()).core.generation;await page.keyboard.press('l');assert.equal((await state()).core.generation,generation);await page.keyboard.press('l');
  await click('home');await page.waitForTimeout(1400);assert.equal((await state()).page,'home');assert.equal((await state()).core.state,'home');
   await page.evaluate(generation=>window.__PSRIFT_TEST__.dispatch({type:'session-event',event:{type:'streaming',generation}}),generation);assert.equal((await state()).page,'home');
  await click('connect');await page.waitForFunction(()=>window.__PSRIFT_TEST__.state().page==='game',null,{timeout:10000});
  await page.keyboard.press('m');assert.equal((await state()).modal,'panel');assert.equal((await state()).core.inputLocked,true);
  await click('quality');await click('q2');await click('close');assert.equal((await state()).modal,'panel');assert.equal((await state()).quality,2);
  await click('touch');assert.equal((await state()).modal,'touch');await page.keyboard.press('Escape');assert.equal((await state()).modal,'panel');
  await click('end');assert.equal(await page.locator(':focus').getAttribute('data-a'),'disconnect');await click('sleep');assert.equal(await page.locator(':focus').getAttribute('data-a'),'end');
  await page.keyboard.press('Escape');assert.equal((await state()).modal,'end');await click('close');assert.equal((await state()).modal,null);
  await page.keyboard.press('m');await click('end');await click('disconnect');assert.equal((await state()).page,'home');
  await click('jump1');for(let i=0;i<3;i++){await click('next');assert.equal((await state()).wiz,i+1)}
  await click('touch');await click('touchDone');assert.equal((await state()).page,'wizard');await click('finish');assert.equal((await state()).page,'home');
  await click('settings');await click('lang');assert.equal((await state()).page,'settings');assert.notEqual((await state()).lang,lang);
  for(const screen of ['home','connecting','panel','end','error','wizard']){
   await page.goto(base+`?lang=${lang}&screen=${screen}`);await page.evaluate(()=>document.fonts.ready);await page.screenshot({path:path.join(out,`${screen}-${lang}.png`),fullPage:true});
  }
 }
 for(const [width,height] of [[800,600],[1280,800],[390,844]])for(const lang of ['zh','en'])for(const screen of ['home','panel','end','wizard']){
  await page.setViewportSize({width,height});await page.goto(base+`?lang=${lang}&screen=${screen}`);
  const over=await page.evaluate(()=>document.documentElement.scrollWidth>innerWidth);assert.equal(over,false,`horizontal overflow ${width} ${lang} ${screen}`);
  const clipped=await page.locator('button').evaluateAll(bs=>bs.filter(b=>b.scrollWidth>b.clientWidth+2).map(b=>b.textContent));assert.deepEqual(clipped,[],`button clipping ${width} ${lang} ${screen}`);
 }
 assert.deepEqual(errors,[]);
 await page.setViewportSize({width:1200,height:800});
 await page.goto(base+'?lang=zh');
 await page.evaluate(async()=>{
  const shots=['home-zh','connecting-zh','panel-zh','end-zh'];
  document.body.innerHTML='<div style="padding:36px;background:#0b1115;font-family:system-ui;color:#edf1e8"><div style="color:#d7f68b;letter-spacing:3px;font-size:13px">PSRIFT / INTERACTION STUDY 01</div><h1 style="font-size:32px;margin:14px 0 8px">让串流，像打开掌机一样自然。</h1><p style="color:#9daeb4;margin:0 0 26px">中文 / English · 手柄优先 · 独立交互原型，非真实串流</p><div style="display:grid;grid-template-columns:1fr 1fr;gap:22px">'+shots.map((s,i)=>'<div><div style="color:#a8bbb9;font-size:13px;margin-bottom:8px">0'+(i+1)+' / '+['开始 · 只有一个主动作','连接 · 状态清晰，不报假进度','快捷面板 · 画面不被设置淹没','结束 · 断开与待机明确区分'][i]+'</div><img src="previews/'+s+'.png" style="width:100%;border:1px solid #ffffff20;border-radius:14px;display:block"></div>').join('')+'</div><p style="color:#71858d;font-size:12px;margin:22px 0 0">所有主机状态、连接与风景画面为演示。视觉方向：克制深色 / 柔和青柠 / 清晰焦点。</p></div>';
  await Promise.all([...document.images].map(i=>i.decode()));
 });
 await page.screenshot({path:path.join(out,'PsRift-UI-overview.png'),fullPage:true});
 await browser.close();
 console.log('PASS: bilingual main flows, cancellation, modal focus, setup, language state, 24 viewport cases; screenshots generated. No browser errors.');
})().catch(e=>{console.error(e);process.exit(1)});
