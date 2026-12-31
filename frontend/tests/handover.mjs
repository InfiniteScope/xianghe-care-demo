import { chromium, expect } from '@playwright/test'
import { readFileSync,mkdirSync } from 'node:fs'
import { fileURLToPath } from 'node:url'
const root=fileURLToPath(new URL('../../',import.meta.url))
const creds=Object.fromEntries(readFileSync(process.env.XH_TEST_USERS || root+'.local/v05/users.properties','utf8').trim().split(/\r?\n/).map(row=>row.split('=')))
const out=root+'.local/v05/screens/'
mkdirSync(out,{recursive:true})
const port=Number(process.env.APP_PORT || 18080)
if (port!==18080 && port!==18081) throw new Error('只在本机专用测试端口执行')
const base='http://127.0.0.1:'+port
const browser=await chromium.launch({channel:process.env.BROWSER||'msedge',headless:true})
const btn=(page,name)=>page.getByRole('button',{name,exact:true})
async function open(user,width=1366,height=820) {
  const p=await browser.newPage({viewport:{width,height}})
  p.setDefaultTimeout(6500)
  await p.route('**/*',route=>route.request().url().startsWith(base+'/') ? route.continue() : route.abort())
  await p.goto(base)
  await p.getByPlaceholder('请输入账号').fill(user)
  await p.getByPlaceholder('请输入密码').fill(creds[user])
  await btn(p,'登录').click()
  await p.locator('main h1').first().waitFor()
  return p
}
async function write(page,url,data){
  const response=await page.request.post(base+'/api'+url,{data,headers:{'X-Xianghe':'1'}})
  expect(response.status()).toBe(200)
}
async function version(page) {
  const {data}=await (await page.request.get(base+'/api/stays/17/access')).json()
  return data.families.find(f=>f.id===13).accessVersion
}
const admin=await open('admin')
const desk=await open('desk')
try {
  const elder=await open('elder',390,844)
  const family=await open('family',390,844)
  if (!await elder.locator('.large-cards button').count()) {
    await elder.locator('nav').getByText('往日记录').click()
    const home = await (await elder.request.get(base+'/api/home')).json()
    const last = home.data.records[0].happenedAt.slice(0,10)
    await elder.getByLabel('选择记录日期').fill(last)
  }
  await elder.locator('.large-cards button').first().click()
  if (await btn(elder,'这条记录有误，申请核对').count()){
    // REC-2：先打开原护理员的更正表单，再由长者申请核对同一条记录。
    const care=await open('care')
    await care.locator('nav').getByText('护理记录').click()
    await care.getByLabel('搜索护理记录').fill('P0017')
    const first=care.locator('button.note').first()
    await first.click()
    await btn(care,'更正记录').click()
    await care.getByLabel('更正原因').fill('核对原记录')
    await btn(elder,'这条记录有误，申请核对').click()
    await btn(elder,'确认申请核对').click()
    await expect(elder.getByRole('dialog')).toHaveCount(0)
    const result=care.waitForResponse(/\/api\/records\/\d+\/correct$/)
    await btn(care,'保存更正').click()
    expect((await result).status()).toBe(409)
    await expect(care.getByRole('alert')).toContainText('核对状态已变化')
    await btn(care,'关闭并刷新列表').click()
    await expect(first).toContainText('待核对')
    await first.click()
    await expect(care.getByRole('dialog')).toContainText('长者本人申请核对')
    await care.close()
    console.log('旧表单返回 409，已保留新申请并刷新原护理员待核对状态')
  } else {
    await btn(elder,'关闭').click()
    console.log('该条记录已有待办，跳过旧表单冲突，只验证交接复核')
  }
  await expect(elder.getByRole('dialog')).toHaveCount(0)
  await admin.locator('nav').getByText('长者档案').click()
  await admin.getByLabel('搜索长者').fill('P0017')
  await btn(admin,'查看').click()
  await admin.getByLabel('调整护理分工').selectOption('4')
  await btn(admin,'确认调整').click()
  await expect(admin.getByRole('dialog')).toHaveCount(0)
  const replacement=await open('care2')
  await replacement.locator('nav').getByText('更正申请').click()
  await replacement.getByLabel('搜索护理记录').fill('P0017')
  await expect(replacement.locator('button.note')).toHaveCount(0)
  await replacement.locator('nav').getByText('护理记录').click()
  await replacement.getByLabel('搜索护理记录').fill('P0017')
  await replacement.locator('button.note').filter({hasText:'待院方复核'}).first().click()
  await expect(replacement.getByRole('dialog')).toContainText('请联系本院护理主管复核')
  await expect(btn(replacement,'核对更正')).toHaveCount(0)
  await replacement.close()
  await admin.locator('nav').getByText('护理记录').click()
  await admin.getByRole('button',{name:/待院方复核 ·/}).click()
  await admin.locator('button.note').filter({hasText:'林淑兰'}).first().click()
  await btn(admin,'院方复核').click()
  await admin.getByLabel('复核原因与结论').fill('与长者和原护理员核实，确认原记录无误。')
  await admin.screenshot({path:out+'review.png'})
  await btn(admin,'提交复核').click()
  await expect(admin.getByRole('dialog')).toHaveCount(0)
  await admin.getByRole('button',{name:/待院方复核 · 0/}).waitFor()
  await btn(admin,'全部记录').click()
  await admin.getByLabel('搜索护理记录').fill('P0017')
  await admin.locator('button.note').first().click()
  await btn(admin,'查看更正历史').click()
  await expect(admin.getByRole('dialog')).toContainText('确认原记录无误')
  await admin.screenshot({path:out+'versions.png'})
  console.log('本人申请、转派、接班人只读、管理员复核、历史留存通过')
  await elder.locator('nav').getByText('我的信息').click()
  const before=await version(desk)
  await btn(elder,'撤回授权').click()
  await btn(elder,'确认撤回').click()
  await expect(elder.getByRole('dialog')).toHaveCount(0)
  const stale=await desk.request.post(base+'/api/stays/17/access/13',{
    data:{scope:'PROFILE',verified:true,accessVersion:before},headers:{'X-Xianghe':'1'}
  })
  expect(stale.status()).toBe(409)
  expect(await version(desk)).toBeGreaterThan(before)
  await family.reload()
  await expect(family.getByText('暂时没有查看权限')).toBeVisible()
  await family.screenshot({path:out+'revoked.png'})
  console.log('长者撤权后家属重新请求不可见通过')
} catch(e) {
  await admin.screenshot({path:out+'review-failure.png'})
  throw e
} finally {
  await write(admin,'/stays/17/assign',{nurseId:3})
  await write(desk,'/stays/17/access/13',{scope:'CARE',verified:true,accessVersion:await version(desk)})
  await browser.close()
}
