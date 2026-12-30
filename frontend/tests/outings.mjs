// 仅供本机 18080、xianghe_test 专库。用五个隔离会话核验 UI、权限与保床。
import { chromium, expect } from '@playwright/test'
import { strict as assert } from 'node:assert'
import { mkdirSync, readFileSync } from 'node:fs'
import { fileURLToPath } from 'node:url'

assert.equal(process.env.APP_PORT, '18080', '只允许本机专用测试实例')
assert.ok(process.env.XH_TEST_USERS, '请提供专用模拟账号文件 XH_TEST_USERS')
const base = 'http://127.0.0.1:18080'
const users = Object.fromEntries(readFileSync(process.env.XH_TEST_USERS, 'utf8')
  .split(/\r?\n/).filter(line => line.includes('=')).map(line => {
    const split = line.indexOf('=')
    return [line.slice(0, split), line.slice(split + 1)]
  }))
const out = fileURLToPath(new URL('../../.local/v04/screens/', import.meta.url))
mkdirSync(out, {recursive:true})
const browser = await chromium.launch({channel:process.env.BROWSER || 'msedge', headless:true})
const errors = []
const button = (scope, name) => scope.getByRole('button', {name, exact:true})
const card = (p, id) => p.locator('article[data-outing-id="' + id + '"]')
const reason = '家人陪同散步 · 模拟 ' + Date.now()
let layouts = 0

async function api(p, path, data, status = 200) {
  const response = await p.request.fetch(base + '/api' + path, {
    method:data ? 'POST':'GET', data, headers:{'X-Xianghe':'1'}, maxRedirects:0
  })
  assert.equal(response.status(), status, path + ' 返回 ' + response.status())
  const body = await response.json()
  assert.equal(body.code, status === 200 ? 0 : status)
  return body.data
}

async function login(user) {
  assert.ok(users[user], '测试账号缺失 ' + user)
  const p = await browser.newPage({viewport:{width:1366,height:820}})
  p.setDefaultTimeout(8500)
  p.on('pageerror', e => errors.push(e.message))
  await p.route('**/*', route => route.request().url().startsWith(base + '/') ? route.continue() : route.abort())
  await p.goto(base)
  await p.getByPlaceholder('请输入账号').fill(user)
  await p.getByPlaceholder('请输入密码').fill(users[user])
  await button(p,'登录').click()
  await expect(p.locator('nav')).toBeVisible()
  assert.equal((await api(p, '/me')).username, user)
  return p
}

async function open(p) {
  const nav = p.locator('nav')
  if (!await button(nav, '外出登记').isVisible()) await button(nav, '更多').click()
  await button(p, '外出登记').click()
  await expect(p.getByRole('heading',{name:'外出登记',exact:true})).toBeVisible()
  await expect(p.getByRole('group',{name:'外出记录筛选'})).toBeVisible()
}

async function capture(p, label, sizes = [[1366,820],[390,844],[844,390],[320,568]]) {
  const before = p.viewportSize()
  for (const [width,height] of sizes) {
    await p.setViewportSize({width,height})
    await p.evaluate(async () => {
      await document.fonts.ready
      await new Promise(resolve => requestAnimationFrame(() => requestAnimationFrame(resolve)))
    })
    const overflow = await p.evaluate(() => Math.max(0, document.documentElement.scrollWidth-innerWidth,
      ...Array.from(document.querySelectorAll('dialog[open]'), d => d.scrollWidth - d.clientWidth)))
    assert.equal(overflow, 0, label + ' 横向溢出 ' + width + '×' + height)
    layouts++
    await p.screenshot({path:out + 'outing-' + label + '-' + width + '.png', animations:'disabled', fullPage:true})
  }
  await p.setViewportSize(before)
}

async function submit(p, path, label) {
  const modal = p.getByRole('dialog')
  const [response] = await Promise.all([
    p.waitForResponse(r => r.url() === base+'/api'+path && r.request().method() === 'POST'),
    button(modal, label).click()
  ])
  assert.equal(response.status(),200, path + ' 提交失败')
  await expect(modal).toHaveCount(0)
}

async function act(p, id, label, next) {
  await button(card(p,id), label).click()
  await expect(p.getByRole('dialog',{name:label})).toContainText(reason)
  await submit(p, '/outings/'+id+'/action', '确认办理')
  await expect(card(p,id).locator('.tag')).toHaveText(next)
}

let desk, stayId, submitted = false
const own = item => item.stayId === stayId && item.reason === reason
try {
  desk = await login('desk')
  const elder = await login('elder')
  const admin = await login('admin')
  const family = await login('family')
  await expect(button(family.locator('nav'),'外出登记')).toHaveCount(0)
  await api(family,'/outings',undefined,403)

  const initial = await api(elder,'/outings')
  assert.equal(initial.residents.length,1)
  stayId = initial.residents[0].stayId
  assert.equal(initial.outings.some(o => ['PENDING','APPROVED','AWAY'].includes(o.state)), false,
    '长者已有未结束的申请，请先核对，脚本不会改动既有申请')
  const stay = (await api(desk,'/stays')).find(s => s.id === stayId)
  assert.ok(stay && !stay.dischargedAt)
  // 仅使用 DemoLoader 的固定护理员，兼容转派后的责任人。
  assert.ok(stay.nurseId >= 3 && stay.nurseId <= 10)
  const care = await login(stay.nurseId === 3 ? 'care' : 'care'+(stay.nurseId-2))
  const bed = async () => (await api(desk,'/beds')).find(b => b.id === stay.bedId)
  const occupied = await bed()
  assert.equal(occupied?.state,'OCCUPIED')
  assert.equal(occupied.stayId,stayId)

  await open(elder)
  await button(elder,'切换特大字').click()
  await expect(button(elder,'切换特大字')).toHaveAttribute('aria-pressed','true')
  await button(elder,'申请外出').click()
  const modal = elder.getByRole('dialog',{name:'申请外出'})
  await expect(modal.getByLabel('长者',{exact:true})).toHaveValue(String(stayId))
  await modal.getByLabel('外出事由').fill(reason)
  await modal.getByLabel('陪同人').fill('模拟家属')
  await capture(elder,'apply')
  await expect(modal.getByLabel('外出事由')).toHaveValue(reason)
  submitted = true
  await submit(elder,'/outings','提交申请')
  const created = (await api(elder,'/outings')).outings.filter(own)
  assert.equal(created.length,1)
  const id = created[0].id
  await expect(card(elder,id).locator('.tag')).toHaveText('待审批')
  await expect(button(elder,'申请外出')).toHaveCount(0)
  await capture(elder,'pending')

  await open(care)
  await expect(card(care,id)).toContainText(reason)
  await expect(button(card(care,id),'同意申请')).toHaveCount(0)
  await api(care,'/outings/'+id+'/action',{action:'APPROVE'},403)
  await api(family,'/outings/'+id+'/action',{action:'CANCEL'},403)
  await expect(button(card(care,id),'取消申请')).toBeVisible()
  await capture(care,'care',[[390,844]])
  await open(admin)
  await expect(card(admin,id).locator('.tag')).toHaveText('待审批')
  await capture(admin,'approval')
  await act(admin,id,'同意申请','待离院')
  await expect(button(card(admin,id),'登记离院')).toHaveCount(0)
  await open(desk)
  await act(desk,id,'登记离院','外出中')
  await expect(card(desk,id)).toContainText('实际离院')
  await expect(button(card(desk,id),'取消申请')).toHaveCount(0)
  assert.equal(occupied.away,false)
  assert.deepEqual(await bed(), {...occupied,away:true}, '外出时仅标注离院，原床位和入住单不变')
  await capture(desk,'away')
  await button(desk,'房间床位').click()
  await button(desk,'外出中').click()
  await expect(desk.locator('.bed.away').filter({hasText:stay.name})).toContainText('外出保床')
  await expect(desk.locator('.room-grid .bed:not(.away)')).toHaveCount(0)
  await expect(desk.locator('.toast')).toHaveCount(0)
  await desk.evaluate(() => window.scrollTo({top:0, behavior:'instant'}))
  await capture(desk,'reserved')
  await open(desk)
  await button(elder,'刷新').click()
  await expect(card(elder,id).locator('.tag')).toHaveText('外出中')
  await act(desk,id,'登记返院','已返院')
  await expect(card(desk,id)).toContainText('实际返院')
  const returned = (await api(care,'/outings')).outings.find(own)
  assert.equal(returned?.state,'RETURNED')
  assert.ok(returned.leftAt && returned.returnedAt && returned.returnedAt >= returned.leftAt)
  assert.deepEqual(await bed(), occupied, '返院后床位与原单不变')
  await capture(desk,'returned')
  await button(elder,'刷新').click()
  await expect(button(elder,'申请外出')).toBeVisible()
  await button(elder,'已结束').click()
  await expect(card(elder,id).locator('.tag')).toHaveText('已返院')
  assert.deepEqual(errors,[])
  console.log('外出五角色通过，长者申请、护理员可见但无审批权、家属隔离、院方审批、前台离院保床和返院，布局',layouts)
} finally {
  try {
    // 仅收尾本轮唯一事由和入住单匹配的申请，既有记录原样保留。
    if (submitted && desk) {
      const pending = (await api(desk,'/outings')).outings.filter(own)
      for (const item of pending) {
        const action = item.state === 'AWAY' ? 'RETURN' : ['PENDING','APPROVED'].includes(item.state) ? 'CANCEL' : null
        if (action) await api(desk,'/outings/'+item.id+'/action',{action})
      }
    }
  } finally {
    await browser.close()
  }
}
