// 仅在本机 xianghe_test 创建独立的模拟入住，结束后办结并停用本轮专用账号。
import { chromium, expect } from '@playwright/test'
import { strict as assert } from 'node:assert'
import { mkdirSync, readFileSync } from 'node:fs'
import { randomUUID } from 'node:crypto'
import { fileURLToPath } from 'node:url'

assert.equal(process.env.APP_PORT,'18080')
assert.equal(process.env.DB_NAME,'xianghe_test')
const base='http://127.0.0.1:18080'
const users=Object.fromEntries(readFileSync(process.env.XH_TEST_USERS,'utf8').trim().split(/\r?\n/).map(l=>l.split('=')))
const output=fileURLToPath(new URL('../../.local/v05/selfservice/',import.meta.url))
mkdirSync(output,{recursive:true})
const browser=await chromium.launch({channel:process.env.BROWSER||'msedge',headless:true})
const errors=[]
const button=(p,name)=>p.getByRole('button',{name,exact:true})
const nav=(p,name)=>button(p.locator('nav'),name)
const dialog=p=>p.getByRole('dialog')
const plusDays=(day,n)=>new Date(Date.parse(day)+n*86400000).toISOString().slice(0,10)
let views=0

async function api(p,path,data,status=200) {
  const response=await p.request.fetch(base+'/api'+path,{method:data?'POST':'GET',headers:{'X-Xianghe':'1'},data,maxRedirects:0})
  assert.equal(response.status(),status,path+' 返回 '+response.status())
  return (await response.json()).data
}

async function login(username,password=users[username]) {
  const p=await browser.newPage({viewport:{width:1366,height:820},timezoneId:'America/Los_Angeles'})
  p.setDefaultTimeout(7000)
  p.on('pageerror',e=>errors.push(e.message))
  await p.route('**/*',r=>r.request().url().startsWith(base+'/')?r.continue():r.abort())
  await p.goto(base)
  await p.getByPlaceholder('请输入账号').fill(username)
  await p.getByPlaceholder('请输入密码').fill(password)
  await button(p,'登录').click()
  await p.locator('main h1').first().waitFor()
  return p
}

async function capture(p,label){
  const prev=p.viewportSize()
  for(const [width,height] of [[1704,1000],[1024,768],[390,844],[844,390],[320,568]]){
    await p.setViewportSize({width,height})
    await p.evaluate(async()=>{
      await document.fonts.ready
      window.scrollTo({top:0,behavior:'instant'})
      await new Promise(r=>requestAnimationFrame(()=>requestAnimationFrame(r)))
    })
    const bad=await p.evaluate(()=>[document.documentElement,...document.querySelectorAll('dialog[open],header,nav button,.preferences,.plan,.resident')]
      .filter(n=>n.scrollWidth>n.clientWidth+1).map(n=>n.className||n.nodeName))
    assert.deepEqual(bad,[],label+' 横向溢出 '+width)
    await p.screenshot({path:output+label+'-'+width+'.png',animations:'disabled'})
    views++
  }
  await p.setViewportSize(prev)
}

const doc='SIM-PLAN-'+Date.now()
const fields=['饮食喜好','忌口和注意事项','日常爱好','照护习惯']
const likes=['小米粥和玉米饼','请不要放香菜','爱听川剧和下象棋','进门前请敲门']
const card=(p,code)=>p.locator('[data-plan="'+code+'"]')
const records=p=>p.locator('[data-period]')
async function edit(p,values) {
  for(const [i,name] of fields.entries()) await dialog(p).getByRole('textbox',{name,exact:true}).fill(values[i])
}
async function save(p) {
  await button(dialog(p),'保存喜好').click()
  await expect(dialog(p)).toHaveCount(0)
}
let desk,admin,registered,stayId,day
try{
  desk=await login('desk')
  admin=await login('admin')
  const care=await login('care')
  const family=await login('family')
  const nurseId=(await api(care,'/me')).id
  const bed=(await api(desk,'/beds')).filter(x=>x.state==='FREE').at(-1)
  day=(await api(desk,'/meals')).today
  stayId=await api(desk,'/stays',{bedId:bed.id,nurseId,documentNo:doc,name:'模拟长者',age:73,gender:'女',level:'自理',
    admittedOn:day,contactName:'模拟联系人',contactPhone:'00000000001'})
  const access='/stays/'+stayId+'/access'
  registered=(await api(desk,access)).elder
  const invite=await api(desk,access+'/'+registered.id+'/invite',{verified:true})
  const password=randomUUID()
  await api(desk,'/activate',{username:registered.username,code:invite.code,password})
  const p=await login(registered.username,password)
  await button(p,'我的喜好').click()
  await button(p,'填写喜好').click()
  await edit(p,likes)
  await capture(p,'edit')
  await save(p)
  await p.reload()
  const personal=p.locator('.preferences')
  for(const like of likes) await expect(personal).toContainText(like)
  await button(p,'切换特大字').click()
  await capture(p,'preferences')
  await button(p,'修改喜好').click()
  await edit(p,['','','',''])
  await save(p)
  await button(p,'填写喜好').click()
  await edit(p,likes)
  await save(p)
  await nav(p,'一周菜谱').click()
  await expect(personal).toContainText(likes[1])
  const fresh=care.waitForResponse(r=>r.url()===base+'/api/stays' && r.status()===200)
  await care.evaluate(()=>window.dispatchEvent(new Event('focus')))
  await fresh
  await care.getByLabel('搜索长者',{exact:true}).fill(bed.label)
  await care.locator('.entry .identity').filter({hasText:'模拟长者'}).click()
  await expect(dialog(care)).toContainText(likes[3])
  await expect(button(care,'修改喜好')).toHaveCount(0)
  await button(dialog(care),'关闭').click()
  await nav(care,'一周菜谱').click()
  await care.locator('.select-resident select').selectOption(String(stayId))
  await expect(care.locator('.preferences')).toContainText(likes[1])
  const meals=await api(admin,'/meals')
  const tomorrow=plusDays(meals.today,1)
  if(!meals.menus.some(m=>m.date===tomorrow&&m.slot==='LUNCH')) {
    await api(admin,'/meals/menu',{date:tomorrow,slot:'LUNCH',first:'豆腐青菜饭',second:'番茄面'})
    await button(care,'刷新').click()
  }
  await care.getByRole('button',{name:/明天/}).click()
  await button(care,'午餐选择A 餐').click()
  await expect(dialog(care)).toContainText(likes[1])
  await button(dialog(care),'关闭').click()
  for(const page of [family,desk]){
    await expect(nav(page,'护理套餐')).toHaveCount(0)
    await api(page,'/care-plans',undefined,403)
    await api(page,'/preferences/'+stayId,undefined,403)
  }
  console.log('长者填写、重载、清空、重填、跨页，责任护理员档案及代订提醒，家属和前台隔离通过')
  await nav(p,'今天的照护').click()
  await button(p,'选择或续费护理套餐').click()
  await expect(p.locator('[data-plan]')).toHaveCount(3)
  await expect(button(p,'切换特大字')).toHaveAttribute('aria-pressed','true')
  await capture(p,'plans')
  await button(card(p,'DAILY'),'选择套餐').click()
  await expect(dialog(p)).toContainText('模拟支付 ¥198')
  await button(dialog(p),'取消').click()
  assert.equal((await api(p,'/care-plans')).residents[0].periods.length,0)
  await button(card(p,'COMPANY'),'选择套餐').click()
  await expect(dialog(p)).toContainText('模拟支付 ¥328')
  await capture(p,'confirm')
  await button(dialog(p),'确认模拟支付').click()
  await expect(records(p)).toHaveCount(1)
  await expect(p.locator('[data-current]')).toContainText('陪伴时光')
  await button(p,'续费当前套餐').click()
  await expect(dialog(p)).toContainText('确认续费')
  await button(dialog(p),'取消').click()
  await button(card(p,'COMFORT'),'下期更换').click()
  await expect(dialog(p)).toContainText('本期仍使用')
  await button(dialog(p),'取消').click()
  await button(card(p,'COMPANY'),'续费').click()
  const date=(await api(p,'/care-plans')).residents[0].periods[0].endOn
  await expect(dialog(p)).toContainText(plusDays(date,1)+' 至 '+plusDays(date,30))
  await button(dialog(p),'确认模拟支付').click()
  await expect(records(p)).toHaveCount(2)
  await p.reload()
  await expect(p.locator('[data-upcoming]')).toContainText('陪伴时光')
  await expect(p.locator('[data-plan] button')).toHaveCount(0)
  await capture(p,'renewed')
  await p.setViewportSize({width:390,height:844})
  await nav(p,'今天的照护').click()
  await nav(p,'更多').click()
  await button(dialog(p),'护理套餐').click()
  await expect(records(p)).toHaveCount(2)
  for(const staff of [admin,care]){
    await nav(staff,'护理套餐').click()
    await staff.getByLabel('搜索长者、床位或套餐').fill(bed.label)
    await button(staff.locator('[data-resident="'+stayId+'"]'),'查看详情').click()
    await expect(records(staff)).toHaveCount(2)
    if(staff===care) await expect(dialog(staff)).not.toContainText('¥')
    else await expect(dialog(staff)).toContainText('模拟支付 ¥328')
    await expect(button(staff,'确认模拟支付')).toHaveCount(0)
    await capture(staff,staff===care?'care-details':'admin-details')
  }
  assert.deepEqual(errors,[])
  console.log('取消不下单、开通、下期更换预览、续费接续、刷新、移动入口和两种员工权限通过，布局',views)
} finally {
  try{
    if(stayId && (await api(desk,'/stays')).some(s=>s.id===stayId&&s.documentNo===doc&&!s.dischargedAt)){
      await api(desk,'/stays/'+stayId+'/discharge',{movedOut:true,handedOver:true,checked:true,movedOutOn:day,hasDifferences:false,differences:[]})
      if(registered) await api(admin,'/accounts/'+registered.id+'/status',{active:false})
    }
  } finally {await browser.close()}
}
