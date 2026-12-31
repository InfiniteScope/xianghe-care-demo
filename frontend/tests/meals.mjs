// 限本机独立 xianghe_test。保留已发的测试菜单，不修改其他测试产生的订单。
import { chromium,expect } from '@playwright/test'
import { strict as assert } from 'node:assert'
import { mkdirSync,readFileSync } from 'node:fs'
import { fileURLToPath } from 'node:url'
assert.equal(process.env.APP_PORT,'18080')
assert.equal(process.env.DB_NAME,'xianghe_test')
const users=Object.fromEntries(readFileSync(process.env.XH_TEST_USERS,'utf8').trim().split(/\r?\n/).map(l=>l.split('=')))
const base='http://127.0.0.1:18080'
const out=fileURLToPath(new URL('../../.local/v05/screens/',import.meta.url))
mkdirSync(out,{recursive:true})
const browser=await chromium.launch({headless:true,channel:process.env.BROWSER||'msedge'})
const btn=(p,name)=>p.getByRole('button',{name,exact:true})
const lunch=p=>p.locator('[data-slot="LUNCH"]')
const get=async(p,path='/meals')=>{
 const r=await p.request.get(base+'/api'+path)
 assert.equal(r.status(),200)
 return (await r.json()).data
}
const errors=[]
async function login(username){
 const p=await browser.newPage({viewport:{width:1366,height:820}})
 p.on('pageerror',e=>errors.push(e.message))
 p.setDefaultTimeout(7000)
 await p.route('**/*',r=>r.request().url().startsWith(base+'/')?r.continue():r.abort())
 await p.goto(base)
 await p.getByPlaceholder('请输入账号').fill(username)
 await p.getByPlaceholder('请输入密码').fill(users[username])
 await btn(p,'登录').click()
 await btn(p,username==='admin'?'膳食管理':'一周菜谱').click()
 await p.getByRole('button',{name:/明天/}).click()
 return p
}
async function refresh(p){
 const response=p.waitForResponse(r=>r.url()===base+'/api/meals')
 await btn(p,'刷新').click()
 await response
 await expect(btn(p,'刷新')).toBeEnabled()
}
let views=0
async function images(p,name){
 for(const [width,height] of [[1366,820],[390,844],[320,568],[844,390]]){
  await p.setViewportSize({width,height})
  await p.waitForTimeout(225)
  assert(!await p.evaluate(()=>[document.documentElement,...document.querySelectorAll('dialog')].some(n=>n.scrollWidth>n.clientWidth+1)),name+' '+width)
  await p.screenshot({path:out+'meal-'+name+'-'+width+'.png',animations:'disabled',fullPage:true})
  views++
 }
 await p.setViewportSize({width:1366,height:820})
}
const a='清蒸鲈鱼、时蔬、米饭',b='香菇鸡肉、南瓜、米饭'
async function save(p,label){
 const dialog=p.getByRole('dialog')
 await btn(dialog,label).click()
 await expect(dialog).toHaveCount(0)
 await expect(btn(p,'刷新')).toBeEnabled()
}
let elder,menuId,stayId,started=false
try{
 const admin=await login('admin')
 const current=await get(admin)
 const tomorrow=new Date(Date.parse(current.today+'T00:00Z')+86400000).toISOString().slice(0,10)
 const menu=w=>w.menus.find(m=>m.date===tomorrow&&m.slot==='LUNCH')
 if(!menu(current)){
  await btn(admin,'发布午餐').click()
  const dialog=admin.getByRole('dialog')
  await dialog.getByLabel('A 餐').fill(a)
  await dialog.getByLabel('B 餐').fill(b)
  await images(admin,'publish')
  await save(admin,'确认发布')
 }
 const before=menu(await get(admin))
 // selfservice.mjs 也会在专用测试库中发布次日午餐。只接受这两套已知样本。
 const known=[[a,b],['豆腐青菜饭','番茄面']]
 assert(known.some(([first,second])=>before.first===first&&before.second===second),
   '已存在其他菜单，停止以保护原测试数据')
 menuId=before.id
 elder=await login('elder')
 const mine=await get(elder)
 stayId=mine.residents[0].stayId
 assert(!mine.orders.some(o=>o.menuId===menuId))
 const desk=await login('desk')
 const resident=(await get(desk,'/stays')).find(s=>s.id===stayId)
 assert(resident.nurseId>=3&&resident.nurseId<=10)
 const care=await login(resident.nurseId===3?'care':'care'+(resident.nurseId-2))
 const pick=care.locator('.select-resident select')
 // 名单刷新后，已转派住户不能被静默换成其他人。仅替换这一次响应副本。
 await expect(pick.locator('option:checked')).toHaveText('请选择要代订的长者')
 await expect(pick.locator('option:checked')).toHaveJSProperty('disabled',true)
 await expect(lunch(care).getByRole('button')).toHaveCount(0)
 await pick.selectOption(String(stayId))
 await care.route(base+'/api/meals',async route=>{
   const response=await route.fetch()
   const json=await response.json()
   json.data.residents=json.data.residents.filter(r=>r.stayId!==stayId)
   assert(json.data.residents.length>0)
   return route.fulfill({response,json})
 },{times:1})
 await refresh(care)
 await expect(pick.locator('option:checked')).toHaveText('请选择要代订的长者')
 await expect(pick.locator('option:checked')).toHaveJSProperty('disabled',true)
 await expect(lunch(care).getByRole('button')).toHaveCount(0)
 await refresh(care)
 await expect(pick.locator('option:checked')).toHaveText('请选择要代订的长者')
 await expect(pick.locator('option:checked')).toHaveJSProperty('disabled',true)
 await pick.selectOption(String(stayId))
 await btn(elder,'切换特大字').click()
 await btn(elder,'午餐选择A 餐').click()
 started=true
 await save(elder,'确认订餐')
 await expect(lunch(elder)).toContainText('已订')
 await images(elder,'ordered')
 assert.equal(menu(await get(admin)).firstCount,before.firstCount+1)
 await refresh(care)
 await expect(pick).toHaveValue(String(stayId))
 await btn(care,'午餐换成B 餐').click()
 await save(care,'确认换餐')
 await refresh(admin)
 await images(admin,'count')
 const updated=menu(await get(admin))
 assert.equal(updated.firstCount,before.firstCount)
 assert.equal(updated.secondCount,before.secondCount+1)
 await refresh(elder)
 await expect(lunch(elder).locator('.ordered')).toContainText(before.second)
 const family=await login('family')
 for (const visitor of [family,desk]){
  const board=await get(visitor)
  assert(!board.orders.length&&!board.residents.length&&!('firstCount' in menu(board)))
  await expect(lunch(visitor).getByRole('button')).toHaveCount(0)
 }
 await btn(elder,'取消午餐订餐').click()
 await save(elder,'确认退餐')
 assert.equal(menu(await get(admin)).secondCount,before.secondCount)
 started=false
 assert.deepEqual(errors,[])
 console.log('膳食五角色通过，长者点餐、责任护理员换餐、院方份数、家属和前台只读、本人退餐，布局',views)
}finally{
 try{
  if(started){
   const choice=(await get(elder)).orders.find(o=>o.menuId===menuId&&o.stayId===stayId)?.choice
   if(choice) await elder.request.post(base+'/api/meals/order',{headers:{'X-Xianghe':'1'},data:{menuId,stayId,choice:'CANCEL',previous:choice,sample:false}})
  }
 }finally{await browser.close()}
}
