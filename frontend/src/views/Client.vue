<script setup lang="ts">
import { computed, defineAsyncComponent, nextTick, onMounted, onUnmounted, ref, watch } from 'vue'
import { BookHeart, CheckCircle2, ChevronRight, CloudOff, Copy, LockKeyhole,
  Phone, RefreshCw, ShieldCheck, Sun, Type, UsersRound } from 'lucide-vue-next'
import type { Summary as Care, Home, Me, ResidentOption } from '../types'
import { api, toast } from '../api'
import { extra, toggleSize } from '../elderText'
import Modal from '../components/Modal.vue'
import CareList from './client/CareList.vue'
import GrantList from './client/GrantList.vue'
import { familyHome, grantLabel, residentLabel, selectedStays } from './client/familyAccess'
import WelcomePanel from './client/WelcomePanel.vue'
import ResidentServices from './client/ResidentServices.vue'
import GardenSprig from './client/GardenSprig.vue'
import DayPicker from './client/DayPicker.vue'
import ResidentCard from './client/ResidentCard.vue'
import WeekSummary from './client/WeekSummary.vue'
import { dayLabel, localTime, todayInChina, weekday } from './client/dates'

const props = defineProps<{ me: Me; page: string }>()
const emit = defineEmits<{ navigate: [page: 'calendar' | 'profile' | 'meals' | 'care-plans' | 'outings'] }>()
const ResidentPreferences = defineAsyncComponent(() => import('../components/ResidentPreferences.vue'))
const elder = computed(() => props.me.role === 'elder')
const home = ref<Home>()
const stay = computed(() => home.value?.stay)
const residents = ref<ResidentOption[]>([])
const selectedId = ref(selectedStays.get(props.me))
const currentResident = computed(() => residents.value.find(person => person.stayId === stay.value?.id))
const profileOnly = computed(() => !elder.value && home.value?.scope !== 'CARE')
const grants = computed(() => home.value?.grants ?? [])
const revokeTarget = ref<number | 'all'>()
const targetGrant = computed(() => grants.value.find(item => item.accountId === revokeTarget.value))
const today = ref(todayInChina())
const chosen = ref('')
const listHeading = ref<HTMLElement>()
const loading = ref(false)
const loadError = ref('')
const actionError = ref('')
const saving = ref(false)
const panel = ref<'contact' | 'share' | 'revoke' | 'record' | 'verify'>()
const recordId = ref<number>()
const record = computed(() => home.value?.records.find(item => item.id === recordId.value))

// 仅在内存中按实际照护时间分组。客户端从 /home 取得可共享的摘要。
const grouped = computed(() => {
  const groups = new Map<string, Care[]>()
  for (const item of home.value?.records ?? []) {
    const date = item.happenedAt.slice(0, 10)
    if (!groups.has(date)) groups.set(date, [])
    groups.get(date)!.push(item)
  }
  for (const rows of groups.values()) {
    rows.sort((a, b) => b.happenedAt.localeCompare(a.happenedAt) || b.id - a.id)
  }
  return groups
})
const counts = computed(() => new Map(Array.from(grouped.value, ([date, rows]) => [date, rows.length])))
const recent = computed(() => grouped.value.get(today.value) || [])
// 首页展示最近有记录的服务日。跨年时带上年份，避免把历史记录误作今天的照护。
const day = computed(() => {
  if (chosen.value) return chosen.value
  if (props.page !== 'home' || recent.value.length) return today.value
  let latest = ''
  for (const date of grouped.value.keys()) if (date > latest) latest = date
  return latest || today.value
})
const dayTitle = computed(() => {
  if (day.value === today.value) return '今日照护'
  const year = day.value.slice(0, 4)
  return (year === today.value.slice(0, 4) ? '' : year + '年') + dayLabel(day.value) + '的照护'
})
const shown = computed(() => grouped.value.get(day.value) || [])
const modalTitle = computed(() => {
  switch (panel.value) {
    case 'record': return '照护详情'
    case 'verify': return '申请核对'
    case 'share': return '家属授权'
    case 'revoke': return '撤回家属授权'
    default: return '联系前台'
  }
})

function closePanel() {
  panel.value = undefined
  actionError.value = ''
  recordId.value = undefined
  revokeTarget.value = undefined
}

function confirmRevoke(target: number | 'all') {
  revokeTarget.value = target
  panel.value = 'revoke'
}

function openRecord(item: Care) {
  recordId.value = item.id
  panel.value = 'record'
}

async function viewDay(value: string) {
  chosen.value = value
  await nextTick()
  listHeading.value?.focus({ preventScroll: true })
  listHeading.value?.scrollIntoView({ block: 'nearest' })
}

function onError(error: unknown) {
  return error instanceof Error ? error.message : '暂时无法连接中心，请稍后重试。'
}

// 切换长者时先清空旧档案及详情。切换账号、离开页面或失联时连同可选名单一起清空。
let timer: number
let permissionsTimer: number
let checking = false
let generation = 0
function clearHome(keepOptions = false) {
  ++generation
  loading.value = false
  chosen.value = ''
  home.value = undefined
  loadError.value = ''
  if (!keepOptions) residents.value = []
  closePanel()
}

function switchResident(event: Event) {
  const id = Number((event.target as HTMLSelectElement).value)
  if (elder.value || !residents.value.some(person => person.stayId === id)) return
  clearHome(true)
  selectedId.value = id
  selectedStays.set(props.me, id)
  void refresh()
}

async function refresh() {
  if (saving.value || document.hidden) return
  const version = ++generation
  const requested = elder.value ? undefined : selectedId.value
  loading.value = true
  try {
    const result = await api<Home>(requested === undefined ? '/home' : '/home?stayId=' + requested)
    if (version !== generation) return
    const visible = elder.value ? result : familyHome(result, requested)
    today.value = todayInChina()
    if (stay.value?.id !== visible.stay?.id || home.value?.scope !== visible.scope) {
      chosen.value = ''
      if (panel.value !== 'contact') closePanel()
    }
    if (panel.value === 'revoke' && JSON.stringify(grants.value) !== JSON.stringify(visible.grants)) {
      closePanel()
      toast('家属授权已变更，请重新确认')
    }
    if (!elder.value) {
      residents.value = visible.residents
      // 初次加载也记住服务端选中的入住单，避免下一次轮询静默切至另一人。
      if (visible.stay) {
        selectedId.value = visible.stay.id
        selectedStays.set(props.me, visible.stay.id)
      }
    }
    home.value = visible
    if (recordId.value !== undefined && !record.value) closePanel()
    loadError.value = ''
  } catch (error) {
    if (version !== generation) return
    clearHome()
    loadError.value = onError(error)
  } finally {
    if (version === generation) loading.value = false
  }
}

watch(() => props.me, me => {
  clearHome()
  saving.value = false
  selectedId.value = selectedStays.get(me)
  void refresh()
}, { flush: 'sync' })

function onVisibilityChange() {
  if (!document.hidden) void refresh()
  else if (!elder.value) clearHome()
}

// 高频检查仅核对授权，避免反复下载整次入住的护理历史。
async function checkAccess() {
  if (elder.value || document.hidden || loading.value || checking || !home.value) return
  const version = generation
  checking = true
  try {
    const latest = await api<ResidentOption[]>('/home/permissions')
    if (version !== generation) return
    if (JSON.stringify(latest) !== JSON.stringify(residents.value)) {
      clearHome()
      await refresh()
    }
  } catch (e) {
    if (version === generation) {
      clearHome()
      loadError.value = onError(e)
    }
  } finally {checking = false}
}

onMounted(() => {
  void refresh()
  document.addEventListener('visibilitychange', onVisibilityChange)
  if (!elder.value) permissionsTimer=window.setInterval(checkAccess,5000)
  timer = window.setInterval(() => { if (!loading.value) void refresh() }, 30000)
})
onUnmounted(() => {
  ++generation
  window.clearInterval(timer)
  window.clearInterval(permissionsTimer)
  document.removeEventListener('visibilitychange', onVisibilityChange)
})

async function submit() {
  if (saving.value || !elder.value || !stay.value) return
  const revoke = panel.value === 'revoke'
  const target = revokeTarget.value
  if (revoke && (!grants.value.length || (target !== 'all' && (!Number.isSafeInteger(target) || !targetGrant.value)))) return
  if (!revoke && (panel.value !== 'verify' || !record.value || record.value.pending)) return
  saving.value = true
  actionError.value = ''
  const version = ++generation
  loading.value = false
  try {
    if (revoke) await api('/home/revoke', {stayId:stay.value.id,accountId:target==='all'?undefined:target})
    else await api('/records/' + record.value!.id + '/request', {})
    if (version !== generation) return
    if (revoke && home.value) {
      home.value.grants = target === 'all' ? [] : grants.value.filter(item => item.accountId !== target)
      stay.value.shared = grants.value.length > 0
    } else if (record.value) record.value.pending = true
    closePanel()
    toast(revoke ? '已撤回家属授权' : '已提交核对申请')
  } catch (error) {
    if (version === generation) actionError.value = onError(error)
  } finally {
    if (version === generation) {
      saving.value = false
      void refresh()
    }
  }
}

async function copyPhone() {
  try {
    await navigator.clipboard.writeText(props.me.phone)
    toast('已复制前台号码')
  } catch {
    actionError.value = '请长按或选中上方号码复制。'
  }
}
</script>

<template>
  <div class="client" :class="{ elder, extra: elder && extra }">
    <div v-if="elder && (page !== 'home' || !stay)" class="tools">
      <span class="date"><Sun :size="22" aria-hidden="true"/>{{ dayLabel(today) }} <span>星期{{ weekday(today) }}</span></span>
      <button :aria-pressed="extra" aria-label="切换特大字" @click="toggleSize">
        <Type :size="21" aria-hidden="true"/>{{ extra ? '切回大字' : '特大字' }}
      </button>
    </div>
    <div v-if="!elder && (residents.length > 1 || (residents.length && !stay))" class="resident-switch">
      <label for="resident-choice"><UsersRound :size="20" aria-hidden="true"/>切换长者</label>
      <select id="resident-choice" :value="(home ? stay?.id : selectedId) ?? ''" @change="switchResident">
        <option disabled value="">请选择长者</option>
        <option v-for="person in residents" :key="person.stayId" :value="person.stayId">
          {{ residentLabel(person, residents) }} · {{ person.scope === 'CARE' ? '资料和照护摘要' : '仅入住资料' }}
        </option>
      </select>
    </div>
    <section v-if="loadError" class="card message" :aria-busy="loading">
      <span class="emblem"><CloudOff :size="33" aria-hidden="true"/></span>
      <h1>暂时无法读取信息</h1>
      <p role="alert">{{ loadError }}</p>
      <div class="row">
        <button class="btn" :disabled="loading" @click="refresh"><RefreshCw :size="19"/>{{ loading ? '正在加载…' : '重新加载' }}</button>
        <button class="btn outline" @click="panel='contact'"><Phone :size="19"/>联系前台</button>
      </div>
    </section>
    <p v-else-if="!home" class="message" role="status">正在读取信息…</p>
    <section v-else-if="!stay" class="card message">
      <span class="emblem"><LockKeyhole :size="35" aria-hidden="true"/></span>
      <h1>{{ elder ? '暂无在住信息' : residents.length && !selectedId ? '请选择长者' : '暂时没有查看权限' }}</h1>
      <p v-if="elder">如已办理入住，请联系前台核实您的档案。</p>
      <p v-else-if="residents.length">
        {{ selectedId ? '本次共享已结束。' : '' }}请在上方选择已授权的长者。
      </p>
      <p v-else>尚未获得授权，或本次共享已结束。请联系长者本人或前台核实。</p>
      <div class="row">
        <button class="btn" @click="panel='contact'"><Phone :size="19"/>联系前台</button>
        <button class="btn outline" :disabled="loading" @click="refresh"><RefreshCw :size="19"/>刷新</button>
      </div>
      <GardenSprig class="sprig"/>
    </section>
    <template v-else>
      <template v-if="page === 'home'">
        <WelcomePanel :name="stay.name" :elder="elder" :today="today" :count="recent.length" :profile-only="profileOnly"
                      :latest="recent.length ? localTime(recent[0].happenedAt) : undefined"
                      @contact="panel='contact'" @share="panel='share'" @permissions="emit('navigate','profile')"/>
        <ResidentServices v-if="elder" @navigate="emit('navigate', $event)"/>
      </template>
      <template v-if="page === 'calendar'">
        <div class="split heading">
          <h1>{{ elder ? '往日记录' : '照护日历' }}<small v-if="!elder"> · {{ stay.name }}</small></h1>
          <button v-if="!profileOnly" class="btn outline" @click="chosen = ''">回到今天</button>
        </div>
        <DayPicker v-if="!profileOnly" :day="day" :today="today" :counts="counts" :start="stay.admittedAt.slice(0,10)" @select="chosen = $event"/>
      </template>
      <template v-if="page === 'profile'">
        <div class="split heading">
          <h1>{{ elder ? '我的信息' : '亲情关系' }}</h1>
          <button class="btn outline" @click="panel='contact'"><Phone :size="20"/>联系前台</button>
        </div>
        <ResidentPreferences v-if="elder" :key="stay.id" :stay-id="stay.id" editable :extra="extra"/>
      </template>
      <div v-if="page === 'profile' || profileOnly" class="profile" :class="{ restricted: page === 'calendar' }">
        <ResidentCard :stay="stay" :today="today" :profile-only="profileOnly" @navigate="emit('navigate', $event)"/>
        <section class="card grant">
          <h2 class="row"><ShieldCheck/>{{ elder ? '家属授权' : '我的查看权限' }}</h2>
          <GrantList v-if="elder" :grants="grants" @revoke="confirmRevoke" @contact="panel='contact'"/>
          <template v-else>
            <strong>{{ me.name }}<template v-if="currentResident?.kinship"> · {{ currentResident.kinship }}</template></strong>
            <p v-if="profileOnly">您仅可查看{{ stay.name }}本次入住的资料，未开放照护记录。</p>
            <p v-else>您可以查看{{ stay.name }}本次入住的资料和照护摘要。</p>
            <p class="row"><BookHeart :size="21"/>长者撤回授权或退住后，共享将结束。</p>
            <button v-if="page === 'calendar'" class="btn outline" @click="panel='contact'"><Phone :size="20"/>联系前台</button>
          </template>
        </section>
      </div>
      <div v-else class="columns" :class="{ two: page === 'home' && !elder }">
        <section :class="{ card: !elder, timeline: !elder }">
          <div class="split list-title">
            <h2 ref="listHeading" tabindex="-1" aria-live="polite">
              {{ dayTitle }}
              <small v-if="page === 'home' && !chosen && day !== today">最近有记录的一天</small>
              <small v-else-if="!elder">{{ shown.length }} 条</small>
            </h2>
            <button v-if="page === 'home'" class="link" @click="emit('navigate', 'calendar')">
              {{ elder ? '查看往日记录' : '全部记录' }}<ChevronRight :size="18"/>
            </button>
          </div>
          <CareList :key="day" :elder="elder" :today="day === today" :items="shown"
                    :awaiting-records="page === 'home' && !home.records.length" @detail="openRecord"/>
        </section>
        <aside v-if="page === 'home' && !elder">
          <ResidentCard :stay="stay" :today="today" compact @navigate="emit('navigate', $event)"/>
          <WeekSummary :today="today" :day="day" :counts="counts" @select="viewDay"/>
        </aside>
      </div>
    </template>

    <Modal v-if="panel" :title="modalTitle" @close="!saving && closePanel()">
      <div class="dialog-content" :class="{ elder, extra:elder && extra }">
        <template v-if="panel === 'contact'">
          <h3>{{ me.siteName }} · 接待前台</h3>
          <p class="phone">{{ me.phone }}</p>
          <p>实训模拟号码，仅供演示。</p>
          <button class="btn" @click="copyPhone"><Copy :size="19"/>复制前台号码</button>
        </template>
        <template v-else-if="panel === 'share' && elder && stay">
          <GrantList :grants="grants" @revoke="confirmRevoke" @contact="panel='contact'"/>
        </template>
        <template v-else-if="panel === 'revoke' && elder && stay">
          <p v-if="revokeTarget === 'all'">确定撤回全部 {{ grants.length }} 位家属的授权吗？撤回后，他们都将无法查看本次入住的信息。</p>
          <p v-else-if="targetGrant">确定撤回<strong>{{ grantLabel(targetGrant, grants) }}</strong>的授权吗？撤回后，对方将无法查看本次入住的信息。<template v-if="grants.length > 1">其他家属的权限不变。</template></p>
          <p>如需再次共享，请联系前台核实。</p>
          <button class="btn danger" :disabled="saving" @click="submit">{{ saving ? '正在撤回…' : '确认撤回' }}</button>
          <button class="btn outline" :disabled="saving" @click="closePanel">取消</button>
        </template>
        <template v-else-if="record">
          <h3 class="kind">{{ record.kind }}</h3>
          <div class="timing">照护时间<time :datetime="record.happenedAt">{{ record.happenedAt.slice(0,10) }} {{ localTime(record.happenedAt) }}</time></div>
          <p class="summary">{{ record.summary }}</p>
          <div class="timing">录入时间<time :datetime="record.recordedAt">{{ record.recordedAt.slice(0,10) }} {{ localTime(record.recordedAt) }}</time></div>
          <template v-if="elder">
            <p v-if="record.pending" class="row"><CheckCircle2/>已申请核对，请等待工作人员处理。</p>
            <template v-else-if="panel === 'verify'">
              <p>确定请工作人员核对这条记录吗？</p>
              <button class="btn" :disabled="saving" @click="submit">{{ saving ? '正在提交…' : '确认申请核对' }}</button>
              <button class="btn outline" :disabled="saving" @click="closePanel">取消</button>
            </template>
            <button v-else class="btn outline" @click="panel='verify'">这条记录有误，申请核对</button>
          </template>
        </template>
        <p v-if="actionError" class="error" role="alert">{{ actionError }}</p>
      </div>
    </Modal>
  </div>
</template>

<style scoped>
.client {
  --size:16px; --client-radius:var(--rad); --pad:25px;
  --client-shadow:var(--shadow-sm);
  font-size:var(--size); line-height:1.55; color:var(--ink); container-type:inline-size;
  display:grid; gap:var(--gap); grid-template-columns:minmax(0,1fr); overflow-wrap:anywhere;
}
.client.elder { --size:20px }
.client.elder.extra { --size:24px }
.client :deep(button:focus-visible) { outline:3px solid #226ba8; outline-offset:3px }
.client :deep(.btn) { min-height:46px; font-size:1em; gap:9px; font-weight:600 }
.elder :deep(.btn) { min-height:54px }
.elder :deep(dialog .close) { width:50px; height:50px }
.elder :deep(dialog h2) { font-size:calc(var(--size) * 1.1) }
.client :deep(.link) { display:inline-flex; align-items:center; gap:2px; min-height:44px; padding:0; color:var(--g); font-size:15px }
.client :deep(.card) {
  border-radius:var(--client-radius); border:1px solid var(--line); background:var(--paper); box-shadow:var(--client-shadow);
}
h1 { font-size:1.72em }
h2 { font-size:1.3em }
h3 { font-size:1.18em }
.heading,.list-title,.message .row { flex-wrap:wrap }
.heading h1 { letter-spacing:.03em; min-width:0 }
.heading h1 small { font-size:.74em; color:var(--g) }
.resident-switch { display:flex; align-items:center; gap:14px; margin-bottom:calc(14px - var(--gap)) }
.resident-switch label { display:flex; align-items:center; gap:8px; flex:none; color:var(--strong); font-weight:600 }
.resident-switch select { max-width:28em; border-radius:14px; text-overflow:ellipsis; cursor:pointer }
.resident-switch select:focus-visible { outline:2px solid #226ba8 }
.message { position:relative; overflow:hidden; display:grid; gap:16px; text-align:center; justify-items:center; padding-block:clamp(42px,9cqi,106px) }
.message p { max-width:29em; color:#425f4e; line-height:1.75 }
.message .row { justify-content:center; margin-top:8px }
.message .sprig { position:absolute; width:min(25%,165px); right:-12px; bottom:-12px; opacity:.5 }
.emblem { display:grid; place-items:center; width:72px; height:72px; color:var(--g); background:var(--soft); border-radius:50% }
.tools,.tools button,.date { display:flex; align-items:center; gap:9px }
.tools { justify-content:space-between; margin-block:-7px calc(12px - var(--gap)) }
.tools button {
  padding:6px 15px; font-size:18px; font-weight:600; color:var(--g);
  border:1px solid #c4dacf; min-height:46px; background:var(--paper); border-radius:26px;
}
.date { font-size:.95em; font-weight:600; color:#324e3e; flex-wrap:wrap; gap:4px 9px }
.date svg { color:#bd7015 }
.profile,.columns,aside { display:grid; gap:var(--gap); align-items:start; grid-template-columns:minmax(0,1fr) }
.profile { grid-template-columns:repeat(2,minmax(0,1fr)) }
.columns.two { grid-template-columns:minmax(0,1.86fr) minmax(317px,1fr) }
.timeline { padding:16px var(--pad) 7px }
.list-title h2 {
  display:flex; align-items:center; gap:12px; color:#16392e; scroll-margin-block:90px 115px;
  letter-spacing:.02em; flex-wrap:wrap; row-gap:3px;
}
.list-title h2:focus { outline:none }
.list-title small { font-size:15px; font-weight:500; color:var(--sub); padding-left:12px; border-left:1px solid #dce5df; letter-spacing:0 }
.elder .list-title { gap:4px 14px }
.elder .list-title h2 { font-size:1.2em }
.elder .list-title small { font-size:.75em }
.elder .list-title .link { font-size:.95em }
.grant { padding:var(--pad); display:grid; grid-template-columns:minmax(0,1fr); gap:19px }
.grant h2 { padding-bottom:18px; border-bottom:1px solid var(--line) }
.grant h2 svg,.grant p svg { color:var(--g) }
.grant strong { font-size:1.15em }
.grant p { color:#405b4b; line-height:1.75 }
.grant p.row { background:var(--soft); color:var(--strong); padding:13px; border-radius:12px; flex-wrap:nowrap }
.dialog-content { display:grid; gap:16px; font-size:var(--size) }
.kind { line-height:1.5; color:var(--strong); font-size:1.25em }
.timing { display:flex; gap:8px; justify-content:space-between; flex-wrap:wrap; color:#526759 }
.timing time { color:var(--ink); font-weight:570 }
.summary { background:#f0f6ef; padding:17px 18px; border-radius:14px; white-space:pre-line; line-height:1.77 }
.phone { font-size:1.45em; font-weight:650; font-variant-numeric:tabular-nums; color:var(--g); user-select:text }
@container(max-width:840px) {
  .columns.two { grid-template-columns:minmax(0,1fr) }
  aside { grid-template-columns:repeat(2,minmax(0,1fr)) }
}
@container(max-width:670px) {
  .profile,aside { grid-template-columns:minmax(0,1fr) }
  .restricted .grant { order:-1 }
  .timeline { padding:10px var(--pad) 5px }
  .heading h1 { font-size:1.33em }
}
@container(max-width:435px) {
  .resident-switch { gap:8px }
  .resident-switch label svg { display:none }
  .resident-switch select { padding-inline:7px }
  .heading .btn { padding-inline:11px }
  .tools .date { font-size:17px }
  .tools { gap:4px }
  .tools button { white-space:nowrap; padding-inline:12px; gap:5px }
  .elder .list-title h2:has(small) { display:grid; gap:2px; font-size:1.06em }
  .elder .list-title small { border:0; padding:0; font-size:.84em }
  .list-title h2 { gap:8px }
  .list-title small { padding-left:8px; font-size:14px }
}
@container(max-width:348px) {
  .tools .date svg { display:none }
  .tools .date { gap:5px }
  .tools button { padding-inline:10px }
  .list-title h2 { font-size:1.13em }
}
@media(max-width:700px) {
  .client { --pad:16px; --client-radius:19px; --gap:15px }
}
@media(orientation:landscape) and (max-height:535px) {
  .client { --gap:14px }
  .tools { margin-block:-8px -6px }
}
@media(hover:hover) {
  .tools button:hover { background:var(--soft); filter:none }
}
@media(prefers-reduced-motion:no-preference) {
  .client :deep(.btn),.tools button { transition:background-color .22s,box-shadow .22s,transform .2s }
  .client :deep(.btn:active),.tools button:active { transform:scale(.98) }
  .client :deep(.link svg) { transition:transform .22s }
  .columns,.profile,.grant { animation:enter .32s var(--ease) }
  @keyframes enter { from { opacity:.58; transform:translateY(7px) } }
  @media(hover:hover) {
    .client :deep(.link:hover svg) { transform:translateX(2px) }
  }
}
</style>
