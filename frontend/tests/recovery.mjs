// 故障只在本机浏览器中模拟。除登录、注销外不允许业务写入。
import { chromium, expect } from '@playwright/test'
import { strict as assert } from 'node:assert'
import { readFileSync } from 'node:fs'
import { fileURLToPath } from 'node:url'

const port = Number(process.env.APP_PORT || 18080)
assert([18080, 18081].includes(port))
const base = 'http://127.0.0.1:' + port
const users = fileURLToPath(new URL('../../.local/v05/users.properties', import.meta.url))
const credentials = Object.fromEntries(readFileSync(process.env.XH_TEST_USERS || users,'utf8')
  .split(/\r?\n/).map(line=>line.split('=')))
const browser = await chromium.launch({ channel:process.env.BROWSER || 'msedge', headless:true })
const page = await browser.newPage({viewport:{width:1366,height:820}, serviceWorkers:'block'})
const writes = []
const button = name => page.getByRole('button',{name,exact:true})
page.setDefaultTimeout(6000)
await page.route('**/*',route=>{
  const req = route.request()
  const url = new URL(req.url())
  if (url.origin!==base) return route.abort()
  if (req.method()!=='GET') {
    writes.push(url.pathname)
    if (!['/api/login','/api/logout'].includes(url.pathname)) return route.abort()
  }
  return route.continue()
})
const failed = route => route.fulfill({status:503,contentType:'text/html',body:'Unavailable'})
try {
  await page.goto(base)
  await page.getByPlaceholder('请输入账号').fill('desk')
  await page.getByPlaceholder('请输入密码').fill(credentials.desk)
  await button('登录').click()
  await page.locator('.room-grid').waitFor()
  await page.locator('nav').getByText('长者档案').click()
  await expect(page.locator('main')).toBeFocused()
  await page.route('**/api/me',failed,{times:1})
  await page.reload()
  await expect(page.getByRole('alert')).toContainText('暂时无法连接中心')
  await expect(page.locator('main.entry')).toHaveCount(0)
  assert.equal(new URL(page.url()).hash,'#people')
  await button('重新连接').click()
  await expect(page.locator('main h1')).toHaveText('长者档案')
  // A missing asset must not make the entire document blank.
  const deskChunk=/\/assets\/Desk-[^/]+\.js$/
  let blocked=0
  await page.route(deskChunk,route=>{blocked++;return route.abort()})
  await page.reload()
  await expect(page.getByRole('alert')).toContainText('没有加载成功')
  assert.ok(blocked>0)
  await page.unroute(deskChunk)
  await button('重新打开').click()
  await expect(page.locator('main h1')).toHaveText('长者档案')
  assert.equal(new URL(page.url()).hash,'#people')
  console.log('会话读取 503、分包失败、原页重试通过')

  const open = page.locator('.account .open')
  await open.click()
  await page.keyboard.press('Tab')
  await expect(button('修改密码')).toBeFocused()
  await page.keyboard.press('Escape')
  await expect(open).toBeFocused()
  await expect(button('修改密码')).toHaveCount(0)
  await page.locator('nav').getByText('房间床位').click()
  await page.locator('.room-grid').waitFor()
  await page.keyboard.press('/')
  const search = page.getByRole('searchbox')
  await expect(search).toBeFocused()
  await search.fill('P0017')
  await expect(page.locator('.room-grid .bed')).toHaveCount(1)
  await button('紧凑列表').click()
  await expect(page.locator('.room-grid.dense .bed')).toHaveCount(1)
  for(const [width,height] of [[320,568],[844,390],[1366,820]]){
    await page.setViewportSize({width,height})
    assert.equal(await page.evaluate(()=>document.documentElement.scrollWidth-innerWidth),0)
  }
  const free = page.locator('[data-filter="FREE"]')
  const total = Number.parseInt(await free.locator('strong').innerText(),10)
  await free.click()
  await expect(page.locator('.room-grid .bed')).toHaveCount(total)
  await expect(page.locator('.room-grid .OCCUPIED')).toHaveCount(0)

  await page.route('**/api/beds',failed,{times:1})
  await button('刷新数据').click()
  await expect(page.locator('.desk .error')).toContainText('上次数据')
  await expect(page.locator('.timestamp')).toContainText('上次成功')
  await expect(button('办理入住')).toBeDisabled()
  await expect(page.locator('.bed').first()).toBeDisabled()
  await button('重试').click()
  await expect(button('办理入住')).toBeEnabled()
  await page.locator('.bed').first().click()
  const draft = page.getByPlaceholder('请输入模拟姓名')
  await draft.fill('模拟保留')
  await page.context().setOffline(true)
  await expect(button('确认入住')).toBeDisabled()
  await page.context().setOffline(false)
  await button('刷新床位').click()
  await expect(button('确认入住')).toBeEnabled()
  await expect(draft).toHaveValue('模拟保留')
  await page.keyboard.press('Escape')
  await expect(page.getByRole('dialog')).toHaveCount(0)
  await expect(page.locator('.desk[aria-busy="false"]')).toBeVisible()

  // The server session is gone. The next protected read must return to login.
  assert.equal((await page.request.post(base+'/api/logout',{data:{},headers:{'X-Xianghe':'1'}})).status(),200)
  await button('刷新数据').click()
  await page.getByPlaceholder('请输入账号').waitFor()
  assert.deepEqual(writes,['/api/login'])
  console.log('键盘、布局、全院空床、旧数据禁办、离线保留草稿、无自动重投及 401 退回通过')
} finally { await browser.close() }
