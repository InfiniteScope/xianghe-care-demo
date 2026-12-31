import { chromium, expect } from '@playwright/test'
import { readFileSync, mkdirSync } from 'node:fs'
import { fileURLToPath } from 'node:url'

const root=fileURLToPath(new URL('../../',import.meta.url))
const creds=Object.fromEntries(readFileSync(process.env.XH_TEST_USERS || root+'.local/v05/users.properties','utf8').trim().split(/\r?\n/).map(row=>row.split('=')))
const out=root+'.local/v05/screens/'
mkdirSync(out,{recursive:true})
const port=Number(process.env.APP_PORT || 18080)
if (port!==18080 && port!==18081) throw new Error('仅可在本机专用测试端口执行此用例')
const base='http://127.0.0.1:'+port
const browser=await chromium.launch({channel:process.env.BROWSER||'msedge',headless:true})
const pages=[]
const run=String(Date.now())
const name='模拟入住'+run.slice(-6)
const documentNo='SIM-QA-'+run
const testedDocs=new Set([documentNo,documentNo+'X',documentNo+'Y'])
const btn=(page,name)=>page.getByRole('button',{name,exact:true})
async function open(user,width=1366,height=820) {
  const p=await browser.newPage({viewport:{width,height}})
  pages.push(p)
  p.setDefaultTimeout(6500)
  await p.route('**/*',route=>route.request().url().startsWith(base+'/') ? route.continue() : route.abort())
  await p.goto(base)
  await p.getByPlaceholder('请输入账号').fill(user)
  await p.getByPlaceholder('请输入密码').fill(creds[user])
  await btn(p,'登录').click()
  await p.locator('main h1').first().waitFor()
  return p
}
const capture=(page,label)=>page.screenshot({path:out+label+'.png',animations:'disabled'})
const bed=page=>page.getByRole('button',{name:/^202-1 床/})
async function floor(page){
  await page.getByRole('button',{name:/^2 楼/}).first().click()
  await bed(page).waitFor()
}
const exact=(p,label)=>p.getByLabel(label,{exact:true})
const other=p=>p.getByRole('button',{name:/^207-2 床/})
const at=(p,path)=>p.request.get(base+'/api'+path).then(r=>r.json()).then(data=>data.data)
async function rotate(page){
  const size=page.viewportSize()
  for(const [width,height] of [[1366,820],[390,844],[844,390],[320,568]]) {
    await page.setViewportSize({width,height})
    await page.evaluate(()=>new Promise(resolve=>requestAnimationFrame(()=>requestAnimationFrame(resolve))))
    const overflow=await page.evaluate(()=>Math.max(document.documentElement.scrollWidth-innerWidth,
      ...Array.from(document.querySelectorAll('dialog'),d=>d.scrollWidth-d.clientWidth)))
    expect(overflow,'横向溢出 '+width+'×'+height).toBe(0)
  }
  await page.setViewportSize(size)
}
async function prepare(page,n,doc){
  await bed(page).click()
  await page.getByPlaceholder('请输入模拟姓名').fill(n)
  await page.getByPlaceholder('周岁').fill('75')
  await exact(page,'模拟证件号').fill(doc)
  await exact(page,'家属姓名').fill('模拟丙')
  await exact(page,'家属电话').fill('00000000001')
  await exact(page,'责任护理员').selectOption('3')
}
async function discharge(page,target,withBills=false){
  await target.click()
  await btn(page,'办理退住').click()
  const ok=btn(page,'确认退住')
  await expect(ok).toBeDisabled()
  for (const label of ['已实际搬离','已完成交接','已核对账目']) await exact(page,label).check()
  if(withBills){
    await btn(page,'有差异').click()
    await exact(page,'差异事项 1').fill('床费')
    await exact(page,'差额 1').fill('20')
    await exact(page,'已移交财务 1').check()
    await btn(page,'添加差异').click()
    await exact(page,'差异事项 2').fill('护理费')
    await expect(ok).toBeDisabled()
    await exact(page,'差额 2').fill('30.00')
    await expect(ok).toBeDisabled()
    await rotate(page)
    await expect(exact(page,'差额 1')).toHaveValue('20')
    await exact(page,'已移交财务 2').check()
    await capture(page,'checkout')
  }
  await ok.click()
  await expect(target).toContainText('空床')
}

async function testRefresh(p){
  const beds=await at(p,'/beds')
  expect(beds.length).toBe(72)
  expect(beds.filter(b=>b.state==='OCCUPIED').length).toBe(62)
  // Vue 在楼层切换动效结束前会短暂保留旧床位节点。等楼层稳定后再开始计时。
  await expect(p.locator('.desk[aria-busy="false"] .room-grid .bed')).toHaveCount(24)
  const samples=await p.evaluate(async()=>{
    const root=document.querySelector('main .desk')
    const btn=document.querySelector('.reload')
    const frames=()=>new Promise(r=>requestAnimationFrame(()=>requestAnimationFrame(r)))
    const set=[]
    for (let i=0;i<=20;i++) {
      await frames()
      const start=performance.now()
      await new Promise((resolve,reject)=>{
        const timer=setTimeout(()=>{
          obs.disconnect()
          reject(new Error('重载超时，轮次='+i+' busy='+root.getAttribute('aria-busy')+
            ' beds='+root.querySelectorAll('.room-grid .bed').length))
        },5000)
        const obs=new MutationObserver(()=>{
          if(root.getAttribute('aria-busy')==='false' && document.querySelectorAll('.room-grid .bed').length===24){
            clearTimeout(timer)
            obs.disconnect()
            resolve()
          }
        })
        obs.observe(root,{attributes:true,attributeFilter:['aria-busy'],childList:true,subtree:true})
        btn.click()
      })
      await frames()
      if(i) set.push(Math.round(performance.now()-start))
    }
    return set
  })
  console.log('72 床 62 人，预热后 20 次点击刷新至绘制（ms）',JSON.stringify(samples))
  expect(Math.max(...samples)).toBeLessThanOrEqual(2000)
}

let a
try {
  a=await open('desk')
  const b=await open('desk2',390,844)
  const lookup=a.getByRole('searchbox',{name:'查找房号、床号、姓名或档案号'})
  await lookup.fill('２０２－１')
  await expect(a.locator('.result')).toContainText('全院匹配 1 间房、1 张床')
  await expect(a.locator('.room-grid .bed')).toHaveCount(1)
  await expect(bed(a)).toBeVisible()
  await btn(a,'有入住').click()
  await expect(a.locator('.result')).toContainText('0 张床')
  await btn(a,'有空床').click()
  await rotate(a)
  await capture(a,'find-bed')
  await btn(a,'清除筛选').click()
  await btn(a,'全院').click()
  await btn(a,'有空床').click()
  const vacant=(await at(a,'/beds')).filter(x=>x.state==='FREE').length
  await expect(a.locator('.room-grid .bed')).toHaveCount(vacant)
  await expect(a.locator('.room-grid .OCCUPIED')).toHaveCount(0)
  await lookup.fill('p0017')
  await btn(a,'全部').click()
  await expect(a.locator('.room-grid .bed')).toHaveCount(1)
  await expect(a.locator('.room-grid .bed')).toContainText('林淑兰')
  await btn(a,'清除筛选').click()
  console.log('跨楼层床号、全角输入、状态交集、档案编号、清除筛选与旋转通过')
  await floor(a)
  await floor(b)
  await testRefresh(a)
  await expect(bed(a)).toContainText('空床')
  await expect(other(a)).toContainText('空床')
  await prepare(a,name+'甲',documentNo+'X')
  // 分别留空八项，房间变更会同时重置所选床位。
  const missing=[
    ['长者姓名','请填写长者姓名'],['模拟证件号','请输入模拟证件号'],['家属姓名','请填写家属姓名'],
    ['家属电话','请填写家属电话'],['护理级别','请选择护理级别'],['入住日期','请选择今天或之前的入住日期'],
    ['选择房间','请选择房间'],['选择床位','请选择床位']
  ]
  for (const [key,message] of missing){
    const field=exact(a,key)
    const select=(await field.evaluate(el=>el.tagName))==='SELECT'
    const value=await field.inputValue()
    if(select) await field.selectOption(key==='选择床位'?'0':'')
    else await field.fill('')
    await btn(a,'确认入住').click()
    await expect(a.getByRole('alert')).toContainText(message)
    if(key==='长者姓名') await capture(a,'name-required')
    if(select) await field.selectOption(value)
    else await field.fill(value)
    if(key==='选择房间') await a.locator('#reg-bed').selectOption('2021')
  }
  await rotate(a)
  expect((await at(a,'/beds')).find(row=>row.id===2021).state).toBe('FREE')
  console.log('入住八项分别留空，逐项提示且床位仍空闲')
  await prepare(b,name,documentNo)
  await rotate(b)
  await expect(b.getByPlaceholder('请输入模拟姓名')).toHaveValue(name)
  await capture(b,'registration')
  await btn(b,'确认入住').click()
  await expect(bed(b)).toContainText(name)
  await btn(a,'确认入住').click()
  await expect(a.getByRole('alert')).toContainText('已保留填写资料')
  await capture(a,'conflict')
  await a.locator('#reg-bed').selectOption('2072')
  await expect(exact(a,'模拟证件号')).toHaveValue(documentNo+'X')
  await expect(exact(a,'家属电话')).toHaveValue('00000000001')
  await btn(a,'确认入住').click()
  await expect(other(a)).toContainText(name+'甲')
  await discharge(a,other(a))
  console.log('并行填单、后提交者保留资料换床、旋转通过')
  const care=await open('care',390,844)
  await care.locator('.coverage [data-action="todo"]').click()
  await expect(care.locator('.tabs button[aria-pressed="true"]')).toHaveText('今日未记录')
  await care.getByLabel('搜索长者').fill(name)
  await btn(care.locator('.person').filter({hasText:name}),'记护理').click()
  await btn(care,'陪同散步').click()
  await care.getByLabel('照护摘要').fill('在花园里慢慢走了一圈。')
  await care.getByLabel(/内部备注/).fill('测试内部备注')
  await capture(care,'addCare')
  // 首次请求未到服务器，手动同号重试才真实提交到本机，第二次仅丢弃回执。
  const submissions=[]
  const careUrl=base+'/api/records'
  await care.route(careUrl,async route=>{
    if(route.request().method()!=='POST') return route.continue()
    submissions.push(route.request().postDataJSON())
    if(submissions.length===1) return route.abort('failed')
    if(submissions.length!==2) return route.continue()
    const response=await route.fetch()
    if(!response.ok()) return route.fulfill({response})
    await route.abort('failed')
  })
  await btn(care,'保存护理记录').click()
  await expect(care.getByRole('alert')).toContainText('核对')
  expect(submissions).toHaveLength(1)
  expect(submissions[0].requestId).toMatch(/^[a-f0-9]{8}(?:-[a-f0-9]{4}){3}-[a-f0-9]{12}$/i)
  const dialog=care.getByRole('dialog')
  await btn(dialog,'核对本次登记').click()
  await expect(dialog).toContainText('暂未查到本次登记')
  await expect(care.getByLabel('照护摘要')).toHaveValue('在花园里慢慢走了一圈。')
  expect(submissions).toHaveLength(1)
  await btn(dialog,'使用原编号重试').click()
  await expect(dialog.getByRole('alert')).toContainText('核对')
  await btn(dialog,'核对本次登记').click()
  await expect(dialog).toContainText('护理记录已保存')
  await expect(btn(dialog,'使用原编号重试')).toHaveCount(0)
  await btn(dialog,'关闭并刷新列表').click()
  await expect(dialog).toHaveCount(0)
  await expect(care.locator('.person').filter({hasText:name})).toHaveCount(0)
  await care.unroute(careUrl)
  expect(submissions).toHaveLength(2)
  expect(submissions[1]).toEqual(submissions[0])
  expect((await at(care,'/records')).filter(row=>row.stayId===submissions[0].stayId)).toHaveLength(1)
  console.log('护理登记首次未送达，弹窗核对后手动同号重试。回执丢失时原表单核对已保存，关闭同步名单，仅一条记录')
  await bed(b).click()
  await btn(b,'变更号码').click()
  await exact(b,'新号码').fill('00000000002')
  for(const label of ['已核实到场家属证件','已与长者当面确认','已拨通新号并确认本人使用']) await exact(b,label).check()
  await btn(b,'确认换号').click()
  await expect(b.getByRole('dialog')).toHaveCount(0)
  await expect(b.locator('.desk')).toHaveAttribute('aria-busy','false')
  await bed(b).click()
  await btn(b,'护理代查').click()
  await exact(b,'模拟证件号').fill(documentNo)
  await exact(b,'向家属答复').check()
  await exact(b,'家属姓名').fill('模拟丙')
  await exact(b,'实际回拨号码').fill('00000000002')
  await exact(b,'已回拨留存号码并确认本人').check()
  await btn(b,'查询护理').click()
  await expect(b.locator('.answer')).toContainText('陪同散步')
  await expect(b.getByRole('dialog')).not.toContainText(/测试内部备注|走了一圈|00000000002|SIM-QA|模拟丙/)
  await capture(b,'answer')
  await btn(b,'关闭').click()
  console.log('核证换号、回拨新号、三字段答复通过')
  const first=(await at(b,'/stays')).find(s=>s.documentNo===documentNo)
  const admin=await open('admin')
  const todayCard=admin.locator('.overview [data-action="today"]')
  const day=await admin.locator('.overview .columns button').last().getAttribute('data-day')
  const count=Number(await todayCard.locator('strong').innerText())
  await todayCard.click()
  await expect(admin.getByLabel('按护理日期筛选')).toHaveValue(day)
  await expect(admin.locator('.record-list .count')).toContainText('共 '+count+' 条')
  await admin.getByLabel('搜索护理记录').fill('S'+first.id)
  await expect(admin.locator('button.note')).toContainText('陪同散步')
  console.log('未记录名单、今日护理按概览统计日期下钻，记录数与对应入住单一致')
  await admin.locator('nav').getByText('长者档案').click()
  await admin.getByLabel('搜索长者').fill('S'+first.id)
  await btn(admin,'查看').click()
  await admin.getByLabel('调整护理分工').selectOption('4')
  await btn(admin,'确认调整').click()
  await expect(admin.getByRole('dialog')).toHaveCount(0)
  await discharge(b,bed(b),true)
  await prepare(b,name+'乙',documentNo+'Y')
  // 新长者没有个人历史，最早可选日应来自原床上一单的办结时刻。
  const checkoutDay=(await at(b,'/stays')).find(s=>s.id===first.id).dischargedAt.slice(0,10)
  const readmitDate=exact(b,'入住日期')
  await expect(readmitDate).toHaveAttribute('min',checkoutDay)
  await expect(b.locator('#admission-limit')).toContainText(checkoutDay)
  await readmitDate.fill(checkoutDay)
  await btn(b,'确认入住').click()
  await expect(bed(b)).toContainText(name+'乙')
  await discharge(b,bed(b))
  await b.locator('nav').getByText('长者档案').click()
  await b.getByLabel('搜索长者').fill('S'+first.id)
  await b.locator('.item.resident').click()
  await expect(b.locator('.ledger li')).toHaveCount(2)
  await expect(b.locator('.ledger')).toContainText('+30.00')
  console.log('对账、逐笔移交、办结腾床、最早入住日与同日复床、历史差异通过')
  await admin.locator('nav').getByText('护理记录').click()
  await btn(admin,'已退住').click()
  await admin.getByLabel('搜索护理记录').fill('S'+first.id)
  const match=admin.locator('button.note')
  await expect(match).toHaveCount(1)
  await match.click()
  await btn(admin,'登记异议').click()
  await admin.getByLabel('异议原因').fill('长者来访核对散步地点')
  await btn(admin,'确认登记').click()
  await btn(admin,'院方复核').waitFor()
  await btn(admin,'关闭').click()
  await admin.locator('nav').getByText('院务概览').click()
  await admin.locator('.overview [data-action="review"]').click()
  await expect(admin.locator('.scope button[aria-pressed="true"]')).toContainText('待院方复核')
  await expect(admin.getByLabel('按护理日期筛选')).toHaveValue('')
  await admin.getByLabel('搜索护理记录').fill('S'+first.id)
  await expect(match).toContainText('已退住')
  await match.click()
  await btn(admin,'院方复核').click()
  await admin.getByLabel('复核原因与结论').fill('经交接记录核对，补充地点')
  await admin.getByLabel('照护摘要').fill('沿桂花庭院散步一圈。')
  await btn(admin,'提交复核').click()
  await expect(admin.getByRole('dialog')).toHaveCount(0)
  await expect(match).toHaveCount(0)
  await btn(admin,'全部记录').click()
  await expect(match).toContainText('沿桂花庭院')
  await match.click()
  await btn(admin,'查看更正历史').click()
  await expect(admin.getByRole('dialog')).toContainText('核对散步地点')
  await expect(admin.getByRole('dialog')).toContainText('在花园里慢慢走了一圈。')
  await capture(admin,'history')
  console.log('换岗后退住、主管登记异议、留痕更正通过')
} catch(e) {
  for(let i=0;i<pages.length;i++) await capture(pages[i],'failed-'+i)
  throw e
} finally {
  try {
    // 只清理本轮新建而尚未退住的记录，绝不触碰原有住户。
    if(a){
      for(const row of await at(a,'/stays')) {
        if(!row.dischargedAt && testedDocs.has(row.documentNo)) {
          const movedOutOn=new Date(Date.now()+28800000).toISOString().slice(0,10)
          await a.request.post(base+'/api/stays/'+row.id+'/discharge',{headers:{'X-Xianghe':'1'},
            data:{movedOutOn,movedOut:true,handedOver:true,checked:true,hasDifferences:false,differences:[]}})
        }
      }
    }
  } finally { await browser.close() }
}
