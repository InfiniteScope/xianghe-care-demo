// 只对本机演示实例进行浏览和会话测试，不写业务数据。
import { chromium, expect } from '@playwright/test'
import { strict as assert } from 'node:assert'
import { mkdirSync, readFileSync } from 'node:fs'
import { fileURLToPath } from 'node:url'

const port = Number(process.env.APP_PORT || 18080)
assert([18080,18088].includes(port))
const root = fileURLToPath(new URL('../../',import.meta.url))
const base = 'http://127.0.0.1:'+port
const output = root+'.local/v05/ui-'+port+'/'
mkdirSync(output,{recursive:true})
const password = process.env.XH_TESTER_PASSWORD
assert(password,'请在本机通过环境变量提供测试入口口令')
const credentials = Object.fromEntries(readFileSync(process.env.XH_TEST_USERS || root+'.local/v05/users.properties','utf8')
  .trim().split(/\r?\n/).map(row=>row.split('=')))
const browser = await chromium.launch({channel:process.env.BROWSER || 'msedge',headless:true})
const page = await browser.newPage({viewport:{width:1366,height:820}})
const errors=[]
page.setDefaultTimeout(6000)
page.on('pageerror',e=>errors.push(e.message))
await page.route('**/*',route=>route.request().url().startsWith(base+'/') ? route.continue() : route.abort())
const picker=page.getByRole('dialog',{name:'切换测试身份'})
const trigger=page.getByRole('button',{name:/测试模式.*切换身份/})
async function login(username,password){
  await page.getByPlaceholder('请输入账号').fill(username)
  await page.getByPlaceholder('请输入密码').fill(password)
  await page.getByRole('button',{name:'登录'}).click()
}
async function logout(){
  await page.locator('.account .open').click()
  await page.getByRole('button',{name:'退出登录'}).click()
  await expect(page.getByPlaceholder('请输入账号')).toBeVisible()
  assert.equal((await page.request.get(base+'/api/me')).status(),401)
}
let layouts=0
async function layout(width,height,screen){
  await page.setViewportSize({width,height})
  await page.evaluate(()=>new Promise(r=>requestAnimationFrame(()=>requestAnimationFrame(r))))
  const issues=await page.evaluate(()=>{
    const nodes = [document.documentElement,...document.querySelectorAll('dialog,header,.test-switch,.option,nav button')]
    const nav=document.querySelector('nav')
    if(nav && innerWidth>=991 && document.querySelector('.frame.client')){
      const bounds=nav.getBoundingClientRect()
      const left=[...document.querySelectorAll('header .test-switch,header .brand,header .campus')].map(el=>el.getBoundingClientRect().right)
      const right=document.querySelector('header .account')?.getBoundingClientRect()
      if(Math.max(...left)+6>bounds.left || (right && right.left<bounds.right+6))return ['导航重叠']
    }
    return nodes.filter(n=>n.scrollWidth>n.clientWidth+1).map(n=>n.className||n.tagName)
  })
  assert.deepEqual(issues,[],screen+' at '+width)
  layouts++
  if(screen!=='picker') await expect(page.locator('.account .role')).toBeVisible()
  if(screen) await page.screenshot({path:output+screen+'-'+width+'.png',animations:'disabled'})
}
try {
  await page.goto(base)
  await login('tester',password)
  await expect(picker.locator('.option')).toHaveCount(8)
  const list=(await (await page.request.get(base+'/api/tester/accounts')).json()).data
  assert(list.length>=135)
  const count=role=>list.filter(a=>a.role===role).length
  console.log('可切换',list.length,'长者',count('elder'),'家属',count('family'))
  assert(list.every(a=>a.links && !('passwordHash' in a)))
  const scene=picker.getByLabel('筛选测试场景')
  for (const v of ['multiple','siblings','PROFILE','NONE','CARE']) {
    await scene.selectOption(v)
    await expect(picker.locator('.option').first()).toBeVisible()
  }
  await scene.selectOption('')
  const search=picker.getByLabel('搜索测试身份')
  for (const v of ['206-1','林淑兰','P0017','城南院']){
    await search.fill(v)
    await expect(picker.locator('[data-account="elder"]')).toBeVisible()
  }
  await search.fill('')
  for(const [w,h] of [[1366,820],[390,844],[320,568],[844,390],[568,320],[1024,768]]) await layout(w,h,'picker')
  const targets = [
    ['elder','今天的照护'],['family','家人近况'],['desk','房间床位'],
    ['family0001','家人近况'],['elder0001','今天的照护'],['family-extra','家人近况'],['family0003','家人近况'],
    ['care','我的长者'],['admin','院务概览'],['desk2','房间床位'],
    ...Array.from({length:7},(_,i)=>['care'+(i+2),'我的长者'])
  ]
  for(const [username,home] of targets){
    if(!await picker.isVisible()) await trigger.click()
    if (username==='elder0001') {
      await picker.getByRole('button',{name:'同一家庭'}).click()
      await expect(picker.locator('[data-account="elder0001"]')).toBeVisible()
    }
    await search.fill(username)
    await picker.locator('[data-account="'+username+'"]').click()
    await expect(picker).toHaveCount(0)
    await expect(page.locator('nav [aria-current=page]')).toHaveText(home)
    await expect(page.locator('main h1').first()).toBeVisible()
    const {data}=await (await page.request.get(base+'/api/me')).json()
    assert(data.testMode && data.username===username && data.role===list.find(a=>a.username===username).role)
    await expect(page.locator('.account strong')).toHaveText(data.name)
    assert.equal((await page.request.get(base+'/api/audit')).status(),username==='admin'?200:403)
    if(username==='family0001'){
      await page.locator('#resident-choice').selectOption('2')
      await expect(page.locator('#resident-choice')).toHaveValue('2')
      await page.getByText('亲情关系',{exact:true}).first().click()
      await expect(page.locator('#resident-choice')).toHaveValue('2')
    }
    if(username==='family0003') await expect(page.getByText('暂时没有查看权限')).toBeVisible()
    if(['elder','family','desk','care','admin'].includes(username)){
      for(const [w,h] of [[320,568],[390,844],[844,390],[991,720],[1366,820]]) await layout(w,h,username)
      if(username==='elder'||username==='family'){
        for(const w of [1024,1290,1291,1430,1431,1440,1704,1920]) await layout(w,950,username)
      }
      await page.reload()
      await expect(trigger).toBeVisible()
      await expect(page.locator('.account strong')).toHaveText(data.name)
      await expect(picker).toHaveCount(0)
    }
  }
  await trigger.click()
  await page.keyboard.press('Escape')
  await expect(picker).toHaveCount(0)
  await logout()
  await login('admin',credentials.admin)
  await expect(page.locator('.account')).toBeVisible()
  await expect(trigger).toHaveCount(0)
  assert.equal((await page.request.get(base+'/api/tester/accounts')).status(),403)
  assert.equal((await page.request.post(base+'/api/tester/switch',{headers:{'X-Xianghe':'1'},data:{username:'elder'}})).status(),403)
  await logout()
  assert.deepEqual(errors,[])
  await login('tester',password)
  await expect(picker.locator('.option').first()).toBeVisible()
  for (const a of list) {
    const result=await page.request.post(base+'/api/tester/switch',{headers:{'X-Xianghe':'1'},data:{username:a.username}})
    assert.equal(result.status(),200)
    const response=(await result.json()).data
    assert.equal(response.id,a.id)
    if (a.role==='elder'||a.role==='family'){
      const home=(await (await page.request.get(base+'/api/home')).json()).data
      if(a.role==='elder') assert.equal(home.stay?.personId??null,a.links.find(r=>r.bed)?.personId??null)
      if(a.role==='family'){
        assert.equal(home.residents.length,a.links.filter(r=>r.scope).length)
        if (home.scope!=='CARE') assert.equal(home.records.length,0)
        assert.equal(home.grants.length,0)
      }
    }
  }
  await page.request.post(base+'/api/logout',{headers:{'X-Xianghe':'1'},data:{}})
  assert.deepEqual(errors,[])
  console.log('本机',port,'API 逐人切换',list.length,'个身份，界面切换',targets.length,'个身份、五角色刷新、',layouts,'个布局、Esc、注销和普通管理员隔离通过')
} finally { await browser.close() }
