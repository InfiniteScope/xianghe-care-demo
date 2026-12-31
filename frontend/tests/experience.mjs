// 0.5 客户端与院务工作台的只读验收。只允许在专用本机端口登录和读取。
import { chromium, expect } from '@playwright/test'
import { strict as assert } from 'node:assert'
import { readFileSync } from 'node:fs'
import { fileURLToPath } from 'node:url'

const port = Number(process.env.APP_PORT || 18080)
assert([18080, 18081].includes(port), '仅可连接本机专用测试端口 18080 或 18081')
const base = 'http://127.0.0.1:' + port
const users = fileURLToPath(new URL('../../.local/v05/users.properties', import.meta.url))
const credentials = Object.fromEntries(readFileSync(process.env.XH_TEST_USERS || users, 'utf8')
  .split(/\r?\n/).filter(s => s.includes('=')).map(s => [s.slice(0, s.indexOf('=')), s.slice(s.indexOf('=') + 1)]))
const browser = await chromium.launch({ channel: process.env.BROWSER || 'msedge', headless: true })
const errors = []
const button = (area, name) => area.getByRole('button', { name, exact: true })
const nav = (page, name) => button(page.locator('nav'), name)
const metric = (page, action) => page.locator('[data-action="' + action + '"]')
const dateInput = page => page.getByLabel('按护理日期筛选', { exact: true })

async function open(role) {
  assert(credentials[role], '测试凭据缺少 ' + role)
  const page = await browser.newPage({
    viewport: { width: 1366, height: 820 }, reducedMotion: 'reduce', serviceWorkers: 'block'
  })
  page.setDefaultTimeout(7000)
  page.on('pageerror', e => errors.push([role, e.message]))
  await page.route('**/*', route => {
    const req = route.request()
    const url = new URL(req.url())
    if (url.origin === base && (req.method() === 'GET' ||
        (req.method() === 'POST' && url.pathname === '/api/login'))) return route.continue()
    errors.push([role, '已拦截非预期请求', req.method(), url.pathname])
    return route.abort()
  })
  if (role === 'elder') {
    // 在禁止持久化偏好的浏览器中，单次会话内仍应保持字号。
    await page.addInitScript(() => {
      Object.defineProperty(window, 'localStorage', { get() { throw new DOMException('禁用存储', 'SecurityError') } })
    })
  }
  await page.goto(base)
  await page.getByPlaceholder('请输入账号').fill(role)
  await page.getByPlaceholder('请输入密码').fill(credentials[role])
  const [response] = await Promise.all([
    page.waitForResponse(base + '/api/login', {timeout:18000}),
    button(page, '登录').click()
  ])
  assert.equal(response.status(), 200, role + ' 登录')
  const { data: me } = await response.json()
  assert.equal(me?.role, role)
  await page.locator('.frame main h1').first().waitFor()
  return { page, me }
}

async function layout(page, width, height) {
  await page.setViewportSize({ width, height })
  const issues = await page.evaluate(async () => {
    await new Promise(resolve => requestAnimationFrame(() => requestAnimationFrame(resolve)))
    const fail = []
    const visible = [...document.querySelectorAll('nav button')].filter(b => b.getClientRects().length)
    if (visible.filter(b => b.getAttribute('aria-current') === 'page').length !== 1) fail.push('当前页标识不唯一')
    for (const el of [document.documentElement, document.querySelector('nav'), ...visible]) {
      if (el.scrollWidth > el.clientWidth + 1) fail.push(el.getAttribute('aria-label') || el.tagName)
    }
    for (const b of visible) {
      const rect = b.getBoundingClientRect()
      if (rect.left < -1 || rect.right > innerWidth + 1 || rect.bottom > innerHeight + 1) fail.push('导航按钮在视口之外')
      if (rect.height < 44 || rect.width < 44) fail.push('特大字点击区域不足')
      if (parseFloat(getComputedStyle(b).fontSize) < 17) fail.push('特大字未覆盖导航')
    }
    if (innerWidth >= 991) {
      const bar = document.querySelector('nav').getBoundingClientRect()
      const left = [...document.querySelectorAll('header .brand, header .campus')].map(el => el.getBoundingClientRect().right)
      if (Math.max(...left) > bar.left || bar.right > document.querySelector('header .account').getBoundingClientRect().left) {
        fail.push('导航与院名或账号重叠')
      }
    }
    return fail
  })
  assert.deepEqual(issues, [], '特大字 ' + width + '×' + height)
}

async function elder() {
  const { page } = await open('elder')
  const tools = page.getByRole('group', { name: '常用操作' })
  const size = button(page, '切换特大字')
  await expect(tools).toBeVisible()
  await expect(size).toHaveAttribute('aria-pressed', 'false')
  await size.click()
  await expect(page.locator('.frame.elder.extra')).toBeVisible()
  const sizes = [[320,568],[390,844],[396,800],[568,320],[844,390],[991,720],[1291,832],[1366,820],[1511,900]]
  for (const [w,h] of sizes) await layout(page,w,h)
  await page.setViewportSize({ width: 390, height: 844 })
  for (const [label, title, content, more] of [
    ['我的喜好','我的信息','.preferences',false],
    ['每日菜单','一周菜谱','.meals .days',false],
    ['选择或续费护理套餐','护理套餐','.plans .overview',true],
    ['外出申请','外出登记','.outings .leaving',true],
  ]) {
    await button(tools, label).click()
    await expect(page.locator('main h1')).toHaveText(title)
    await expect(page.locator(content)).toBeVisible()
    await expect(size).toHaveAttribute('aria-pressed','true')
    await expect(page.locator('main > .extra')).toHaveCSS('font-size', '24px')
    if (more) {
      const trigger = page.locator('nav .more')
      await expect(trigger).toHaveAttribute('aria-current','page')
      await expect(trigger).toHaveAccessibleName('更多，当前页面为' + title)
      await trigger.click()
      const dialog = page.getByRole('dialog',{ name:'更多服务' })
      await expect(button(dialog,title)).toHaveAttribute('aria-current','page')
      await button(dialog,'关闭').click()
      await layout(page,844,390)
      await layout(page,390,844)
    } else await expect(nav(page,title)).toHaveAttribute('aria-current','page')
    await nav(page,'今天的照护').click()
    await expect(tools).toBeVisible()
    await expect(nav(page,'更多')).not.toHaveAttribute('aria-current','page')
  }
  await size.click()
  await expect(page.locator('main > .client')).toHaveCSS('font-size','20px')
  await page.close()
  console.log('长者禁用存储后四项服务跨页字号、更多当前项与特大字布局通过，主页尺寸',sizes.length)
}

async function family() {
  const { page } = await open('family')
  const welcome = page.locator('.welcome')
  await expect(page.locator('main .shortcuts, main .preferences, main .size')).toHaveCount(0)
  if (await welcome.isVisible()) {
    await expect(button(welcome,'联系中心')).toBeVisible()
    if (await page.locator('.timeline').count()) {
      await expect(page.locator('.identity .scope')).toContainText('本次入住资料和照护摘要')
      await button(welcome,'查看共享范围').click()
      await expect(page.locator('.grant')).toContainText('本次入住的资料和照护摘要')
    } else {
      await expect(page.locator('.grant')).toContainText('未开放照护记录')
      await expect(page.locator('.diary,.trend')).toHaveCount(0)
    }
  } else {
    await expect(page.locator('.message h1')).toHaveText(/暂时没有查看权限|请选择长者/)
    await expect(page.locator('.identity,.timeline,.trend')).toHaveCount(0)
  }
  await expect(page.locator('.grant button.danger,.grants')).toHaveCount(0)
  await page.close()
  console.log('家属当前共享范围与本人操作隔离通过')
}

async function metricValue(item) {
  const text = await item.locator('.value strong').innerText()
  assert.match(text, /^\d+$/)
  return Number(text)
}

async function checkRows(area, expected) {
  const entries = area.locator('.entry')
  if (expected === 0) await expect(area.locator('.empty')).toBeVisible()
  else await expect(entries.first()).toBeVisible()
  const more = button(area, '查看更多')
  while (await more.isVisible()) {
    const before = await entries.count()
    assert(before < expected, '列表已经完整，不应继续分页')
    await more.click()
    await expect.poll(() => entries.count()).toBeGreaterThan(before)
  }
  await expect(entries).toHaveCount(expected)
  return entries
}

async function checkRecords(page, day, expected) {
  const list = page.locator('.record-list')
  await expect(dateInput(page)).toHaveValue(day)
  await expect(list.locator('.count')).toContainText('共 ' + expected + ' 条记录')
  const rows = await checkRows(list, expected)
  if (day) {
    await expect(list.locator('.scope button[aria-pressed=true]')).toHaveText('全部记录')
    const dates = await rows.locator('time').allTextContents()
    assert.equal(dates.length, expected)
    assert(dates.every(d => d.startsWith(day)), '包含其他护理日的记录')
  } else {
    await expect(list.locator('.scope button[aria-pressed=true]')).toHaveText('待院方复核 · ' + expected)
    await expect(rows.getByText('待院方复核', { exact: true })).toHaveCount(expected)
  }
}

async function admin() {
  const { page, me } = await open('admin')
  const home = async () => {
    await nav(page,'院务概览').click()
    await expect(page.locator('.overview')).toBeVisible()
  }
  const bars = page.locator('.overview .columns button[data-day]')
  await expect(bars).toHaveCount(7)
  const today = await bars.last().getAttribute('data-day')
  const count = await metricValue(metric(page, 'today'))
  await metric(page, 'today').click()
  await checkRecords(page, today, count)
  await home()
  const days = await bars.evaluateAll(list => list.slice(0,-1).map(b =>
    ({ day:b.dataset.day, count:Number(b.querySelector('b').textContent) })))
  const prior = days.sort((a,b) => b.count - a.count)[0]
  await page.locator('.overview button[data-day="' + prior.day + '"]').click()
  await checkRecords(page, prior.day, prior.count)
  await home()
  const review = metric(page,'review')
  if (me.supervisor) {
    const text = await review.innerText()
    const pending = text.includes('暂无护理异议') ? 0 : Number(text.match(/(\d+)\s*条护理异议/)?.[1])
    assert(Number.isInteger(pending), '待复核数量不明确')
    await review.click()
    await checkRecords(page,'',pending)
    await home()
  } else await expect(review).toHaveCount(0)
  const free = await metricValue(metric(page,'free'))
  await metric(page,'free').click()
  await expect(page.locator('.floors [aria-pressed=true]')).toHaveText('全部楼层')
  await expect(page.getByLabel('筛选床位状态')).toHaveValue('FREE')
  // 房间可同时有空床和已占用床，只统计其中的可用床。
  await expect(page.locator('.rooms .unit.FREE')).toHaveCount(free)
  await expect(page.locator('.rooms .room:not(:has(.unit.FREE))')).toHaveCount(0)
  await home()
  const floor = page.locator('.overview .floor').last()
  if (await floor.isVisible()) {
    const label = await floor.locator('strong').innerText()
    const beds = Number((await floor.innerText()).match(/\/\s*(\d+)\s*床/)?.[1])
    await floor.click()
    await expect(page.locator('.floors [aria-pressed=true]')).toContainText(label)
    await expect(page.getByLabel('筛选床位状态')).toHaveValue('all')
    await expect(page.locator('.rooms .unit')).toHaveCount(beds)
  }
  await page.close()
  console.log('院务今日与历史日期、房间与空床下钻通过，主管权限',me.supervisor)
}

async function care() {
  const { page } = await open('care')
  const todo = page.locator('.coverage [data-action="todo"]')
  const count = await metricValue(todo)
  await page.getByLabel('搜索长者',{exact:true}).fill('测试未匹配条件')
  await todo.click()
  const list = page.locator('.directory')
  await expect(list.locator('.tabs [aria-pressed=true]')).toHaveText('今日未记录')
  await expect(page.getByLabel('搜索长者',{exact:true})).toHaveValue('')
  await expect(list.locator('.result-count')).toContainText('共 ' + count + ' 位长者')
  const rows = await checkRows(list, count)
  await expect(rows.locator('.chip').filter({ hasText:/^今日未记录$/ })).toHaveCount(count)
  await page.close()
  console.log('护理员今日未记录下钻与清除旧查询通过')
}

try {
  await elder()
  await family()
  await admin()
  await care()
  assert.deepEqual(errors,[])
} finally {
  await browser.close()
}
