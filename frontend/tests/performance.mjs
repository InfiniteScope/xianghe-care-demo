// Local production JAR only. Writes aggregate results, never session IDs or response bodies.
import { chromium } from '@playwright/test'
import { strict as assert } from 'node:assert'
import { readFileSync, writeFileSync, mkdirSync } from 'node:fs'
import { fileURLToPath } from 'node:url'
import { cpus } from 'node:os'
const root=fileURLToPath(new URL('../../',import.meta.url))
const port=Number(process.env.APP_PORT||18080)
if(![18080,18081].includes(port)) throw Error('仅允许本机独立模拟库实例')
const base='http://127.0.0.1:'+port
const creds=Object.fromEntries(readFileSync(process.env.XH_TEST_USERS||root+'.local/v05/users.properties','utf8').trim().split(/\r?\n/).map(s=>s.split('=')))
const original=process.argv.includes('--baseline')
const tag=original?'base':'optimized'
const repeat=process.argv.includes('--repeat')
const sustained=process.argv.includes('--sustained')
const dir=root+'.local/v05/perf/'
mkdirSync(dir,{recursive:true})
const round=n=>Math.round(n*100)/100
function stats(values){
  const samples=[...values].sort((a,b)=>a-b)
  const q=f=>round(samples[Math.ceil(samples.length*f)-1])
  return {n:samples.length,p50:q(.5),p95:q(.95),p99:q(.99),max:q(1)}
}
const results={date:new Date().toISOString(),cpu:cpus()[0].model,node:process.version,tag,port,views:{},load:[]}
const save=()=>writeFileSync(dir+tag+(sustained?'-sustained':repeat?'-load':'')+'.json',JSON.stringify(results,null,2))
async function login(user){
  const t=performance.now()
  const r=await fetch(base+'/api/login',{method:'POST',headers:{'Content-Type':'application/json','X-Xianghe':'1'},
    body:JSON.stringify({username:user,password:creds[user]}),redirect:'error',signal:AbortSignal.timeout(12000)})
  assert.equal(r.status,200)
  assert.equal((await r.json()).data.role,user)
  return {cookie:r.headers.get('set-cookie').split(';')[0],ms:performance.now()-t}
}
async function read(path,cookie){
  const start=performance.now()
  const r=await fetch(base+'/api/'+path,{headers:{cookie},redirect:'error',signal:AbortSignal.timeout(15000)})
  const payload=await r.arrayBuffer()
  assert.equal(r.status,200)
  const body=JSON.parse(new TextDecoder().decode(payload))
  assert.equal(body.code,0)
  assert.ok(body.data)
  if(path==='beds')assert.equal(body.data.length,72)
  if(path==='records/overview')assert.ok(Array.isArray(body.data.days))
  return {ms:performance.now()-start,size:payload.byteLength}
}
const jobs=[['desk','beds'],['care','records'],['elder','home'],['family','home'],['admin',original?'records':'records/overview']]
async function load(){
  const sessions=[]
  for(let i=0;i<40;i++){
    const [role,path]=jobs[i%5]
    sessions.push({...await login(role),path,role})
  }
  results.login=stats(sessions.slice(5).map(x=>x.ms))
  try{
    for(let i=0;i<10;i++)await Promise.all(sessions.slice(0,5).map(s=>read(s.path,s.cookie)))
    // Repeat at each level, reversing the order in the middle round to limit warmup bias.
    const levels=sustained?[[40]]:repeat?[[1,5,20,40],[40,20,5,1],[1,5,20,40]]:[[1,5,20,40]]
    for(const [iteration,order] of levels.entries())for(const parallel of order){
      const data=[], errors=[]
      const start=performance.now()
      // Equal traffic shares at every level. One outstanding request per worker.
      do {
        await Promise.all(Array.from({length:parallel},async(_,i)=>{
          for(let j=i;j<(repeat||sustained?1600:400);j+=parallel){
            const s=sessions[parallel===1?j%5:i]
            try{data.push({role:s.role,...await read(s.path,s.cookie)})}
            catch(e){errors.push(e.name)}
          }
        }))
      } while(sustained && !errors.length && performance.now()-start<30000)
      const elapsed=performance.now()-start
      assert(data.length,'全部请求失败')
      const group={iteration:iteration+1,parallel,ok:data.length,errors:errors.length,ms:round(elapsed),rps:round(1000*data.length/elapsed),
        ...stats(data.map(s=>s.ms)),byRole:{}}
      for(const [role,path] of jobs){
        const rows=data.filter(s=>s.role===role)
        if(rows.length)group.byRole[role]={path,bytes:rows[0].size,...stats(rows.map(s=>s.ms))}
      }
      results.load.push(group);save()
      console.log('load',parallel,group.rps,'req/s',group.p95,'ms p95',group.errors,'errors')
    }
  }finally{
    for(const s of sessions)await fetch(base+'/api/logout',{method:'POST',headers:{cookie:s.cookie,'X-Xianghe':'1'},redirect:'error'}).then(r=>r.text())
  }
}
async function ui(){
  const b=await chromium.launch({channel:process.env.BROWSER||'msedge',headless:true})
  results.browser=b.version()
  try{
    for(const mobile of [false,true]){
      const samples=[]
      for(let n=0;n<8;n++){
        const ctx=await b.newContext({viewport:mobile?{width:390,height:844}:{width:1366,height:768},isMobile:mobile,hasTouch:mobile,deviceScaleFactor:mobile?2:1})
        const p=await ctx.newPage(), c=await ctx.newCDPSession(p)
        await c.send('Network.enable')
        await c.send('Network.setCacheDisabled',{cacheDisabled:true})
        if(mobile){
          await c.send('Network.emulateNetworkConditions',{offline:false,latency:90,downloadThroughput:500000,uploadThroughput:125000})
          await c.send('Emulation.setCPUThrottlingRate',{rate:4})
        }
        p.setDefaultTimeout(15000)
        await p.addInitScript(()=>{
          window.metric={cls:0}
          new PerformanceObserver(list=>{for(const e of list.getEntries()){window.metric.lcp=e.startTime;window.metric.element=e.element?.tagName}}).observe({type:'largest-contentful-paint',buffered:true})
          new PerformanceObserver(list=>{for(const e of list.getEntries())if(!e.hadRecentInput)window.metric.cls+=e.value}).observe({type:'layout-shift',buffered:true})
          function ready(){
            const form=document.querySelector('form')
            if(form?.querySelector('input[name=username]:enabled')&&form.querySelector('input[name=password]:enabled')&&
              form.querySelector('button.enter:enabled')&&form.offsetHeight&&Number(getComputedStyle(form).opacity)>=.9){
              window.metric.ready=performance.now()
            }else requestAnimationFrame(ready)
          }
          requestAnimationFrame(ready)
        })
        await p.goto(base,{waitUntil:'domcontentloaded'})
        await p.waitForFunction(()=>window.metric.ready>0)
        await p.waitForLoadState('load')
        await p.waitForLoadState('networkidle')
        await p.waitForTimeout(180)
        const m=await p.evaluate(()=>{
          const nav=performance.getEntriesByType('navigation')[0], files=performance.getEntriesByType('resource')
          return {...window.metric,ttfb:nav.responseStart,fcp:performance.getEntriesByName('first-contentful-paint')[0]?.startTime,
            bytes:files.reduce((n,e)=>n+e.transferSize,nav.transferSize),assets:files.map(e=>[new URL(e.name).pathname,e.transferSize])}
        })
        assert(m.lcp>0&&m.fcp>0)
        if(n)samples.push(m)
        await ctx.close()
      }
      const name=mobile?'mobile':'desktop'
      const summary=Object.fromEntries(['ttfb','fcp','lcp','ready','cls','bytes'].map(k=>[k,stats(samples.map(s=>s[k]))]))
      results.views[name]={summary,samples};save()
      console.log(name,Object.entries(summary).map(([k,v])=>k+'='+v.p50).join(' '))
    }
    const desk=await b.newPage({viewport:{width:1366,height:768}})
    await desk.goto(base)
    await desk.getByPlaceholder('请输入账号').fill('desk')
    await desk.getByPlaceholder('请输入密码').fill(creds.desk)
    await desk.getByRole('button',{name:'登录',exact:true}).click()
    await desk.locator('.desk[aria-busy=false] .summary').waitFor()
    const times=[]
    for(let i=0;i<21;i++){
      await desk.evaluate(()=>document.querySelector('.reload').addEventListener('click',()=>window.t0=performance.now(),{once:true,capture:true}))
      const got=desk.waitForResponse(r=>r.url().endsWith('/api/beds')&&r.status()===200)
      await desk.getByRole('button',{name:'刷新数据'}).click()
      await got
      await desk.locator('.desk[aria-busy=false] .summary').waitFor()
      assert.equal(await desk.locator('[role=alert]').count(),0)
      const ms=await desk.evaluate(()=>new Promise(done=>requestAnimationFrame(()=>requestAnimationFrame(()=>done(performance.now()-window.t0)))))
      if(i)times.push(round(ms))
    }
    results.beds={...stats(times),samples:times};save()
    console.log('bed refresh max',results.beds.max)
  }finally{await b.close()}
}
await load()
if(!repeat&&!sustained)await ui()
assert.equal(results.load.reduce((n,x)=>n+x.errors,0),0)
if(!repeat&&!sustained)assert.ok(results.beds.max<=2000)
