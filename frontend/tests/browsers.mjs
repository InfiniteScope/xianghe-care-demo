// 开发回归，仅连接本机实训环境。APP_PORT 默认 18080（测试库）。
import { chromium } from '@playwright/test'
import { readFileSync, mkdirSync, writeFileSync } from 'node:fs'
import { strict as assert } from 'node:assert'
import { fileURLToPath } from 'node:url'

const root = fileURLToPath(new URL('../../',import.meta.url))
const output = root+'.local/v02/screens/'
mkdirSync(output,{recursive:true})
const credentials = Object.fromEntries(readFileSync(process.env.XH_TEST_USERS || root+'.local/users.properties','utf8').trim().split(/\r?\n/).map(v=>v.split('=')))
const base = 'http://127.0.0.1:'+Number(process.env.APP_PORT||18080)
const browser = await chromium.launch({channel:process.env.BROWSER || 'msedge',headless:true})
const errors = []
const screens = []
const sizes = [[1366,820],[390,844],[844,390],[320,568],[768,1024],[1024,768]]
async function open(name) {
  const page = await browser.newPage({viewport:{width:1366,height:820}})
  page.setDefaultTimeout(5500)
  page.on('pageerror',e=>errors.push([name,e.message]))
  page.on('response',r=>{
    if(r.status()>=400 && !r.url().endsWith('/me') && r.status()!==409) errors.push([name,r.url(),r.status()])
  })
  await page.route('**/*',route=>route.request().url().startsWith(base+'/') ? route.continue() : route.abort())
  await page.goto(base)
  if(name==='family') await capture(page,'login')
  await page.getByPlaceholder('请输入账号').fill(name)
  await page.getByPlaceholder('请输入密码').fill(credentials[name])
  await page.getByRole('button',{name:'登录'}).click()
  await page.locator('main h1').first().waitFor()
  return page
}
async function capture(page,key){
  await page.getByPlaceholder('请输入账号').or(page.locator('main h1').first()).first().waitFor()
  await page.waitForTimeout(180)
  for (const [width,height] of sizes) {
    await page.setViewportSize({width,height})
    await page.evaluate(()=>new Promise(r=>requestAnimationFrame(()=>requestAnimationFrame(r))))
    const overflow=await page.evaluate(()=>document.documentElement.scrollWidth-window.innerWidth)
    if(overflow>0) errors.push([key,width,height,'横向超出',overflow])
    screens.push([key,width,height,overflow])
    if (width>=1300 || width===390 || width===844) {
      await page.screenshot({path:output+key+'-'+width+'.png',animations:'disabled'})
    }
  }
  await page.setViewportSize({width:1366,height:820})
}
try {
  for(const name of ['family','elder','desk','care','admin']) {
    const page = await open(name)
    await capture(page,name)
    const nav = page.locator('nav button')
    for(let i=1;i<await nav.count();i++) {
      await nav.nth(i).click()
      await capture(page,name+'-'+i)
    }
    if(name==='elder'){
      await page.getByLabel('切换特大字').click()
      for(let i=0;i<await nav.count();i++) {
        await nav.nth(i).click()
        await capture(page,'extra-'+i)
      }
    }
    await page.emulateMedia({ reducedMotion:'reduce' })
    await nav.first().click()
    await page.waitForTimeout(360)
    assert.equal(await page.evaluate(()=>document.getAnimations().filter(a=>a.playState==='running').length),0)
    console.log(name,'OK',await nav.count(),'views')
    await page.close()
  }
  writeFileSync(output+'results.json',JSON.stringify({screens,errors},null,2))
  console.log('布局检查',screens.length,errors)
  assert.deepEqual(errors,[])
} finally { await browser.close() }
