<script setup lang="ts">
import { computed, nextTick, onMounted, onUnmounted, ref } from 'vue'
import { BookHeart, CheckCircle2, ChevronRight, Copy, History, IdCard, LockKeyhole,
  Phone, RefreshCw, ShieldCheck, Sun, Type } from 'lucide-vue-next'
import type { Summary as Care, Home, Me } from '../types'
import { api, toast } from '../api'
import Modal from '../components/Modal.vue'
import CareList from './client/CareList.vue'
import WelcomePanel from './client/WelcomePanel.vue'
import GardenSprig from './client/GardenSprig.vue'
import DayPicker from './client/DayPicker.vue'
import ResidentCard from './client/ResidentCard.vue'
import WeekSummary from './client/WeekSummary.vue'
import { dayLabel, localTime, todayInChina, weekday } from './client/dates'

const props = defineProps<{ me: Me; page: string }>()
const emit = defineEmits<{ navigate: [page: 'calendar' | 'profile'] }>()
const elder = computed(() => props.me.role === 'elder')
const home = ref<Home>()
const stay = computed(() => home.value?.stay)
const today = ref(todayInChina())
const chosen = ref('')
const day = computed(() => {
  if (chosen.value) return chosen.value
  // 今日尚无记录时展示最近有照护的服务日，标题始终标出实际日期。
  if (props.page === 'home' && !recent.value.length) return home.value?.records[0]?.happenedAt.slice(0, 10) || today.value
  return today.value
})
const listHeading = ref<HTMLElement>()
const extra = ref(false)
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

function toggleSize() {
  extra.value = !extra.value
  try { localStorage.setItem('xianghe.extraText', String(extra.value)) } catch { /* 本次页面内生效 */ }
  toast(extra.value ? '已使用特大字' : '已使用大字')
}

function closePanel() {
  panel.value = undefined
  actionError.value = ''
  recordId.value = undefined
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

// 从后台切回来时重新核实可见范围，避免家属继续看到已撤回的内容。
let timer: number
let generation = 0
async function refresh() {
  if (saving.value || document.hidden) return
  const version = ++generation
  loading.value = true
  try {
    const result = await api<Home>('/home')
    if (version !== generation) return
    today.value = todayInChina()
    if (stay.value?.id !== result.stay?.id) {
      chosen.value = ''
      if (panel.value !== 'contact') closePanel()
    }
    home.value = result.stay ? result : { stay: null, records: [] }
    if (recordId.value !== undefined && !record.value) closePanel()
    loadError.value = ''
  } catch (error) {
    if (version !== generation) return
    closePanel()
    home.value = undefined
    loadError.value = onError(error)
  } finally {
    if (version === generation) loading.value = false
  }
}

function onVisibilityChange() {
  if (!document.hidden) void refresh()
  else if (!elder.value) {
    // 家属端离开页面立即清除敏感内容，回来再按当前权限请求。
    ++generation
    closePanel()
    home.value = undefined
  }
}

onMounted(() => {
  try { extra.value = localStorage.getItem('xianghe.extraText') === 'true' } catch { /* 默认大字 */ }
  void refresh()
  document.addEventListener('visibilitychange', onVisibilityChange)
  timer = window.setInterval(() => { if (!loading.value) void refresh() }, 30000)
})
onUnmounted(() => {
  ++generation
  window.clearInterval(timer)
  document.removeEventListener('visibilitychange', onVisibilityChange)
})

async function submit() {
  if (saving.value || !elder.value || !stay.value) return
  const revoke = panel.value === 'revoke'
  if (!revoke && (panel.value !== 'verify' || !record.value || record.value.pending)) return
  saving.value = true
  actionError.value = ''
  const version = ++generation
  loading.value = false
  try {
    await api(revoke ? '/home/revoke' : '/records/' + record.value!.id + '/request', {})
    if (version !== generation) return
    if (revoke) stay.value.shared = false
    else if (record.value) record.value.pending = true
    closePanel()
    toast(revoke ? '已撤回家属授权' : '已提交核对申请')
  } catch (error) {
    if (version === generation) actionError.value = onError(error)
  } finally {
    saving.value = false
    if (version === generation) void refresh()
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
    <div v-if="elder" class="tools">
      <span class="date"><Sun :size="22" aria-hidden="true"/>{{ dayLabel(today) }} <span>星期{{ weekday(today) }}</span></span>
      <button :aria-pressed="extra" aria-label="切换特大字" @click="toggleSize">
        <Type :size="21" aria-hidden="true"/>{{ extra ? '切回大字' : '特大字' }}
      </button>
    </div>
    <section v-if="loadError" class="card message">
      <p role="alert">{{ loadError }}</p>
      <button class="btn outline" :disabled="loading" @click="refresh"><RefreshCw :size="19"/>重新加载</button>
    </section>
    <p v-else-if="!home" class="message" role="status">正在读取照护记录…</p>
    <section v-else-if="!stay" class="card message">
      <span class="emblem"><LockKeyhole :size="35" aria-hidden="true"/></span>
      <h1>{{ elder ? '暂无在住信息' : '暂时没有查看权限' }}</h1>
      <p>{{ elder ? '如已办理入住，请联系前台核实您的档案。' : '尚未获得授权，或本次共享已结束。请联系长者本人或前台核实。' }}</p>
      <div class="row">
        <button class="btn" @click="panel='contact'"><Phone :size="19"/>联系前台</button>
        <button class="btn outline" :disabled="loading" @click="refresh"><RefreshCw :size="19"/>刷新</button>
      </div>
      <GardenSprig class="sprig"/>
    </section>
    <template v-else>
      <template v-if="page === 'home'">
        <WelcomePanel :name="stay.name" :elder="elder" :today="today" :count="recent.length"
                      :latest="recent.length ? localTime(recent[0].happenedAt) : undefined" @contact="panel='contact'"/>
        <div v-if="elder" role="group" class="shortcuts" aria-label="常用操作">
          <button @click="emit('navigate', 'calendar')"><History/>往日记录<ChevronRight/></button>
          <button @click="emit('navigate', 'profile')"><IdCard/>入住信息<ChevronRight/></button>
          <button @click="panel='share'"><ShieldCheck/>家属授权<ChevronRight/></button>
        </div>
      </template>
      <template v-if="page === 'calendar'">
        <div class="split heading">
          <h1>{{ elder ? '往日记录' : '照护日历' }}</h1>
          <button class="btn outline" @click="chosen = ''">回到今天</button>
        </div>
        <DayPicker :day="day" :today="today" :counts="counts" :start="stay.admittedAt.slice(0,10)" @select="chosen = $event"/>
      </template>
      <template v-if="page === 'profile'">
        <div class="split heading">
          <h1>{{ elder ? '我的信息' : '亲情关系' }}</h1>
          <button class="btn outline" @click="panel='contact'"><Phone :size="20"/>联系前台</button>
        </div>
        <div class="profile">
          <ResidentCard :stay="stay" :today="today" @navigate="emit('navigate', $event)"/>
          <section class="card grant">
            <h2 class="row"><ShieldCheck/>{{ elder ? '家属授权' : '我的查看权限' }}</h2>
            <template v-if="elder">
              <strong>{{ stay.familyName || '暂无已绑定家属' }}</strong>
              <p>{{ stay.shared ? '已授权对方查看本次入住信息和照护摘要。您可随时撤回。' : '目前未共享。如需开通，请联系前台核实。' }}</p>
              <button v-if="stay.shared" class="btn outline" @click="panel='revoke'">撤回授权</button>
              <button v-else class="btn outline" @click="panel='contact'">联系前台</button>
            </template>
            <template v-else>
              <strong>{{ me.name }} · 已获授权</strong>
              <p>您可以查看{{ stay.name }}本次入住的信息和照护摘要。长者撤回授权或退住后，共享将结束。</p>
              <p class="row"><BookHeart :size="21"/>如有疑问，可联系前台核对。</p>
            </template>
          </section>
        </div>
      </template>
      <div v-else class="columns" :class="{ two: page === 'home' && !elder }">
        <section :class="{ card: !elder, timeline: !elder }">
          <div class="split list-title">
            <h2 ref="listHeading" tabindex="-1" aria-live="polite">
              {{ day === today ? '今日照护' : dayLabel(day) + '的照护' }}
              <small v-if="!elder">{{ shown.length }} 条</small>
            </h2>
            <button v-if="page === 'home' && !elder" class="link" @click="emit('navigate', 'calendar')">全部记录<ChevronRight :size="16"/></button>
          </div>
          <CareList :key="day" :elder="elder" :today="day === today" :items="shown" @detail="openRecord"/>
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
          <h3>{{ stay.familyName || '暂无已绑定家属' }}</h3>
          <p>{{ stay.shared ? '对方可查看您的本次入住信息和照护摘要。' : '目前未共享。如需开通，请联系前台核实。' }}</p>
          <button v-if="stay.shared" class="btn outline" @click="panel='revoke'">撤回授权</button>
          <button v-else class="btn" @click="panel='contact'">联系前台</button>
        </template>
        <template v-else-if="panel === 'revoke' && elder && stay">
          <p>撤回后，{{ stay.familyName || '家属' }}将无法查看本次入住信息和照护记录。如需再次共享，请联系前台核实。</p>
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
  --size:16px; --client-radius:23px; --pad:25px;
  --client-shadow:0 2px 3px #0e412703,0 6px 24px #16391e06;
  --client-serif:"Songti SC","STSong","Noto Serif SC","Source Han Serif SC","SimSun",serif;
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
.client :deep(.card),.shortcuts {
  border-radius:var(--client-radius); border:1px solid #dfe8e1; background:var(--paper); box-shadow:var(--client-shadow);
}
h1 { font-size:1.72em }
h2 { font-size:1.3em }
h3 { font-size:1.18em }
.heading,.list-title,.message .row { flex-wrap:wrap }
.heading h1 { letter-spacing:.03em }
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
.shortcuts { display:grid; grid-template-columns:repeat(3,minmax(0,1fr)); padding:9px }
.shortcuts button {
  position:relative; display:flex; align-items:center; gap:16px; text-align:left;
  font-size:1.05em; line-height:1.3; font-weight:620; color:var(--ink); padding:12px 24px; border-radius:16px;
}
.shortcuts button + button::before {
  content:""; position:absolute; width:1px; inset:16% auto 16% 0; background:#e2e9e1;
}
.shortcuts svg:first-child { padding:10px; width:48px; height:48px; border-radius:17px; color:var(--g); background:#e3f2e9 }
.shortcuts svg:last-child { width:20px; color:#688d79; margin-left:auto }
.shortcuts button:nth-child(2) svg:first-child { color:#a3600d; background:#fff3da }
.shortcuts button:nth-child(3) svg:first-child { color:#256990; background:#e7f2f7 }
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
.grant { padding:var(--pad); display:grid; gap:19px }
.grant h2 { padding-bottom:18px; border-bottom:1px solid var(--line) }
.grant h2 svg,.grant p svg { color:var(--g) }
.grant strong { font-size:1.15em }
.grant p { color:#405b4b; line-height:1.75 }
.grant p.row { background:var(--soft); color:var(--strong); padding:13px; border-radius:12px }
.dialog-content { display:grid; gap:16px; font-size:var(--size) }
.kind { line-height:1.5; color:var(--strong); font-size:1.25em }
.timing { display:flex; gap:8px; justify-content:space-between; flex-wrap:wrap; color:#526759 }
.timing time { color:var(--ink); font-weight:570 }
.summary { background:#f0f6ef; padding:17px 18px; border-radius:14px; white-space:pre-line; line-height:1.77 }
.phone { font-size:1.45em; font-weight:650; font-variant-numeric:tabular-nums; color:var(--g); user-select:text }
@container(max-width:840px) {
  .columns.two { grid-template-columns:minmax(0,1fr) }
  aside { grid-template-columns:repeat(2,minmax(0,1fr)) }
  .shortcuts button { padding:10px 14px; gap:10px }
  .shortcuts svg:last-child { display:none }
}
@container(max-width:670px) {
  .profile,aside { grid-template-columns:minmax(0,1fr) }
  .shortcuts { padding:7px 4px }
  .shortcuts button { flex-direction:column; align-items:center; justify-content:center; font-size:1em; text-align:center; padding:7px 2px; gap:8px }
  .timeline { padding:10px var(--pad) 5px }
  .heading h1 { font-size:1.33em }
}
@container(max-width:435px) {
  .heading .btn { padding-inline:11px }
  .shortcuts button { font-size:clamp(18px,5cqi,20px) }
  .tools .date { font-size:17px }
  .tools { gap:4px }
  .tools button { white-space:nowrap; padding-inline:12px; gap:5px }
  .shortcuts svg:first-child { width:44px; height:44px; padding:9px }
  .extra .shortcuts button { font-size:22px }
  .list-title h2 { gap:8px }
  .list-title small { padding-left:8px; font-size:14px }
}
@container(max-width:348px) {
  .tools .date svg { display:none }
  .tools .date { gap:5px }
  .tools button { padding-inline:10px }
  .extra .shortcuts button { font-size:20px }
  .list-title h2 { font-size:1.13em }
}
@media(max-width:700px) {
  .client { --pad:16px; --client-radius:19px; --gap:15px }
}
@media(orientation:landscape) and (max-height:535px) {
  .client { --gap:14px }
  .tools { margin-block:-8px -6px }
  .shortcuts button { padding-block:2px }
}
@media(hover:hover) {
  .tools button:hover,.shortcuts button:hover { background:#f0f7f3; filter:none }
}
@media(prefers-reduced-motion:no-preference) {
  .client :deep(.btn),.tools button,.shortcuts button { transition:background-color .22s,box-shadow .22s,transform .2s }
  .client :deep(.btn:active),.tools button:active,.shortcuts button:active { transform:scale(.98) }
  .client :deep(.link svg),.shortcuts svg { transition:transform .22s }
  .columns,.profile,.shortcuts,.grant { animation:enter .32s cubic-bezier(.2,.74,.25,1) }
  @keyframes enter { from { opacity:.58; transform:translateY(7px) } }
  @media(hover:hover) {
    .client :deep(.link:hover svg) { transform:translateX(2px) }
    .shortcuts button:hover svg:first-child { transform:translateY(-2px) }
  }
}
</style>
