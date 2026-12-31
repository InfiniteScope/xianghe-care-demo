// 只读核对 18088 的本机演示。只允许登录、退出和同源 GET。晚间场景在浏览器内改响应副本。
import { chromium, expect } from '@playwright/test'
import { strict as assert } from 'node:assert'
import { readFileSync, mkdirSync } from 'node:fs'
import { fileURLToPath } from 'node:url'

const base='http://127.0.0.1:18088'
const dir=fileURLToPath(new URL('../../.local/v05/',import.meta.url))
const credentials=Object.fromEntries(readFileSync(dir+'users.properties','utf8').trim().split(/\r?\n/).map(s=>s.split('=')))
const out=dir+'daily-menu/'
mkdirSync(out,{recursive:true})
const browser=await chromium.launch({headless:true,channel:process.env.BROWSER||'msedge'})
const errors=[]
const button=(page,name)=>page.getByRole('button',{name,exact:true})
const sizes=[[1366,880],[844,390],[390,844],[320,568]]
const page=await browser.newPage({viewport:{width:1366,height:880},reducedMotion:'reduce',serviceWorkers:'block'})
page.setDefaultTimeout(8000)
page.on('pageerror',e=>errors.push(e.message))
let evening=false
await page.route('**/*',async route=>{
  const req=route.request(),url=new URL(req.url())
  if(url.origin!==base || !(req.method()==='GET'||(req.method()==='POST'&&['/api/login','/api/logout'].includes(url.pathname)))){
    errors.push(req.method()+' '+url.pathname)
    return route.abort()
  }
  if(evening && url.pathname==='/api/meals'){
    const response=await route.fetch()
    const json=await response.json(),board=json.data
    board.now=board.today+'T20:00:00'
    for(const m of board.menus) if(m.date===board.today) m.closed=true
    return route.fulfill({response,json})
  }
  return route.continue()
})
try {
  await page.goto(base)
  await page.getByPlaceholder('请输入账号').fill('elder')
  await page.getByPlaceholder('请输入密码').fill(credentials.elder)
  await button(page,'登录').click()
  const [response]=await Promise.all([page.waitForResponse(base+'/api/meals'),button(page,'每日菜单').click()])
  const {data}=await response.json()
  assert.equal(data.menus.length,21)
  assert(data.menus.every(m=>!('firstCount' in m)&&!('secondCount' in m)&&!('replaceable' in m)))
  const days=page.locator('.meals .days button')
  await expect(days).toHaveCount(7)
  await expect(days.first()).toHaveAttribute('aria-pressed','true')
  const slots=['BREAKFAST','LUNCH','DINNER']
  let layouts=0
  for(const extra of [false,true]){
    if(extra) await button(page,'切换特大字').click()
    await expect(button(page,'切换特大字')).toHaveAttribute('aria-pressed',String(extra))
    for(const [width,height] of sizes){
      await page.setViewportSize({width,height})
      for(let i=0;i<7;i++){
        await days.nth(i).click()
        await expect(days.nth(i)).toHaveAttribute('aria-pressed','true')
        const date=new Date(Date.parse(data.today+'T00:00Z')+86400000*i).toISOString().slice(0,10)
        const rows=data.menus.filter(m=>m.date===date)
        assert.deepEqual(rows.map(m=>m.slot),slots)
        for(const row of rows){
          const meal=page.locator('[data-slot="'+row.slot+'"]')
          await expect(meal.locator('.option p')).toHaveText([row.first,row.second])
          await expect(meal.locator('.example')).toHaveCount(row.sample?1:0)
          if(row.closed) await expect(meal.getByRole('button')).toHaveCount(0)
        }
        assert(await page.evaluate(()=>{
          const dates=[...document.querySelectorAll('.days button span')].map(el=>el.getBoundingClientRect())
          return document.documentElement.scrollWidth<=innerWidth+1 &&
                 dates.every((box,i)=>!i||box.left>=dates[i-1].right) &&
                 [...document.querySelectorAll('.meal,.option,.option p')].every(el=>el.scrollWidth<=el.clientWidth+1)
        }),width+'×'+height+' extra='+extra+' '+date)
        layouts++
        if(i===0){
          await page.evaluate(()=>window.scrollTo({top:0,behavior:'instant'}))
          await expect(page.locator('.toast')).toHaveCount(0)
          await page.screenshot({path:out+'today-'+width+(extra?'-xl':'')+'.png',animations:'disabled',fullPage:width>=1024})
        }
      }
    }
  }
  await Promise.all([page.waitForResponse(base+'/api/meals'),button(page,'刷新').click()])
  await expect(button(page,'刷新')).toBeEnabled()
  await expect(days.last()).toHaveAttribute('aria-pressed','true')
  // 编辑喜好时切回页面，不能因自动刷新丢失输入。本用例只改浏览器草稿。
  await page.locator('.preferences .actions button').first().click()
  const dialog=page.getByRole('dialog')
  const draft=dialog.locator('textarea').first()
  await draft.fill('草稿测试，尚未保存')
  let refreshes=0
  const count=req=>{if(req.url()===base+'/api/meals') refreshes++}
  page.on('request',count)
  await page.evaluate(()=>document.dispatchEvent(new Event('visibilitychange')))
  await expect(draft).toHaveValue('草稿测试，尚未保存')
  await page.keyboard.press('Escape')
  await expect(dialog).toHaveCount(0)
  page.off('request',count)
  assert.equal(refreshes,0)
  evening=true
  await page.reload()
  await expect(days.first()).toHaveAttribute('aria-pressed','true')
  await expect(page.locator('.meal .option p')).toHaveCount(6)
  await expect(page.locator('.servings .meal button')).toHaveCount(0)
  await expect(page.locator('.meal-header p')).toHaveText([/已截止/,/已截止/,/已截止/])
  assert.deepEqual(errors,[])
  console.log(data.today,'起 7 天、21 餐、42 道搭配，',layouts,'组日期/尺寸/字号检查通过。刷新保留日期。')
  console.log('前端模拟 20:00 重新进入仍显示今日三餐，6 套可读，0 个下单按钮。')
} finally {
  await page.request.post(base+'/api/logout',{data:{},headers:{'X-Xianghe':'1'}}).catch(()=>{})
  await browser.close()
}
