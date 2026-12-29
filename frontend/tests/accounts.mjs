// 独立模拟库联调。只停用本轮新建的账号，按正常退住流程结束本轮入住。
import { chromium,expect } from '@playwright/test'
import { readFileSync, mkdirSync } from 'node:fs'
import { fileURLToPath } from 'node:url'
import { randomUUID } from 'node:crypto'
import { strict as assert } from 'node:assert'
assert.equal(process.env.APP_PORT,'18080')
const base='http://127.0.0.1:18080'
const root=fileURLToPath(new URL('../../',import.meta.url))
const creds=Object.fromEntries(readFileSync(process.env.XH_TEST_USERS || root+'.local/users.properties','utf8')
  .trim().split(/\r?\n/).map(r=>r.split('=')))
const output=root+'.local/v03/enrollment/'
mkdirSync(output,{recursive:true})
const browser=await chromium.launch({channel:process.env.BROWSER||'msedge',headless:true})
const errors=[]
const id=String(Date.now())
const doctor='worker'+id,elder='elder'+id,child='child'+id,doc='SIM-ACC-'+id
const password=randomUUID()
const btn=(p,name)=>p.getByRole('button',{name,exact:true})
const field=(p,name)=>p.getByLabel(name,{exact:true})
async function open(){
  const p=await browser.newPage({viewport:{width:1366,height:820}})
  p.setDefaultTimeout(6500)
  p.on('pageerror',e=>errors.push(e.message))
  await p.route('**/*',r=>r.request().url().startsWith(base+'/') ? r.continue() : r.abort())
  await p.goto(base)
  return p
}
async function login(p,user){
  await p.getByPlaceholder('请输入账号').fill(user)
  await p.getByPlaceholder('请输入密码').fill(creds[user]||password)
  await btn(p,'登录').click()
  await expect(p.locator('nav')).toBeVisible()
}
async function api(p,path,data){
  const r=data ? await p.request.post(base+'/api'+path,{data,headers:{'X-Xianghe':'1'}}) : await p.request.get(base+'/api'+path)
  assert.equal(r.status(),200,path+' HTTP '+r.status())
  return (await r.json()).data
}
async function sizes(p,key){
  assert.equal(await p.locator('.receipt').count(),0)
  for (const [width,height] of [[320,568],[390,844],[844,390],[1366,820]]) {
    await p.setViewportSize({width,height})
    await p.evaluate(()=>new Promise(r=>requestAnimationFrame(()=>requestAnimationFrame(r))))
    const clip=await p.evaluate(()=>[document.documentElement,...document.querySelectorAll('dialog')].some(x=>x.scrollWidth>x.clientWidth+1))
    assert(!clip,key+width)
    if(width!==320) await p.screenshot({path:output+key+'-'+width+'.png',animations:'disabled'})
  }
}
async function activate(p,username){
  const invite=await p.locator('.receipt code').innerText()
  await btn(p,'我已知晓').click()
  const user=await open()
  await btn(user,'激活账号 / 忘记密码').click()
  const dialog=user.getByRole('dialog')
  if(username===doctor) await sizes(user,'activation')
  await field(dialog,'登录账号').fill(username)
  await field(dialog,'一次性激活码').fill(invite)
  await field(dialog,'新密码').fill(password)
  await field(dialog,'确认新密码').fill(password)
  await btn(dialog,'设置密码并激活').click()
  await expect(dialog).toHaveCount(0)
  await login(user,username)
  return user
}
const admin=await open(),desk=await open()
try{
  await login(admin,'admin')
  await login(desk,'desk')
  await btn(admin,'账号中心').click()
  await btn(admin,'新建员工').click()
  await sizes(admin,'employee')
  await field(admin,'员工姓名').fill('模拟接待员')
  await field(admin,'登录账号').fill(doctor)
  await admin.getByLabel('员工岗位').selectOption('desk')
  await btn(admin,'下一步').click()
  await btn(admin,'确认创建').click()
  const worker=await activate(admin,doctor)
  assert.equal((await api(worker,'/me')).role,'desk')
  await field(admin,'搜索账号').fill(doctor)
  await btn(admin,'刷新账号').click()
  await admin.locator('.manage').click()
  await btn(admin,'强制下线').click()
  await btn(admin,'确认下线').click()
  await expect(admin.locator('dialog')).toHaveCount(0)
  assert.equal((await worker.request.get(base+'/api/me')).status(),401)
  console.log('院方创建员工、一次性激活、本人登录、强制下线通过')
  await desk.getByRole('button',{name:/^2 楼/}).first().click()
  await desk.getByRole('button',{name:/^202-1 床/}).click()
  await desk.getByPlaceholder('请输入模拟姓名').fill('模拟住户')
  await desk.getByPlaceholder('周岁').fill('76')
  await field(desk,'模拟证件号').fill(doc)
  await field(desk,'家属姓名').fill('回拨联系人')
  await field(desk,'家属电话').fill('00000000018')
  await field(desk,'责任护理员').selectOption('3')
  await btn(desk,'确认入住').click()
  await btn(desk,'账号与授权').click()
  await btn(desk,'开通长者账号').click()
  await field(desk,'用户名').fill(elder)
  await desk.locator('.verify input').check()
  await btn(desk,'确认开通').click()
  const resident=await activate(desk,elder)
  const stay=(await api(resident,'/home')).stay
  assert.equal(stay.name,'模拟住户')
  assert.equal(stay.shared,false)
  await btn(desk,'添加家属').click()
  await sizes(desk,'link')
  await field(desk,'用户名').fill(child)
  await field(desk,'家属姓名').fill('模拟家属')
  await field(desk,'与长者关系').fill('女儿')
  await desk.locator('.verify input').check()
  await btn(desk,'创建并关联').click()
  const family=await activate(desk,child)
  assert.equal((await api(family,'/home')).stay,null)
  await btn(desk,'刷新账号').click()
  await btn(desk,'设置授权').click()
  await desk.getByRole('radio',{name:'基本档案'}).check()
  await sizes(desk,'grant')
  await desk.locator('.verify input').check()
  await btn(desk,'保存授权').click()
  await expect(desk.locator('.family .scope')).toContainText('基本档案')
  await expect(family.locator('main')).toContainText('模拟住户',{timeout:10000})
  const profile=await api(family,'/home')
  assert.equal(profile.scope,'PROFILE')
  assert(!profile.records.length && !profile.grants.length)
  await sizes(family,'limited')
  console.log('可选本人开户、独立家属激活、关联默认无权、基本档案授权通过')
  await btn(desk,'设置授权').click()
  await desk.getByRole('radio',{name:'档案和护理摘要'}).check()
  await desk.locator('.verify input').check()
  await btn(desk,'保存授权').click()
  await expect(desk.locator('.family .scope')).toContainText('档案和护理摘要')
  assert.equal((await api(family,'/home')).scope,'CARE')
  await btn(desk,'添加家属').click()
  await btn(desk,'关联已有账号').click()
  await field(desk,'用户名').fill('family0001')
  await field(desk,'家属姓名').fill('模拟家属1')
  await field(desk,'与长者关系').fill('儿子')
  await desk.locator('.verify input').check()
  await btn(desk,'确认关联').click()
  await expect(desk.locator('.family')).toHaveCount(2)
  const other=desk.locator('.family').filter({hasText:'family0001'})
  await btn(other,'设置授权').click()
  await desk.getByRole('radio',{name:'基本档案'}).check()
  await desk.locator('.verify input').check()
  await btn(desk,'保存授权').click()
  await expect(other.locator('.scope')).toContainText('基本档案')
  await sizes(desk,'household')
  await btn(resident,'我的信息').click()
  await btn(resident,'撤回模拟家属的授权').waitFor()
  await sizes(resident,'resident')
  await btn(resident,'撤回模拟家属的授权').click()
  await btn(resident,'确认撤回').click()
  await expect(resident.locator('dialog')).toHaveCount(0)
  assert.equal((await api(family,'/home')).stay,null)
  await expect(family.getByText('暂时没有查看权限')).toBeVisible({timeout:10000})
  assert.equal((await api(resident,'/home')).grants.length,1)
  await btn(other,'解除关系').click()
  await desk.locator('.verify input').check()
  await btn(desk,'确认解除').click()
  await expect(desk.locator('.family')).toHaveCount(1)
  assert.equal((await api(resident,'/home')).grants.length,0)
  assert.deepEqual(errors,[])
  console.log('授权升级、关联已有账号、两名家属独立撤权与解除关系通过，7 个页面共 28 个布局')
}finally{
  try{
    const owned=(await api(desk,'/stays')).find(v=>v.documentNo===doc&&!v.dischargedAt)
    if(owned) await api(desk,'/stays/'+owned.id+'/discharge',{movedOut:true,handedOver:true,checked:true,
      movedOutOn:owned.admittedAt.slice(0,10),hasDifferences:false,differences:[]})
    for(const row of await api(admin,'/accounts')){
      if([doctor,elder,child].includes(row.username)) await api(admin,'/accounts/'+row.id+'/status',{active:false})
    }
  }finally{await browser.close()}
}
