<script setup lang="ts">
import { computed, nextTick, onBeforeUnmount, onMounted, ref, shallowRef } from 'vue'
import { CheckCircle2, RefreshCw, UserRoundPlus, Clock3 } from 'lucide-vue-next'
import { api, toast } from '../api'
import type { Bed, Me, Staff, Stay } from '../types'
import PageState from '../components/PageState.vue'
import Rooms from './desk/Rooms.vue'
import Directory from './desk/Directory.vue'
import Register from './desk/Register.vue'
import Details from './desk/Details.vue'
import { latestVisits } from './desk/people'

const props = defineProps<{ me: Me; page: string }>()
const heading = computed(() => props.page === 'home' ? '房间床位' : props.page === 'people' ? '长者档案' : '入退住记录')
const beds = shallowRef<Bed[]>([])
const visits = shallowRef<Stay[]>([])
const nurses = shallowRef<Staff[]>([])
const people = computed(() => latestVisits(visits.value))
const selected = ref<Stay>()
const startAccess = ref(false)
const admissionId = ref<number>()
const admissionNotice = ref<HTMLElement>()
// Look up the admission by its server ID, never by a bed that may already have a different occupant.
const recent = computed(() => visits.value.find(s => s.id === admissionId.value && !s.dischargedAt))
const form = ref<{ bedId?: number; person?: Stay }>()
const floor = ref(1)
const lastAdmission = ref(0)
const loaded = ref(false)
const loading = ref(false)
const error = ref('')
const updated = ref('')
const offline = ref(!navigator.onLine)
const stale = computed(() => !!error.value || offline.value)
const unavailable = computed(() => offline.value ? '网络已断开，暂时无法更新数据。' : error.value)
function disconnect() {
  offline.value = true
  activeRequest++
  loading.value = false
  error.value = '请重新读取最新数据'
}
function reconnect() {
  offline.value = false
  resume()
}

let activeRequest = 0
async function load() {
  if (offline.value) return
  const request = ++activeRequest
  loading.value = true
  try {
    const [rooms, stays, staff] = await Promise.all([
      api<Bed[]>('/beds'), api<Stay[]>('/stays'), api<Staff[]>('/staff')
    ])
    if (request !== activeRequest) return
    beds.value = rooms
    visits.value = stays
    nurses.value = staff.filter(s => s.active && s.role === 'care')
    if (!rooms.some(b => b.floor === floor.value)) floor.value = rooms[0]?.floor ?? 1
    loaded.value = true
    updated.value = new Date().toLocaleTimeString('zh-CN', {timeZone:'Asia/Shanghai',hour12:false})
    error.value = ''
  } catch (e) {
    if (request === activeRequest) error.value = (e as Error).message || '暂时无法读取数据'
  } finally {
    if (request === activeRequest) loading.value = false
  }
}

function choose(bed: Bed) {
  if (stale.value) return
  if (bed.state !== 'OCCUPIED') {
    form.value = { bedId: bed.id }
    return
  }
  const stay = visits.value.find(s => s.id === bed.stayId && s.bedId === bed.id && !s.dischargedAt)
  if (stay) selected.value = stay
  else {
    toast('床位状态有变化，请刷新后重新核对')
    void load()
  }
}

function returnVisit(person: Stay) {
  selected.value = undefined
  form.value = { person }
}

function openAccess(visit: Stay) {
  if (stale.value || visit.dischargedAt) return
  startAccess.value = true
  selected.value = visit
  admissionId.value = undefined
}

async function close(bedId?: number, createdId?: number) {
  form.value = undefined
  selected.value = undefined
  startAccess.value = false
  admissionId.value = createdId
  const bed = beds.value.find(b => b.id === bedId)
  if (bed) {
    floor.value = bed.floor
    // Clear old filters so a new stay is visible even under "有空床" or "已退住".
    lastAdmission.value++
  }
  await load()
  if (createdId) {
    await nextTick()
    admissionNotice.value?.scrollIntoView({ block: 'nearest' })
  }
}

let timer: number
function resume() {
  if (!document.hidden && !form.value && !selected.value && !loading.value) void load()
}
onMounted(() => {
  void load()
  if (props.page === 'home') timer = window.setInterval(resume, 12000)
  document.addEventListener('visibilitychange', resume)
  window.addEventListener('offline',disconnect)
  window.addEventListener('online',reconnect)
})
onBeforeUnmount(() => {
  activeRequest++
  window.clearInterval(timer)
  document.removeEventListener('visibilitychange', resume)
  window.removeEventListener('offline',disconnect)
  window.removeEventListener('online',reconnect)
})
</script>

<template>
  <div class="stack desk" :aria-busy="loading">
    <div class="split desk-head">
      <div class="desk-title">
        <h1>{{ heading }}</h1>
        <span v-if="page !== 'home' && loaded" class="muted intro">{{ page === 'people' ? '选择档案代查护理，点账号状态办理开通与授权' : '按办理日期查找入住和退住记录' }}</span>
        <span v-if="updated" class="timestamp row" :class="{stale}"><Clock3 :size="15"/>{{ stale ? '上次成功' : '已更新' }} {{ updated }}</span>
      </div>
      <div class="row actions">
        <button class="reload" title="刷新数据" aria-label="刷新数据" :disabled="loading || offline" @click="load">
          <RefreshCw :size="18" :class="{ spinning: loading }" />
        </button>
        <button v-if="page !== 'events'" class="btn" :disabled="!loaded || stale" @click="form = {}">
          <UserRoundPlus :size="19" />办理入住
        </button>
      </div>
    </div>
    <div v-if="unavailable" role="alert" class="card error">
      {{ unavailable }}{{ loaded ? ' 当前为上次数据，请更新后再办理。' : '' }}
      <button class="link" :disabled="loading || offline" @click="load">重试</button>
    </div>
    <section v-if="recent && !selected && !form" class="admission" ref="admissionNotice" aria-label="入住后可选办理">
      <div class="row">
        <CheckCircle2 :size="21" aria-hidden="true"/>
        <div>
          <strong role="status">{{ recent.name }} 已入住 {{ recent.bed }} 床</strong>
          <p v-if="recent.elderAccountStatus === 'UNISSUED'">已为长者保留个人账号，尚未发码。可现在核验发码，或稍后在长者档案筛选“待发码”。</p>
          <p v-else-if="recent.elderAccountStatus === 'NONE'">尚未开户，不影响入住和护理。可稍后在长者档案补办。</p>
          <p v-else>已沿用原账号，原有状态不变。家属查阅需按本次入住重新授权。</p>
        </div>
      </div>
      <div class="row">
        <button class="link" @click="admissionId = undefined">稍后办理</button>
        <button class="btn" :disabled="stale" @click="openAccess(recent)">账号与授权</button>
      </div>
    </section>
    <PageState v-if="!loaded && loading" state="loading" title="正在读取院内数据…"/>
    <template v-if="loaded">
      <Rooms v-if="page === 'home'" :key="'rooms-' + lastAdmission" v-model:floor="floor" :beds="beds" :stale="stale" @choose="choose" />
      <div v-else class="directory" :inert="stale">
        <Directory :key="'directory-' + lastAdmission" :events="page === 'events'" :people="people" :visits="visits"
        @select="selected = $event" @access="openAccess" />
      </div>
    </template>
    <Register v-if="form" :beds="beds" :nurses="nurses" :people="people" :visits="visits" :initial="form" :loading="loading" :load-error="unavailable"
      @close="close" @refresh="load" />
    <Details v-if="selected" :stay="selected" :visits="visits" :start-access="startAccess" @close="close" @readmit="returnVisit" />
  </div>
</template>

<style scoped>
.desk { min-width: 0; grid-template-columns: minmax(0, 1fr); }
.desk-head { flex-wrap: wrap; }
.desk-title { display: flex; flex-wrap: wrap; align-items: center; gap: 5px 16px; }
.directory { display:grid; gap:16px; grid-template-columns:minmax(0,1fr) }
.directory[inert] { opacity:.65 }
.timestamp,.intro { font-size:14px; color:var(--sub) }
.timestamp { gap:5px }
.timestamp.stale { color:var(--danger) }
.error button { color:var(--danger); text-decoration:underline; text-underline-offset:.2em; padding-inline:10px }
.actions { gap: 8px; }
.reload { color: var(--sub); border: 1px solid var(--line); border-radius: 50%; width: 42px; height: 42px; background: white; display: grid; place-items: center; }
.reload { transition: color .16s, background .16s, border-color .16s; }
.reload:hover { color: var(--g); background: var(--soft); }
.actions .btn { white-space: nowrap; }
.admission { display: flex; flex-wrap: wrap; align-items: center; justify-content: space-between; gap: 6px 16px;
  color: var(--strong); background: var(--soft); border: 1px solid #bfdcca; border-radius: 16px;
  padding: 12px 16px; scroll-margin-block-start: 112px; overflow-wrap: anywhere; }
.admission p { font-size: 14px; color: var(--sub); margin-top: 2px; }
.admission .row:last-child { margin-left: auto; gap: 14px; flex-wrap: wrap; }
.admission button { padding: 6px 12px; min-height: 42px; font-size: 15px; }
.admission .link { padding-inline: 0; }
@media (prefers-reduced-motion: no-preference) {
  .admission { animation: appear .2s var(--ease); }
  .spinning { animation: spin 1s linear infinite; }
  @keyframes spin { to { transform: rotate(360deg); } }
}
@media (max-width: 630px) {
  .desk-head { align-items: start; gap: 9px; }
  .desk-title { display: contents; }
  .desk-title h1 { font-size: 23px; align-self: center; }
  .timestamp, .intro { flex-basis: 100%; order: 3; }
  .intro{display:none}
  .actions .btn { padding-inline: 12px; }
}
@media (max-width: 364px) {
  .actions { gap: 5px; }
  .actions .btn { font-size: 14px; padding-inline: 9px; }
  .actions .btn svg { display: none; }
}
@media (max-height: 500px) and (orientation: landscape) {
  .desk { gap: 10px; }
  .desk-head h1 { font-size: 22px; }
}
</style>
