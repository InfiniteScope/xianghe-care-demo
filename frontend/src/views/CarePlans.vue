<script setup lang="ts">
import { computed, nextTick, onMounted, onUnmounted, ref } from 'vue'
import { CalendarDays, Check, CircleCheck, HeartHandshake, RefreshCw, Search, Sprout, Sun, Type } from 'lucide-vue-next'
import { api, toast } from '../api'
import type { Me, CarePlan, PlanAction, PlanResident, PlanBoard } from '../types'
import Modal from '../components/Modal.vue'
import GardenSprig from './client/GardenSprig.vue'
import { addDays, stayDays } from './client/dates'
import { stayCode } from './desk/people'
import PlanHistory from './plans/PlanHistory.vue'

const props = defineProps<{ me:Me }>()
const elder = computed(()=>props.me.role==='elder')
const extra = ref(false)
const loading = ref(false)
const saving = ref(false)
const error = ref('')
const board = ref<PlanBoard>()
const overview = ref<HTMLElement>()
const today = computed(()=>board.value?.today ?? '')
const icons:Record<string,typeof Sun> = { DAILY:Sun, COMPANY:Sprout, COMFORT:HeartHandshake }
const actions = { START:'开通', RENEW:'续费', SWITCH:'更换' }
const buttons = { START:'选择套餐', RENEW:'续费', SWITCH:'下期更换' }

function describe(resident:PlanResident) {
  const active = resident.periods.find(p=>p.startOn<=today.value && p.endOn>=today.value)
  const next = resident.periods.find(p=>p.startOn>today.value)
  const daysLeft = active ? stayDays(today.value,active.endOn) : 0
  const due = !!active && daysLeft<=7 && !next
  const status = active ? (due ? '即将到期' : '使用中') : resident.periods.length ? '已到期' : '未开通'
  return { ...resident, active, next, daysLeft, status, due }
}
const residents = computed(()=>(board.value?.residents ?? []).map(describe))
const self = computed(()=>elder.value ? residents.value[0] : undefined)
const currentPlan = computed(()=>board.value?.plans.find(plan=>plan.code===self.value?.active?.code))
const query = ref('')
const filter = ref('全部')
const categories = ['全部','即将到期','使用中','已到期','未开通']
const counts = computed(()=>categories.map(label=>({
  label, count:residents.value.filter(r=>label==='全部' || r.status===label).length
})))
const shown = computed(()=>{
  const match = query.value.trim().normalize('NFKC').toLowerCase()
  return residents.value.filter(r=>
    (filter.value==='全部'|| r.status===filter.value) &&
    [r.bed,r.name,stayCode(r.stayId),r.active?.name,r.next?.name].some(s=>s?.toLowerCase().includes(match))
  ).sort((a,b)=>Number(b.due)-Number(a.due) || (a.due && b.due ? a.daysLeft-b.daysLeft : 0))
})
const detailId = ref<number>()
const detail = computed(()=>residents.value.find(r=>r.stayId===detailId.value))

interface Confirmation {
  action: PlanAction
  stayId: number
  previousId: number
  requestId: string
  plan: CarePlan
  start: string
  end: string
  expectedToday: string
}
const choice = ref<Confirmation>()

function actionFor(plan:CarePlan):PlanAction {
  const active = self.value?.active
  return !active ? 'START' : active.code===plan.code ? 'RENEW' : 'SWITCH'
}

function select(plan:CarePlan) {
  const person = self.value
  if (!person || person.next || choice.value || saving.value || loading.value) return
  const start = person.active ? addDays(person.active.endOn,1) : today.value
  choice.value = {
    action:actionFor(plan), stayId:person.stayId, previousId:person.periods[0]?.id ?? 0,
    requestId:crypto.randomUUID(), plan, start, end:addDays(start,plan.days-1), expectedToday:today.value
  }
}

function toggleSize() {
  extra.value = !extra.value
  try { localStorage.setItem('xianghe.extraText',String(extra.value)) } catch { /* 仅本页生效 */ }
}

let disposed = false
async function refresh() {
  if (disposed || loading.value || saving.value || choice.value) return
  loading.value = true
  error.value = ''
  try {
    const result = await api<PlanBoard>('/care-plans')
    if (disposed) return
    board.value = result
    if (detailId.value && !detail.value) {
      detailId.value = undefined
      toast('在住名单已更新，请重新核对')
    }
  } catch(e) {
    detailId.value = undefined
    board.value = undefined
    error.value = (e as Error).message
  } finally { loading.value = false }
}

async function submit() {
  if (saving.value || !choice.value) return
  saving.value = true
  const { action, stayId, plan, previousId, requestId, expectedToday } = choice.value
  try {
    await api('/care-plans',{ action, stayId, code:plan.code, previousId, requestId, expectedToday })
    if (!disposed) toast(actions[action]+'成功，未实际扣款')
  } catch(e) {
    if (!disposed) toast((e as Error).message)
  } finally {
    saving.value = false
    choice.value = undefined
    // 包括旧选项冲突、断网和超时。先回读，不盲目重发。
    await refresh()
    await nextTick()
    if (!disposed && !document.hidden) {
      overview.value?.focus({preventScroll:true})
      window.scrollTo(0,0)
    }
  }
}

function checkVisible() {
  if (!document.hidden) void refresh()
}
let timer:number
onMounted(()=>{
  try { extra.value = localStorage.getItem('xianghe.extraText')==='true' } catch { /* 默认大字 */ }
  void refresh()
  timer = window.setInterval(checkVisible,30000)
  document.addEventListener('visibilitychange',checkVisible)
})
onUnmounted(()=>{
  disposed = true
  window.clearInterval(timer)
  document.removeEventListener('visibilitychange',checkVisible)
})
</script>

<template>
  <div class="plans stack" :class="{large:elder,extra:elder&&extra}">
    <div class="split head">
      <h1>护理套餐</h1>
      <div class="row">
        <button v-if="elder" class="link" :aria-pressed="extra" aria-label="切换特大字" @click="toggleSize">
          <Type :size="18"/>{{ extra?'大字':'特大字' }}
        </button>
        <button class="btn outline" :disabled="loading||saving" @click="refresh"><RefreshCw :size="17"/>刷新</button>
      </div>
    </div>
    <p v-if="error" role="alert" class="error">{{ error }}</p>
    <p v-else-if="!board" class="empty">正在读取护理套餐…</p>

    <template v-else-if="elder">
      <p v-if="!self" class="card empty">当前没有在住记录。办理入住后可在这里选择护理套餐。</p>
      <template v-else>
        <section ref="overview" tabindex="-1" class="overview card" aria-live="polite">
          <GardenSprig class="sprig"/>
          <div v-if="self.active" data-current>
            <div class="row current-title">
              <CircleCheck aria-hidden="true"/>
              <h2>{{ self.active.name }}</h2>
              <span class="tag" :class="{soon:self.due}">{{ self.daysLeft===1?'今天到期':'含今天还剩 '+self.daysLeft+' 天' }}</span>
            </div>
            <p><time>{{ self.active.startOn }}</time> 至 <time>{{ self.active.endOn }}</time></p>
            <p v-if="self.next" data-upcoming><b>下一期 · {{ self.next.name }}</b>　<span><time>{{ self.next.startOn }}</time> 至 <time>{{ self.next.endOn }}</time></span></p>
            <p v-else>下期从 <time>{{ addDays(self.active.endOn,1) }}</time> 开始，可续费或换一款。</p>
          </div>
          <div v-else>
            <h2 v-if="self.periods.length">上期「{{ self.periods[0].name }}」已到期</h2>
            <h2 v-else>选一份适合自己的日常照护</h2>
            <p>选择一款，今天生效。可提前续费或更换下期套餐。</p>
          </div>
          <p class="notice">仅模拟办理，不会实际扣款，也不会自动续费。</p>
          <button v-if="currentPlan && !self.next" class="btn renew" :disabled="saving || loading"
            @click="select(currentPlan)">续费当前套餐</button>
        </section>

        <div class="catalog">
          <article v-for="plan in board.plans" :key="plan.code" class="plan card" :data-plan="plan.code"
            :class="{selected:self.active?.code===plan.code}">
            <div class="row">
              <span class="mark"><component :is="icons[plan.code] || HeartHandshake" aria-hidden="true" :size="26"/></span>
              <h2>{{ plan.name }}</h2>
            </div>
            <p class="muted">{{ plan.description }}</p>
            <p class="price"><strong>¥{{ plan.priceFen/100 }}</strong> / {{ plan.days }} 天</p>
            <ul>
              <li v-for="service in plan.services" :key="service">
                <Check aria-hidden="true" :size="19"/>{{ service }}
              </li>
            </ul>
            <button v-if="!self.next" class="btn" :class="{outline:self.active && self.active.code!==plan.code}"
              :disabled="saving || loading" @click="select(plan)">{{ buttons[actionFor(plan)] }}</button>
            <p v-else-if="self.next.code===plan.code || self.active?.code===plan.code" class="tag">
              {{ self.next.code===plan.code ? (self.active?.code===plan.code ? '已续费' : '下期使用') : '本期使用' }}
            </p>
          </article>
        </div>
        <p v-if="self.next" class="muted">下期套餐已安排，生效后可再办理续费或更换。</p>
        <PlanHistory v-if="self.periods.length" class="card" :periods="self.periods" :plans="board.plans" :today="today"/>
      </template>
    </template>

    <template v-else>
      <section class="card roster stack">
        <div class="split controls">
          <h2>{{ me.role==='care'?'我负责的长者':'本院在住长者' }}</h2>
          <label class="search">
            <Search :size="19" aria-hidden="true"/>
            <input type="search" aria-label="搜索长者、床位或套餐" placeholder="长者、床位、入住单号或套餐" v-model="query"/>
          </label>
        </div>
        <p class="muted">仅供查看。未来 7 天内到期且尚未安排下期的长者优先显示，含今天。</p>
        <div class="filters" role="group" aria-label="套餐状态">
          <button v-for="item in counts" :key="item.label" :aria-pressed="filter===item.label" @click="filter=item.label">
            {{ item.label }} <b>{{ item.count }}</b>
          </button>
        </div>
        <div>
          <p v-if="!shown.length" class="empty">{{ residents.length ? '没有符合条件的长者，请调整筛选。' : '暂无在住长者。' }}</p>
          <article v-for="r in shown" :key="r.stayId" :data-resident="r.stayId" class="resident">
            <div><h3>{{ r.name }}</h3><p class="muted">{{ r.bed }} 床 · {{ stayCode(r.stayId) }}</p></div>
            <span class="tag" :class="{soon:r.due,off:!r.active}">{{ r.status }}</span>
            <div>
              <b v-if="r.active">{{ r.active.name }} · 至 {{ r.active.endOn }}</b>
              <p v-else-if="r.periods.length">{{ r.periods[0].name }} · {{ r.periods[0].endOn }} 到期</p>
              <p v-else class="muted">暂无套餐</p>
              <p v-if="r.next" class="muted">下期 {{ r.next.name }} · {{ r.next.startOn }} 起</p>
            </div>
            <button class="link" @click="detailId=r.stayId">查看详情</button>
          </article>
        </div>
      </section>
      <Modal v-if="detail" title="套餐详情" @close="detailId=undefined">
        <div class="stack">
          <h3>{{ detail.name }} · {{ detail.bed }} 床</h3>
          <div v-if="detail.active" data-current>
            <b>{{ detail.active.name }} · 使用中</b>
            <p class="muted">{{ board.plans.find(p=>p.code===detail?.active?.code)?.services.join('、') }}</p>
          </div>
          <p v-if="detail.next" data-upcoming>下期 {{ detail.next.name }} · {{ detail.next.startOn }} 起</p>
          <PlanHistory :periods="detail.periods" :plans="board.plans" :today="today"/>
        </div>
      </Modal>
    </template>

    <Modal v-if="choice && self" :title="'确认'+actions[choice.action]" @close="!saving && (choice=undefined)">
      <div class="stack confirm">
        <h3>{{ self.name }} · {{ choice.plan.name }}</h3>
        <p>{{ choice.plan.services.join('、') }}</p>
        <div class="details">
          <p class="row"><CalendarDays :size="20" aria-hidden="true"/>{{ choice.action==='START'?'今天生效':'下期生效' }} · {{ choice.plan.days }} 天</p>
          <p><time>{{ choice.start }}</time> 至 <time>{{ choice.end }}</time></p>
          <p v-if="choice.action==='SWITCH'">本期仍使用「{{ self.active?.name }}」。</p>
        </div>
        <strong>模拟支付 ¥{{ choice.plan.priceFen/100 }}</strong>
        <p>不会实际扣款，也不会自动续费。</p>
        <div class="actions">
          <button class="btn outline" :disabled="saving" @click="choice=undefined">取消</button>
          <button class="btn" :disabled="saving" @click="submit">{{ saving ? '正在办理…':'确认模拟支付' }}</button>
        </div>
      </div>
    </Modal>
  </div>
</template>

<style scoped>
.plans{gap:20px;overflow-wrap:anywhere}
.large{font-size:19px}
.large.extra{font-size:23px}
.large h2,.large h3{font-size:1.17em}
.large .btn,.large .link{min-height:52px}
.head,.controls,.current-title{flex-wrap:wrap}
.overview{padding:24px 26px;background:linear-gradient(100deg,#f8f9ef,#ebf4e5);position:relative;isolation:isolate}
.overview p{margin-top:6px}
.renew{margin-top:14px}
time{white-space:nowrap}
[data-upcoming] span{display:inline-block;max-width:100%}
.overview h2,.current-title{color:var(--strong)}
.current-title .tag{background:white;font-size:.9em}
.tag.soon{background:#fff0d7;color:#875010}
.sprig{position:absolute;z-index:-1;bottom:0;right:8px;width:clamp(104px,15%,182px)}
.notice{font-size:.94em;color:#61502e}
.catalog{display:grid;grid-template-columns:repeat(3,minmax(0,1fr));gap:16px}
.plan{display:flex;flex-direction:column;gap:12px}
.plan.selected{border-color:#529479;box-shadow:inset 0 0 0 1px #529479}
.plan[data-plan="DAILY"] .mark{background:#fff1d9;color:#946015}
.plan[data-plan="COMFORT"] .mark{background:#faeae2;color:#9d4d2a}
.mark{color:var(--strong);background:var(--soft);border-radius:15px;padding:11px}
.price{color:var(--sub)}
.price strong{font-size:1.47em;color:var(--strong)}
.plan ul{list-style:none;display:grid;gap:9px;padding:15px 0 0;margin:0 0 8px;border-top:1px solid var(--line)}
.plan li{display:flex;align-items:flex-start;gap:8px}
.plan li svg{margin-top:calc(.775em - 9px);color:var(--g)}
.plan .btn,.plan .tag{margin-top:auto}
.plan .tag{min-height:50px;font-size:1em}
.confirm{font-size:1em}
.details{padding:16px;border-radius:14px;background:var(--soft);color:var(--strong)}
.details p+p{margin-top:6px}
.actions{display:flex;gap:10px;flex-wrap:wrap}
.actions .outline{flex:1 1 88px}
.actions .btn:not(.outline){flex:2 1 175px}
.search{position:relative;flex:0 1 360px;color:var(--sub)}
.search svg{position:absolute;left:12px;top:14px}
.search input[type=search]{padding-left:40px}
.filters{display:flex;flex-wrap:wrap;gap:8px}
.filters button{min-height:44px;border-radius:13px;padding:6px 13px;background:#f2f6f4;color:var(--sub)}
.filters b{margin-left:5px}
.filters button[aria-pressed=true]{background:var(--g);color:white}
.resident{display:grid;align-items:center;gap:14px;grid-template-columns:minmax(150px,1fr) 90px minmax(0,2fr) auto;padding:15px 0;border-top:1px solid var(--line)}
.resident .tag{justify-self:start}
.resident .off{background:#f0f3f2;color:var(--sub)}
.resident .link{min-height:44px}
@media(prefers-reduced-motion:no-preference){
  .plan{animation:appear .26s var(--ease) backwards}
  .plan:nth-child(2){animation-delay:.04s}
  .plan:nth-child(3){animation-delay:.08s}
}
@media(min-width:821px){
  .overview{padding-right:19%}
  .plan .muted{min-height:3.1em}
  @supports (grid-template-rows:subgrid){
    .plan{display:grid;grid-row:span 5;grid-template-rows:subgrid}
    .plan .muted{min-height:0}
  }
}
@media(max-width:1000px){.catalog{gap:10px}.plan{padding:15px}}
@media(max-width:820px){
  .sprig{opacity:.15}
  .catalog{grid-template-columns:minmax(0,1fr);gap:15px}
  .plan{display:grid;align-items:center;grid-template-columns:minmax(0,1fr) auto}
  .plan .muted,.plan ul{grid-column:1/-1}
  .plan .price{grid-row:1;grid-column:2}
  .plan .btn,.plan .tag{grid-column:1/-1}
  .overview{padding:18px}
}
@media(max-width:680px){
  .resident{grid-template-columns:minmax(0,1fr) auto;gap:8px}
  .resident .tag{justify-self:end}
  .head>.row{gap:8px}
  .head .btn,.head .link{font-size:16px;min-height:44px}
  .search{flex-basis:100%}
  .plan{display:flex;align-items:stretch}
  .details{padding:12px}
}
</style>
